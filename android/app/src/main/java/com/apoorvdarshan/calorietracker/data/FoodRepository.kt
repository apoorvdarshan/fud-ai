package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.CombinedMeal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.combineFoodEntries
import com.apoorvdarshan.calorietracker.services.ReviewPrompter
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.withAutomaticEmoji
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.services.health.HealthConnectManager
import com.apoorvdarshan.calorietracker.services.health.NutritionWriteGate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.roundToInt

/**
 * CRUD + reactive reads for food entries. Port of iOS FoodStore.
 * Backed by [PreferencesStore] (entries + favorites serialized as JSON).
 */
class FoodRepository(
    private val prefs: PreferencesStore,
    private val health: HealthConnectManager? = null,
    private val imageStore: FoodImageStore? = null,
    /** Sends something when the local day changes, so planned food starts counting then. */
    dayChanges: Flow<Any?> = flowOf(Unit)
) {
    /** Only food someone just logged or a repeating food added: not a combined meal, a restore or an import. */
    var onFoodLogged: ((FoodEntry) -> Unit)? = null

    /** Everything stored, with the food planned for later days (#840): the diary, photos, backup, editing. */
    val entries: Flow<List<FoodEntry>> = prefs.foodEntries

    /**
     * The food of today and earlier days. Everything that adds up, averages or reports what was
     * eaten reads this instead of [entries]; planned food joins it when its day comes.
     */
    val loggedEntries: Flow<List<FoodEntry>> = loggedFoodEntries(entries, dayChanges)

    /**
     * Favorites are now stored as an ordered list of [FoodEntry] copies (not
     * a Set of keys), mirroring iOS `FoodStore.favorites`. The list owns its
     * own copies so a favorite survives deletion of the original log entry
     * and the user-defined order persists across restarts.
     *
     * Reads also trigger a one-time migration from the legacy `favoriteKeys`
     * Set if the new list is empty but the old set has entries — done via a
     * suspend [migratedFavorites] helper that the Saved Meals UI calls
     * directly when the sheet opens.
     */
    val favorites: Flow<List<FoodEntry>> = prefs.favoriteFoodEntries

    /** Run the migration once and return the (possibly newly-seeded) list. */
    suspend fun migratedFavorites(): List<FoodEntry> {
        ensureFavoritesMigrated()
        return prefs.favoriteFoodEntries.first()
    }

    /**
     * Derived from [favorites] so existing call sites that read favoriteKeys
     * (Home list heart icon, Saved Meals heart icon, etc.) keep working
     * without change.
     */
    val favoriteKeys: Flow<Set<String>> = prefs.favoriteFoodEntries.map { list ->
        list.map { it.favoriteKey }.toSet()
    }

    fun entriesForDate(date: LocalDate): Flow<List<FoodEntry>> = entries.map { list ->
        list.filter { it.timestamp.atZone(ZoneId.systemDefault()).toLocalDate() == date }
            .sortedByDescending { it.timestamp }
    }

    fun entriesByMealForDate(date: LocalDate): Flow<List<Pair<MealType, List<FoodEntry>>>> =
        entriesForDate(date).map { dayEntries ->
            MealType.values().mapNotNull { meal ->
                val mealEntries = dayEntries.filter { it.mealType == meal }
                if (mealEntries.isEmpty()) null else meal to mealEntries
            }
        }

    /** A running fast only stops food eaten now, not a meal planned for a later day. */
    suspend fun addEntry(entry: FoodEntry, duringFast: Boolean = FoodPlanning.isPlanned(entry)): Boolean {
        if (!prefs.appendFoodEntry(entry, duringFast)) return false
        // Don't hold Log on Health Connect: a stalled binder call froze the Review Food sheet.
        healthRetry.syncInBackground(entry, isUpdate = false)
        onFoodLogged?.invoke(entry)
        // One-time organic review moment: the first successful food log (iOS parity).
        if (!prefs.reviewPromptedAfterFirstLog.first()) {
            prefs.setReviewPromptedAfterFirstLog(true)
            ReviewPrompter.requestReview.value = true
        }
        return true
    }

    /**
     * Adds the entries repeating foods are due (#805) the way [addEntry] adds one: refused
     * during an active fast, then synced to Health Connect in the background. [plan] runs
     * inside the diary's transaction, so the last-logged days it saves there and the
     * entries it returns are stored together. It is not a first log, so no review prompt.
     */
    internal suspend fun addScheduledEntries(plan: ScheduledEntriesPlan): List<FoodEntry> {
        // The fast is checked inside the diary's transaction, so one that starts meanwhile still refuses them.
        val added = prefs.appendFoodEntriesWith(plan)
        added.forEach { healthRetry.syncInBackground(it, isUpdate = false) }
        added.forEach { onFoodLogged?.invoke(it) }
        return added
    }

    /**
     * Fills in the emoji of a food that was just logged. Nothing else about it changes, so this
     * is not an edit: Health Connect isn't written again.
     */
    suspend fun setAutomaticEmoji(emoji: String, entry: FoodEntry) {
        prefs.updateFoodEntries { it.withAutomaticEmoji(emoji, entry) }
    }

    suspend fun updateEntry(entry: FoodEntry) {
        // Legacy favorites must keep their original photos before the diary copy changes.
        ensureFavoritesMigrated()
        var previous: FoodEntry? = null
        prefs.updateFoodEntries { current ->
            val index = current.indexOfFirst { it.id == entry.id }
            if (index < 0) return@updateFoodEntries current
            previous = current[index]
            current.toMutableList().also { it[index] = entry }
        }
        val removedImages = (previous ?: return).allImageFilenames.toSet() - entry.allImageFilenames.toSet()
        deleteUnusedPhotos(removedImages)
        if (shouldSyncHealth()) {
            healthRetry.sync(entry, isUpdate = true)
        } else {
            // Sync off: still clean up the stale HC record for this entry (iOS
            // parity, best-effort) so the restore path can't resurrect the
            // pre-edit version later. The queue key goes first, matching deleteEntry,
            // so an in-flight retry cannot rewrite the record after the deliberate
            // delete.
            healthRetry.forget(entry.id)
            health?.deleteNutrition(entry.id)
        }
    }

    suspend fun deleteEntry(entryId: UUID) {
        ensureFavoritesMigrated()
        // Drop the queue entry under the same mutex retry/sync uses, before the local
        // row disappears, so an in-flight retry cannot recreate Health Connect data.
        healthRetry.forget(entryId)
        prefs.updateFoodEntries { current -> current.filter { it.id != entryId } }
        pruneOrphanedImages()
        // Delete even when sync is off (iOS parity, best-effort) — a surviving
        // fudai-tagged record would resurrect through restoreFromHealthConnect.
        health?.deleteNutrition(entryId)
    }

    /**
     * Merge selected diary foods into one combined meal entry and remove the
     * originals so macros are not double-counted.
     */
    suspend fun combineIntoMeal(
        entryIds: Collection<UUID>,
        name: (List<FoodEntry>) -> String = { CombinedMeal.combinedName(it) }
    ): FoodEntry? {
        ensureFavoritesMigrated()
        val idSet = entryIds.toSet()
        if (idSet.size < 2) return null
        var selected: List<FoodEntry> = emptyList()
        var combined: FoodEntry? = null
        val planned = prefs.foodEntries.first().filter { it.id in idSet }.all { FoodPlanning.isPlanned(it) }
        prefs.mergeFoodEntriesUnlessFasting(duringFast = planned) { current ->
            selected = current.filter { it.id in idSet }
            if (selected.size < 2) return@mergeFoodEntriesUnlessFasting null
            val merged = combineFoodEntries(selected, name(selected))
            combined = merged
            current.filter { it.id !in idSet } + merged
        }
        val result = combined ?: return null
        pruneOrphanedImages()
        // The source rows are gone locally, so drop their queue keys under the retry
        // mutex before their Health Connect records go: an in-flight pass cannot then
        // recreate them. The merged meal goes through the queue like every other write.
        // Calling `health` directly meant an unreachable service lost the merge with
        // nothing queued to retry it.
        healthRetry.forgetAll(selected.map { it.id })
        selected.forEach { health?.deleteNutrition(it.id) }
        if (shouldSyncHealth()) {
            healthRetry.sync(result, isUpdate = false)
        }
        return result
    }

    suspend fun replaceAll(entries: List<FoodEntry>) {
        ensureFavoritesMigrated()
        prefs.setFoodEntries(entries)
        pruneOrphanedImages()
    }

    /** Apply a validated diary import in one local write and keep Health Connect in sync. */
    suspend fun replaceFromImport(entries: List<FoodEntry>) {
        ensureFavoritesMigrated()
        var previous: List<FoodEntry> = emptyList()
        prefs.updateFoodEntries { current ->
            previous = current
            entries
        }
        val previousById = previous.associateBy { it.id }
        val importedIds = entries.mapTo(mutableSetOf()) { it.id }
        val removedIds = previous.map { it.id }.filterNot { it in importedIds }
        val changed = entries.filter { previousById[it.id] != it }

        pruneOrphanedImages()

        if (shouldSyncHealth()) {
            removedIds.forEach { health?.deleteNutrition(it) }
            healthRetry.forgetAll(removedIds)
            healthRetry.syncAll(changed, isUpdate = true)
        } else {
            // Prevent stale records written by an earlier sync-enabled session
            // from restoring pre-import values later. Forgetting under the retry mutex
            // first waits out an in-flight background write, so it cannot land after
            // the delete with pre-import values.
            val staleIds = removedIds + changed.map { it.id }.filter { it in previousById }
            healthRetry.forgetAll(staleIds)
            removedIds.forEach { health?.deleteNutrition(it) }
            changed.filter { it.id in previousById }.forEach { health?.deleteNutrition(it.id) }
        }
    }

    suspend fun clear() {
        ensureFavoritesMigrated()
        prefs.setFoodEntries(emptyList())
        pruneOrphanedImages()
    }

    internal suspend fun deletePreviewedFood(preview: List<FoodEntry>, alsoHealth: Boolean): Boolean {
        ensureFavoritesMigrated()
        // Hold the retry mutex across the whole deletion: a background write that
        // saw the rows vanish before the queue was cleared would delete their
        // Health records even when alsoHealth is false.
        return healthRetry.excludingBackgroundWrites {
            val removed = prefs.removePreviewedFood(preview)
            healthRetry.forgetAllLocked(removed)
            var healthSucceeded = true
            if (alsoHealth) {
                removed.forEach { if (health?.deleteNutrition(it) != true) healthSucceeded = false }
            }
            pruneOrphanedImages()
            healthSucceeded
        }
    }

    /**
     * Runs the deletion outside any UI scope. The dialog's scope dies on rotation,
     * which used to cancel Health deletions after the local rows were already gone.
     * [onFinished] always runs on the main thread.
     */
    fun deletePreviewedFoodSurvivingUi(
        preview: List<FoodEntry>,
        alsoHealth: Boolean,
        onFinished: (localOk: Boolean, healthOk: Boolean) -> Unit
    ) {
        deletionScope.launch {
            var localOk = true
            var healthOk = true
            try {
                healthOk = deletePreviewedFood(preview, alsoHealth)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The diary write itself failed; entries may still be there.
                localOk = false
            }
            withContext(Dispatchers.Main) { onFinished(localOk, healthOk) }
        }
    }

    private val deletionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // -- Favorites --------------------------------------------------------

    suspend fun isFavorite(entry: FoodEntry): Boolean {
        return prefs.favoriteFoodEntries.first().any { it.favoriteKey == entry.favoriteKey }
    }

    /**
     * Toggle favorite status by favoriteKey. Mirrors iOS
     * FoodStore.toggleFavorite — if a favorite with the same favoriteKey
     * exists, remove it; otherwise append a *copy* of [entry] to the list.
     * The legacy `favoriteKeys` Set is also kept in sync for any older code
     * paths still reading it directly.
     */
    suspend fun toggleFavorite(entry: FoodEntry) {
        ensureFavoritesMigrated()
        val current = prefs.updateFavoriteFoodEntries { stored ->
            val list = stored.toMutableList()
            val idx = list.indexOfFirst { it.favoriteKey == entry.favoriteKey }
            if (idx >= 0) {
                list.removeAt(idx)
            } else {
                // Drop any other entry with the same id (defensive — should not
                // normally happen since we matched by favoriteKey above).
                list.removeAll { it.id == entry.id }
                list.add(entry)
            }
            list
        }
        prefs.setFavoriteKeys(current.map { it.favoriteKey }.toSet())
        pruneOrphanedImages()
    }

    /**
     * Reorder a favorite from index [from] to index [to]. Mirrors iOS
     * FoodStore.moveFavorite using SwiftUI's `Array.move(fromOffsets:toOffset:)`
     * semantics — [to] is the *destination* index in the post-removal list.
     */
    suspend fun moveFavorite(from: Int, to: Int) {
        ensureFavoritesMigrated()
        prefs.updateFavoriteFoodEntries { stored ->
            val list = stored.toMutableList()
            if (from !in list.indices) return@updateFavoriteFoodEntries stored
            val item = list.removeAt(from)
            val safeTo = to.coerceIn(0, list.size)
            list.add(safeTo, item)
            list
        }
    }

    /**
     * One-time migration: if the new ordered favoriteFoodEntries list is
     * empty but the legacy favoriteKeys Set has entries, reconstruct the
     * ordered list from current food log entries (best-effort — no preserved
     * order since the old format never tracked one).
     */
    private suspend fun ensureFavoritesMigrated() {
        val ordered = prefs.favoriteFoodEntries.first()
        if (ordered.isNotEmpty()) return
        val legacy = prefs.favoriteKeys.first()
        if (legacy.isEmpty()) return
        val all = prefs.foodEntries.first()
        val seeded = legacy.mapNotNull { key -> all.firstOrNull { it.favoriteKey == key } }
        if (seeded.isNotEmpty()) prefs.setFavoriteFoodEntries(seeded)
    }

    /**
     * Deferred retry for nutrition writes Health Connect never confirmed. The adapter keeps
     * [HealthConnectManager] out of the retry's own type signature, matching how
     * [WorkoutHealthSync] is supplied to [WorkoutRepository].
     */
    private val healthRetry = NutritionHealthRetry(
        prefs,
        health?.let { manager ->
            object : NutritionHealthSync {
                override suspend fun writeGate() = manager.nutritionWriteGate()
                override suspend fun write(entry: FoodEntry) = manager.writeNutrition(entry)
                override suspend fun update(entry: FoodEntry) = manager.updateNutrition(entry)
                override suspend fun delete(entryId: UUID) = manager.deleteNutrition(entryId)
            }
        }
    )

    /**
     * Re-attempt writes that were never confirmed, and write planned food whose time has come.
     * Called from the app-foreground sync, on a day change and from the widget's background refresh.
     */
    suspend fun retryPendingHealthWrites() = healthRetry.retryPending()

    /**
     * Whether the user has Health Connect sync switched on. Deliberately does not ask
     * whether the nutrition-write permission is granted: that question is answered inside
     * [NutritionHealthRetry] via [NutritionWriteGate], because a permission probe that
     * fails must not be read as "no permission". Doing so here silently discarded writes.
     */
    private suspend fun shouldSyncHealth(): Boolean {
        if (health == null) return false
        return prefs.healthConnectEnabled.first()
    }

    /**
     * Deletes the files among [filenames] nothing uses any more, preserving saved meals,
     * other log entries, repeating foods and the recoverable analysis draft. A decode
     * failure skips cleanup instead of treating unreadable owners as absent.
     */
    suspend fun deleteUnusedPhotos(filenames: Collection<String>) {
        val store = imageStore ?: return
        if (filenames.isEmpty()) return
        ensureFavoritesMigrated()
        val referenced = prefs.foodImageReferenceFilenames() ?: return
        filenames.filterNot { it in referenced }.forEach(store::delete)
    }

    /**
     * Repairs image files orphaned by older Android builds. Food-log entries, saved
     * meals, repeating foods and a recoverable in-progress analysis draft are all owners;
     * only filenames absent from every owner are removed, and none written since
     * [storedBefore], whose meal may not be saved yet.
     */
    suspend fun pruneOrphanedImages(storedBefore: Long = Long.MAX_VALUE) {
        val store = imageStore ?: return
        // Read before the references: a Drive restore that replaces the photos
        // meanwhile makes this prune skip instead of deleting restored files.
        val generation = store.restoreGeneration()
        // Preserve legacy saved meals before deciding which files are unused.
        ensureFavoritesMigrated()
        val referenced = prefs.foodImageReferenceFilenames() ?: return
        store.pruneUnreferenced(referenced, generation, storedBefore)
    }

    // -- Restore from Health Connect --------------------------------------

    /**
     * Rebuilds the food log from the NutritionRecords Fud AI itself wrote to
     * Health Connect — the restore path after a reinstall or new phone, where
     * Health Connect data survives but app storage doesn't. Only records
     * carrying our fudai_(uuid) clientRecordId are considered; the original
     * entry UUID is recovered from the tag so future edits and deletes still
     * target the matching HC record. Ids already in the log and nameless
     * records are skipped, and nothing is written back to Health Connect.
     * Photos, emojis, notes and serving units aren't in HC and don't return.
     */
    suspend fun restoreFromHealthConnect(external: List<com.apoorvdarshan.calorietracker.services.health.ExternalNutrition>) {
        val manager = health ?: return
        // Locally deleted meals must not come back from their retained Health copies.
        val excluded = prefs.locallyDeletedFoodIds.first()
            .mapTo(mutableSetOf()) { java.util.UUID.fromString(it) }
        prefs.updateFoodEntries { current ->
            val existingIds = current.map { it.id }.toMutableSet()
            val restored = external.mapNotNull { record ->
                val id = manager.ownRecordId(record.clientRecordId) ?: return@mapNotNull null
                if (id in excluded) return@mapNotNull null
                val name = record.name?.trim().orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                // `add` also dedupes ids repeated within the Health Connect batch.
                if (!existingIds.add(id)) return@mapNotNull null
                FoodEntry(
                    id = id,
                    name = name,
                    calories = (record.calories ?: 0.0).roundToInt(),
                    protein = record.protein ?: 0.0,
                    carbs = record.carbs ?: 0.0,
                    fat = record.fat ?: 0.0,
                    timestamp = record.time,
                    source = FoodSource.MANUAL,
                    mealType = record.mealType,
                    sugar = record.sugar,
                    fiber = record.fiber,
                    saturatedFat = record.saturatedFat,
                    monounsaturatedFat = record.monounsaturatedFat,
                    polyunsaturatedFat = record.polyunsaturatedFat,
                    cholesterol = record.cholesterol,
                    caffeine = record.caffeine,
                    sodium = record.sodium,
                    potassium = record.potassium,
                    transFat = record.transFat,
                    calcium = record.calcium,
                    iron = record.iron,
                    magnesium = record.magnesium,
                    zinc = record.zinc,
                    vitaminA = record.vitaminA,
                    vitaminC = record.vitaminC,
                    vitaminD = record.vitaminD,
                    vitaminB12 = record.vitaminB12,
                    vitaminE = record.vitaminE,
                    vitaminK = record.vitaminK,
                    folate = record.folate,
                    supplementalNutrients = record.supplementalNutrients,
                    // Health Connect NutritionRecord exposes nutrient totals but
                    // no food-mass/custom-metadata field. Preserve that truth as
                    // one logged serving instead of fabricating 100 grams.
                    selectedServingUnit = "serving",
                    selectedServingQuantity = 1.0
                )
            }
            if (restored.isEmpty()) current else (current + restored).sortedBy { it.timestamp }
        }
    }

    // -- Recents / Frequent ---------------------------------------------

    /** What was eaten lately; planned food is not in it. */
    suspend fun recent(days: Int = 30, now: Instant = Instant.now()): List<FoodEntry> =
        recentFoods(prefs.foodEntries.first(), days, now, ZoneId.systemDefault())

    suspend fun frequent(days: Int = 90, now: Instant = Instant.now()): List<FrequentFoodGroup> =
        frequentFoods(prefs.foodEntries.first(), days, now, ZoneId.systemDefault())
}

