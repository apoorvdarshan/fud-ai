package com.apoorvdarshan.calorietracker.services.ai

import android.content.Context
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackupPlan
import java.net.UnknownHostException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeoutException

/** Stable categories; provider response text is never a user-facing message, except in [AiError.Refused]. */
enum class AiErrorKind(val messageRes: Int, val defaultMessage: String) {
    NO_KEY(R.string.ai_error_no_key, "No API key configured. Add your key in Settings → AI Models."),
    IMAGE_CONVERSION(R.string.ai_error_image_conversion, "Failed to process the image. Try another photo."),
    INVALID_RESPONSE(R.string.ai_error_invalid_response, "Could not understand the AI response. Please try again."),
    INVALID_URL(R.string.ai_error_invalid_url, "Invalid API URL. Check your provider settings."),
    OFFLINE(R.string.ai_error_offline, "You appear to be offline. Check your connection and try again."),
    CONNECTION(R.string.ai_error_connection, "Could not connect to the AI provider. Check your connection and provider URL, then try again."),
    TIMEOUT(R.string.ai_error_timeout, "The AI took too long to respond. Try again, or raise the request timeout in Settings → AI Models."),
    CREDITS(R.string.ai_error_credits, "Your AI account is out of credits. Top up, or switch provider in Settings → AI Models."),
    DAILY_QUOTA(R.string.ai_error_daily_quota, "Your AI account’s daily quota is used up. Try again tomorrow, or switch provider in Settings → AI Models."),
    QUOTA(R.string.ai_error_quota, "Your AI account’s usage quota was exceeded. Check your provider’s limits, or switch provider in Settings → AI Models."),
    MODEL(R.string.ai_error_model, "The selected model or API endpoint is unavailable. Check the model and API URL in Settings → AI Models."),
    RATE_LIMIT(R.string.ai_error_rate_limit, "Rate limit hit on your API key. Wait a minute, or switch provider in Settings → AI Models. If you use a free tier, check whether its daily quota is used up."),
    KEY_REJECTED(R.string.ai_error_key_rejected, "Your API key was rejected. Open Settings → AI Models and re-paste a valid key."),
    /** The key works, but not for this model, plan, region or account. See [AiError.Refused]. */
    ACCESS_REFUSED(R.string.ai_error_access_refused, "The AI provider refused access. Your key may not include this model, plan or region. Check your account with the provider, or pick another model in Settings → AI Models."),
    SIGN_IN_HUGGING_FACE(R.string.ai_error_sign_in_hugging_face, "Sign in to Hugging Face again in Settings → AI Models."),
    SIGN_IN_OPENROUTER(R.string.ai_error_sign_in_openrouter, "Sign in to OpenRouter again in Settings → AI Models."),
    OVERLOADED(R.string.ai_error_overloaded, "The AI provider is overloaded right now. We retried a few times — try again in a minute, or switch provider/model in Settings → AI Models."),
    GENERIC(R.string.ai_error_generic, "The AI request failed. Try again, or switch provider in Settings → AI Models."),
    LOCAL_UNAVAILABLE(R.string.ai_error_local_unavailable, "The on-device AI runtime is unavailable. Check the downloaded model in Settings → AI Models."),
    TRUNCATED(R.string.ai_error_truncated, "The AI response was truncated twice. Try a shorter input or another model."),
    MODEL_TEXT_ONLY(R.string.ai_error_model_text_only, "This AI model only accepts text. Describe the meal or select a model that accepts photos."),
    PHOTO_LIMIT(R.string.ai_error_photo_limit, "The selected AI provider accepts at most 3 photos per request. Keep your selection to that many photos."),

