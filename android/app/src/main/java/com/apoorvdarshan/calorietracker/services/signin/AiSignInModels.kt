package com.apoorvdarshan.calorietracker.services.signin

import com.apoorvdarshan.calorietracker.models.AIProvider
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The providers people can sign in to instead of pasting a key. See docs/ai-sign-in.md. */
enum class AiSignInProvider(val ai: AIProvider, val path: String) {
    OPENROUTER(AIProvider.OPENROUTER, "openrouter"),
    HUGGING_FACE(AIProvider.HUGGING_FACE, "huggingface");

    /** The page on our site the provider sends people back to. It opens `fudai://ai-sign-in/<path>`. */
    val returnUrl: String get() = "https://www.fud-ai.app/ai-sign-in/$path"

    companion object {
        fun of(provider: AIProvider): AiSignInProvider? = entries.firstOrNull { it.ai == provider }
    }
}

/** What a Hugging Face sign-in gives us. Never logged: [toString] leaves the tokens out. */
@Serializable
data class HuggingFaceSession(
    val accessToken: String,
    val refreshToken: String? = null,
    /** Epoch milliseconds. */
    val expiresAt: Long,
    /** Hugging Face refused to renew it, so the person has to sign in again. */
    val ended: Boolean = false
) {
    override fun toString() = "HuggingFaceSession(expiresAt=$expiresAt, ended=$ended)"
}

/**
 * A sign-in that is open in the browser. It is saved, encrypted, because Android can end the app
 * while the browser is in front. The verifier is the secret that makes the returned code usable.
 */
@Serializable
data class PendingAiSignIn(
    val provider: AiSignInProvider,
    val state: String,
    val verifier: String,
    /** Epoch milliseconds. */
    val startedAt: Long
) {
    fun isValid(now: Long): Boolean = now - startedAt in 0..LIFETIME_MS

    override fun toString() = "PendingAiSignIn(provider=$provider)"

    companion object {
        /** As long as the providers' codes last. */
        const val LIFETIME_MS = 10 * 60_000L

        fun start(provider: AiSignInProvider, now: Long) =
            PendingAiSignIn(provider, Pkce.random(), Pkce.random(), now)
    }
}

/** Proof Key for Code Exchange (RFC 7636), always S256. */
object Pkce {
    private val random = SecureRandom()
    private val base64 = Base64.getUrlEncoder().withoutPadding()

    /** 32 random bytes as 43 URL-safe characters. */
    fun random(): String = base64.encodeToString(ByteArray(32).also(random::nextBytes))

    fun challenge(verifier: String): String = base64.encodeToString(sha256(verifier))

    /** Lowercase hex SHA-256, which OpenRouter uses in the address of a key's page. */
    fun hexHash(value: String): String = sha256(value).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

    fun same(a: String, b: String): Boolean = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun sha256(value: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
}

/** What our return page hands to the app: `fudai://ai-sign-in/<path>?code=…&state=…`, or `error` instead of the code. */
internal class SignInAnswer(val path: String, val code: String?, val state: String?, val error: String?) {
    companion object {
        /** Null for any other link. */
        fun parse(link: String?): SignInAnswer? {
            if (link == null || !link.startsWith("${AiSignIn.LINK}/")) return null
            // OkHttp reads the query of web addresses only.
            val url = link.replaceFirst("fudai://", "https://").toHttpUrlOrNull() ?: return null
            fun value(name: String) = url.queryParameter(name)?.takeIf { it.isNotBlank() }
            val error = value("error")
            return SignInAnswer(url.pathSegments.singleOrNull() ?: return null, value("code").takeIf { error == null }, value("state"), error)
        }
    }
}

/** Why a sign-in didn't work out. Nothing is saved in any of these cases. */
enum class AiSignInProblem {
    /** The browser was closed. */
    CANCELLED,

    /** The provider, or the person on its page, said no. */
    REFUSED,

    /** The code or the attempt is too old, was used before, or belongs to another attempt. */
    EXPIRED,
    OFFLINE,
    FAILED
}

class AiSignInException(val problem: AiSignInProblem) : Exception(problem.name)
