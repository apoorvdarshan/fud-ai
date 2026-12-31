package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.CardioDistance
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.importedWorkoutTypeLabel
import com.apoorvdarshan.calorietracker.services.coros.CorosWorkout
import com.apoorvdarshan.calorietracker.services.health.HealthExerciseSession
import com.apoorvdarshan.calorietracker.services.health.SessionCalorieLookup
import com.apoorvdarshan.calorietracker.services.health.SessionDistanceLookup
import com.apoorvdarshan.calorietracker.services.health.calorieWindowOrder
import com.apoorvdarshan.calorietracker.services.health.calorieWindowStarts
import com.apoorvdarshan.calorietracker.services.health.isSameWorkout
import com.apoorvdarshan.calorietracker.services.health.withoutDuplicateSessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Health Connect side of the workout import: HealthConnectManager in the app, a fake in tests. */
interface ExerciseSessionSource {
    /** Whether exercise sessions may be read; null when the permission probe failed. */
    suspend fun exerciseReadGranted(): Boolean?

    /** Whether Active Calories Burned may be read for session calories. */
    suspend fun activeCaloriesReadable(): Boolean

    /** Other apps' sessions in [from, to), Fud AI's own left out; null when a read failed. */
    suspend fun readSessions(from: Instant, to: Instant): List<HealthExerciseSession>?

    /** Active calories over [from, session end); [from] is the session start or later. */
    suspend fun activeCalories(session: HealthExerciseSession, from: Instant): SessionCalorieLookup

    /** Whether the distance of those workouts may be read; null when the permission probe failed. */
    suspend fun distanceReadable(): Boolean?

    /** The distance the recording app wrote during [session]. */
    suspend fun distance(session: HealthExerciseSession): SessionDistanceLookup

    /** The recording app's name on this phone, if Android can resolve it. */
    fun appLabel(packageName: String): String?
}

/** Persistence for imported sessions (DataStore in the app). */
interface ImportedHealthWorkoutStore {
    val importedHealthWorkouts: Flow<List<ImportedHealthWorkout>>

    /** Unconditional; removes imports. */
    suspend fun updateImportedHealthWorkouts(
        transform: (List<ImportedHealthWorkout>) -> List<ImportedHealthWorkout>
    )

    /**
     * Applies [transform] only while Fud AI's Health Connect sync is on, checked in the same
     * transaction as the write, and returns whether it ran. Delete All Data wipes that setting
     * with everything else, so an import already reading Health Connect when the user deletes
     * everything cannot write its sessions back afterwards.
     */
    suspend fun updateImportedHealthWorkoutsIfSyncEnabled(
        transform: (List<ImportedHealthWorkout>) -> List<ImportedHealthWorkout>
    ): Boolean
}

/** What one [ImportedHealthWorkoutRepository.synchronize] call did. */
enum class HealthWorkoutImportResult {
    /** The permission probe or session read failed, or Health Connect sync was turned off
     *  (or all data deleted) mid-import; stored sessions were left untouched. */
    SKIPPED,
    /** Exercise access is not granted; any imported copies were removed. */
    PERMISSION_DENIED,
    SYNCED
}

/**
 * Read-only copies of exercise sessions other apps (Garmin Connect, Coros, Strava, Samsung
 * Health, Fitbit, …) shared with Health Connect, shown in the Workouts diary and on Progress.
 * Port of iOS ImportedHealthWorkoutStore + HealthKitManager's workout import: rows are keyed
 * by Health Connect record id (one row per workout when several apps recorded it), refreshed
 * over a rolling [LOOKBACK_DAYS] window, never written back, and never fed into Fud AI's
 * calculated burns or Energy Burn goals.
 */
