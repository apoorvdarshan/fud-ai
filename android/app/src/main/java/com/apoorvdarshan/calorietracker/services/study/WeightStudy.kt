package com.apoorvdarshan.calorietracker.services.study

import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * One numbered day as the study gets it. A value that wasn't logged is missing, never zero.
 * The contract is in web/WEIGHT_STUDY_API.md. Keep in step with WeightStudy.swift on iPhone.
 */
@Serializable
data class WeightStudyDay(
    val day: Int,
    val weightKg: Double? = null,
    val weighMinute: Int? = null,
    val calories: Int? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    val sodiumMg: Double? = null,
    val waterMl: Int? = null,
    val workoutMinutes: Int? = null,
    val foodLogs: Int? = null,
    val estimatedLogs: Int? = null
) {
    val isEmpty: Boolean get() = weightKg == null && calories == null && waterMl == null && workoutMinutes == null
}

/** The app's logs, as far as the study uses them. */
data class WeightStudyLogs(
    val foods: List<FoodEntry> = emptyList(),
    val weights: List<WeightEntry> = emptyList(),
    val water: List<WaterEntry> = emptyList(),
    val workouts: List<WorkoutSession> = emptyList()
) {
    fun firstDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate? = listOfNotNull(
        foods.minOfOrNull { it.timestamp.atZone(zone).toLocalDate() },
        weights.minOfOrNull { it.date.atZone(zone).toLocalDate() },
        water.minOfOrNull { it.date.atZone(zone).toLocalDate() },
        workouts.mapNotNull { it.studyDate }.minOrNull()
    ).minOrNull()
}

private val WorkoutSession.studyDate: LocalDate? get() = runCatching { LocalDate.parse(diaryDateKey) }.getOrNull()

/** The opt-in weight study: simple daily numbers, to try to build a formula for true weight. */
object WeightStudy {
    /**
     * Off until an ethics board approves the study. With it off, release builds show nothing and send
     * nothing; debug builds show it as a preview that sends nothing.
     */
    const val IS_OPEN = false
    val isShown: Boolean get() = IS_OPEN || BuildConfig.DEBUG

    const val CONSENT_VERSION = 1
    const val MINIMUM_AGE = 18
    const val DAYS_PER_REQUEST = 200

    /** Sent again each time, so corrections arrive. */
    const val RESENT_DAYS = 14L
    const val SEND_INTERVAL_DAYS = 7L

    /**
     * A weight the person typed or a scale gave. Weights imported from other apps before they were
     * marked are known by their id, which was made from the Health Connect record (UUID version 3).
     */
    fun canShare(entry: WeightEntry): Boolean = entry.source != WeightEntry.HEALTH_SOURCE && entry.id.version() != 3

    fun ageRange(age: Int): String? = when {
        age < MINIMUM_AGE -> null
        age < 25 -> "18-24"
        age < 35 -> "25-34"
        age < 45 -> "35-44"
        age < 55 -> "45-54"
        age < 65 -> "55-64"
        else -> "65+"
    }

    /** Adults with a chosen sex: the study needs both. */
    fun canTakePart(profile: UserProfile): Boolean = ageRange(profile.age) != null && profile.gender != Gender.OTHER

    fun sexName(gender: Gender): String = if (gender == Gender.MALE) "male" else "female"

    fun activityName(level: ActivityLevel): String = when (level) {
        ActivityLevel.SEDENTARY -> "sedentary"
        ActivityLevel.LIGHT -> "light"
        ActivityLevel.MODERATE -> "moderate"
        ActivityLevel.ACTIVE -> "active"
        ActivityLevel.VERY_ACTIVE -> "veryActive"
        ActivityLevel.EXTRA_ACTIVE -> "extraActive"
    }

    /** The days from [first] to [last], numbered from [start]. Days with nothing logged are left out. */
    fun days(
        first: LocalDate,
        last: LocalDate,
        start: LocalDate,
        logs: WeightStudyLogs,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<WeightStudyDay> {
        fun tenth(value: Double) = (value * 10).roundToInt() / 10.0
        val foods = logs.foods.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val weights = logs.weights.filter(::canShare).groupBy { it.date.atZone(zone).toLocalDate() }
        val water = logs.water.groupBy { it.date.atZone(zone).toLocalDate() }
        val workouts = logs.workouts.groupBy { it.studyDate }
        return generateSequence(maxOf(first, start)) { it.plusDays(1) }.takeWhile { it <= last }.map { date ->
            // The first weigh-in of a day is the least affected by food and drink.
            val weight = weights[date]?.minByOrNull { it.date }
            val weighTime = weight?.date?.atZone(zone)
            val entries = foods[date]
            WeightStudyDay(
                day = ChronoUnit.DAYS.between(start, date).toInt(),
                weightKg = weight?.let { (it.weightKg * 100).roundToInt() / 100.0 },
                weighMinute = weighTime?.let { it.hour * 60 + it.minute },
                calories = entries?.sumOf { it.calories },
                proteinG = entries?.let { list -> tenth(list.sumOf { it.protein }) },
                carbsG = entries?.let { list -> tenth(list.sumOf { it.carbs }) },
                fatG = entries?.let { list -> tenth(list.sumOf { it.fat }) },
                fiberG = entries?.mapNotNull { it.fiber }?.takeIf { it.isNotEmpty() }?.let { tenth(it.sum()) },
                sodiumMg = entries?.mapNotNull { it.sodium }?.takeIf { it.isNotEmpty() }?.let { tenth(it.sum()) },
                // Health app data is never shared, and a day's total without it would mislead.
                waterMl = water[date]?.takeIf { drinks -> drinks.all { it.source == null } }?.sumOf { it.milliliters },
                workoutMinutes = workouts[date]?.sumOf { it.durationMinutes }?.coerceAtMost(1_440),
                foodLogs = entries?.size,
                estimatedLogs = entries?.count { it.source == FoodSource.SNAP_FOOD || it.source == FoodSource.TEXT_INPUT }
            )
        }.filterNot { it.isEmpty }.toList()
    }
}
