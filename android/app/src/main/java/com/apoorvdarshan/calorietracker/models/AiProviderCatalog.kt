package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The provider and model data both apps read from `ai_provider_catalog.json`; its fields are
 * explained in docs/ai-provider-refresh.md. The build compiles the file in, because [AIProvider]
 * is used without a Context and in plain JVM tests. The app therefore parses exactly the text
 * the unit tests parsed, and there is no file that could be missing on a phone.
 *
 * A newer list downloaded from the website ([savedList]) replaces the models of the online
 * providers from the next app start.
 */
internal object AiProviderCatalog {
    @Serializable
    data class Contents(val revision: Int, val chat: List<Chat>, val speech: List<Speech>)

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
        /** What a removed model became, or null for one that is still offered. */
        fun replacement(model: String, text: Boolean): String? =
            if (model in photoModels || (text && model in textModels)) null
            else replacements[model] ?: (if (text) textReplacements else photoReplacements)[model]
    }

    @Serializable
    data class Speech(val id: String, val platforms: Set<String>? = null, val models: List<String> = emptyList())

    const val MAX_LIST_BYTES = 256 * 1024L

    /** The downloaded list. The app sets it at start, before anything reads the models. */
    @Volatile
    var savedList: File? = null

    /** The file the app was built with, including entries only iOS uses. */
    val bundled: Contents = Json.decodeFromString(Contents.serializer(), BuildConfig.AI_PROVIDER_CATALOG)

    /** The list in use until the app is closed. */
    val contents: Contents by lazy {
        val saved = runCatching {
            savedList?.takeIf { it.length() in 1..MAX_LIST_BYTES }?.let { decodeDownload(it.readText()) }
        }.getOrNull()
        if (saved == null) bundled else merged(saved)
    }

    private val downloadJson = Json { ignoreUnknownKeys = true }
    private val modelName = Regex("(?!.*(?:\\.\\.|//))[A-Za-z0-9][A-Za-z0-9._:/@-]{0,119}")
    private val efforts = setOf("none", "minimal", "low", "medium", "high", "xhigh", "max")

    private fun id(provider: AIProvider) = AIProvider.serializer().descriptor.getElementName(provider.ordinal)
    private fun id(provider: SpeechProvider) = SpeechProvider.serializer().descriptor.getElementName(provider.ordinal)

    // On-device models, Ollama and Custom always keep their bundled entry.
    private val onlineChat = AIProvider.entries.filter { it.requiresApiKey && !it.requiresCustomEndpoint }.map(::id).toSet()
    private val onlineSpeech = SpeechProvider.entries.filter { it.requiresApiKey }.map(::id).toSet()

    /** Reads a downloaded list. Throws when any part this version would use is wrong. */
    fun decodeDownload(text: String): Contents {
        val list = downloadJson.decodeFromString(Contents.serializer(), text)
        for (old in bundled.chat.filter { it.id in onlineChat }) {
            val new = list.chat.firstOrNull { it.id == old.id } ?: continue
            val offered = (new.photoModels + new.textModels).toSet()
            val targets = listOf(new.replacements, new.photoReplacements, new.textReplacements).flatMap { it.values }
            require(old.photoModels.isEmpty() || new.photoModels.isNotEmpty())
            require(old.textModels.isEmpty() || new.textModels.isNotEmpty())
            require((offered + targets).all(modelName::matches) && offered.containsAll(targets))
            require(efforts.containsAll(new.reasoningEffort.values))
            require((new.maxPhotosByModel.values + listOfNotNull(new.maxPhotos)).all { it in 1..10 })
            require(new.maxRequestBytes == null || new.maxRequestBytes > 0)
        }
        for (new in list.speech.filter { it.id in onlineSpeech }) {
            require(new.models.isNotEmpty() && new.models.all(modelName::matches))
        }
        return list
    }

    /**
     * The bundled list with the models of a newer [download]. Where a key is sent never comes
     * from the download, and neither does a provider this version doesn't have.
     */
    fun merged(download: Contents): Contents {
        if (download.revision <= bundled.revision) return bundled
        return Contents(
            revision = download.revision,
            chat = bundled.chat.map { old ->
                download.chat.firstOrNull { it.id == old.id && old.id in onlineChat }
                    ?.copy(platforms = old.platforms, keyName = old.keyName, baseUrl = old.baseUrl) ?: old
            },
            speech = bundled.speech.map { old ->
                download.speech.firstOrNull { it.id == old.id && old.id in onlineSpeech }?.copy(platforms = old.platforms) ?: old
            }
        )
    }

    private val chat: Map<AIProvider, Chat> by lazy {
        val entries = contents.chat.filter { isForAndroid(it.platforms) }.associateBy { it.id }
        AIProvider.entries.associateWith { provider ->
            entries[id(provider)] ?: Chat(id(provider))
        }
    }

    private val speech: Map<SpeechProvider, Speech> by lazy {
        val entries = contents.speech.filter { isForAndroid(it.platforms) }.associateBy { it.id }
        SpeechProvider.entries.associateWith { provider ->
            entries[id(provider)] ?: Speech(id(provider))
        }
    }

    fun isForAndroid(platforms: Set<String>?): Boolean = platforms == null || "android" in platforms

    fun chat(provider: AIProvider): Chat = chat.getValue(provider)

    fun speech(provider: SpeechProvider): Speech = speech.getValue(provider)
}