class ImportedHealthWorkoutRepository(
    private val store: ImportedHealthWorkoutStore,
    private val source: ExerciseSessionSource,
    /** Workouts from a COROS account, which join the others in [workouts] and nowhere else. */
    private val corosWorkouts: Flow<List<CorosWorkout>> = flowOf(emptyList()),
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault
) {
    private val mutex = Mutex()

    /** Everything imported, from Health Connect and COROS, one row per workout. Newest first. */
    val workouts: Flow<List<ImportedHealthWorkout>> = combine(store.importedHealthWorkouts, corosWorkouts) { health, coros ->
        withCorosWorkouts(health, coros, zone()).sortedWith(newestFirst)
    }.flowOn(Dispatchers.Default)

    /**
     * Removes the imported copies once a successful permission probe shows Exercise access is
     * gone, and never imports. It needs no other Health Connect permission and ignores Fud AI's
     * Health Connect toggle, so the foreground sync runs it ahead of those guards: revoking every
     * Fud AI permission, or Exercise while the toggle is off, skips [synchronize] but must still
     * remove them. A failed probe keeps them; with nothing imported it does not probe at all.
     * Returns whether copies were removed.
     */
    suspend fun removeIfAccessRevoked(): Boolean = mutex.withLock {
        if (store.importedHealthWorkouts.first().isEmpty()) return@withLock false
        if (source.exerciseReadGranted() != false) return@withLock false
        clearImports()
        true
    }

    suspend fun synchronize(): HealthWorkoutImportResult = mutex.withLock {
        val granted = source.exerciseReadGranted() ?: return@withLock HealthWorkoutImportResult.SKIPPED
        if (!granted) {
            // Access was declined or revoked: drop the copies made while it was granted.
            clearImports()
            return@withLock HealthWorkoutImportResult.PERMISSION_DENIED
        }

        val end = now()
        val queryStart = end.minus(Duration.ofDays(LOOKBACK_DAYS))
        val read = source.readSessions(queryStart, end) ?: return@withLock HealthWorkoutImportResult.SKIPPED
        val previous = store.importedHealthWorkouts.first().associateBy { it.id }
        // One row per workout, even when two apps recorded it (Garmin Connect and Strava).
        val sessions = withoutDuplicateSessions(read, previous.keys)
        // Sessions that still overlap split the shared time, so no calories count twice.
        val windowStarts = calorieWindowStarts(sessions)
        val nowMs = end.toEpochMilli()

        // Least recently checked first (never-checked sessions first, newest first among
        // them), so sessions beyond one sync's budget, or behind ones whose lookups keep
        // failing, still get their turn on a later sync.
        val lookUp: Set<String> = if (source.activeCaloriesReadable()) {
            sessions
                .filter { session ->
                    val from = windowStarts.getValue(session.recordId)
                    from.isBefore(session.endTime) &&
                        needsCalorieLookup(previous[session.recordId], session, from, end)
                }
                .sortedWith(
                    compareBy<HealthExerciseSession> {
                        previous[it.recordId]?.caloriesCheckedAtEpochMs ?: Long.MIN_VALUE
                    }.thenByDescending { it.startTime }.thenBy { it.recordId }
                )
                .take(MAX_CALORIE_LOOKUPS_PER_SYNC)
                .mapTo(HashSet()) { it.recordId }
        } else {
            emptySet()
        }

        val fresh = HashMap<String, CalorieCheck>()
        val failed = HashSet<String>()
        for (session in sessions) {
            if (session.recordId !in lookUp) continue
            val from = windowStarts.getValue(session.recordId)
            when (val lookup = source.activeCalories(session, from)) {
                is SessionCalorieLookup.Resolved -> fresh[session.recordId] =
                    CalorieCheck(lookup.activeCalories, session.lastModified.toEpochMilli(), from.toEpochMilli(), nowMs)
                SessionCalorieLookup.Failed -> failed += session.recordId
            }
        }

        // What each row shows, earliest first. A shown value covers its window from
        // windowStartMs to the session's end; no two shown windows may overlap, so a value
        // left over from a wider window waits for its lookup instead of counting shared time
        // twice, and time counts as covered by an earlier session only once that session
        // shows a value for it.
        val checks = HashMap<String, CalorieCheck>()
        var shownUntil: Instant? = null
        for (session in sessions.sortedWith(calorieWindowOrder)) {
            val id = session.recordId
            val stored = previous[id]
            val kept = CalorieCheck(
                calories = stored?.activeCalories,
                checkedForModifiedMs = stored?.caloriesCheckedForModifiedMs,
                windowStartMs = stored?.caloriesWindowStartMs,
                // A failed lookup retries behind sessions not tried as recently.
                checkedAtMs = if (id in failed) nowMs else stored?.caloriesCheckedAtEpochMs
            )
            val shown = shownUntil
            val check = fresh[id] ?: when {
                // Wholly inside earlier sessions whose shown calories already cover this time.
                !windowStarts.getValue(id).isBefore(session.endTime) &&
                    shown != null && !shown.isBefore(session.endTime) ->
                    CalorieCheck(null, session.lastModified.toEpochMilli(), session.endTime.toEpochMilli(), nowMs)
                kept.windowStartMs != null && (shown == null || kept.windowStartMs >= shown.toEpochMilli()) -> kept
                // Unknown until a lookup resolves its current window.
                else -> CalorieCheck(null, null, null, kept.checkedAtMs)
            }
            checks[id] = check
            if (check.windowStartMs != null && (shown == null || session.endTime.isAfter(shown))) {
                shownUntil = session.endTime
            }
        }

        val distances = distances(sessions, previous, end)

        val labels = mutableMapOf<String, String?>()
        val zoneId = zone()
        val fetched = sessions.mapNotNull { session ->
            val stored = previous[session.recordId]
            val check = checks.getValue(session.recordId)
            val origin = session.originPackage
            val label = if (origin in labels) labels[origin] else source.appLabel(origin).also { labels[origin] = it }
            session.toImportedHealthWorkout(
                zoneId,
                label ?: stored?.sourceName,
                check.calories,
                check.checkedForModifiedMs,
                check.windowStartMs,
                check.checkedAtMs
            )?.let { workout ->
                val distance = distances[session.recordId] ?: return@let workout
                workout.copy(distanceMeters = distance.meters, distanceCheckedForModifiedMs = distance.checkedForModifiedMs)
            }
        }

        val written = store.updateImportedHealthWorkoutsIfSyncEnabled { current ->
            reconcileImportedWorkouts(current, fetched, queryStart)
        }
        if (written) HealthWorkoutImportResult.SYNCED else HealthWorkoutImportResult.SKIPPED
    }

    /**
     * The distance of each session whose sport has one. What an app wrote is read once per version
     * of a session, newest first and at most [MAX_DISTANCE_LOOKUPS_PER_SYNC] at a time, and again
     * only while a recent one still has none. Without a distance record the laps count, as they
     * do without access to distances.
     */
    private suspend fun distances(
        sessions: List<HealthExerciseSession>,
        previous: Map<String, ImportedHealthWorkout>,
        now: Instant
    ): Map<String, DistanceCheck> {
        val measured = sessions.filter { CardioDistance.importedSport(it.exerciseType) != null }
        if (measured.isEmpty()) return emptyMap()
        val readable = source.distanceReadable()
        if (readable == false) return measured.associate { it.recordId to DistanceCheck(CardioDistance.valid(it.lapDistanceMeters), null) }
        val lookUp = if (readable == true) {
            measured.filter { needsDistanceLookup(previous[it.recordId], it, now) }
                .sortedByDescending { it.startTime }
                .take(MAX_DISTANCE_LOOKUPS_PER_SYNC)
                .mapTo(HashSet()) { it.recordId }
        } else {
            emptySet()
        }
        return measured.associate { session ->
            val laps = CardioDistance.valid(session.lapDistanceMeters)
            val found = if (session.recordId in lookUp) source.distance(session) else SessionDistanceLookup.Failed
            val stored = previous[session.recordId]
            session.recordId to when (found) {
                is SessionDistanceLookup.Resolved ->
                    DistanceCheck(CardioDistance.valid(found.meters) ?: laps, session.lastModified.toEpochMilli())
                SessionDistanceLookup.Failed -> DistanceCheck(stored?.distance ?: laps, stored?.distanceCheckedForModifiedMs)
            }
        }
    }

    private data class DistanceCheck(val meters: Double?, val checkedForModifiedMs: Long?)

    private data class CalorieCheck(
        val calories: Int?,
        val checkedForModifiedMs: Long?,
        val windowStartMs: Long?,
        val checkedAtMs: Long?
    )

    /** Caller holds [mutex]. */
    private suspend fun clearImports() {
        if (store.importedHealthWorkouts.first().isNotEmpty()) {
            store.updateImportedHealthWorkouts { emptyList() }
        }
    }

    companion object {
        /** Matches iOS's Apple Health workout import window. */
        const val LOOKBACK_DAYS = 90L

        /** Sessions this recent are re-checked every sync: apps often finish writing a
         *  workout's calories after the session itself. */
        val CALORIE_RECHECK_WINDOW: Duration = Duration.ofDays(2)

        /** Older sessions are re-checked this often: another app can add or correct the
         *  calorie records without touching the session itself. */
        val CALORIE_REFRESH_INTERVAL: Duration = Duration.ofDays(7)

        /** Caps Health Connect aggregate calls per sync; the rest are looked up next time. */
        const val MAX_CALORIE_LOOKUPS_PER_SYNC = 60

        /** The same for distances, which are read once and then kept. */
        const val MAX_DISTANCE_LOOKUPS_PER_SYNC = 40

        private val newestFirst = compareByDescending<ImportedHealthWorkout> { it.startedAt }.thenBy { it.id }
    }
}

