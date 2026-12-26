package com.apoorvdarshan.calorietracker.services.health

import androidx.health.connect.client.records.ExerciseLap
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class HealthExerciseSessionsTest {
    private val start = Instant.parse("2026-10-12T06:30:00Z")
    private val end = Instant.parse("2026-10-12T07:15:00Z")
    private val modified = Instant.parse("2026-10-12T07:20:00Z")

    @Test
    fun exerciseSessionRecordMapsTypeTimesSourceDeviceAndLapDistance() {
        val record = session(
            origin = "com.garmin.android.apps.connectmobile",
            device = Device(type = Device.TYPE_WATCH, manufacturer = "Garmin", model = "Forerunner 265"),
            laps = listOf(
                ExerciseLap(start, start.plusSeconds(1_200), Length.meters(4_000.0)),
                ExerciseLap(start.plusSeconds(1_200), end, Length.meters(3_500.0))
            )
        )

        assertEquals(
            HealthExerciseSession(
                recordId = "hc-record-1",
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
                startTime = start,
                endTime = end,
                originPackage = "com.garmin.android.apps.connectmobile",
                lastModified = modified,
                deviceName = "Garmin Forerunner 265",
                lapDistanceMeters = 7_500.0
            ),
            record.toExternalHealthExerciseSession(ownPackage = "com.apoorvdarshan.calorietracker")
        )
    }

    @Test
    fun sessionWithoutLapsOrDeviceHasNoDistanceOrDevice() {
        val mapped = session(origin = "com.strava").toExternalHealthExerciseSession()!!

        assertNull(mapped.lapDistanceMeters)
        assertNull(mapped.deviceName)
    }

    @Test
    fun sessionsWrittenByAnyFudAiBuildAreNeverImported() {
        for (own in listOf(
            "com.apoorvdarshan.calorietracker",
            "com.apoorvdarshan.calorietracker.debug",
            "com.apoorvdarshan.calorietracker.debug2"
        )) {
            assertNull(own, session(origin = own).toExternalHealthExerciseSession(ownPackage = own))
            assertNull(
                own,
                session(origin = own).toExternalHealthExerciseSession(ownPackage = "com.apoorvdarshan.calorietracker")
            )
        }
        // A similarly named but unrelated package is still another app.
        assertEquals(
            "com.apoorvdarshan.calorietrackerfan",
            session(origin = "com.apoorvdarshan.calorietrackerfan").toExternalHealthExerciseSession()?.originPackage
        )
    }

    @Test
    fun malformedSessionsAreSkipped() {
        assertNull(session(origin = "com.strava", id = "").toExternalHealthExerciseSession())
        assertNull(session(origin = "").toExternalHealthExerciseSession())
    }

    @Test
    fun deviceNameDoesNotRepeatTheManufacturer() {
        assertEquals("Garmin Forerunner 265", healthDeviceName("Garmin", "Forerunner 265"))
        assertEquals("samsung Galaxy Watch7", healthDeviceName("samsung", "Galaxy Watch7"))
        assertEquals("COROS PACE 3", healthDeviceName("COROS", "COROS PACE 3"))
        assertEquals("Fitbit", healthDeviceName(" Fitbit ", "  "))
        assertNull(healthDeviceName(null, null))
    }

    @Test
    fun sessionCaloriesPreferTheRecordingAppsOwnActiveCalories() {
        // The watch app wrote 512 kcal for the run; the window total also holds a phone
        // estimate and a Fud AI calculated burn, which must not be added on top.
        assertEquals(512, attributedSessionActiveCalories(sameOriginKcal = 511.6, allWindowKcal = 900.0, ownWindowKcal = 300.0))
    }

    @Test
    fun sessionCaloriesFallBackToOtherAppsWithoutFudAiOwnBurn() {
        // Strava wrote no calories: use the window's active energy minus Fud AI's calculated burn.
        assertEquals(420, attributedSessionActiveCalories(sameOriginKcal = 0.0, allWindowKcal = 720.0, ownWindowKcal = 300.0))
        assertEquals(420, attributedSessionActiveCalories(sameOriginKcal = null, allWindowKcal = 420.0, ownWindowKcal = 0.0))
        // Only Fud AI's own estimate sits in the window: nothing is attributed to the session.
        assertNull(attributedSessionActiveCalories(sameOriginKcal = 0.0, allWindowKcal = 300.0, ownWindowKcal = 300.0))
        assertNull(attributedSessionActiveCalories(sameOriginKcal = 0.0, allWindowKcal = 100.0, ownWindowKcal = 300.0))
        assertNull(attributedSessionActiveCalories(sameOriginKcal = null, allWindowKcal = null, ownWindowKcal = null))
        assertNull(attributedSessionActiveCalories(sameOriginKcal = Double.NaN, allWindowKcal = Double.NaN, ownWindowKcal = 0.0))
    }

    @Test
    fun totalsOnlyWorkoutsLoseTheirRestingCalories() {
        val start = Instant.parse("2026-12-25T10:00:00Z")
        fun at(minutes: Long) = start.plusSeconds(minutes * 60)
        // Samsung Health: 600 kcal in total for an hour, 72 of them at rest.
        val workout = listOf(TotalCaloriesSpan(start, at(60), 600.0))
        assertEquals(528.0, activeCaloriesFromTotals(workout, start, at(60), 1_728.0)!!, 0.001)
        // Half the window gets half of the record, and a record inside it isn't added again.
        val twice = workout + TotalCaloriesSpan(at(10), at(20), 100.0)
        assertEquals(264.0, activeCaloriesFromTotals(twice, at(30), at(60), 1_728.0)!!, 0.001)
        assertEquals(528.0, activeCaloriesFromTotals(twice, start, at(60), 1_728.0)!!, 0.001)
        // Records one after the other add up; time without a record costs no resting calories.
        val parts = listOf(TotalCaloriesSpan(at(20), at(30), 112.0), TotalCaloriesSpan(start, at(10), 112.0))
        assertEquals(200.0, activeCaloriesFromTotals(parts, start, at(60), 1_728.0)!!, 0.001)
        assertNull(activeCaloriesFromTotals(emptyList(), start, at(60), 1_728.0))
        assertNull(activeCaloriesFromTotals(listOf(TotalCaloriesSpan(start, at(60), 50.0)), start, at(60), 1_728.0))
    }

    @Test
    fun totalsReplaceOnlyActiveCaloriesThatMissMostOfTheWorkout() {
        assertEquals(528.0, recordedActiveCalories(active = null, fromTotals = 528.0)!!, 0.0)
        assertEquals(528.0, recordedActiveCalories(active = 13.0, fromTotals = 528.0)!!, 0.0)
        // Garmin Connect writes both; its own active calories stay.
        assertEquals(480.0, recordedActiveCalories(active = 480.0, fromTotals = 512.0)!!, 0.0)
        assertEquals(480.0, recordedActiveCalories(active = 480.0, fromTotals = null)!!, 0.0)
        assertNull(recordedActiveCalories(active = 0.0, fromTotals = null))
    }

    @Test
    fun sessionsSharingMostOfTheLongerOnesTimeAreOneWorkout() {
        val garmin = exercise("garmin", "06:30", minutes = 60)
        // Strava's copy, trimmed by a few minutes at each end.
        assertTrue(isSameWorkout(garmin, exercise("strava", "06:33", minutes = 54)))
        // A short walk inside a long hike, and two sessions that only touch, are not.
        assertFalse(isSameWorkout(garmin, exercise("walk", "06:40", minutes = 20)))
        assertFalse(isSameWorkout(garmin, exercise("next", "07:30", minutes = 30)))
        assertFalse(isSameWorkout(garmin, exercise("half", "07:00", minutes = 60)))
    }

    @Test
    fun duplicatesKeepTheImportedCopyElseTheFirstWritten() {
        val garmin = exercise("garmin", "06:30", minutes = 60, modifiedAfterMinutes = 2)
        val strava = exercise("strava", "06:30", minutes = 60, modifiedAfterMinutes = 9)
        val ride = exercise("ride", "18:00", minutes = 40)

        // Garmin Connect wrote the run first; Strava copied it later. Input order is kept.
        assertEquals(listOf("ride", "garmin"), withoutDuplicateSessions(listOf(strava, ride, garmin), emptySet()).map { it.recordId })
        // Strava's copy was imported before Garmin's arrived: it stays.
        assertEquals(listOf("strava", "ride"), withoutDuplicateSessions(listOf(strava, ride, garmin), setOf("strava")).map { it.recordId })
    }

    @Test
    fun calorieWindowsSplitOverlappingSessions() {
        val hike = exercise("hike", "06:00", minutes = 120)
        val walk = exercise("walk", "06:30", minutes = 20)
        val ride = exercise("ride", "07:30", minutes = 90)
        val evening = exercise("evening", "18:00", minutes = 30)

        val starts = calorieWindowStarts(listOf(ride, evening, walk, hike))

        assertEquals(hike.startTime, starts["hike"])
        assertEquals(walk.endTime, starts["walk"])
        assertEquals(hike.endTime, starts["ride"])
        assertEquals(evening.startTime, starts["evening"])
    }

    private fun exercise(id: String, at: String, minutes: Long, modifiedAfterMinutes: Long = 5): HealthExerciseSession {
        val startTime = Instant.parse("2026-10-12T$at:00Z")
        val endTime = startTime.plus(Duration.ofMinutes(minutes))
        return HealthExerciseSession(
            recordId = id,
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
            startTime = startTime,
            endTime = endTime,
            originPackage = "com.$id",
            lastModified = endTime.plus(Duration.ofMinutes(modifiedAfterMinutes)),
            deviceName = null,
            lapDistanceMeters = null
        )
    }

    private fun session(
        origin: String,
        id: String = "hc-record-1",
        device: Device? = null,
        laps: List<ExerciseLap> = emptyList()
    ) = ExerciseSessionRecord(
        startTime = start,
        startZoneOffset = null,
        endTime = end,
        endZoneOffset = null,
        metadata = readMetadata(id = id, origin = origin, device = device),
        exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        title = "Morning Run",
        notes = null,
        segments = emptyList(),
        laps = laps
    )

    /**
     * Metadata as Health Connect returns it on a read: a record id, the writing app's origin,
     * and a modification time. Only the platform fills these, so the library keeps that
     * constructor internal to Kotlin callers; the test reaches it the way the SDK does.
     */
    private fun readMetadata(id: String, origin: String, device: Device?): Metadata =
        Metadata::class.java.getConstructor(
            Int::class.javaPrimitiveType,
            String::class.java,
            DataOrigin::class.java,
            Instant::class.java,
            String::class.java,
            Long::class.javaPrimitiveType,
            Device::class.java
        ).newInstance(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED, id, DataOrigin(origin), modified, null, 0L, device)
}
