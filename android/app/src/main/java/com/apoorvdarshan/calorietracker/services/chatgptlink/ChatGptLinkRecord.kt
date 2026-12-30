package com.apoorvdarshan.calorietracker.services.chatgptlink

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.services.voice.VoiceAppPorts
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The link this phone made, what it sent and what it applied. */
@Serializable
internal data class ChatGptLinkRecord(
    val link: String,
    val token: String,
    /** Base64. It opens the copy on the server. */
    val key: String,
    /** The last change from ChatGPT that ran, whether it worked or not. */
    val applied: Long = 0,
    /** A fingerprint of each day, and of the state, as the server has them. */
    val sent: Map<String, String> = emptyMap(),
    val connected: Boolean = false,
    val lastUsed: String? = null,
    val writes: Boolean = true,
    val changes: List<ChatGptLinkChange> = emptyList()
) {
    companion object {
        const val STATE = "state"
        const val KEPT_CHANGES = 20
    }
}

/** Something ChatGPT did, for the list on the page. */
@Serializable
data class ChatGptLinkChange(val kind: Kind, val atMillis: Long, val name: String = "", /** Calories, or milliliters of water. */ val amount: Int = 0) {
    @Serializable
    enum class Kind {
        @SerialName("logged") LOGGED,
        @SerialName("updated") UPDATED,
        @SerialName("deleted") DELETED,
        @SerialName("water") WATER
    }
}

/** Kept in the key store, which no backup has, so a new or restored phone starts turned off. */
@Serializable
internal data class ChatGptLinkSaved(
    /** Null while this is off. */
    val record: ChatGptLinkRecord? = null,
    /** Links that were turned off, until the server says their copy is gone. */
    val deleting: List<Deletion> = emptyList()
) {
    @Serializable
    data class Deletion(val link: String, val token: String)
}

/** ChatGPT has already said that the food was saved, so a running fast doesn't stop it. */
internal class ChatGptLinkAppPorts(
    app: VoiceAppPorts,
    private val saveFood: suspend (FoodEntry) -> Boolean
) : VoiceAppPorts by app {
    override suspend fun activeFast() = null
    override suspend fun addFoodEntry(entry: FoodEntry): Boolean = saveFood(entry)
}