/**
 * Whether [session]'s calories over [from, end) must be (re)read rather than reusing [stored]'s:
 * never resolved for this version of the session or this window, recent enough that its app may
 * still be writing them, or not checked within [ImportedHealthWorkoutRepository.CALORIE_REFRESH_INTERVAL].
 */
internal fun needsCalorieLookup(
    stored: ImportedHealthWorkout?,
    session: HealthExerciseSession,
    from: Instant,
    now: Instant
): Boolean {
    if (stored == null) return true
    if (stored.caloriesCheckedForModifiedMs != session.lastModified.toEpochMilli()) return true
    if (stored.caloriesWindowStartMs != from.toEpochMilli()) return true
    if (session.endTime.isAfter(now.minus(ImportedHealthWorkoutRepository.CALORIE_RECHECK_WINDOW))) return true
    val checkedAt = stored.caloriesCheckedAtEpochMs ?: return true
    return now.toEpochMilli() - checkedAt >= ImportedHealthWorkoutRepository.CALORIE_REFRESH_INTERVAL.toMillis()
}

/** Whether [session]'s distance must be read: never read for this version of the session, or not
 *  there yet for one recent enough that its app may still be writing it. */
internal fun needsDistanceLookup(stored: ImportedHealthWorkout?, session: HealthExerciseSession, now: Instant): Boolean =
    stored?.distanceCheckedForModifiedMs != session.lastModified.toEpochMilli() ||
        (stored.distance == null &&
            session.endTime.isAfter(now.minus(ImportedHealthWorkoutRepository.CALORIE_RECHECK_WINDOW)))

