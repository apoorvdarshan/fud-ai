package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** The days the health age reads: the last [DAYS] local days, today included. */
data class HealthInsightsWindow(val start: LocalDate, val end: LocalDate) {
    operator fun contains(day: LocalDate): Boolean = day in start..end

    companion object {
        const val DAYS = 28
        fun endingOn(today: LocalDate) = HealthInsightsWindow(today.minusDays((DAYS - 1).toLong()), today)
    }
}

/** Everything the health age card shows: the estimate and the inputs behind its reasons. */
data class HealthAgeSnapshot(
    val input: HealthAgeInput,
    val estimate: HealthAgeResult.Estimate,
    val waterTrackingEnabled: Boolean
)

/**
 * Gathers the health age inputs from the app's stores, as the table "What the apps feed in"
 * in shared/health-insights/README.md says. Pure: callers pass what the stores hold.
 */
object HealthInsightsInputs {
    /** The first weigh-in counts as a starting weight once it is this many days older than the latest. */
    const val START_WEIGHT_MIN_DAYS = 14L
    const val MIN_STEP_DAYS = 7
    const val MIN_WATER_DAYS = 7
    const val MIN_DIET_DAYS = 5

    fun currentWeightKg(weights: List<WeightEntry>, profile: UserProfile): Double =
        weights.maxByOrNull { it.date }?.weightKg ?: profile.weightKg

    /** The earliest weigh-in, when there are at least two and it is at least
     *  [START_WEIGHT_MIN_DAYS] local days older than the latest. */
    fun startWeightKg(weights: List<WeightEntry>, zone: ZoneId): Double? {
        if (weights.size < 2) return null
        val earliest = weights.minByOrNull { it.date } ?: return null
        val latest = weights.maxByOrNull { it.date } ?: return null
        val days = ChronoUnit.DAYS.between(earliest.date.atZone(zone).toLocalDate(), latest.date.atZone(zone).toLocalDate())
        return earliest.weightKg.takeIf { days >= START_WEIGHT_MIN_DAYS }
    }

    fun bodyFatFraction(entries: List<BodyFatEntry>, profile: UserProfile): Double? =
        entries.maxByOrNull { it.date }?.bodyFatFraction ?: profile.bodyFatPercentage

    /**
     * Minutes of completed workouts in [window] (logged in the app, by diary day, and imported
     * from Health Connect, by the day they started) divided by four. Null when the user has never
     * logged or imported a workout at all, so "nothing logged" is unknown rather than zero.
     */
    fun workoutMinutesPerWeek(
        sessions: List<WorkoutSession>,
        imported: List<ImportedHealthWorkout>,
        window: HealthInsightsWindow
    ): Double? {
        if (sessions.isEmpty() && imported.isEmpty()) return null
        var seconds = 0.0
        for ((key, daySessions) in sessions.groupBy { it.diaryDateKey }) {
            val day = runCatching { LocalDate.parse(key) }.getOrNull() ?: continue
            if (day in window) seconds += countedSessions(daySessions).sumOf { sessionSeconds(it) }
        }
        for (workout in imported) {
            val day = workout.diaryDate ?: continue
            if (day in window) seconds += workout.durationSeconds.coerceAtLeast(0)
        }
        return seconds / 60.0 / (HealthInsightsWindow.DAYS / 7)
    }

    /**
     * A day's calculated-burn record is a snapshot of the day's plan, not another workout: it
     * counts only on a day with no completed session, and then only the newest one. The same
     * rule as iOS and the adaptive goal evidence.
     */
    private fun countedSessions(day: List<WorkoutSession>): List<WorkoutSession> {
        val completed = day.filter { it.caloriesBurned == null }
        if (completed.isNotEmpty()) return completed
        val newest = compareBy<WorkoutSession> { it.healthSyncVersion ?: 0 }.thenBy { it.completedAt }
        return listOfNotNull(day.maxWithOrNull(newest))
    }

    /** The session's duration; a burn snapshot has none, so its saved exercise timers instead. */
    private fun sessionSeconds(session: WorkoutSession): Double =
        if (session.durationSeconds > 0) {
            session.durationSeconds.toDouble()
        } else {
            session.exercises.sumOf { exercise -> exercise.durationSeconds?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0 }
        }

    /** Mean of the days with steps in [window]; null without Health Connect step access or
     *  with fewer than [MIN_STEP_DAYS] such days. */
    fun stepsPerDay(stepDays: List<Pair<LocalDate, Int>>?, window: HealthInsightsWindow): Double? {
        val days = stepDays.orEmpty().filter { (day, steps) -> day in window && steps > 0 }
            .distinctBy { it.first }
        if (days.size < MIN_STEP_DAYS) return null
        return days.sumOf { it.second.toDouble() } / days.size
    }

    /** Mean intake of the days with water logged in [window], divided by the daily goal; null
     *  while water tracking is off or with fewer than [MIN_WATER_DAYS] such days. */
    fun waterGoalRatio(
        entries: List<WaterEntry>,
        dailyGoalMl: Int,
        trackingEnabled: Boolean,
        window: HealthInsightsWindow,
        zone: ZoneId
    ): Double? {
        if (!trackingEnabled || dailyGoalMl <= 0) return null
        val perDay = HashMap<LocalDate, Long>()
        for (entry in entries) {
            if (entry.milliliters <= 0) continue
            val day = entry.date.atZone(zone).toLocalDate()
            if (day in window) perDay[day] = (perDay[day] ?: 0L) + entry.milliliters
        }
        if (perDay.size < MIN_WATER_DAYS) return null
        return perDay.values.sum().toDouble() / perDay.size / dailyGoalMl
    }

