package com.apoorvdarshan.calorietracker.services.speech

import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysisService
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiAccess
import com.apoorvdarshan.calorietracker.services.ondevice.LocalWhisperRuntime
import com.apoorvdarshan.calorietracker.services.ondevice.LocalSpeechRuntime
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import java.io.File

/**
 * Routes a single-shot recording to the selected local or remote STT provider.
 * Native on-device STT is handled separately via [NativeSpeechRecognizer] since it
 * streams partial results rather than taking a file upload.
 */
class SpeechService(
    private val prefs: PreferencesStore,
    private val keyStore: KeyStore,
    private val okHttp: OkHttpClient = FoodAnalysisService.defaultClient,
    private val localWhisper: LocalWhisperRuntime? = null,
    private val hosted: HostedAiAccess? = null,
    private val localSpeech: LocalSpeechRuntime? = null
) {

    /**
     * Returns the transcript text. Throws [SttApiError] on any failure, or an
     * [com.apoorvdarshan.calorietracker.services.ai.AiError] in Hosted AI mode.
     * Native on-device recognition never reaches here, so it stays free in Hosted mode.
     */
    /**
     * @param capturedProvider the provider that recorded the file. A change in
     *   Settings after recording started applies to the next recording, never
     *   to a file already captured: native speech cannot transcribe a file.
     */
    suspend fun transcribeRecordedAudio(audio: File, capturedProvider: SpeechProvider? = null): String {
        val provider = capturedProvider ?: prefs.selectedSpeechProvider.first()
        // Local recorded providers stay local; remote providers go through Hosted AI, unless
        // there is no plan and the user's own provider is set up (see usesHostedTranscription).
        val isHosted = hosted != null && prefs.aiAccessMode.first() == AiAccessMode.HOSTED
        val isLocal = provider.localModelId != null
        val needsPlan = hosted?.needsPlan(isHosted) == true
        if (hosted != null && usesHostedTranscription(
                isHosted = isHosted,
                isLocal = isLocal,
                needsPlan = needsPlan,
                // The saved key is read only when it decides something.
                ownProviderUsable = needsPlan && !isLocal && isUsableRecordedProvider(provider)
            )
        ) {
            return try {
                hosted.requireEntitlement()
                val language = prefs.selectedSpeechLanguage(SpeechProvider.DEEPGRAM).first().remoteLanguageCode()
                hosted.client.transcribe(audio, mimeType = "audio/wav", language = language)
            } finally {
                runCatching { audio.delete() }
            }
        }
        return try {
            try {
                transcribe(audio, provider)
            } catch (primaryError: Throwable) {
                if (primaryError is kotlinx.coroutines.CancellationException) throw primaryError
                if (!prefs.speechFallbackEnabled.first()) throw primaryError
                val fallback = prefs.selectedSpeechFallbackProvider.first()
                if (fallback == provider || !isUsableRecordedProvider(fallback)) throw primaryError
                transcribe(audio, fallback)
            }
        } finally {
            runCatching { audio.delete() }
        }
    }

    private suspend fun transcribe(audio: File, provider: SpeechProvider): String {
        val languageCode = prefs.selectedSpeechLanguage(provider).first().remoteLanguageCode()
        val apiKey = if (provider.requiresApiKey) keyStore.speechApiKey(provider) else null

        if (provider.requiresApiKey && apiKey.isNullOrEmpty()) throw SttApiError.NoApiKey

        return when (provider) {
            SpeechProvider.LOCAL_WHISPER -> {
                // Whisper Base is a runtime object even before its model is downloaded.
                val runtime = localWhisper?.takeIf { it.isReady() } ?: throw SttApiError.LocalUnavailable
                runtime.transcribe(audio, languageCode).ifBlank { throw SttApiError.EmptyTranscript }
            }
            SpeechProvider.LOCAL_PARAKEET, SpeechProvider.LOCAL_QWEN3_ASR -> {
                val id = checkNotNull(provider.localModelId)
                val runtime = localSpeech?.takeIf { it.isReady(id) } ?: throw SttApiError.LocalModelUnavailable
                runtime.transcribe(id, audio).ifBlank { throw SttApiError.EmptyTranscript }
            }
            SpeechProvider.GEMINI -> GeminiAudioClient.transcribe(
                client = okHttp,
                apiKey = apiKey!!,
                model = provider.defaultModel,
                audio = audio,
                languageCode = languageCode
            )
            SpeechProvider.OPENAI -> WhisperClient.transcribe(
                client = okHttp,
                baseUrl = "https://api.openai.com/v1",
                apiKey = apiKey!!,
                model = provider.defaultModel,
                audio = audio,
                languageCode = languageCode,
                languageField = "languages[]"
            )
            SpeechProvider.GROQ -> WhisperClient.transcribe(
                client = okHttp,
                baseUrl = "https://api.groq.com/openai/v1",
                apiKey = apiKey!!,
                model = prefs.selectedRecordedSpeechModel(provider).first(),
                audio = audio,
                languageCode = languageCode
            )
            SpeechProvider.MISTRAL -> WhisperClient.transcribe(
                client = okHttp,
                baseUrl = "https://api.mistral.ai/v1",
                apiKey = apiKey!!,
                model = prefs.selectedRecordedSpeechModel(provider).first(),
                audio = audio,
                languageCode = languageCode?.substringBefore('-')?.takeIf { it.length == 2 }
            )
            SpeechProvider.DEEPGRAM -> DeepgramClient.transcribe(
                client = okHttp,
                apiKey = apiKey!!,
                model = provider.defaultModel,
                audio = audio,
                languageCode = languageCode
            )
            SpeechProvider.ASSEMBLY_AI -> AssemblyAIClient.transcribe(
                client = okHttp,
                apiKey = apiKey!!,
                speechModels = listOf(provider.defaultModel, "universal-2"),
                audio = audio,
                languageCode = languageCode
            )
            SpeechProvider.NATIVE ->
                error("NATIVE speech should use NativeSpeechRecognizer, not a recorded audio file.")
        }
    }

    private fun isUsableRecordedProvider(provider: SpeechProvider): Boolean = when (provider) {
        SpeechProvider.NATIVE -> false
        SpeechProvider.LOCAL_WHISPER -> localWhisper?.isReady() == true
        SpeechProvider.LOCAL_PARAKEET, SpeechProvider.LOCAL_QWEN3_ASR ->
            localSpeech?.isReady(checkNotNull(provider.localModelId)) == true
        else -> !keyStore.speechApiKey(provider).isNullOrEmpty()
    }

    companion object {
        /**
         * Hosted transcription needs a plan. Someone in hosted mode without one (on the free
         * scans) keeps their own speech provider when it is set up; with none, the request
         * goes to hosted and the plans are offered. A model on the phone never goes there.
         *
         * @param needsPlan [HostedAiAccess.needsPlan]: false until RevenueCat has answered, so
         *   a subscriber's recording goes to hosted in the first moments after launch too.
         */
        fun usesHostedTranscription(
            isHosted: Boolean,
            isLocal: Boolean,
            needsPlan: Boolean,
            ownProviderUsable: Boolean
        ): Boolean = isHosted && !isLocal && !(needsPlan && ownProviderUsable)
    }
}
