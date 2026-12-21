package com.apoorvdarshan.calorietracker.services.ai

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.services.hosted.hostedNeedsPlan
import com.apoorvdarshan.calorietracker.services.speech.GeminiAudioClient
import com.apoorvdarshan.calorietracker.services.speech.SpeechService
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AIRequestConfigurationTest {
    @Test
    fun optionalRecordedModelsDoNotChangeExistingDefaults() {
        assertEquals("whisper-large-v3", SpeechProvider.GROQ.recordedModelOrDefault(null))
        assertEquals("whisper-large-v3-turbo", SpeechProvider.GROQ.recordedModelOrDefault("whisper-large-v3-turbo"))
        assertEquals("voxtral-small-transcribe-3-0", SpeechProvider.MISTRAL.recordedModelOrDefault("voxtral-small-transcribe-3-0"))
        assertEquals("voxtral-mini-transcribe-3-0", SpeechProvider.MISTRAL.recordedModelOrDefault("foreign-model"))
    }

    @Test
    fun modelPresetsAndDefaultsMatchIosRegistryOrder() {
        val registries = linkedMapOf(
            AIProvider.GEMINI to listOf(
                "gemini-3.5-flash-lite",
                "gemini-3.8-flash",
                "gemini-3.6-flash",
                "gemini-4-hydrogen", "gemini-4-neon", "gemini-4-argon", "gemini-4-carbon",
                "gemini-helium",
                "gemini-flash-latest",
                "gemini-flash-lite-latest",
                "gemini-3.1-pro-preview"
            ),
            AIProvider.OPENAI to listOf(
                "gpt-5.4-mini",
                "gpt-6-luna",
                "gpt-6-sol",
                "gpt-6.1-terra", "gpt-6.2-sol", "gpt-6.2-astra",
                "gpt-6.3-astra",
                "gpt-5.6-sol",
                "gpt-5.6-terra",
                "gpt-5.6-luna",
                "gpt-5.5"
            ),
            AIProvider.ANTHROPIC to listOf(
                "claude-sonnet-5",
                "claude-sonnet-5-5", "claude-haiku-5-5", "claude-opus-5-5",
                "claude-opus-5",
                "claude-fable-5",
                "claude-fable-5-2",
                "claude-fable-5-1",
                "claude-opus-4-8",
                "claude-haiku-4-5"
            ),
            AIProvider.XAI to listOf("grok-4.6", "grok-4.3", "grok-4.7"),
            AIProvider.OPENROUTER to listOf(
                "openrouter/free",
                "openai/gpt-6.3-astra",
                "google/gemini-4-neon",
                "qwen/qwen4-35b-a3b",
                "deepseek/deepseek-v4.1-flash-1214",
                "google/gemini-3.5-flash-lite",
                "google/gemini-3.8-flash",
                "google/gemini-3.7-flash",
                "openai/gpt-5.6-luna",
                "qwen/qwen3.8-27b",
                "openai/gpt-5-mini",
                "anthropic/claude-sonnet-5",
                "qwen/qwen3-vl-8b-instruct", "deepseek/deepseek-v4.1-flash"
            ),
            AIProvider.TOGETHER_AI to listOf(
                "Qwen/Qwen3.5-9B",
                "moonshotai/Kimi-K3",
                "moonshotai/Kimi-K3.1-Pro"
            ),
            AIProvider.GROQ to listOf("qwen/qwen3.8-27b"),
            AIProvider.HUGGING_FACE to listOf(
                "google/gemma-4-31B-it",
                "Qwen/Qwen4-35B-A3B",
                "deepseek-ai/DeepSeek-V4.1-Flash-1214",
                "moonshotai/Kimi-K3.1-Pro",
                "Qwen/Qwen3.8-27B",
                "moonshotai/Kimi-K3",
                "google/gemma-3-27b-it",
                "Qwen/Qwen3.5-9B"
            ),
            AIProvider.FIREWORKS to listOf(
                "accounts/fireworks/models/kimi-k3",
                "accounts/fireworks/models/minimax-m3p1-flash",
                "accounts/fireworks/models/deepseek-v4p1-flash-1214",
                "accounts/fireworks/models/kimi-k3p1-pro"
            ),
            AIProvider.DEEP_INFRA to listOf(
                "google/gemma-3-27b-it",
                "Qwen/Qwen3.8-27B",
                "MiniMaxAI/MiniMax-M3",
                "Qwen/Qwen4-35B-A3B",
                "deepseek-ai/DeepSeek-V4.1-Flash-1214",
                "google/gemma-4-31B-it",
                "google/gemma-4-26B-A4B-it"
            ),
            AIProvider.MISTRAL to listOf(
                "mistral-small-2603",
                "mistral-large-4-0",
                "ministral-14b-2512", "ministral-8b-2512",
                "ministral-3b-2512",
                "deepseek-v4-1-flash-1017"
            ),
            AIProvider.DEEPSEEK to listOf("deepseek-flash"),
            AIProvider.QWEN to listOf(
                "qwen3.7-plus",
                "qwen3.8-flash",
                "qwen3.8-max",
                "qwen3-vl-plus", "qwen4-max"
            ),
            AIProvider.CEREBRAS to listOf("qwen-3.8-27b"),
            AIProvider.LOCAL_GEMMA to listOf("gemma-4-E2B-it"),
            AIProvider.LOCAL_GEMMA_E4B to listOf("gemma-4-E4B-it"),
            AIProvider.OLLAMA to listOf(
                "qwen3-vl",
                "qwen4",
                "qwen3.8",
                "gemma4",
                "gemma4:e2b", "qwen3-vl:2b",
                "llama3.2-vision",
                "llava",
                "moondream"
            ),
            AIProvider.CUSTOM_OPENAI to emptyList()
        )

        assertEquals(AIProvider.visionProviders, registries.keys.toList())
        registries.forEach { (provider, models) ->
            assertEquals(models, provider.models)
            assertEquals(models.firstOrNull().orEmpty(), provider.defaultModel)
        }
    }

    @Test
    fun textProvidersExposeCurrentTextOnlyModelsOutsideVisionRegistry() {
        assertEquals(AIProvider.values().toList(), AIProvider.textProviders)
        assertEquals(listOf("deepseek-flash"), AIProvider.DEEPSEEK.models)
        assertEquals(listOf("qwen-3.8-27b"), AIProvider.CEREBRAS.models)
        assertEquals(listOf("deepseek-flash", "deepseek-v4-pro"), AIProvider.DEEPSEEK.textModels)
        assertEquals(listOf("gpt-oss-120b", "qwen-3.8-27b"), AIProvider.CEREBRAS.textModels)
        assertEquals(listOf("qwen3.8-flash", "qwen3.7-plus", "qwen3.8-max", "qwen4-max"), AIProvider.QWEN.textModels)
        assertEquals(AIProvider.ApiFormat.OPENAI_COMPATIBLE, AIProvider.QWEN.apiFormat)
        assertEquals("https://dashscope-intl.aliyuncs.com/compatible-mode/v1", AIProvider.QWEN.baseUrl)
        assertEquals(mapOf("enable_thinking" to false), OpenAICompatibleClient.providerOptions(AIProvider.QWEN))
        assertEquals(emptyMap<String, Any>(), OpenAICompatibleClient.providerOptions(AIProvider.OPENAI))
        assertEquals("openai/gpt-oss-20b", AIProvider.GROQ.defaultTextModel)
        assertEquals(true, AIProvider.GROQ.textModels.contains("openai/gpt-oss-120b"))
        assertEquals("Qwen/Qwen3.5-9B", AIProvider.TOGETHER_AI.defaultTextModel)
        assertEquals(true, AIProvider.TOGETHER_AI.textModels.contains("deepseek-ai/DeepSeek-V4.1-Flash-1214"))
        assertEquals("deepseek-flash", AIProvider.DEEPSEEK.supportedTextModelOrDefault("retired-model"))
        assertEquals(2, AIProvider.requestImageLimit(AIProvider.CEREBRAS, "qwen-3.8-27b"))
        assertEquals(null, AIProvider.requestImageLimit(AIProvider.CEREBRAS, "gpt-oss-120b"))
    }

    @Test
    fun removedPresetsHaveProviderScopedReplacements() {
        for (id in listOf("Qwen/Qwen3.7-Max", "Qwen/Qwen3.6-Plus", "deepseek-ai/DeepSeek-V4-Pro-0813", "openai/gpt-oss-120b")) {
            assertEquals(false, AIProvider.TOGETHER_AI.textModels.contains(id))
            assertEquals(AIProvider.upgradedLegacyModel(AIProvider.TOGETHER_AI, id, text = true),
                AIProvider.TOGETHER_AI.supportedTextModelOrDefault(id))
            assertEquals(id, AIProvider.CUSTOM_OPENAI.supportedTextModelOrDefault(id))
        }
        assertEquals(true, AIProvider.OPENAI.needsResponsesForTools("gpt-6.3-astra"))
        assertEquals("minimal", GeminiClient.thinkingLevel("gemini-helium"))
        assertEquals(
            "gemini-3.5-flash-lite",
            AIProvider.upgradedLegacyModel(AIProvider.GEMINI, "gemini-3.1-flash-lite")
        )
        assertNull(
            AIProvider.upgradedLegacyModel(
                AIProvider.OPENROUTER,
                "google/gemini-3.1-flash-lite"
            )
        )
        assertNull(
            AIProvider.upgradedLegacyModel(
                AIProvider.HUGGING_FACE,
                "Qwen/Qwen2.5-VL-72B-Instruct"
            )
        )
        assertEquals(
            "mistral-large-4-0",
            AIProvider.upgradedLegacyModel(AIProvider.MISTRAL, "mistral-medium-2604")
        )
        assertEquals(
            "claude-sonnet-5",
            AIProvider.upgradedLegacyModel(AIProvider.ANTHROPIC, "claude-sonnet-4-6")
        )
        assertEquals(
            "claude-opus-5",
            AIProvider.upgradedLegacyModel(AIProvider.ANTHROPIC, "claude-opus-4-7")
        )

        assertNull(AIProvider.upgradedLegacyModel(AIProvider.OPENAI, "gpt-5.4-mini"))
        assertNull(AIProvider.upgradedLegacyModel(AIProvider.GEMINI, null))
        assertNull(
            AIProvider.upgradedLegacyModel(AIProvider.OPENROUTER, "gemini-3.1-flash-lite")
        )
    }

    @Test
    fun freeFormProvidersPreserveUserSuppliedModels() {
        val customModel = "company/private-vision-model-v7"

        assertEquals(customModel, AIProvider.CUSTOM_OPENAI.supportedModelOrDefault(customModel))
        assertEquals(customModel, AIProvider.OPENROUTER.supportedModelOrDefault(customModel))
        assertEquals(customModel, AIProvider.HUGGING_FACE.supportedModelOrDefault(customModel))
        assertEquals(
            AIProvider.OPENAI.defaultModel,
            AIProvider.OPENAI.supportedModelOrDefault(customModel)
        )
    }

    @Test
    fun openAi56ModelsUseCompletionTokenLimitParameter() {
        listOf("gpt-5.6-sol", "gpt-5.6-terra", "gpt-5.6-luna").forEach { model ->
            assertEquals(
                "max_completion_tokens",
                OpenAICompatibleClient.tokenLimitParameter(AIProvider.OPENAI, model)
            )
            assertEquals(
                "max_completion_tokens",
                OpenAICompatibleClient.tokenLimitParameter(
                    AIProvider.CUSTOM_OPENAI,
                    "openai/$model"
                )
            )
        }
        assertEquals(
            "max_tokens",
            OpenAICompatibleClient.tokenLimitParameter(
                AIProvider.OPENROUTER,
                "openai/gpt-5.6-luna"
            )
        )
    }

    @Test
    fun speechProviderDefaultsMatchIosRegistry() {
        val defaults = linkedMapOf(
            SpeechProvider.NATIVE to "",
            SpeechProvider.LOCAL_WHISPER to "ggml-base",
            SpeechProvider.LOCAL_PARAKEET to "parakeet-tdt-0.6b-v3",
            SpeechProvider.LOCAL_QWEN3_ASR to "qwen3-asr-0.6b",
            SpeechProvider.GEMINI to "gemini-3.5-transcribe",
            SpeechProvider.OPENAI to "gpt-transcribe",
            SpeechProvider.GROQ to "whisper-large-v3",
            SpeechProvider.MISTRAL to "voxtral-mini-transcribe-3-0",
            SpeechProvider.DEEPGRAM to "nova-3",
            SpeechProvider.ASSEMBLY_AI to "assemblyai-stt-3-7"
        )

        assertEquals(SpeechProvider.values().toList(), defaults.keys.toList())
        defaults.forEach { (provider, model) ->
            assertEquals(model, provider.defaultModel)
        }
        assertEquals(
            SpeechProvider.values().filter { it.requiresApiKey },
            SpeechProvider.remoteProviders
        )
    }

    @Test
    fun primaryAiProvidersMapOnlyToTheirFirstPartySpeechProvider() {
        assertEquals(
            SpeechProvider.GEMINI,
            SpeechProvider.matchingPrimaryAIProvider(AIProvider.GEMINI)
        )
        assertEquals(
            SpeechProvider.OPENAI,
            SpeechProvider.matchingPrimaryAIProvider(AIProvider.OPENAI)
        )
        assertEquals(
            SpeechProvider.GROQ,
            SpeechProvider.matchingPrimaryAIProvider(AIProvider.GROQ)
        )
        assertEquals(
            SpeechProvider.MISTRAL,
            SpeechProvider.matchingPrimaryAIProvider(AIProvider.MISTRAL)
        )
        assertNull(SpeechProvider.matchingPrimaryAIProvider(AIProvider.ANTHROPIC))
        assertNull(SpeechProvider.matchingPrimaryAIProvider(AIProvider.OPENROUTER))
        assertEquals(
            SpeechProvider.OPENAI,
            SpeechProvider.migratedV7Selection(AIProvider.OPENAI, SpeechProvider.NATIVE)
        )
        assertEquals(
            SpeechProvider.NATIVE,
            SpeechProvider.migratedV7Selection(AIProvider.ANTHROPIC, SpeechProvider.NATIVE)
        )
        assertEquals(
            SpeechProvider.DEEPGRAM,
            SpeechProvider.migratedV7Selection(AIProvider.GEMINI, SpeechProvider.DEEPGRAM)
        )
    }

    @Test
    fun someoneStartingOnTheFreeScansLogsByVoiceOnThePhoneAndKeepsThatAfterTheMigration() {
        val speech = stringPreferencesKey("selectedSpeechProvider")
        val primaryAi = stringPreferencesKey("selectedAIProvider")
        val onboarded = booleanPreferencesKey("hasCompletedOnboarding")

        // No key of their own, so no remote speech provider; hosted transcription needs a plan.
        val startingFree = mutablePreferencesOf(primaryAi to AIProvider.GEMINI.name)
        PreferencesStore.applyInitialSpeechProvider(null, startingFree)
        assertEquals(SpeechProvider.NATIVE.name, startingFree[speech])
        startingFree[onboarded] = true
        PreferencesStore.applyMatchingSpeechProviderMigration(startingFree)
        assertEquals(SpeechProvider.NATIVE.name, startingFree[speech])

        // Left unset, the migration that runs once onboarding is done would move them to the
        // provider matching an AI provider they never set up.
        val unset = mutablePreferencesOf(primaryAi to AIProvider.GEMINI.name, onboarded to true)
        PreferencesStore.applyMatchingSpeechProviderMigration(unset)
        assertEquals(SpeechProvider.GEMINI.name, unset[speech])

        // With their own key the default is the provider that matches it, as before.
        val ownKey = mutablePreferencesOf(primaryAi to AIProvider.OPENAI.name)
        PreferencesStore.applyInitialSpeechProvider(AIProvider.OPENAI, ownKey)
        assertEquals(SpeechProvider.OPENAI.name, ownKey[speech])
        val noMatch = mutablePreferencesOf(primaryAi to AIProvider.ANTHROPIC.name)
        PreferencesStore.applyInitialSpeechProvider(AIProvider.ANTHROPIC, noMatch)
        assertEquals(SpeechProvider.NATIVE.name, noMatch[speech])
    }

    @Test
    fun theSpeechFallbackNeverEndsUpOnTheProviderJustSelected() {
        val fallback = stringPreferencesKey("selectedSpeechFallbackProvider")
        // Groq is the fallback when none was chosen; selecting Groq moves it elsewhere.
        val prefs = mutablePreferencesOf()
        PreferencesStore.applyInitialSpeechProvider(AIProvider.GROQ, prefs)
        assertNotEquals(SpeechProvider.GROQ.name, prefs[fallback])
        assertTrue(SpeechProvider.remoteProviders.any { it.name == prefs[fallback] })
        // The phone's own recognizer collides with nothing.
        val startingFree = mutablePreferencesOf()
        PreferencesStore.applyInitialSpeechProvider(null, startingFree)
        assertNull(startingFree[fallback])
    }

    @Test
    fun hostedTranscriptionIsForPlansAndAnOwnSpeechProviderIsKeptWithoutOne() {
        fun hosted(isHosted: Boolean = true, local: Boolean = false, needsPlan: Boolean, own: Boolean) =
            SpeechService.usesHostedTranscription(
                isHosted = isHosted, isLocal = local, needsPlan = needsPlan, ownProviderUsable = own
            )
        assertTrue("a subscriber gets hosted transcription", hosted(needsPlan = false, own = true))
        assertTrue(hosted(needsPlan = false, own = false))
        assertFalse("on the free scans, their own speech key keeps working", hosted(needsPlan = true, own = true))
        assertTrue("with none, the request goes to hosted and the plans are offered", hosted(needsPlan = true, own = false))
        assertFalse(hosted(isHosted = false, needsPlan = false, own = true))
        assertFalse(hosted(isHosted = false, needsPlan = false, own = false))
        assertFalse("on-device models never leave the phone", hosted(local = true, needsPlan = false, own = true))
        assertFalse(hosted(local = true, needsPlan = true, own = false))
    }

    @Test
    fun untilRevenueCatHasAnsweredARecordingGoesToHostedTranscription() {
        // Someone in hosted mode whose own speech provider is set up, as the service decides it.
        fun hosted(loaded: Boolean, isEntitled: Boolean) = SpeechService.usesHostedTranscription(
            isHosted = true,
            isLocal = false,
            needsPlan = hostedNeedsPlan(isHosted = true, loaded = loaded, isEntitled = isEntitled),
            ownProviderUsable = true
        )
        // The first moments after launch: this may be a subscriber, and the Worker decides.
        assertTrue(hosted(loaded = false, isEntitled = false))
        assertTrue(hosted(loaded = true, isEntitled = true))
        // Only the answer that there is no plan hands the recording to their own provider.
        assertFalse(hosted(loaded = true, isEntitled = false))
    }

    @Test
    fun geminiSpeechInteractionUsesTheDedicatedTranscriptionSchema() {
        val payload = Json.parseToJsonElement(GeminiAudioClient.interactionPayload(
            model = SpeechProvider.GEMINI.defaultModel,
            fileUri = "https://generativelanguage.googleapis.com/v1beta/files/audio",
            mimeType = "audio/m4a",
            languageCode = "hi"
        )).jsonObject

        assertEquals("gemini-3.5-transcribe", payload.getValue("model").jsonPrimitive.content)
        val audioInput = payload.getValue("input").jsonArray.first().jsonObject
        assertEquals("audio", audioInput.getValue("type").jsonPrimitive.content)
        assertEquals("audio/m4a", audioInput.getValue("mime_type").jsonPrimitive.content)
        val transcriptionConfig = payload.getValue("generation_config").jsonObject
            .getValue("transcription_config").jsonObject
        assertEquals("hi", transcriptionConfig.getValue("language_codes").jsonArray.first().jsonPrimitive.content)
        assertEquals("verbatim", transcriptionConfig.getValue("mode").jsonObject.getValue("type").jsonPrimitive.content)
        assertEquals("false", payload.getValue("store").jsonPrimitive.content)
    }

    @Test
    fun geminiSpeechResponseParserSupportsCurrentInteractionShapes() {
        assertEquals(
            "two eggs and toast",
            GeminiAudioClient.transcriptFromResponse(
                """{"outputs":[{"type":"text","text":"  two eggs and toast  "}]}"""
            )
        )
        assertEquals(
            "Greek yogurt",
            GeminiAudioClient.transcriptFromResponse(
                """{"steps":[{"content":[{"type":"text","text":"Greek yogurt"}]}]}"""
            )
        )
    }

    @Test
    fun timeoutConfigurationClampsToSupportedRange() {
        assertEquals(30, AIProvider.normalizedRequestTimeoutSeconds(1))
        assertEquals(180, AIProvider.normalizedRequestTimeoutSeconds(180))
        assertEquals(600, AIProvider.normalizedRequestTimeoutSeconds(999))
    }

    @Test
    fun configurableTimeoutPreservesDefaultsAndOnlyOverridesSupportedRoutes() {
        val base = OkHttpClient.Builder()
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        val defaultGemini = FoodAnalysisService.clientForProvider(base, AIProvider.GEMINI, 0)
        val extendedGemini = FoodAnalysisService.clientForProvider(base, AIProvider.GEMINI, 240)
        val otherCloud = FoodAnalysisService.clientForProvider(base, AIProvider.OPENAI, 240)
        val local = FoodAnalysisService.clientForProvider(base, AIProvider.OLLAMA, 240)

        assertSame(base, defaultGemini)
        assertSame(base, otherCloud)
        assertEquals(240_000, extendedGemini.readTimeoutMillis)
        assertEquals(240_000, extendedGemini.callTimeoutMillis)
        assertEquals(base.writeTimeoutMillis, extendedGemini.writeTimeoutMillis)
        assertEquals(240_000, local.readTimeoutMillis)
        assertEquals(240_000, local.writeTimeoutMillis)
        assertEquals(240_000, local.callTimeoutMillis)
    }
}