internal fun recentFoods(entries: List<FoodEntry>, days: Int, now: Instant, zone: ZoneId): List<FoodEntry> {
    val cutoff = now.minus(days.toLong(), ChronoUnit.DAYS)
    return FoodPlanning.loggedEntries(entries, now, zone)
        .filter { !it.timestamp.isBefore(cutoff) }
        .sortedByDescending { it.timestamp }
}

internal fun frequentFoods(entries: List<FoodEntry>, days: Int, now: Instant, zone: ZoneId): List<FrequentFoodGroup> {
    val aggregates = mutableMapOf<String, Pair<Int, FoodEntry>>()
    for (entry in recentFoods(entries, days, now, zone)) {
        // Newest first, so the first of each food is its template.
        val (count, template) = aggregates[entry.favoriteKey] ?: (0 to entry)
        aggregates[entry.favoriteKey] = (count + 1) to template
    }
    return aggregates.map { (_, pair) ->
        FrequentFoodGroup(template = pair.second, count = pair.first)
    }.sortedWith(
        compareByDescending<FrequentFoodGroup> { it.count }.thenBy { it.name.lowercase() }
    )
}

data class FrequentFoodGroup(
    val template: FoodEntry,
    val count: Int
) {
    val id: String = template.favoriteKey
    val name: String = template.name
    val calories: Int = template.calories
}

// Helper — converts Instant -> start-of-day in system zone.
@Suppress("unused")
internal fun Instant.toLocalDate(): LocalDate =
    this.atZone(ZoneId.systemDefault()).toLocalDate()
