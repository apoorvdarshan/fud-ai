package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.services.ai.GeminiClient
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId

import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ModelSlot(val photo: Boolean, val backup: Boolean) {
    PHOTO(true, false), PHOTO_BACKUP(true, true), TEXT(false, false), TEXT_BACKUP(false, true)
}

data class ModelChoice(val provider: AIProvider, val model: String) {
    val retiring get() = model in provider.catalog.retiring
}

data class ModelServers(
    val urls: Map<Pair<AIProvider, Boolean>, String> = emptyMap(),
    val lastCustomModel: String = ""
) {
    fun endpoint(provider: AIProvider, backup: Boolean) = urls[provider to backup] ?: provider.baseUrl
}

@Serializable
enum class AIProvider {
    @SerialName("Google Gemini") GEMINI,
    @SerialName("OpenAI") OPENAI,
    @SerialName("Anthropic Claude") ANTHROPIC,
    @SerialName("xAI Grok") XAI,
    @SerialName("Meta Muse") META,
    @SerialName("OpenRouter") OPENROUTER,
    @SerialName("Together AI") TOGETHER_AI,
    @SerialName("Groq") GROQ,
    @SerialName("Hugging Face") HUGGING_FACE,
    @SerialName("Fireworks AI") FIREWORKS,
    @SerialName("DeepInfra") DEEP_INFRA,
    @SerialName("Mistral") MISTRAL,
    @SerialName("DeepSeek") DEEPSEEK,
    @SerialName("Alibaba Qwen") QWEN,
    @SerialName("Z.ai GLM") Z_AI,
    @SerialName("Cerebras") CEREBRAS,
    @SerialName("Gemma 4 E2B (On-Device)") LOCAL_GEMMA,
    @SerialName("Gemma 4 E4B (On-Device)") LOCAL_GEMMA_E4B,
    @SerialName("Ollama (Local)") OLLAMA,
    @SerialName("Custom (OpenAI-compatible)") CUSTOM_OPENAI;

    @get:StringRes
    val displayNameRes: Int get() = when (this) {
        GEMINI -> R.string.ai_provider_gemini
        OPENAI -> R.string.ai_provider_openai
        ANTHROPIC -> R.string.ai_provider_anthropic
        XAI -> R.string.ai_provider_xai
        META -> R.string.ai_provider_meta
        OPENROUTER -> R.string.ai_provider_openrouter
        TOGETHER_AI -> R.string.ai_provider_together
        GROQ -> R.string.ai_provider_groq
        HUGGING_FACE -> R.string.ai_provider_huggingface
        FIREWORKS -> R.string.ai_provider_fireworks
        DEEP_INFRA -> R.string.ai_provider_deepinfra
        MISTRAL -> R.string.ai_provider_mistral
        DEEPSEEK -> R.string.ai_provider_deepseek
        QWEN -> R.string.ai_provider_qwen
        Z_AI -> R.string.ai_provider_zai
        CEREBRAS -> R.string.ai_provider_cerebras
        LOCAL_GEMMA -> R.string.ai_provider_local_gemma
        LOCAL_GEMMA_E4B -> R.string.ai_provider_local_gemma_e4b
        OLLAMA -> R.string.ai_provider_ollama
        CUSTOM_OPENAI -> R.string.ai_provider_custom
    }

    /** This provider's entry in the catalog both apps share. */
    internal val catalog: AiProviderCatalog.Chat get() = AiProviderCatalog.chat(this)

    val baseUrl: String get() = catalog.baseUrl

    /**
     * Only models that are currently in service AND accept image input + return structured text.
     * Public endpoint presets, not an inventory of dedicated deployments.
     */
    val models: List<String> get() = catalog.photoModels

    val defaultModel: String get() = models.firstOrNull() ?: ""

    val textModels: List<String> get() = catalog.textModels

