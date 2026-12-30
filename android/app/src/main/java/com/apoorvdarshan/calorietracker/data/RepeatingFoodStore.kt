package com.apoorvdarshan.calorietracker.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.RepeatingFood
import com.apoorvdarshan.calorietracker.models.RepeatingFoodRules
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * Decides, inside the food log's own transaction, which entries to append. It gets the
 * transaction's preferences, to read and save its own key there, and the diary as stored.
 */
internal typealias ScheduledEntriesPlan = (MutablePreferences, List<FoodEntry>) -> List<FoodEntry>

/** The food log as repeating foods need it; [FoodRepository.addScheduledEntries] in the app. */
fun interface RepeatingFoodDiary {
    /**
     * Runs [plan] and appends what it returns, in one transaction, through the same path
     * as any other logged food. Returns what was added: nothing while that path refuses
     * food (an active fast) or the diary cannot be read, and then [plan] saved nothing.
     */
    suspend fun addScheduledEntries(plan: (MutablePreferences, List<FoodEntry>) -> List<FoodEntry>): List<FoodEntry>
}

/** The JSON repeating foods are saved as. One unreadable row loses that row, not the list. */
object RepeatingFoodCodec {
    // Same configuration as PreferencesStore: a key this build does not know is skipped,
    // and an enum value it does not know falls back to the property's default.
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun decode(raw: String?): PersistedListDecode<RepeatingFood> =
        LenientJsonList.decode(json, RepeatingFood.serializer(), raw)

    fun encode(foods: List<RepeatingFood>): String =
        json.encodeToString(ListSerializer(RepeatingFood.serializer()), foods)
}

/**
 * Where repeating foods are kept: their own key, apart from the food log, in the app's
 * preferences. A Drive backup carries every key there that it does not name as excluded,
 * and "Delete all data" clears them all, so both cover this one without a list to update.
 */
class RepeatingFoodStore(
    private val dataStore: DataStore<Preferences>,
    private val corruptArchive: CorruptBlobArchive? = null,
    private val warn: (String) -> Unit = { Log.w(TAG, it) }
) {
    val foods: Flow<List<RepeatingFood>> = dataStore.data
        .map { it[KEY] }
        .distinctUntilChanged()
        .map { RepeatingFoodCodec.decode(it).itemsOrEmpty }
        .flowOn(Dispatchers.Default)

    suspend fun snapshot(): List<RepeatingFood> = read(dataStore.data.first())

    /** Reads, changes and saves the list in one transaction, so concurrent callers cannot overwrite each other. */
    suspend fun update(transform: (List<RepeatingFood>) -> List<RepeatingFood>): List<RepeatingFood> {
        var result = emptyList<RepeatingFood>()
        dataStore.edit { prefs ->
            result = transform(read(prefs))
            write(prefs, result)
        }
        return result
    }

    /** The saved foods as [prefs] holds them. Nothing saved yet, or nothing readable, is an empty list. */
    fun read(prefs: Preferences): List<RepeatingFood> = RepeatingFoodCodec.decode(prefs[KEY]).itemsOrEmpty

    /**
     * Saves [foods] into [prefs], for a caller already inside a transaction. A list equal
     * to the stored one is not written, so a run with nothing to do neither creates the
     * key nor replaces a value this build could not read. A value that was not fully
     * readable is copied aside before it is replaced.
     */
    fun write(prefs: MutablePreferences, foods: List<RepeatingFood>) {
        val stored = RepeatingFoodCodec.decode(prefs[KEY])
        if (stored.itemsOrEmpty == foods) return
        if (stored.needsPreservation) stored.rawOrNull?.let { preserve(prefs, it) }
        prefs[KEY] = RepeatingFoodCodec.encode(foods)
    }

    private fun preserve(prefs: MutablePreferences, raw: String) {
        val file = corruptArchive?.preserveText("$KEY_NAME.json", raw)
        if (file != null) {
            warn("Preserved unreadable '$KEY_NAME' at ${file.absolutePath}")
        } else {
            // Same transaction as the overwrite, so the bytes survive when the file copy fails.
            val backupKey = stringPreferencesKey(CorruptBlobArchive.backupName(KEY_NAME))
            prefs[backupKey] = raw
            warn("Preserved unreadable '$KEY_NAME' under '${backupKey.name}'")
        }
    }

    companion object {
        /**
         * The photo files the repeating foods in [prefs] use, or null when some of the list
         * cannot be read: any photo may then still be in use.
         */
        fun imageFilenames(prefs: Preferences): Set<String>? {
            val stored = RepeatingFoodCodec.decode(prefs[KEY])
            if (stored.needsPreservation) return null
            return stored.itemsOrEmpty.flatMapTo(mutableSetOf()) { it.food.allImageFilenames }
        }

        /** The preferences key the list is saved under, also its name in a Drive backup. */
        const val KEY_NAME = "repeatingFoods"
        private val KEY = stringPreferencesKey(KEY_NAME)
        private const val TAG = "RepeatingFoodStore"
    }
}

/**
 * Creates, changes and removes repeating foods, and logs the entries they are due.
 *
 * [logDue] is safe to call from anywhere, any number of times: the decision is made
 * inside the transaction that saves the entries and the last-logged days together, so
 * two calls at once cannot both log a day.
 */