    /** The diet quality period score of [window], when at least [MIN_DIET_DAYS] days are scored. */
    fun dietQualityScore(foods: List<FoodEntry>, window: HealthInsightsWindow, zone: ZoneId): Double? =
        DietQuality.scoreRange(foods, window.start, window.end, zone, MIN_DIET_DAYS).score

    fun input(
        profile: UserProfile,
        today: LocalDate,
        zone: ZoneId,
        weights: List<WeightEntry>,
        bodyFats: List<BodyFatEntry>,
        sessions: List<WorkoutSession>,
        imported: List<ImportedHealthWorkout>,
        foods: List<FoodEntry>,
        stepDays: List<Pair<LocalDate, Int>>?,
        water: List<WaterEntry>,
        waterTrackingEnabled: Boolean,
        waterGoalMl: Int,
        ageYears: Int = profile.age
    ): HealthAgeInput {
        val window = HealthInsightsWindow.endingOn(today)
        return HealthAgeInput(
            ageYears = ageYears,
            sex = profile.gender,
            heightCm = profile.heightCm,
            weightKg = currentWeightKg(weights, profile),
            activityLevel = profile.activityLevel,
            bodyFatFraction = bodyFatFraction(bodyFats, profile),
            startWeightKg = startWeightKg(weights, zone),
            workoutMinutesPerWeek = workoutMinutesPerWeek(sessions, imported, window),
            stepsPerDay = stepsPerDay(stepDays, window),
            dietQualityScore = dietQualityScore(foods, window, zone),
            waterGoalRatio = waterGoalRatio(water, waterGoalMl, waterTrackingEnabled, window, zone),
            trainsOutsideApp = profile.trainsOutsideApp
        )
    }

    /** The card's contents, or null when there is no estimate (under 18, no height or weight). */
    fun snapshot(input: HealthAgeInput, waterTrackingEnabled: Boolean): HealthAgeSnapshot? =
        (HealthAge.estimate(input) as? HealthAgeResult.Estimate)?.let { HealthAgeSnapshot(input, it, waterTrackingEnabled) }
}

enum class HealthAgeComparison { YOUNGER, OLDER, MATCHES }

sealed interface WeightReason {
    data class Bmi(val bmi: Double) : WeightReason
    data class BodyFat(val percent: Int) : WeightReason
}

sealed interface ActivityReason {
    data class Workouts(val minutesPerWeek: Int) : ActivityReason
    data class Steps(val perDay: Int) : ActivityReason
    data object Level : ActivityReason
}

sealed interface DietReason {
    data class Score(val score: Int) : DietReason
    data object NotEnoughDays : DietReason
}

sealed interface WaterReason {
    data class Percent(val percent: Int) : WaterReason
    data object TrackingOff : WaterReason
    data object NotEnoughLogs : WaterReason
}

/** The words beside each number on the health age card, decided without Android resources. */
object HealthInsightsFormat {
    /** "+1.0", "-1.5", "0.0": one decimal in [locale], halves away from zero. */
    fun signedYears(years: Double, locale: Locale): String {
        val rounded = HealthAge.round1(years)
        val body = decimal1(abs(rounded), locale)
        return when {
            rounded > 0 -> "+$body"
            rounded < 0 -> "-$body"
            else -> body
        }
    }

    fun decimal1(value: Double, locale: Locale): String =
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
            isGroupingUsed = true
        }.format(HealthAge.round1(value))

    fun wholeNumber(value: Int, locale: Locale): String = NumberFormat.getIntegerInstance(locale).format(value)

    /** Compares the headline (the whole year) with the age beside it. */
    fun comparison(estimate: HealthAgeResult.Estimate, ageYears: Int): HealthAgeComparison = when {
        estimate.wholeYears < ageYears -> HealthAgeComparison.YOUNGER
        estimate.wholeYears > ageYears -> HealthAgeComparison.OLDER
        else -> HealthAgeComparison.MATCHES
    }

    fun weightReason(snapshot: HealthAgeSnapshot): WeightReason {
        val fat = snapshot.input.bodyFatFraction
        return if (snapshot.estimate.weightSource == HealthAgeWeightSource.BODY_FAT && fat != null) {
            WeightReason.BodyFat(HealthAge.roundHalfUp(fat * 100))
        } else {
            WeightReason.Bmi(snapshot.estimate.bmi)
        }
    }

    fun activityReason(snapshot: HealthAgeSnapshot): ActivityReason = when (snapshot.estimate.activitySource) {
        HealthAgeActivitySource.WORKOUTS ->
            snapshot.input.workoutMinutesPerWeek?.let { ActivityReason.Workouts(HealthAge.roundHalfUp(it)) } ?: ActivityReason.Level
        HealthAgeActivitySource.STEPS ->
            snapshot.input.stepsPerDay?.let { ActivityReason.Steps(HealthAge.roundHalfUp(it)) } ?: ActivityReason.Level
        HealthAgeActivitySource.ACTIVITY_LEVEL -> ActivityReason.Level
    }

    fun dietReason(snapshot: HealthAgeSnapshot): DietReason =
        snapshot.input.dietQualityScore?.let { DietReason.Score(DietQuality.roundHalfUp(it)) } ?: DietReason.NotEnoughDays

    fun waterReason(snapshot: HealthAgeSnapshot): WaterReason {
        if (!snapshot.waterTrackingEnabled) return WaterReason.TrackingOff
        val ratio = snapshot.input.waterGoalRatio ?: return WaterReason.NotEnoughLogs
        return WaterReason.Percent(HealthAge.roundHalfUp(ratio * 100))
    }
}