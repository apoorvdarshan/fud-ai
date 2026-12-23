package com.apoorvdarshan.calorietracker.models

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Models with a free daily limit, from `free_ai_options.json`, which both apps read. */
@Serializable
data class FreeAiOptions(val options: List<Option>) {
    @Serializable
    data class Option(
        /** As in `ai_provider_catalog.json`. */
        val provider: AIProvider,
        val model: String,
        @SerialName("keyURL") val keyUrl: String
    )

    companion object {
        fun decode(text: String): List<Option> = Json.decodeFromString(serializer(), text).options

        fun load(context: Context): List<Option> =
            decode(context.assets.open("free_ai_options.json").bufferedReader().use { it.readText() })
    }
}
