package com.apoorvdarshan.calorietracker.services.ai

import android.content.Context
import com.apoorvdarshan.calorietracker.models.AiProviderCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Downloads the current model list about once a day, so a retired model can be replaced without
 * an app update. [AiProviderCatalog] checks it and uses it from the next app start.
 */
internal object AiModelListUpdate {
    private const val URL = "https://www.fud-ai.app/ai-models/v1.json"
    private const val NEXT_CHECK = "nextCheckAt"
    private val DAY = TimeUnit.HOURS.toMillis(24)
    private val HOUR = TimeUnit.HOURS.toMillis(1)
    private val running = Mutex()

    fun file(context: Context) = File(context.noBackupFilesDir, "ai-models.json")

    /** A failure is silent and tried again after an hour. */
    suspend fun checkIfDue(context: Context) = withContext(Dispatchers.IO) {
        if (!running.tryLock()) return@withContext
        try {
            val prefs = context.getSharedPreferences("ai-model-list", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (!isDue(prefs.getLong(NEXT_CHECK, 0), now)) return@withContext
            prefs.edit().putLong(NEXT_CHECK, now + HOUR).apply()
            if (runCatching { download(FoodAnalysisService.defaultClient, URL, file(context)) }.isSuccess) {
                prefs.edit().putLong(NEXT_CHECK, now + DAY).apply()
            }
        } finally {
            running.unlock()
        }
    }

    /** A next check more than a day away means the clock was set back. */
    fun isDue(nextCheck: Long, now: Long): Boolean = now >= nextCheck || nextCheck - now > DAY

    /** Saves the list at [url] when it is newer than the one in use. Throws when it can't be used. */
    fun download(client: OkHttpClient, url: String, destination: File) {
        val noRedirects = client.newBuilder().callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
        val text = noRedirects.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val body = response.body
            if (response.code != 200 || body == null) throw IOException("HTTP ${response.code}")
            if (body.source().request(AiProviderCatalog.MAX_LIST_BYTES + 1)) throw IOException("Model list too large")
            body.source().readUtf8()
        }
        if (AiProviderCatalog.decodeDownload(text).revision <= AiProviderCatalog.contents.revision) return
        val partial = File(destination.path + ".partial")
        partial.writeText(text)
        if (!partial.renameTo(destination)) throw IOException("Couldn't save the model list")
    }
}