/** Maps a Health Connect session to the stored model; null for a session without a positive duration. */
internal fun HealthExerciseSession.toImportedHealthWorkout(
    zone: ZoneId,
    sourceName: String?,
    activeCalories: Int?,
    caloriesCheckedForModifiedMs: Long?,
    caloriesWindowStartMs: Long? = null,
    caloriesCheckedAtEpochMs: Long? = null
): ImportedHealthWorkout? {
    val seconds = Duration.between(startTime, endTime).seconds
    if (seconds <= 0) return null
    return ImportedHealthWorkout(
        id = recordId,
        exerciseType = exerciseType,
        startedAt = startTime,
        endedAt = endTime,
        durationSeconds = seconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        activeCalories = activeCalories?.takeIf { it > 0 },
        distanceMeters = CardioDistance.valid(lapDistanceMeters),
        sourcePackage = originPackage,
        sourceName = sourceName?.trim()?.takeIf { it.isNotEmpty() },
        deviceName = deviceName,
        diaryDateKey = startTime.atZone(zone).toLocalDate().toString(),
        lastModifiedEpochMs = lastModified.toEpochMilli(),
        caloriesCheckedForModifiedMs = caloriesCheckedForModifiedMs,
        caloriesWindowStartMs = caloriesWindowStartMs,
        caloriesCheckedAtEpochMs = caloriesCheckedAtEpochMs
    )
}

/**
 * Upserts [fetched] and drops stored sessions in the queried window that Health Connect no
 * longer returns (deleted in the source app). Older sessions outside the window are kept,
 * matching iOS ImportedHealthWorkoutStore.synchronize.
 */
internal fun reconcileImportedWorkouts(
    current: List<ImportedHealthWorkout>,
    fetched: List<ImportedHealthWorkout>,
    queryStart: Instant
): List<ImportedHealthWorkout> {
    val fetchedIds = fetched.mapTo(HashSet()) { it.id }
    val olderKept = current.filter { it.startedAt.isBefore(queryStart) && it.id !in fetchedIds }
    return (olderKept + fetched.distinctBy { it.id }).sortedByDescending { it.startedAt }
}

/**
 * [health] and [coros] with one row per workout. A workout in both keeps its Health Connect row,
 * which takes the distance and calories it is missing from COROS.
 */
internal fun withCorosWorkouts(
    health: List<ImportedHealthWorkout>,
    coros: List<CorosWorkout>,
    zone: ZoneId
): List<ImportedHealthWorkout> {
    if (coros.isEmpty()) return health
    val rows = health.toMutableList()
    val free = health.indices.groupByTo(HashMap()) { health[it].startedAt.epochSecond / 86_400 }
    // Those with a time first: they know for sure which row is theirs.
    for (workout in coros.mapNotNull { it.toImported(zone) }.sortedByDescending { it.startTimeKnown }) {
        val day = workout.startedAt.epochSecond / 86_400
        val nearby = (day - 1..day + 1).mapNotNull { free[it] }
        val match = nearby.firstNotNullOfOrNull { indices -> indices.firstOrNull { isSameWorkout(rows[it], workout) } }
        if (match == null) {
            rows += workout
            continue
        }
        nearby.forEach { it.remove(match) }
        rows[match] = rows[match].let {
            it.copy(distanceMeters = it.distance ?: workout.distance, activeCalories = it.activeCalories ?: workout.activeCalories)
        }
    }
    return rows
}

private fun isSameWorkout(health: ImportedHealthWorkout, coros: ImportedHealthWorkout): Boolean =
    if (coros.startTimeKnown) {
        isSameWorkout(health.startedAt, health.endedAt, coros.startedAt, coros.endedAt)
    } else {
        health.diaryDateKey == coros.diaryDateKey &&
            // Types that share a name are one kind of activity, such as a run and one on a treadmill.
            importedWorkoutTypeLabel(health.exerciseType) == importedWorkoutTypeLabel(coros.exerciseType) &&
            abs(health.durationSeconds - coros.durationSeconds) <= maxOf(health.durationSeconds, coros.durationSeconds) * 0.1
    }