    val defaultTextModel: String get() = textModels.firstOrNull() ?: defaultModel
    fun needsResponsesForTools(model: String): Boolean =
        catalog.responsesForToolsPrefixes.any(model::startsWith)
    val supportsVision: Boolean get() = models.isNotEmpty() || requiresCustomModelName

    fun supportedModelOrDefault(model: String?): String {
        val normalized = upgradedLegacyModel(this, model) ?: model?.let {
            if (supportsCustomModelName) it else normalizeModelId(it)
        }
        return when {
            normalized.isNullOrBlank() -> defaultModel
            supportsCustomModelName -> normalized
            models.contains(normalized) -> normalized
            else -> defaultModel
        }
    }

    fun supportedTextModelOrDefault(model: String?): String {
        val normalized = upgradedLegacyModel(this, model, text = true) ?: model?.let {
            if (supportsCustomModelName) it else normalizeModelId(it)
        }
        return when {
            normalized.isNullOrBlank() -> defaultTextModel
            supportsCustomModelName -> normalized
            textModels.contains(normalized) -> normalized
            else -> defaultTextModel
        }
    }

    val localModelId: LocalModelId?
        get() = when (this) {
            LOCAL_GEMMA -> LocalModelId.GEMMA_4_E2B
            LOCAL_GEMMA_E4B -> LocalModelId.GEMMA_4_E4B
            else -> null
        }

    val requiresApiKey: Boolean get() = this != OLLAMA && localModelId == null
    val requiresCustomEndpoint: Boolean get() = this == CUSTOM_OPENAI
    val requiresCustomModelName: Boolean get() = this == CUSTOM_OPENAI

    /**
     * Whether this provider can run on the user's own account as it is set up: its key is
     * saved or it needs none, and its endpoint and model are given where it has no presets
     * of its own. An on-device model has to be on the phone.
     */
    fun isUsableWith(
        apiKey: String?,
        baseUrl: String?,
        model: String?,
        localModelReady: (LocalModelId) -> Boolean
    ): Boolean {
        localModelId?.let { return localModelReady(it) }
        if (requiresApiKey && apiKey.isNullOrBlank()) return false
        if (requiresCustomEndpoint && baseUrl.isNullOrBlank()) return false
        if (requiresCustomModelName && model.isNullOrBlank()) return false
        return true
    }

    val usesConfigurableRequestTimeout: Boolean get() = this == OLLAMA || this == CUSTOM_OPENAI
    val supportsCustomModelName: Boolean
        get() = this == OPENROUTER || this == HUGGING_FACE || this == CUSTOM_OPENAI

    val apiFormat: ApiFormat get() = when (this) {
        GEMINI -> ApiFormat.GEMINI
        ANTHROPIC -> ApiFormat.ANTHROPIC
        LOCAL_GEMMA, LOCAL_GEMMA_E4B -> ApiFormat.LOCAL
        OPENAI, XAI, META, OPENROUTER, TOGETHER_AI, GROQ, HUGGING_FACE,
        FIREWORKS, DEEP_INFRA, MISTRAL, DEEPSEEK, QWEN, Z_AI, CEREBRAS, OLLAMA, CUSTOM_OPENAI -> ApiFormat.OPENAI_COMPATIBLE
    }

    /**
     * The token limit to send. Models that always think count it against the limit, so they
     * get the same extra room as Gemini on top of the answer.
     */
    fun outputTokenLimit(model: String, answerTokens: Int): Int =
        if (model in catalog.thinkingModels) answerTokens + GeminiClient.THINKING_HEADROOM_TOKENS else answerTokens

    /** Short name used in “Paste X API key” hints (not the full picker label). */
    val apiKeyBrandName: String get() = catalog.keyName

