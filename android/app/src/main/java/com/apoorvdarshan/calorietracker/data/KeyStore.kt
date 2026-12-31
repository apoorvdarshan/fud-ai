package com.apoorvdarshan.calorietracker.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.services.ai.CustomHeader
import com.apoorvdarshan.calorietracker.services.coros.CorosSession
import com.apoorvdarshan.calorietracker.services.coros.PendingCorosSignIn
import com.apoorvdarshan.calorietracker.services.signin.HuggingFaceSession
import com.apoorvdarshan.calorietracker.services.signin.PendingAiSignIn
import com.apoorvdarshan.calorietracker.services.signin.Pkce
import com.apoorvdarshan.calorietracker.services.voice.LiveProvider
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A pasted key without the spaces, line breaks and invisible characters that came along with it. */
internal fun cleanKey(key: String): String =
    key.filterNot { it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT }

/**
 * Encrypted per-provider API key storage — the Android equivalent of iOS Keychain.
 * Backed by EncryptedSharedPreferences (AES-256).
 */
class KeyStore internal constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(openOrRecover(context))

    fun save(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun load(key: String): String? = prefs.getString(key, null)

    fun delete(key: String) {
        prefs.edit().remove(key).apply()
    }

    // AI providers
    /**
     * The saved key. After a Hugging Face sign-in it is the last access token, which may have
     * expired: `AiSignIn.requestKey` gives the one to send.
     */
    fun apiKey(provider: AIProvider): String? =
        (if (provider == AIProvider.HUGGING_FACE) huggingFaceSession()?.accessToken else null)
            ?: load(AI_PREFIX + provider.name)?.let(::cleanKey)

    /**
     * Saves a pasted key, or removes it with null. Either way it takes the place of a sign-in,
     * unless a screen only saves the key it was given again.
     */
    @Synchronized
    fun setApiKey(provider: AIProvider, pasted: String?) {
        val key = pasted?.let(::cleanKey)
        if (!key.isNullOrEmpty() && key == apiKey(provider)) return
        val storageKey = AI_PREFIX + provider.name
        if (key.isNullOrEmpty()) delete(storageKey) else save(storageKey, key)
        when (provider) {
            AIProvider.OPENROUTER -> delete(OPENROUTER_SIGN_IN)
            AIProvider.HUGGING_FACE -> huggingFaceSession()?.let {
                delete(HUGGING_FACE_SIGN_IN)
                onSessionEnded(it)
            }
            else -> Unit
        }
    }

    // Sign In with OpenRouter or Hugging Face (docs/ai-sign-in.md). These wait for the disk and
    // say whether it worked: a token that is used but not saved would be lost.

    /** Told about a Hugging Face sign-in that something else took the place of. */
    @Volatile
    var onSessionEnded: (HuggingFaceSession) -> Unit = {}

    fun isSignedIn(provider: AIProvider): Boolean = when (provider) {
        AIProvider.OPENROUTER -> load(OPENROUTER_SIGN_IN)?.let { it == apiKey(provider)?.let(Pkce::hexHash) } == true
        AIProvider.HUGGING_FACE -> huggingFaceSession() != null
        else -> false
    }

    @Synchronized
    fun saveOpenRouterSignIn(key: String): Boolean = prefs.edit()
        .putString(AI_PREFIX + AIProvider.OPENROUTER.name, key)
        .putString(OPENROUTER_SIGN_IN, Pkce.hexHash(key))
        .commit()

    fun huggingFaceSession(): HuggingFaceSession? = json(HUGGING_FACE_SIGN_IN)

    @Synchronized
    fun saveHuggingFaceSignIn(session: HuggingFaceSession): Boolean {
        val old = huggingFaceSession()
        val saved = prefs.edit()
            .putString(HUGGING_FACE_SIGN_IN, Json.encodeToString(session))
            .remove(AI_PREFIX + AIProvider.HUGGING_FACE.name)
            .commit()
        if (saved && old != null) onSessionEnded(old)
        return saved
    }

    /** Swaps [old] for its renewed tokens, or removes it with null, unless something else is saved by now. */
    @Synchronized
    fun replaceHuggingFaceSession(old: HuggingFaceSession, new: HuggingFaceSession?): Boolean {
        if (huggingFaceSession() != old) return false
        return prefs.edit().run {
            if (new == null) remove(HUGGING_FACE_SIGN_IN) else putString(HUGGING_FACE_SIGN_IN, Json.encodeToString(new))
        }.commit()
    }

    fun pendingSignIn(): PendingAiSignIn? = json(PENDING_SIGN_IN)

    fun savePendingSignIn(pending: PendingAiSignIn): Boolean =
        prefs.edit().putString(PENDING_SIGN_IN, Json.encodeToString(pending)).commit()

    fun clearPendingSignIn() {
        prefs.edit().remove(PENDING_SIGN_IN).commit()
    }

    // COROS (shared/coros/README.md), under the same rules.

    fun corosSession(): CorosSession? = json(COROS_SIGN_IN)

    @Synchronized
    fun saveCorosSession(session: CorosSession): Boolean =
        prefs.edit().putString(COROS_SIGN_IN, Json.encodeToString(session)).commit()

    /** Swaps [old] for [new], unless something else is saved by now, or nothing. */
    @Synchronized
    fun replaceCorosSession(old: CorosSession, new: CorosSession): Boolean = corosSession() == old && saveCorosSession(new)

    /** Forgets the sign-in, and one that is open in the browser, and returns what was saved. */
    @Synchronized
    fun removeCorosSession(): CorosSession? {
        val old = corosSession()
        prefs.edit().remove(COROS_SIGN_IN).remove(PENDING_COROS_SIGN_IN).commit()
        return old
    }

    fun pendingCorosSignIn(): PendingCorosSignIn? = json(PENDING_COROS_SIGN_IN)

    fun savePendingCorosSignIn(pending: PendingCorosSignIn): Boolean =
        prefs.edit().putString(PENDING_COROS_SIGN_IN, Json.encodeToString(pending)).commit()

    fun clearPendingCorosSignIn() {
        prefs.edit().remove(PENDING_COROS_SIGN_IN).commit()
    }

    private inline fun <reified T> json(key: String): T? =
        load(key)?.let { runCatching { Json.decodeFromString<T>(it) }.getOrNull() }

    fun liveApiKey(provider: LiveProvider): String? =
        if (provider == LiveProvider.QWEN) load(QWEN_LIVE_KEY) else provider.aiProvider?.let(::apiKey)

    fun setQwenLiveApiKey(key: String?) {
        val cleaned = key?.let(::cleanKey)
        if (cleaned.isNullOrEmpty()) delete(QWEN_LIVE_KEY) else save(QWEN_LIVE_KEY, cleaned)
    }

    // Speech providers
    fun hasDedicatedSpeechKey(provider: SpeechProvider): Boolean =
        !load(STT_PREFIX + provider.name).isNullOrEmpty()

    fun speechApiKey(provider: SpeechProvider): String? {
        val dedicated = load(STT_PREFIX + provider.name)?.let(::cleanKey)
        if (!dedicated.isNullOrEmpty()) return dedicated
        return provider.matchingAIProvider?.let(::apiKey)
    }
    fun setSpeechApiKey(provider: SpeechProvider, pasted: String?) {
        val storageKey = STT_PREFIX + provider.name
        val key = pasted?.let(::cleanKey)
        if (key.isNullOrEmpty()) delete(storageKey) else save(storageKey, key)
    }

    /** Sent to the custom AI server. They can hold secrets, so they are kept and cleared like its key. */
    fun customHeaders(): List<CustomHeader> = json(CUSTOM_HEADERS) ?: emptyList()

    fun setCustomHeaders(headers: List<CustomHeader>) {
        if (headers.isEmpty()) delete(CUSTOM_HEADERS) else save(CUSTOM_HEADERS, Json.encodeToString(headers))
    }

    /** The user's own USDA FoodData Central key for barcode lookups (#533); null when blank. */
    fun usdaFoodDataCentralApiKey(): String? = load(USDA_FDC_API_KEY)?.trim()?.takeIf { it.isNotEmpty() }

    fun setUsdaFoodDataCentralApiKey(key: String?) {
        val trimmed = key?.trim().orEmpty()
        if (trimmed.isEmpty()) delete(USDA_FDC_API_KEY) else save(USDA_FDC_API_KEY, trimmed)
    }

    fun weeklyChallengeBearerToken(): String? = load(WEEKLY_CHALLENGE_BEARER_TOKEN)

    fun setWeeklyChallengeBearerToken(token: String) {
        save(WEEKLY_CHALLENGE_BEARER_TOKEN, token)
    }

    fun clearWeeklyChallengeBearerToken() {
        delete(WEEKLY_CHALLENGE_BEARER_TOKEN)
    }

    fun cloudBackupAccessToken(): String? = load(CLOUD_BACKUP_ACCESS_TOKEN)

    fun setCloudBackupAccessToken(token: String?) {
        if (token.isNullOrBlank()) delete(CLOUD_BACKUP_ACCESS_TOKEN) else save(CLOUD_BACKUP_ACCESS_TOKEN, token)
    }

    @Synchronized
    fun clearAll(preserveWeeklyChallengeToken: Boolean = false) {
        huggingFaceSession()?.let(onSessionEnded)
        val challengeToken = if (preserveWeeklyChallengeToken) weeklyChallengeBearerToken() else null
        prefs.edit().clear().apply {
            if (challengeToken != null) {
                putString(WEEKLY_CHALLENGE_BEARER_TOKEN, challengeToken)
            }
        }.apply()
    }

    companion object {
        private const val TAG = "FudAIKeyStore"
        /** Left out of Android's own backup in data_extraction_rules.xml and backup_rules.xml. */
        internal const val FILE_NAME = "fudai_keychain"
        private const val AI_PREFIX = "apikey_"
        private const val HUGGING_FACE_SIGN_IN = "ai_sign_in_huggingface"
        /** A hash of the key that came from the sign-in, so a key pasted later doesn't count as one. */
        private const val OPENROUTER_SIGN_IN = "ai_sign_in_openrouter"
        private const val PENDING_SIGN_IN = "ai_sign_in_pending"
        private const val COROS_SIGN_IN = "coros_sign_in"
        private const val PENDING_COROS_SIGN_IN = "coros_sign_in_pending"
        private const val CUSTOM_HEADERS = "custom_ai_headers"
        private const val STT_PREFIX = "speechApiKey_"
        private const val QWEN_LIVE_KEY = "qwen_live_api_key"
        private const val USDA_FDC_API_KEY = "usdaFoodDataCentralApiKey"
        private const val WEEKLY_CHALLENGE_BEARER_TOKEN = "weekly_challenge_bearer_token_v1"
        private const val CLOUD_BACKUP_ACCESS_TOKEN = "cloud_backup_access_token_v1"

        /**
         * Open EncryptedSharedPreferences. On Android 14/15 (and occasionally
         * older), the AndroidKeystore master-key alias survives `pm uninstall`
         * but the encrypted prefs file does not — so a reinstall (debug build,
         * Play Store update from a deleted install, etc.) hits an
         * `AEADBadTagException` on the first read because the surviving alias
         * can't decrypt a freshly-generated keyset header.
         *
         * Recovery path: catch the failure, wipe both the prefs file AND the
         * AndroidKeystore alias, then rebuild. The user only loses cached API
         * keys, which they'd re-enter on first run anyway. Without this, the
         * app crashes on Application.onCreate before showing any UI.
         */
        private fun openOrRecover(context: Context): SharedPreferences {
            return try {
                build(context)
            } catch (e: Exception) {
                Log.w(TAG, "EncryptedSharedPreferences open failed; recovering", e)
                runCatching { context.deleteSharedPreferences(FILE_NAME) }
                runCatching {
                    val ks = java.security.KeyStore.getInstance("AndroidKeyStore")
                    ks.load(null)
                    ks.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                }
                build(context)
            }
        }

        private fun build(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
    }
}