class RepeatingFoodRepository(
    private val store: RepeatingFoodStore,
    private val diary: RepeatingFoodDiary,
    /** True while a fast is running. Food is refused then, so what came due is logged when it ends. */
    fastActive: Flow<Boolean> = emptyFlow(),
    private val scope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "Repeating food task failed", error)
        }
    ),
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    /** Gets the photo files a repeating food stopped using, to delete those nothing else uses. */
    private val releasePhotos: suspend (Collection<String>) -> Unit = {}
) {
    val foods: Flow<List<RepeatingFood>> = store.foods

    init {
        scope.launch {
            var wasActive = false
            fastActive.collect { active ->
                if (wasActive && !active) logDue()
                wasActive = active
            }
        }
    }

    /**
     * Starts repeating [entry] and logs it if it is already due. Saving a food that already
     * repeats on the same schedule adds no twin: the one that exists stays, with the days it
     * has logged, and takes the food's values as they are now, so a protein figure corrected
     * since then is what later days log.
     */
    suspend fun repeat(entry: FoodEntry, days: Collection<DayOfWeek>, minuteOfDay: Int, mealType: MealType): RepeatingFood {
        val created = RepeatingFoodRules.create(entry, days, minuteOfDay, mealType, now(), zone())
        var saved = created
        var replaced = emptyList<String>()
        store.update { foods ->
            val twin = foods.firstOrNull { it.hasSameSchedule(created) }
            replaced = twin?.food?.allImageFilenames.orEmpty()
            when {
                twin == null -> foods + created
                twin.food.hasSameValues(created.food) -> foods.also { saved = twin }
                else -> {
                    val corrected = twin.copy(food = created.food)
                    saved = corrected
                    foods.map { if (it.id == twin.id) corrected else it }
                }
            }
        }
        releasePhotos(replaced - saved.food.allImageFilenames.toSet())
        logDue()
        return saved
    }

    /** Changes [id]'s days, time and meal. New days or a new time start over, as for a new food. */
    suspend fun reschedule(id: String, days: Collection<DayOfWeek>, minuteOfDay: Int, mealType: MealType) {
        change(id) { RepeatingFoodRules.rescheduled(it, days, minuteOfDay, mealType, now(), zone()) }
        logDue()
    }

    /** Pauses [id], or resumes it without filling in the days it was paused. */
    suspend fun setPaused(id: String, paused: Boolean) {
        change(id) { food ->
            when {
                food.paused == paused -> food
                paused -> RepeatingFoodRules.paused(food)
                else -> RepeatingFoodRules.resumed(food, now(), zone())
            }
        }
        if (!paused) logDue()
    }

    /** Leaves out [id]'s next day still ahead. What is already due is logged first, or after a fast that holds it back. */
    suspend fun skipNext(id: String) {
        logDue()
        change(id) { RepeatingFoodRules.skippingNext(it, now(), zone()) }
    }

    /** Takes back [id]'s waiting skip, and logs that day if its time has already passed. */
    suspend fun undoSkip(id: String) {
        change(id) { RepeatingFoodRules.undoingSkip(it, now(), zone()) }
        logDue()
    }

    /** Removes [id]. The entries it already logged stay in the diary, with their photos. */
    suspend fun stop(id: String) {
        var photos = emptyList<String>()
        store.update { foods ->
            val (stopped, kept) = foods.partition { it.id == id }
            photos = stopped.flatMap { it.food.allImageFilenames }
            kept
        }
        releasePhotos(photos)
    }

    /**
     * Logs every entry that is due and returns what was added. Does nothing, and saves
     * nothing, while a fast is active or the diary cannot be read; the days are still
     * due the next time.
     */
    suspend fun logDue(): List<FoodEntry> {
        val at = now()
        val timeZone = zone()
        // Most launches have nothing to log. Decide that from a plain read, without a write
        // transaction; when something is due, the transaction below decides again from what
        // is stored at that moment.
        val current = store.snapshot()
        if (RepeatingFoodRules.logDue(current, emptySet(), at, timeZone).foods == current) return emptyList()
        return diary.addScheduledEntries { prefs, entries ->
            val due = RepeatingFoodRules.logDue(store.read(prefs), entries.mapTo(HashSet()) { it.id }, at, timeZone)
            store.write(prefs, due.foods)
            due.entries
        }
    }

    /** Runs [action] where it outlives the sheet or dialog that asked for it. */
    fun launch(action: suspend RepeatingFoodRepository.() -> Unit): Job = scope.launch { action() }

    /** [logDue] for a caller that does not wait, such as the app becoming active. */
    fun logDueInBackground(): Job = launch { logDue() }

    private suspend fun change(id: String, transform: (RepeatingFood) -> RepeatingFood) {
        store.update { foods -> foods.map { if (it.id == id) transform(it) else it } }
    }

    /** The same food, told apart by name and calories as favorites are, on the same days at the same time and meal. */
    private fun RepeatingFood.hasSameSchedule(other: RepeatingFood): Boolean =
        food.favoriteKey == other.food.favoriteKey && scheduledDays == other.scheduledDays &&
            minuteOfDay == other.minuteOfDay && mealType == other.mealType

    /** Whether two copies of a food hold the same values. A copy's own id and timestamp are not used. */
    private fun FoodEntry.hasSameValues(other: FoodEntry): Boolean = copy(id = other.id, timestamp = other.timestamp) == other

    companion object {
        private const val TAG = "RepeatingFoods"

        /** The app's repeating foods: saved in its preferences and logged through [foods]. */
        fun create(context: Context, prefs: PreferencesStore, foods: FoodRepository) = RepeatingFoodRepository(
            store = RepeatingFoodStore(
                context.fudaiDataStore,
                CorruptBlobArchive(File(context.filesDir, CorruptBlobArchive.DIRECTORY_NAME))
            ),
            diary = RepeatingFoodDiary { plan -> foods.addScheduledEntries(plan) },
            fastActive = prefs.fastingSessions.map { sessions -> sessions.any { it.isActive } },
            releasePhotos = foods::deleteUnusedPhotos
        )
    }
}