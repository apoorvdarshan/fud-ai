package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.models.AIProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** One extra HTTP header for the custom AI server. */
@Serializable
data class CustomHeader(val name: String = "", val value: String = "") {
    /** Leaves the value out, so a header that ends up in a log doesn't give it away. */
    override fun toString() = "CustomHeader($name)"
}

/** The rules for custom headers. The iPhone app has the same ones in CustomHeaders.swift. */
object CustomHeaders {
    /** Becomes one ID per Coach chat or per analysis when the request is sent. */
    const val SESSION_ID = "{{session_id}}"
    const val MAX_COUNT = 20
    const val MAX_NAME_LENGTH = 100
    const val MAX_VALUE_LENGTH = 4000

    enum class Problem { NAME, NOT_ALLOWED, REPEATED, VALUE, TOO_LONG }

    private val token = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")

    /** The app or the connection sets these; a second one would break the request. */
    private val notAllowed = setOf(
        "host", "content-length", "content-type", "content-encoding", "transfer-encoding", "connection", "keep-alive",
        "te", "trailer", "upgrade", "expect", "accept-encoding"
    )

    /** What stops the header at [index] from being saved, or null when it is fine. */
    fun problem(headers: List<CustomHeader>, index: Int): Problem? {
        val (name, value) = headers[index]
        val lower = name.lowercase()
        return when {
            !token.matches(name) -> Problem.NAME
            lower in notAllowed || lower.startsWith("proxy-") -> Problem.NOT_ALLOWED
            headers.take(index).any { it.name.equals(name, ignoreCase = true) } -> Problem.REPEATED
            value.isEmpty() || value.any { it !in ' '..'~' } -> Problem.VALUE
            name.length > MAX_NAME_LENGTH || value.length > MAX_VALUE_LENGTH -> Problem.TOO_LONG
            else -> null
        }
    }

    /** What to save: without spaces around the text, invisible characters and rows that were left empty. */
    fun cleaned(headers: List<CustomHeader>): List<CustomHeader> {
        fun clean(text: String) = text.filterNot { it.category == CharCategory.FORMAT }.trim()
        return headers.map { CustomHeader(clean(it.name), clean(it.value)) }.filter { it.name.isNotEmpty() || it.value.isNotEmpty() }
    }

    /** The client for a request to [provider]. Only the custom provider has headers of its own. */
    suspend fun client(client: OkHttpClient, provider: AIProvider, baseUrl: String, keyStore: KeyStore): OkHttpClient =
        if (provider == AIProvider.CUSTOM_OPENAI) add(keyStore.customHeaders(), client, baseUrl) else client

    /**
     * A client that adds the headers to every request for [baseUrl]. It looks at each hop, so a
     * redirect to another host goes on without them. One the app also sends, such as
     * Authorization, takes the place of the app's own.
     */
    suspend fun add(headers: List<CustomHeader>, client: OkHttpClient, baseUrl: String): OkHttpClient {
        val home = baseUrl.toHttpUrlOrNull()
        if (headers.isEmpty() || home == null) return client
        val session = AiSession.id()
        val sent = headers.map { it.name to it.value.replace(SESSION_ID, session) }
        return client.newBuilder().addNetworkInterceptor { chain ->
            val request = chain.request()
            chain.proceed(
                if (!isHome(request.url, home)) request
                else request.newBuilder().apply { sent.forEach { (name, value) -> header(name, value) } }.build()
            )
        }.build()
    }

    /** The same server, also after it moves from http to https. */
    private fun isHome(url: HttpUrl, home: HttpUrl): Boolean = url.host == home.host &&
        (if (url.isHttps == home.isHttps) url.port == home.port else url.isHttps)
}

/** One task, such as a food analysis with its follow-up requests, or one Coach chat. */
class AiSession private constructor(val id: String) : AbstractCoroutineContextElement(Key) {
    private object Key : CoroutineContext.Key<AiSession>

    companion object {
        /** The ID of the running task, or a new one outside of any. */
        suspend fun id(): String = currentCoroutineContext()[Key]?.id ?: UUID.randomUUID().toString()

        /** Runs [task] with one ID: [id], or else the one it already has, or else a new one. */
        suspend fun <T> run(id: String? = null, task: suspend () -> T): T {
            val used = id ?: id()
            return withContext(AiSession(used)) { task() }
        }
    }
}
