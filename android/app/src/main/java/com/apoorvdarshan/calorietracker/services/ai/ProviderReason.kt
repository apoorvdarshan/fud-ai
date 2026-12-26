package com.apoorvdarshan.calorietracker.services.ai

import okhttp3.Headers
import org.json.JSONArray
import org.json.JSONObject

/** What an AI provider says about a request it turned down. */
internal object ProviderReason {
    private const val MAX_LENGTH = 140
    private const val HIDDEN = "•••"

    /** Header values that are no secret, so they may stay in a reason. */
    private val publicHeaders = setOf(
        "host", "content-type", "content-length", "accept-encoding", "connection", "user-agent",
        "http-referer", "x-title", "anthropic-version"
    )

    /** Keys the way providers repeat them: with a known start, partly starred out, or one long run. */
    private val keys = Regex(
        """\S*\*{3,}\S*|\b(?:(?:sk|pk|rk|gsk|hf|xai|fw|csk|nvapi)[-_]|AIza|eyJ)[\w.-]{8,}|[A-Za-z0-9]{24,}"""
    )
    private val invisible = Regex("""[\p{Cc}\p{Cf}\s]+""")

    /** The provider's words as they are, for finding out what went wrong. Never show these. */
    fun message(body: String): String? = runCatching {
        val json = JSONObject(body)
        // Next to a `message`, a plain `error` is often no more than "Forbidden".
        words(json.optJSONObject("error")) ?: listOf("message", "detail", "error").firstNotNullOfOrNull { words(json.opt(it)) }
    }.getOrNull()

    /** The same words in one or two lines, without anything that was sent in [sent]. */
    fun shown(message: String?, sent: Headers): String? {
        var text = message ?: return null
        sent.filter { (name, _) -> name.lowercase() !in publicHeaders }
            .flatMap { (_, value) -> listOf(value) + value.split(' ') }
            .filter { it.length >= 4 && !it.equals("Bearer", ignoreCase = true) }
            .sortedByDescending { it.length }
            .forEach { text = text.replace(it, HIDDEN) }
        text = text.replace(invisible, " ").replace(keys, HIDDEN).trim().trimEnd('.')
        if (text.length > MAX_LENGTH) text = text.take(MAX_LENGTH).substringBeforeLast(' ').trimEnd() + "…"
        return text.ifEmpty { null }
    }

    /** `error` or `detail` can be the text itself, an object with a message, or a list of those. */
    private fun words(node: Any?): String? = when (node) {
        is String -> node.takeIf { it.isNotBlank() }
        is JSONObject -> words(node.opt("message")) ?: words(node.opt("msg"))
        is JSONArray -> words(node.opt(0))
        else -> null
    }
}
