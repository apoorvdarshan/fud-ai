package com.apoorvdarshan.calorietracker.services.ondevice

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.apoorvdarshan.calorietracker.services.ai.AiError
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Real in-process Gemma inference backed by the downloaded LiteRT-LM package. */
class LocalGemmaRuntime(
    context: Context,
    private val models: LocalModelManager
) {
    private val oldCacheDir = context.applicationContext.cacheDir
    private val cacheDir = File(oldCacheDir, "gemma-cpu")
    private val mutex = Mutex()
    private var engine: Engine? = null
    private var engineModel: LocalModelId? = null

    init {
        for (id in listOf(LocalModelId.GEMMA_4_E2B, LocalModelId.GEMMA_4_E4B)) {
            models.registerReleaseHook(id) { close(id) }
        }
    }

    suspend fun generate(
        id: LocalModelId,
        prompt: String,
        images: List<ByteArray> = emptyList(),
        maxOutputTokens: Int,
        systemInstruction: String? = null
    ): String = mutex.withLock {
        check(models.isExecutable(id)) { "This Gemma model is not installed on this device." }
        withContext(Dispatchers.IO) {
            if (engineModel != id) closeEngine()
            val activeEngine = engine ?: initializeEngine(id).also { engine = it; engineModel = id }
            val config = ConversationConfig(
                systemInstruction = systemInstruction?.takeIf(String::isNotBlank)?.let(Contents::of)
                    ?: Contents.of("You are a helpful assistant."),
                maxOutputToken = maxOutputTokens.coerceIn(1, 4_096),
                thinkingConfig = ThinkingConfig(enableThinking = false)
            )
            activeEngine.createConversation(config).use { conversation ->
                val contents = Contents.of(buildList {
                    images.forEach { add(Content.ImageBytes(it)) }
                    add(Content.Text(prompt))
                })
                val response = conversation.sendMessage(contents)
                response.contents.contents.filterIsInstance<Content.Text>()
                    .joinToString(separator = "") { it.text }
                    .trim()
                    .ifEmpty { throw AiError.InvalidResponse }
            }
        }
    }

    private suspend fun close(id: LocalModelId) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (engineModel == id) closeEngine()
            deletePrepared(oldCacheDir, id)
            deletePrepared(cacheDir, id)
        }
    }

    /** The files the engine prepares beside a model, about a gigabyte. */
    private fun deletePrepared(folder: File, id: LocalModelId) {
        val name = models.modelFile(id).name
        folder.listFiles { file -> file.isFile && file.name.startsWith(name) }?.forEach(File::delete)
    }

    private fun closeEngine() {
        val previous = engine
        engine = null
        engineModel = null
        previous?.close()
    }

    /**
     * Always the CPU. On the GPU, Gemma 4 drops and scrambles digits once a request passes about
     * 2,048 tokens, which a meal does, and some phones (Pixel 10 and 11) garble every answer. The
     * GPU still starts without an error there, so nothing but a wrong meal would show it. 32-bit
     * GPU maths isn't a way out: it fails on Snapdragon 8 Elite and on those Pixels.
     * See LiteRT-LM issues 4001, 4749, 4825 and 3879.
     */
    private fun initializeEngine(id: LocalModelId): Engine {
        // What versions up to 9.5.0 prepared for the GPU.
        deletePrepared(oldCacheDir, id)
        cacheDir.mkdirs()
        val candidate = Engine(
            EngineConfig(
                modelPath = models.modelFile(id).absolutePath,
                backend = Backend.CPU(),
                visionBackend = Backend.CPU(),
                maxNumTokens = 4_096,
                maxNumImages = 8,
                cacheDir = cacheDir.absolutePath
            )
        )
        return try {
            candidate.initialize()
            candidate
        } catch (error: Throwable) {
            runCatching { candidate.close() }
            throw error
        }
    }
}
