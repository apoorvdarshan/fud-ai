package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The provider and model data both apps read from `ai_provider_catalog.json`; its fields are
 * explained in docs/ai-provider-refresh.md. The build compiles the file in, because [AIProvider]
 * is used without a Context and in plain JVM tests. The app therefore parses exactly the text
 * the unit tests parsed, and there is no file that could be missing on a phone.
 */
internal object AiProviderCatalog {
    @Serializable
    data class Contents(val chat: List<Chat>, val speech: List<Speech>)

    @Serializable
    data class Chat(
        val id: String,
        val platforms: Set<String>? = null,
        val keyName: String = "API",
        @SerialName("baseURL") val baseUrl: String = "",
        val photoModels: List<String> = emptyList(),
        val textModels: List<String> = photoModels,
        val retiring: Set<String> = emptySet(),
        val maxPhotos: Int? = null,
        val maxPhotosByModel: Map<String, Int> = emptyMap(),
        val maxRequestBytes: Int? = null,
        val textOnlyModels: Set<String> = emptySet(),
        val thinkingModels: Set<String> = emptySet(),
        val reasoningEffort: Map<String, String> = emptyMap(),
        val optionalReasoningModels: Set<String> = emptySet(),
        val toolsWithoutReasoning: Set<String> = emptySet(),
        val responsesForToolsPrefixes: List<String> = emptyList(),
        val completionTokenPrefixes: List<String> = emptyList(),
        val replacements: Map<String, String> = emptyMap(),
        val photoReplacements: Map<String, String> = emptyMap(),
        val textReplacements: Map<String, String> = emptyMap()
    ) {
        fun replacement(model: String, text: Boolean): String? =
            replacements[model] ?: (if (text) textReplacements else photoReplacements)[model]
    }

    @Serializable
    data class Speech(val id: String, val platforms: Set<String>? = null, val models: List<String> = emptyList())

    /** Everything in the file, including entries only iOS uses. */
    val contents: Contents = Json.decodeFromString(Contents.serializer(), BuildConfig.AI_PROVIDER_CATALOG)

    private val chat: Map<AIProvider, Chat> = run {
        val entries = contents.chat.filter { isForAndroid(it.platforms) }.associateBy { it.id }
        AIProvider.entries.associateWith { provider ->
            val id = AIProvider.serializer().descriptor.getElementName(provider.ordinal)
            entries[id] ?: Chat(id)
        }
    }

    private val speech: Map<SpeechProvider, Speech> = run {
        val entries = contents.speech.filter { isForAndroid(it.platforms) }.associateBy { it.id }
        SpeechProvider.entries.associateWith { provider ->
            val id = SpeechProvider.serializer().descriptor.getElementName(provider.ordinal)
            entries[id] ?: Speech(id)
        }
    }

    fun isForAndroid(platforms: Set<String>?): Boolean = platforms == null || "android" in platforms

    fun chat(provider: AIProvider): Chat = chat.getValue(provider)

    fun speech(provider: SpeechProvider): Speech = speech.getValue(provider)
}
