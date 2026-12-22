package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.MaintenanceRecord
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * Maintenance worked out from the diary and the scale: what it takes to say anything, and
 * that what it says is the arithmetic of energy balance. Mirrors the iOS app's
 * `EmpiricalMaintenanceTests`.
 */
class EmpiricalMaintenanceTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 5)

    @Test fun changesPersistByDiaryDay() {
        val zone = ZoneOffset.ofHoursMinutes(5, 30)
        fun record(day: LocalDate, kcal: Int, minute: Int = 30) =
            MaintenanceRecord(kcal, day.atTime(0, minute).toInstant(zone).toEpochMilli(), zone.totalSeconds)
        val first = record(today.minusWeeks(1), 2400)
        val saved = MaintenanceRecord.recording(emptyList(), first)
        assertEquals(saved, MaintenanceRecord.recording(saved, record(today, 2400)))
        val changed = MaintenanceRecord.recording(saved, record(today, 2300))
        val revised = record(today, 2200, 40)
        val encoded = Json.encodeToString(MaintenanceRecord.recording(changed, revised))
        val history = Json.decodeFromString<List<MaintenanceRecord>>(encoded)
        assertEquals(listOf(first, revised), history)
        assertNull(MaintenanceRecord.effective(history, today.minusDays(8)))
        assertEquals(first, MaintenanceRecord.effective(history, today.minusDays(1)))
        assertEquals(revised, MaintenanceRecord.effective(history, today))
        assertEquals(revised, MaintenanceRecord.effective(history, today.plusDays(1)))
    }

    @Test fun reconstructionIgnoresLaterMeasurements() {
        val profile = UserProfile(weightKg = 80.0, bodyFatPercentage = 0.25)
        val prior = profile.copy(weightKg = 70.0, bodyFatPercentage = 0.18)
        val end = today.atStartOfDay().toInstant(ZoneOffset.UTC)
        val value = EmpiricalMaintenance.reconstructedCalories(
            today.minusDays(1), profile, emptyList(),
            listOf(WeightEntry(date = end.minusSeconds(1), weightKg = 70.0), WeightEntry(date = end, weightKg = 80.0)),
            listOf(BodyFatEntry(date = end.minusSeconds(1), bodyFatFraction = 0.18), BodyFatEntry(date = end, bodyFatFraction = 0.25)),
            ZoneOffset.UTC
        )
        assertEquals(prior.maintenanceBreakdown.maintenanceCalories, value)
    }

    /** [count] completed days ending yesterday, each eating [calories] give or take [wobble]. */
    private fun diary(count: Int, calories: Int, wobble: Int = 0, completeEvery: Int = 1) = (1..count).map { back ->
        EmpiricalMaintenance.Day(today.minusDays(back.toLong()), calories + if (back % 2 == 0) wobble else -wobble, back % completeEvery == 0)
    }

    /** A weigh-in every [every] days over [span] days, on a line ending at [end] kg with [noise] kg of scatter. */
    private fun scale(span: Int, every: Int = 1, end: Double, weeklyChange: Double, noise: Double = 0.0) =
        (span downTo 0 step every).map { back ->
            EmpiricalMaintenance.WeighIn(today.minusDays(back.toLong()), end - weeklyChange / 7 * back + if (back % 2 == 0) noise else -noise)
        }

    private fun estimate(days: List<EmpiricalMaintenance.Day>, weighIns: List<EmpiricalMaintenance.WeighIn>, formula: Double = 2_400.0) =
        EmpiricalMaintenance.estimate(days, weighIns, formula, today)

    @Test
    fun intakeCountsOnlyOverTheDaysTheWeighInsCover() {
        // Flat weight on 2,400 for three weeks, weighed daily; then eight days on 1,400 with no weigh-in.
        val days = (1..28).map { back -> EmpiricalMaintenance.Day(today.minusDays(back.toLong()), if (back <= 8) 1_400 else 2_400, true) }
        val weighIns = (8..28).map { back -> EmpiricalMaintenance.WeighIn(today.minusDays(back.toLong()), 70 + if (back % 2 == 0) 0.2 else -0.2) }
        val result = estimate(days, weighIns)!!
        assertTrue("the later diet is not set against the earlier weight", abs(result.caloriesFromDataAlone - 2_400) <= 80)
        assertEquals(21, result.completeDays)
    }

    @Test
    fun steadyWeightMeansMaintenanceIsWhatWasEaten() {
        val result = estimate(diary(60, 2_400), scale(60, end = 70.0, weeklyChange = 0.0, noise = 0.3))!!
        assertTrue(abs(result.calories - 2_400) <= 20)
        assertTrue(abs(result.weeklyChangeKg) < 0.05)
    }

    @Test
    fun losingWeightMeansMoreWasBurnedThanEaten() {
        // 2,000 kcal a day while losing half a kilo a week: 550 kcal a day came out of the body.
        val losing = estimate(diary(56, 2_000, wobble = 150), scale(56, end = 70.0, weeklyChange = -0.5, noise = 0.25), formula = 2_550.0)!!
        assertTrue(abs(losing.caloriesFromDataAlone - 2_550) <= 40)
        assertTrue(abs(losing.weeklyChangeKg + 0.5) < 0.05)
        assertTrue("eight steady weeks pin it down", losing.margin <= 150)
        // Gaining at 0.25 kg a week on 2,800: 275 kcal a day went into the body.
        val gaining = estimate(diary(56, 2_800), scale(56, end = 70.0, weeklyChange = 0.25, noise = 0.25), formula = 2_500.0)!!
        assertTrue(abs(gaining.caloriesFromDataAlone - 2_525) <= 40)
    }

    @Test
    fun theDataDecidesWhenThereIsPlentyAndTheFormulaTempersItWhenThereIsLittle() {
        // The formula says 2,200; the logs say 2,600.
        val plenty = estimate(diary(90, 2_600, wobble = 100), scale(90, end = 70.0, weeklyChange = 0.0, noise = 0.2), formula = 2_200.0)!!
        val little = estimate(diary(28, 2_600, wobble = 400), scale(28, every = 4, end = 70.0, weeklyChange = 0.0, noise = 0.5), formula = 2_200.0)!!
        assertTrue("more data, closer to what the data says", plenty.calories > little.calories)
        assertTrue(plenty.calories >= 2_550)
        assertTrue(little.calories in 2_200..2_600)
        assertTrue(plenty.margin < little.margin)
        assertTrue(plenty.windowDays > little.windowDays)
    }

    @Test
    fun tooLittleOrTooPatchyDataSaysNothing() {
        val weights = scale(60, end = 70.0, weeklyChange = 0.0, noise = 0.3)
        assertNull("ten days of food", estimate(diary(10, 2_400), weights))
        assertNull("two days in three missing", estimate(diary(60, 2_400, completeEvery = 3), weights))
        assertNull("three weigh-ins", estimate(diary(60, 2_400), weights.takeLast(3)))
        assertNull("a week of weigh-ins", estimate(diary(60, 2_400), scale(8, end = 70.0, weeklyChange = 0.0)))
        assertNull(estimate(diary(60, 2_400), emptyList()))
        assertNull(estimate(emptyList(), weights))
        // Weigh-ins that jump about by kilos leave it too uncertain to state.
        assertNull(estimate(diary(28, 2_400), scale(28, every = 5, end = 70.0, weeklyChange = 0.0, noise = 2.5)))
        // A diary that would put maintenance at half the formula is a diary with holes in it.
        assertNull(estimate(diary(60, 1_100), weights))
        assertNull(estimate(diary(60, 2_400), weights, formula = 0.0))
    }

    @Test
    fun todayIsLeftOutOfTheDiaryButNotOfTheScale() {
        // Today's diary is half written; today's weigh-in is a whole measurement.
        val days = diary(42, 2_400) + EmpiricalMaintenance.Day(today, 300, isComplete = true)
        val result = estimate(days, scale(42, end = 70.0, weeklyChange = 0.0, noise = 0.2))
        assertNotNull(result)
        assertTrue(abs(result!!.calories - 2_400) <= 20)
        // With a scale this steady the last four weeks are enough: 28 days and today.
        assertEquals(29, result.weighInDays)
    }

    @Test
    fun severalWeighInsOnADayAreOnePoint() {
        val weighIns = scale(42, end = 70.0, weeklyChange = 0.0, noise = 0.2) +
            List(20) { EmpiricalMaintenance.WeighIn(today.minusDays(3), 74.0) }
        assertEquals("twenty readings in one morning do not outvote the other days", 43, estimate(diary(42, 2_400), weighIns)!!.weighInDays)
    }
}