    // Hosted AI (Plus/Pro). The Worker meters and verifies; these map its error codes.
    HOSTED_SUBSCRIPTION_REQUIRED(R.string.hosted_error_subscription_required, "Your free scans are used up. Subscribe to Plus, or switch to your own key in Settings → AI Access."),
    HOSTED_QUOTA_EXCEEDED(R.string.hosted_error_quota_exceeded, "You're out of hosted AI actions for today. Buy credits, upgrade, or switch to BYOK."),
    HOSTED_RATE_LIMITED(R.string.hosted_error_rate_limited, "Hosted AI is busy. Please wait a moment and try again."),
    HOSTED_UNAVAILABLE(R.string.hosted_error_unavailable, "Hosted AI is temporarily unavailable. Please try again shortly."),
    HOSTED_UNAUTHORIZED(R.string.hosted_error_unauthorized, "Hosted AI could not identify your subscription. Try Restore Purchases."),
    HOSTED_TOO_MANY_IMAGES(R.string.hosted_error_too_many_images, "Hosted AI accepts up to 3 photos per request."),
    HOSTED_TOO_LARGE(R.string.hosted_error_too_large, "That request is too large for Hosted AI. Try a smaller photo or shorter text."),
    HOSTED_AUDIO_TOO_LONG(R.string.hosted_error_audio_too_long, "Recordings for Hosted AI can be up to 2 minutes. Try a shorter one."),
    HOSTED_REJECTED(R.string.hosted_error_rejected, "Hosted AI rejected this request. Please update Fud AI and try again."),
    HOSTED_FAILED(R.string.hosted_error_failed, "The Hosted AI request failed. Please try again.");

    /** The user's own free or paid allowance ran out, so another model would help. */
    val isLimit: Boolean
        get() = this == DAILY_QUOTA || this == QUOTA || this == RATE_LIMIT

    val isHostedPaywallTrigger: Boolean
        get() = this == HOSTED_SUBSCRIPTION_REQUIRED || this == HOSTED_QUOTA_EXCEEDED

    companion object {
        /** [message] is the provider's own text in [raw], or null when it sent none that can be read. */
        fun fromResponse(status: Int, raw: String, message: String? = raw): AiErrorKind {
            val text = raw.lowercase()
            fun has(vararg markers: String) = markers.any { it in text }
            val said = if (status == 400) text else message.orEmpty().lowercase()
            val isAboutKey = keyProblem.containsMatchIn(said.replace('_', ' ').replace('-', ' '))
            return when {
                // OpenRouter's 403 for a spending limit the person set on the key.
                has("key limit exceeded") -> if (has("daily")) DAILY_QUOTA else QUOTA
                isAboutKey && status in listOf(400, 401, 403) -> KEY_REJECTED
                status == 403 && raw.isNotBlank() -> ACCESS_REFUSED
                status == 401 && accessProblem.containsMatchIn(said) -> ACCESS_REFUSED
                status == 401 || status == 403 -> KEY_REJECTED
                status == 402 || has("insufficient credits", "insufficient credit", "credit balance is too low", "out of credits", "insufficient balance", "billing_hard_limit_reached") -> CREDITS
                has("quota", "limit", "resource_exhausted") && has("daily", "per day", "per_day", "perday", "requestsperday") -> DAILY_QUOTA
                has("quota exceeded", "quota_exceeded", "exceeded your current quota", "insufficient_quota") -> QUOTA
                status == 404 -> MODEL
                status == 429 -> RATE_LIMIT
                status == 503 || status == 529 -> OVERLOADED
                else -> GENERIC
            }
        }

        private val keyProblem = Regex(
            "(invalid|incorrect|wrong|expired) (x )?(api|subscription) key|" +
                "api key( you)?( provided)?( is| has| was)? (not valid|invalid|incorrect|expired)"
        )

        /** What a 401 says when the key itself is fine. */
        private val accessProblem = Regex(
            "\\b(models?|plan|tier|region|country|permissions?|organi[sz]ation|workspace|project|subscription|billing|" +
                "suspended|inactive|scopes?|not (allowed|available|enabled)|ip address)\\b"
        )

        fun fromNetwork(error: Throwable): AiErrorKind {
            val causes = generateSequence(error) { it.cause }.take(8).toList()
            return when {
                causes.any { it is SocketTimeoutException || it is TimeoutException } -> TIMEOUT
                causes.any { it is UnknownHostException } -> OFFLINE
                else -> CONNECTION
            }
        }
    }
}

