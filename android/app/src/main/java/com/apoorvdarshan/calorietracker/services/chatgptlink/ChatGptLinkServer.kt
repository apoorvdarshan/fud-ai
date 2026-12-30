package com.apoorvdarshan.calorietracker.services.chatgptlink

import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The server answered with an error status. */
internal class ChatGptLinkHttpException(val status: Int, val retryAfterSeconds: Long? = null) : IOException("Connect answered $status") {
    /** The server no longer has the link. */
    val isUnknownLink: Boolean get() = status == 401
}

/** Sends one request and returns the answer's text. Throws without a connection or on an error status. */
internal fun interface ChatGptLinkTransport {
    suspend fun send(method: String, path: String, token: String?, body: String?): String
}

internal class OkHttpChatGptLinkTransport(private val baseUrl: String = BuildConfig.CHATGPT_LINK_BASE_URL) : ChatGptLinkTransport {
    private val client by lazy {
        SecureHttpClient.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS).build()
    }

    override suspend fun send(method: String, path: String, token: String?, body: String?): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/v1/$path")
            .method(method, body?.toRequestBody("application/json".toMediaType()))
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ChatGptLinkHttpException(response.code, response.header("Retry-After")?.toLongOrNull())
            response.body?.string().orEmpty()
        }
    }
}

/** The phone API of shared/chatgpt-link/README.md. */
@OptIn(ExperimentalSerializationApi::class)
internal class ChatGptLinkServer(private val transport: ChatGptLinkTransport = OkHttpChatGptLinkTransport()) {
    @Serializable data class Created(val link: String, val token: String)
    @Serializable data class Day(val day: String, val blob: String)
    @Serializable data class Sync(val days: List<Day>? = null, val state: String? = null, val applied: Long? = null)
    @Serializable data class Op(val seq: Long, val blob: String)
    @Serializable data class Synced(val ops: List<Op> = emptyList(), val connected: Boolean = false)
    @Serializable data class Code(val code: String, @SerialName("expires_at") val expiresAt: String)
    @Serializable data class Status(val connected: Boolean, @SerialName("last_used") val lastUsed: String? = null)
    @Serializable private data class Create(@EncodeDefault val v: Int = 1, @EncodeDefault val platform: String = "android")
    @Serializable private data class Key(val key: String)

    suspend fun create(): Created = json.decodeFromString(transport.send("POST", "links", null, json.encodeToString(Create())))

    suspend fun sync(link: String, token: String, body: Sync): Synced =
        json.decodeFromString(transport.send("PUT", "links/$link/sync", token, json.encodeToString(body)))

    suspend fun code(link: String, token: String, key: String): Code =
        json.decodeFromString(transport.send("POST", "links/$link/code", token, json.encodeToString(Key(key))))

    suspend fun status(link: String, token: String): Status =
        json.decodeFromString(transport.send("GET", "links/$link", token, null))

    /** Fine when the server already had nothing. */
    suspend fun delete(link: String, token: String) {
        try {
            transport.send("DELETE", "links/$link", token, null)
        } catch (error: ChatGptLinkHttpException) {
            if (!error.isUnknownLink) throw error
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}
