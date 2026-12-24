package com.apoorvdarshan.calorietracker.services.computerlink

import android.content.Context
import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.services.voice.ToolConfirm
import com.apoorvdarshan.calorietracker.services.voice.VoiceToolSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** A computer the person approved. [secret] is base64. */
@Serializable
data class LinkedComputer(val id: String, val name: String, val secret: String, val lastUsedMillis: Long)

/**
 * The switches and the approved computers. All of it is in the encrypted store: the secrets open
 * the diary, and a backup restored on another phone must not turn this on there.
 */
internal class ComputerLinkStore(private val keyStore: () -> KeyStore) {
    @Serializable
    data class Saved(
        val enabled: Boolean = false,
        /** Deletes and changes to settings wait for a tap on the phone. */
        val asksFirst: Boolean = true,
        val usesTailscale: Boolean = false,
        val savesForLater: Boolean = false,
        val runsInBackground: Boolean = false,
        val computers: List<LinkedComputer> = emptyList(),
        /** Keys of what computers saved last, so sending one again saves nothing twice. */
        val savedCalls: List<String> = emptyList()
    )

    fun load(): Saved = keyStore().load(KEY)
        ?.let { runCatching { json.decodeFromString<Saved>(it) }.getOrNull() } ?: Saved()

    fun save(saved: Saved) = keyStore().save(KEY, json.encodeToString(saved))

    private companion object {
        const val KEY = "computer_link"
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** What a computer can do: the bundled `computer_link_tools.json`, which the iPhone app reads too. */
internal class ComputerLinkCatalog(val tools: List<Tool>, val nutrients: List<String>, val supplementalNutrients: List<String>) {
    enum class Kind { READ, SHOW, WRITE, SETTING, DELETE }

    class Tool(
        val name: String,
        val kind: Kind,
        /** Waits for a tap on the phone, unless the person turned that off. */
        val asks: Boolean,
        val needsWorkoutDiary: Boolean,
        val description: String,
        val parameters: JsonObject
    ) {
        /** The tool as MCP describes one. */
        val mcp: JsonObject
            get() = buildJsonObject {
                put("name", name)
                put("description", description)
                put("inputSchema", parameters)
                putJsonObject("annotations") {
                    put("readOnlyHint", kind == Kind.READ)
                    put("destructiveHint", kind == Kind.DELETE)
                    put("openWorldHint", false)
                }
            }
    }

    /** The voice assistant's actions, asking by this catalog's rules instead of its own settings. */
    fun assistantSpecs(assistant: List<VoiceToolSpec>): List<VoiceToolSpec> {
        val asking = tools.filter { it.asks }.map { it.name }.toSet()
        return assistant.map { it.copy(confirm = if (it.name in asking) ToolConfirm.ALWAYS else ToolConfirm.NEVER) }
    }

    companion object {
        const val ASSET_NAME = "computer_link_tools.json"

        fun bundled(context: Context): ComputerLinkCatalog =
            parse(context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() })

        fun parse(raw: String): ComputerLinkCatalog {
            val root = Json.parseToJsonElement(raw).jsonObject
            val nutrients = root.getValue("nutrients").jsonObject
            fun names(key: String) = nutrients.getValue(key).jsonArray.map { it.jsonPrimitive.content }
            return ComputerLinkCatalog(
                tools = root.getValue("tools").jsonArray.map { element ->
                    val row = element.jsonObject
                    Tool(
                        name = row.getValue("name").jsonPrimitive.content,
                        kind = Kind.valueOf(row.getValue("kind").jsonPrimitive.content.uppercase()),
                        asks = row["asks"]?.jsonPrimitive?.boolean == true,
                        needsWorkoutDiary = row["workout"]?.jsonPrimitive?.boolean == true,
                        description = row.getValue("description").jsonPrimitive.content,
                        parameters = row.getValue("parameters").jsonObject
                    )
                },
                nutrients = names("fields"),
                supplementalNutrients = names("supplemental")
            )
        }
    }
}
