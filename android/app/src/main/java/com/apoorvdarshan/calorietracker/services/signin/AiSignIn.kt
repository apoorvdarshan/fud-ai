package com.apoorvdarshan.calorietracker.services.signin

import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Sign In with OpenRouter and Hugging Face, as an alternative to pasting a key. OpenRouter hands
 * over a normal API key, which is saved where a pasted one goes. Hugging Face hands over tokens
 * that expire, which [requestKey] renews before a request.
 */
class AiSignIn(
    keyStore: () -> KeyStore,
    private val client: AiSignInClient,
    /** Work that must finish even when the screen that asked for it is gone. Off the main thread. */
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis
) {
    sealed interface Status {
        data object Idle : Status

        /** The provider's page is open in the browser. */
        data class Waiting(val provider: AiSignInProvider) : Status

        /** Back in the app, swapping the code, or signing out. */
        data class Working(val provider: AiSignInProvider) : Status
        data class Done(val provider: AiSignInProvider) : Status
        data class Failed(val provider: AiSignInProvider, val problem: AiSignInProblem) : Status
    }

    private val keys by lazy(keyStore)
    private val refreshing = Mutex()

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()

    /** Goes up whenever a saved key or sign-in changed here, so screens read it again. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** Starts a sign-in and returns the page to open in a Custom Tab, or null when it can't. */
    suspend fun begin(provider: AiSignInProvider): String? = scope.async {
        val pending = PendingAiSignIn.start(provider, now())
        val saved = keys.savePendingSignIn(pending)
        _status.value = if (saved) Status.Waiting(provider) else Status.Failed(provider, AiSignInProblem.FAILED)
        if (saved) client.signInUrl(pending) else null
    }.await()

    /** No browser could be opened. */
    fun browserMissing(provider: AiSignInProvider) {
        _status.value = Status.Failed(provider, AiSignInProblem.FAILED)
        scope.launch { keys.clearPendingSignIn() }
    }

    /**
     * The app is in front again. When the provider's page was open and no answer came back
     * ([answer] runs first when one does), the person closed it or went to another app. If they
     * finish there after all, the answer still counts until the attempt is too old.
     */
    fun cameBack() {
        _status.update { if (it is Status.Waiting) Status.Failed(it.provider, AiSignInProblem.CANCELLED) else it }
    }

    /**
     * Handles `fudai://ai-sign-in/<provider>?code=…&state=…`, also in a new process after Android
     * ended the one that started the sign-in. Anything else is ignored.
     */
    fun answer(link: String?) {
        val answer = Answer.parse(link) ?: return
        _status.value = Status.Working(answer.provider)
        scope.launch {
            _status.value = try {
                finish(answer)
                _revision.update { it + 1 }
                Status.Done(answer.provider)
            } catch (e: AiSignInException) {
                Status.Failed(answer.provider, e.problem)
            }
        }
    }

    /** The message was shown. */
    fun clearStatus() {
        _status.update { if (it is Status.Done || it is Status.Failed) Status.Idle else it }
    }

    private suspend fun finish(answer: Answer) {
        val pending = keys.pendingSignIn()?.takeIf { it.provider == answer.provider }
            ?: throw AiSignInException(AiSignInProblem.EXPIRED)
        // OpenRouter leaves the state out when the person says no; a code never comes without it.
        val matches = answer.state?.let { Pkce.same(it, pending.state) } ?: (answer.code == null)
        // Someone else's answer: the real one can still arrive.
        if (!matches) throw AiSignInException(AiSignInProblem.EXPIRED)
        // Used once, whatever happens next.
        keys.clearPendingSignIn()
        if (!pending.isValid(now())) throw AiSignInException(AiSignInProblem.EXPIRED)
        val code = answer.code ?: throw AiSignInException(AiSignInProblem.REFUSED)
        val saved = when (answer.provider) {
            AiSignInProvider.OPENROUTER -> keys.saveOpenRouterSignIn(client.openRouterKey(code, pending.verifier))
            AiSignInProvider.HUGGING_FACE -> keys.saveHuggingFaceSignIn(client.huggingFaceSession(code, pending.verifier))
        }
        if (!saved) throw AiSignInException(AiSignInProblem.FAILED)
    }

    /**
     * The key to send with a request to [provider]. For a Hugging Face sign-in that is its access
     * token, renewed first when it is about to expire; for everything else it is [saved].
     */
    suspend fun requestKey(provider: AIProvider, saved: String?): String? {
        if (provider != AIProvider.HUGGING_FACE) return saved
        val session = keys.huggingFaceSession() ?: return saved
        if (session.isFresh()) return session.accessToken
        // In [scope], so cancelling this request can't lose a token Hugging Face just replaced.
        return scope.async { renewed() }.await().accessToken
    }

    /** Runs a request with [requestKey]. A signed-in person has no key to paste again, so says so. */
    suspend fun <T> withKey(provider: AIProvider, saved: String?, request: suspend (String?) -> T): T {
        val key = requestKey(provider, saved)
        try {
            return request(key)
        } catch (e: AiError) {
            if (e.kind == AiErrorKind.KEY_REJECTED && keys.isSignedIn(provider)) throw signInAgain(provider)
            throw e
        }
    }

    private suspend fun renewed(): HuggingFaceSession = refreshing.withLock {
        val current = keys.huggingFaceSession() ?: throw AiError.NoApiKey
        // Another request renewed it while this one waited.
        if (current.isFresh()) return current
        if (current.ended) throw signInAgain(AIProvider.HUGGING_FACE)
        val fresh = try {
            client.refresh(current)
        } catch (e: AiSignInException) {
            if (e.problem == AiSignInProblem.EXPIRED) {
                keys.replaceHuggingFaceSession(current, current.copy(ended = true))
                _revision.update { it + 1 }
                throw signInAgain(AIProvider.HUGGING_FACE)
            }
            // Renewed a little early, so it may still work.
            if (now() < current.expiresAt) return current
            throw when (e.problem) {
                AiSignInProblem.REFUSED -> signInAgain(AIProvider.HUGGING_FACE)
                AiSignInProblem.OFFLINE -> AiError.Network(IOException("Hugging Face sign-in"))
                else -> AiError.Failure(AiErrorKind.GENERIC)
            }
        }
        // Saved before it is used: Hugging Face may already have retired the old refresh token.
        if (!keys.replaceHuggingFaceSession(current, fresh)) {
            // Signed out, or a key was pasted, in the meantime.
            client.revoke(fresh)
            throw AiError.NoApiKey
        }
        fresh
    }

    private fun HuggingFaceSession.isFresh() = !ended && now() < expiresAt - RENEW_EARLY_MS

    private fun signInAgain(provider: AIProvider) = AiError.Failure(
        if (provider == AIProvider.HUGGING_FACE) AiErrorKind.SIGN_IN_HUGGING_FACE else AiErrorKind.SIGN_IN_OPENROUTER
    )

    /** Ends a sign-in at Hugging Face that a pasted key or a new sign-in took the place of. */
    fun revoke(session: HuggingFaceSession) {
        scope.launch { client.revoke(session) }
    }

    /**
     * Signs out on this phone, also without a connection. OpenRouter has no way to delete the key
     * from here, so its page is returned for the person to remove it.
     */
    suspend fun signOut(provider: AiSignInProvider): String? = scope.async {
        _status.value = Status.Working(provider)
        var keyPage: String? = null
        when (provider) {
            AiSignInProvider.OPENROUTER -> {
                keyPage = openRouterKeyPage()
                keys.setApiKey(provider.ai, null)
            }
            // Waits for a refresh, whose new tokens would otherwise outlive this. Hugging Face is
            // told in the background, so a bad connection doesn't keep the tokens on the phone.
            AiSignInProvider.HUGGING_FACE -> refreshing.withLock {
                keys.huggingFaceSession()?.let { if (keys.replaceHuggingFaceSession(it, null)) revoke(it) }
            }
        }
        _status.value = Status.Idle
        _revision.update { it + 1 }
        keyPage
    }.await()

    /** The page of the signed-in key on OpenRouter. It is named by a hash, not by the key. */
    private fun openRouterKeyPage(): String? = keys.apiKey(AIProvider.OPENROUTER)
        ?.takeIf { keys.isSignedIn(AIProvider.OPENROUTER) }
        ?.let { "https://openrouter.ai/keys/${Pkce.hexHash(it)}" }

    /** Forgets a sign-in nobody came back from. Runs after the app has started. */
    fun dropOldAttempt() {
        if (keys.pendingSignIn()?.isValid(now()) == false) keys.clearPendingSignIn()
    }

    private class Answer(val provider: AiSignInProvider, val code: String?, val state: String?) {
        companion object {
            fun parse(link: String?): Answer? {
                if (link == null || !link.startsWith("$LINK/")) return null
                // OkHttp reads the query of web addresses only.
                val url = link.replaceFirst("fudai://", "https://").toHttpUrlOrNull() ?: return null
                val path = url.pathSegments.singleOrNull() ?: return null
                val provider = AiSignInProvider.entries.firstOrNull { it.path == path } ?: return null
                fun value(name: String) = url.queryParameter(name)?.takeIf { it.isNotBlank() }
                val refused = value("error") != null
                return Answer(provider, value("code").takeUnless { refused }, value("state"))
            }
        }
    }

    companion object {
        const val LINK = "fudai://ai-sign-in"

        /** Long enough for a Coach answer that looks things up over several requests. */
        const val RENEW_EARLY_MS = 5 * 60_000L
    }
}

/** [AiSignIn.withKey], or just the saved key where there is no sign-in (tests). */
suspend fun <T> AiSignIn?.requestWithKey(provider: AIProvider, saved: String?, request: suspend (String?) -> T): T =
    if (this == null) request(saved) else withKey(provider, saved, request)
