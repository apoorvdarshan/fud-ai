package com.apoorvdarshan.calorietracker.services.ai

import android.util.Log
import com.apoorvdarshan.calorietracker.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The AI wording both apps share, from `ai_prompts.json`, which Android reads from iOS's
 * resources (see app/build.gradle.kts). The format is in `shared/ai-prompts/README.md`; iOS's
 * `AIPrompts` reads the same file.
 */
object AiPrompts {
    const val ASSET_NAME = "ai_prompts.json"

    @Volatile
    private var templates: Lazy<AiPromptTemplates> = lazy { error("AiPrompts.install has not been called") }

    /** The app passes its asset, unit tests the file. Read once, on first use, from any thread. */
    fun install(readText: () -> String) {
        templates = lazy { AiPromptTemplates.parse(readText()) }
    }

    /**
     * A wrong name or value fails a debug build and the tests. A release build logs it and
     * leaves that part out, because a prompt must never crash the app.
     */
    fun text(name: String, vararg values: Pair<String, Any>): String {
        val loaded = runCatching { templates.value }.getOrElse {
            report("$ASSET_NAME could not be read", it)
            return ""
        }
        return loaded.render(name, values.associate { (slot, value) -> slot to value.toString() }) { report(it) }
    }

    /** The parts of a prompt with a blank line between them; null parts do not apply. */
    fun joined(vararg parts: String?): String = parts.filterNotNull().joinToString("\n\n")

    private fun report(problem: String, cause: Throwable? = null) {
        if (BuildConfig.DEBUG) throw IllegalStateException(problem, cause)
        Log.e("AiPrompts", problem, cause)
    }
}

internal class AiPromptTemplates private constructor(private val templates: Map<String, String>) {
    val names: Set<String> get() = templates.keys

    fun render(name: String, values: Map<String, String>, problem: (String) -> Unit): String {
        val unused = values.keys.toMutableSet()
        val text = fill(name, values, unused, problem)
        if (unused.isNotEmpty()) problem("$name has no slot for ${unused.sorted().joinToString()}")
        return text
    }

    /**
     * Goes through the template once and inserts values as they are, so text the user typed is
     * never searched for slots.
     */
    private fun fill(
        name: String,
        values: Map<String, String>,
        unused: MutableSet<String>,
        problem: (String) -> Unit
    ): String {
        val template = templates[name] ?: run {
            problem("No AI prompt named $name")
            return ""
        }
        return SLOT.replace(template) { match ->
            val slot = match.groupValues[1]
            if (slot.startsWith(">")) {
                fill(slot.drop(1).trim(), values, unused, problem)
            } else {
                unused.remove(slot)
                values[slot] ?: "".also { problem("$name needs a value for $slot") }
            }
        }
    }

    companion object {
        private val SLOT = Regex("""\{\{(.*?)\}\}""")

        fun parse(text: String): AiPromptTemplates = AiPromptTemplates(
            Json.parseToJsonElement(text).jsonObject.getValue("templates").jsonObject.mapValues { (_, lines) ->
                lines.jsonArray.joinToString("\n") { it.jsonPrimitive.content }
            }
        )
    }
}
