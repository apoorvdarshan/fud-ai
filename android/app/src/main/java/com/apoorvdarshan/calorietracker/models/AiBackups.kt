package com.apoorvdarshan.calorietracker.models

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

// Several AI backups, tried in order. The rules and their examples are in shared/ai-backups.

/**
 * One saved backup. It never holds a key: keys stay per provider in the key store.
 *
 * @param provider an [AIProvider] name, or the name of a provider this version doesn't know.
 * @param server empty for the provider's own address.
 */
data class AiBackup(val provider: String, val model: String, val server: String = "") {
    val knownProvider: AIProvider? get() = AIProvider.entries.firstOrNull { it.name == provider }
}

/** The saved list of backups. */
object AiBackupList {
    /** Null when no list was saved yet. */
    fun decode(text: String?): List<AiBackup>? {
        if (text == null) return null
        val rows = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonArray ?: return emptyList()
        return rows.mapNotNull { row ->
            fun field(name: String) = ((row as? JsonObject)?.get(name) as? JsonPrimitive)?.contentOrNull.orEmpty()
            AiBackup(field("provider"), field("model"), field("server")).takeIf { it.provider.isNotEmpty() }
        }
    }

    fun encode(list: List<AiBackup>): String = buildJsonArray {
        list.forEach { backup ->
            add(buildJsonObject {
                put("model", backup.model)
                put("provider", backup.provider)
                if (backup.server.isNotEmpty()) put("server", backup.server)
            })
        }
    }.toString()

    /** The single backup of older versions as a list. One that was turned off doesn't come back. */
    fun moved(on: Boolean, provider: String?, model: String?, server: String?, sharedServer: String?): List<AiBackup> =
        if (!on) emptyList()
        else listOf(AiBackup(provider ?: AIProvider.GEMINI.name, model.orEmpty(), server ?: sharedServer.orEmpty()))

    /** Changes or removes (null) entries, then drops what repeats an earlier one. */
    fun cleaned(list: List<AiBackup>, change: (AiBackup) -> AiBackup?): List<AiBackup> = list.mapNotNull(change).distinct()

    /** Replaces the entries the app shows, leaving those of unknown providers where they were. */
    fun replacingShown(list: List<AiBackup>, shown: List<AiBackup>, isUnknown: (AiBackup) -> Boolean): List<AiBackup> {
        val result = shown.toMutableList()
        list.forEachIndexed { index, backup -> if (isUnknown(backup)) result.add(minOf(index, result.size), backup) }
        return result
    }
}

/** Which models a request tries, in order. */
object AiBackupPlan {
    enum class Skip { UNKNOWN_PROVIDER, SAME_AS_PRIMARY, REPEATED, NO_SERVER, NO_KEY, NOT_ON_THIS_PHONE, TOO_MANY_PHOTOS }

    /**
     * A model with everything the choice depends on.
     *
     * @param server the address it really uses.
     * @param photoLimit photos one request may have; null for no limit of its own.
     */
    data class Candidate(
        val provider: String,
        val model: String,
        val server: String,
        val isKnown: Boolean = true,
        val hasKey: Boolean = true,
        val runsHere: Boolean = true,
        val needsServer: Boolean = true,
        val photoLimit: Int? = null
    ) {
        fun isSame(other: Candidate) =
            provider == other.provider && model == other.model && plainServer(server) == plainServer(other.server)

        fun takes(photos: Int) = photoLimit == null || photos <= photoLimit
    }

    fun plainServer(server: String): String = server.trim().trim('/')

    /** Why each backup is passed over, or null when it is used. */
    fun skips(primary: Candidate, backups: List<Candidate>, photos: Int): List<Skip?> = backups.mapIndexed { index, backup ->
        when {
            !backup.isKnown -> Skip.UNKNOWN_PROVIDER
            backup.isSame(primary) -> Skip.SAME_AS_PRIMARY
            backups.take(index).any(backup::isSame) -> Skip.REPEATED
            backup.needsServer && plainServer(backup.server).isEmpty() -> Skip.NO_SERVER
            !backup.hasKey -> Skip.NO_KEY
            !backup.runsHere -> Skip.NOT_ON_THIS_PHONE
            !backup.takes(photos) -> Skip.TOO_MANY_PHOTOS
            else -> null
        }
    }

    /** What to try: 0 is the primary, 1 the first backup. */
    fun tries(primary: Candidate, backups: List<Candidate>, photos: Int): List<Int> {
        val skips = skips(primary, backups, photos)
        return listOf(0).filter { primary.takes(photos) } + skips.indices.filter { skips[it] == null }.map { it + 1 }
    }

    /** The most photos the camera and picker offer. [backups] are the limits of the usable ones. */
    fun photoLimit(primary: Int?, backups: List<Int?>): Int {
        val most = AIProvider.DEFAULT_MEAL_PHOTO_LIMIT
        return minOf(primary ?: most, backups.maxOfOrNull { it ?: most } ?: most)
    }

    /** Marks the requests of a model that has another one left behind it. */
    private object MoreLeft : AbstractCoroutineContextElement(Key), CoroutineContext.Element {
        object Key : CoroutineContext.Key<MoreLeft>
    }

    /** Whether another model is left while [run] waits for the current one. */
    suspend fun moreLeft(): Boolean = currentCoroutineContext()[MoreLeft.Key] != null

    /** Marks a request nobody waits for: one that fails or is cut off isn't sent again. */
    object OneTry : AbstractCoroutineContextElement(Key), CoroutineContext.Element {
        object Key : CoroutineContext.Key<OneTry>
    }

    suspend fun mayRepeat(): Boolean = currentCoroutineContext()[OneTry.Key] == null

    /** How long to wait before asking the same model again, in milliseconds. Null gives up on it. */
    fun retryWait(status: Int, attempt: Int, moreLeft: Boolean, waits: LongArray): Long? = when {
        status !in listOf(429, 503, 529) -> null
        moreLeft -> 1_000L.takeIf { status != 429 && attempt == 0 }
        else -> waits.getOrNull(attempt)
    }

    /** Which of the errors to show when every model failed. A [vague] one says nothing to act on. */
    fun reasonToShow(vague: List<Boolean>, primaryIsOnPhone: Boolean): Int = when {
        primaryIsOnPhone -> 0
        vague.size > 2 -> vague.lastIndexOf(false).takeIf { it >= 0 } ?: vague.lastIndex
        else -> vague.lastIndex
    }

    /** Every model failed; the errors are in the order they were tried. */
    class AllFailed(val errors: List<Throwable>) : Exception(errors.lastOrNull())

    /** Asks one model after the other until one gives a good answer. [attempt] checks the answer too. */
    suspend fun <Model, Answer> run(
        models: List<Model>,
        stops: (Throwable) -> Boolean = { false },
        attempt: suspend (index: Int, model: Model) -> Answer
    ): Answer {
        val errors = mutableListOf<Throwable>()
        models.forEachIndexed { index, model ->
            try {
                return if (index < models.lastIndex) withContext(MoreLeft) { attempt(index, model) } else attempt(index, model)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                currentCoroutineContext().ensureActive()
                if (stops(error)) throw error
                errors += error
            }
        }
        throw AllFailed(errors)
    }
}