    @get:StringRes
    val apiKeyPlaceholderRes: Int get() = when (this) {
        GEMINI -> R.string.ai_key_placeholder_gemini
        OPENAI -> R.string.ai_key_placeholder_openai
        ANTHROPIC -> R.string.ai_key_placeholder_anthropic
        XAI -> R.string.ai_key_placeholder_xai
        META -> R.string.ai_key_placeholder_meta
        OPENROUTER -> R.string.ai_key_placeholder_openrouter
        TOGETHER_AI -> R.string.ai_key_placeholder_together
        GROQ -> R.string.ai_key_placeholder_groq
        HUGGING_FACE -> R.string.ai_key_placeholder_huggingface
        FIREWORKS -> R.string.ai_key_placeholder_fireworks
        DEEP_INFRA -> R.string.ai_key_placeholder_deepinfra
        MISTRAL -> R.string.ai_key_placeholder_mistral
        DEEPSEEK -> R.string.ai_key_placeholder_deepseek
        QWEN -> R.string.ai_key_placeholder_qwen
        Z_AI -> R.string.ai_key_placeholder_zai
        CEREBRAS -> R.string.ai_key_placeholder_cerebras
        LOCAL_GEMMA, LOCAL_GEMMA_E4B -> R.string.ai_key_placeholder_local
        OLLAMA -> R.string.ai_key_placeholder_ollama
        CUSTOM_OPENAI -> R.string.ai_key_placeholder_custom
    }

    enum class ApiFormat { GEMINI, OPENAI_COMPATIBLE, ANTHROPIC, LOCAL }

    companion object {
        const val DEFAULT_REQUEST_TIMEOUT_SECONDS = 180

        val visionProviders: List<AIProvider> get() = values().filter { it.supportsVision }
        val remoteVisionProviders: List<AIProvider>
            get() = visionProviders.filter { it.localModelId == null }
        val textProviders: List<AIProvider>
            get() = values().filter { it.textModels.isNotEmpty() || it.requiresCustomModelName }
        val remoteTextProviders: List<AIProvider>
            get() = textProviders.filter { it.localModelId == null }

        fun normalizedRequestTimeoutSeconds(value: Int): Int = value.coerceIn(30, 600)

        /** The app's normal multi-photo meal limit. */
        const val DEFAULT_MEAL_PHOTO_LIMIT = 10

        /** Matches every variant of a model, such as OpenRouter's `:free`. */
        fun isKnownTextOnlyModel(provider: AIProvider, model: String): Boolean =
            model.substringBefore(':') in provider.catalog.textOnlyModels

        /**
         * Photos one request to this provider/model accepts. Null means the provider
         * takes the app's full ten-photo selection.
         */
        fun requestImageLimit(provider: AIProvider, model: String?): Int? =
            model?.let { provider.catalog.maxPhotosByModel[it] } ?: provider.catalog.maxPhotos

        /** The smallest photo cap of the primary provider and the image fallback. */
        fun mealPhotoLimit(primaryLimit: Int?, fallbackLimit: Int?): Int =
            listOfNotNull(primaryLimit, fallbackLimit).minOrNull() ?: DEFAULT_MEAL_PHOTO_LIMIT

        fun normalizeModelId(model: String): String =
            when (model.trim()) {
                "gemini-3.1-flash-lite-preview" -> "gemini-3.1-flash-lite"
                else -> model
            }

        /**
         * One-time upgrade path for older Gemini presets. Kept separate from
         * normalization so users may still manually select supported older models.
         */
        fun upgradedLegacyGeminiModel(model: String?): String? =
            when (val normalized = model?.let(::normalizeModelId)) {
                "gemini-2.5-pro", "gemini-2.5-flash", "gemini-3.1-flash-lite" ->
                    GEMINI.catalog.replacement(normalized, text = false)
                else -> null
            }

        /** Provider-scoped replacements for presets removed from the current registry. */
        fun upgradedLegacyModel(provider: AIProvider, model: String?, text: Boolean = false): String? =
            model?.let { provider.catalog.replacement(normalizeModelId(it), text) }
    }
}