sealed class AiError(val kind: AiErrorKind) : Exception(kind.defaultMessage) {
    object NoApiKey : AiError(AiErrorKind.NO_KEY)
    object ImageConversionFailed : AiError(AiErrorKind.IMAGE_CONVERSION)
    class Network(cause: Throwable) : AiError(AiErrorKind.fromNetwork(cause)) { init { initCause(cause) } }
    object InvalidResponse : AiError(AiErrorKind.INVALID_RESPONSE)
    class Api(raw: String, kind: AiErrorKind = AiErrorKind.fromResponse(0, raw)) : AiError(kind)
    class Failure(kind: AiErrorKind) : AiError(kind)
    /** [reason] is the provider's own words from [ProviderReason.shown], for the screen only. */
    class Refused(val reason: String?) : AiError(AiErrorKind.ACCESS_REFUSED)
    class InvalidUrl(val url: String) : AiError(AiErrorKind.INVALID_URL)
    /** The selected provider or image fallback cannot take this many photos; the
     *  app rejects the request instead of analyzing a truncated set. */
    class PhotoLimit(val limit: Int) : AiError(AiErrorKind.PHOTO_LIMIT)
    /** The primary and every backup failed; [failure] is the reason to show. */
    class AllProvidersFailed(val primary: AIProvider, val backups: List<AIProvider>, val failure: Throwable) :
        AiError((failure as? AiError)?.kind ?: AiErrorKind.GENERIC)
    /** A Hosted AI Worker error; [code] is the Worker's machine-readable `error` value. */
    class Hosted(kind: AiErrorKind, val code: String? = null, val status: Int = 0) : AiError(kind)

    fun userMessage(context: Context): String = when (this) {
        is AllProvidersFailed -> {
            val name = context.getString(primary.displayNameRes)
            val reason = (failure as? AiError)?.userMessage(context) ?: context.getString(R.string.ai_error_generic)
            if (backups.size > 1) context.getString(R.string.ai_error_all_failed, name, reason)
            else context.getString(R.string.ai_error_both_failed, name, context.getString(backups.first().displayNameRes), reason)
        }
        is Refused -> reason?.let { context.getString(R.string.ai_error_access_refused_reason, it) }
            ?: context.getString(kind.messageRes)
        is PhotoLimit -> context.getString(R.string.ai_error_photo_limit, limit)
        else -> context.getString(kind.messageRes)
    }

    companion object {
        /** One error for all the models that were tried, in order. [providers] are theirs. */
        fun afterAll(errors: List<Throwable>, providers: List<AIProvider>): Throwable =
            if (errors.size < 2) errors.first()
            else AllProvidersFailed(providers.first(), providers.drop(1), mostUseful(errors, providers))

        /** Coach shows the plain reason with one backup, as it always did. */
        fun afterAllForCoach(errors: List<Throwable>, providers: List<AIProvider>): Throwable =
            if (errors.size == 2) mostUseful(errors, providers) else afterAll(errors, providers)

        /**
         * A failed remote backup must not hide the actionable failure of a primary on this phone.
         * Otherwise it is the last error, or with several backups the last one that says what to do.
         */
        private fun mostUseful(errors: List<Throwable>, providers: List<AIProvider>): Throwable = errors[
            AiBackupPlan.reasonToShow(
                vague = errors.map { (it as? AiError)?.kind in listOf(null, AiErrorKind.GENERIC, AiErrorKind.INVALID_RESPONSE) },
                primaryIsOnPhone = providers.first().localModelId != null
            )
        ]
    }
}
