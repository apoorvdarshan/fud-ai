package com.apoorvdarshan.calorietracker.data

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.services.coros.CorosRecord
import com.apoorvdarshan.calorietracker.services.coros.CorosWorkout
import com.apoorvdarshan.calorietracker.services.health.HealthExerciseSession
import com.apoorvdarshan.calorietracker.services.health.SessionCalorieLookup
import com.apoorvdarshan.calorietracker.services.health.SessionDistanceLookup
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** COROS workouts beside the Health Connect ones (shared/coros/README.md, "Showing them"). */
class CorosWorkoutMergeTest {
    private val zone = ZoneOffset.UTC
    private val start = Instant.parse("2026-12-12T06:00:00Z")

    private fun health(id: String = "h", from: Instant = start, minutes: Long = 60, type: Int = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING) =
        ImportedHealthWorkout(
            id = id, exerciseType = type, startedAt = from, endedAt = from.plusSeconds(minutes * 60),
            durationSeconds = (minutes * 60).toInt(), activeCalories = null, sourcePackage = "com.strava", sourceName = "Strava",
            diaryDateKey = from.atZone(zone).toLocalDate().toString()
        )

    private fun coros(id: String = "1", from: Instant? = start, minutes: Int = 60, sport: Int = 100, date: String = "2026-12-12") = CorosWorkout(
        CorosRecord(
            id, sport, date, minutes * 60, from?.epochSecond, from?.epochSecond?.plus(minutes * 60),
            distanceMeters = 10_000.0, calories = 600
        ),
        zone
    )

    private fun merge(health: List<ImportedHealthWorkout>, vararg coros: CorosWorkout) = withCorosWorkouts(health, coros.toList(), zone)

    @Test
    fun `a workout in both keeps its Health Connect row and takes what it is missing`() {
        val row = merge(listOf(health()), coros(from = start.plusSeconds(120))).single()
        assertEquals("h", row.id)
        assertEquals("Strava", row.sourceSummary)
        assertEquals(10_000.0, row.distance!!, 0.0)
        assertEquals(600, row.activeCalories)

        val complete = health().copy(activeCalories = 500, distanceMeters = 9_000.0)
        assertEquals(listOf(complete), merge(listOf(complete), coros()))
    }

    @Test
    fun `it is the same workout from 80 percent of the longer one in common`() {
        assertEquals(1, merge(listOf(health()), coros(from = start.plusSeconds(720), minutes = 48)).size)
        assertEquals(2, merge(listOf(health()), coros(from = start.plusSeconds(720), minutes = 47)).size)
        // Also around midnight UTC.
        val late = Instant.parse("2026-12-12T23:58:00Z")
        assertEquals(1, merge(listOf(health(from = late)), coros(from = late.plusSeconds(180))).size)
    }

    @Test
    fun `without a time it takes the same day, kind and about the same length`() {
        fun rows(coros: CorosWorkout) = merge(listOf(health()), coros).size
        assertEquals(1, rows(coros(from = null)))
        assertEquals(1, rows(coros(from = null, minutes = 54)))
        assertEquals(2, rows(coros(from = null, minutes = 53)))
        assertEquals(2, rows(coros(from = null, sport = 200)))
        assertEquals(2, rows(coros(from = null, date = "2026-12-13")))
        // One Health Connect row stands for one workout.
        assertEquals(2, merge(listOf(health()), coros("1", null), coros("2", null)).size)
    }

    @Test
    fun `a workout only COROS has is a row of its own`() {
        val known = merge(emptyList(), coros()).single()
        assertTrue(known.isFromCoros && known.startTimeKnown)
        assertEquals("COROS", known.sourceSummary)
        val unknown = merge(emptyList(), coros(from = null)).single()
        assertFalse(unknown.startTimeKnown)
        assertEquals(Instant.parse("2026-12-12T12:00:00Z"), unknown.startedAt)
        assertEquals("2026-12-12", unknown.diaryDateKey)
    }

    @Test
    fun `losing Health Connect leaves the COROS workouts`() = runBlocking {
        val store = object : ImportedHealthWorkoutStore {
            val items = MutableStateFlow(listOf(health(from = start.minusSeconds(86_400))))
            override val importedHealthWorkouts: Flow<List<ImportedHealthWorkout>> = items
            override suspend fun updateImportedHealthWorkouts(transform: (List<ImportedHealthWorkout>) -> List<ImportedHealthWorkout>) {
                items.value = transform(items.value)
            }
            override suspend fun updateImportedHealthWorkoutsIfSyncEnabled(
                transform: (List<ImportedHealthWorkout>) -> List<ImportedHealthWorkout>
            ) = true.also { items.value = transform(items.value) }
        }
        val source = object : ExerciseSessionSource {
            override suspend fun exerciseReadGranted(): Boolean? = false
            override suspend fun activeCaloriesReadable() = false
            override suspend fun readSessions(from: Instant, to: Instant): List<HealthExerciseSession>? = null
            override suspend fun activeCalories(session: HealthExerciseSession, from: Instant): SessionCalorieLookup =
                SessionCalorieLookup.Resolved(null)
            override suspend fun distanceReadable(): Boolean? = false
            override suspend fun distance(session: HealthExerciseSession): SessionDistanceLookup = SessionDistanceLookup.Resolved(null)
            override fun appLabel(packageName: String): String? = null
        }
        val repository = ImportedHealthWorkoutRepository(store, source, MutableStateFlow(listOf(coros())), zone = { zone })
        assertEquals(listOf("coros:1", "h"), repository.workouts.first().map { it.id })
        repository.removeIfAccessRevoked()
        assertEquals(listOf("coros:1"), repository.workouts.first().map { it.id })
        assertNull(store.items.value.firstOrNull())
    }
}
