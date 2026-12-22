package com.apoorvdarshan.calorietracker.services.challenge

import com.apoorvdarshan.calorietracker.models.ChallengePeriod
import com.apoorvdarshan.calorietracker.models.ChallengePeriodScore
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePoints
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeWeek
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.floor

data class WeeklyChallengeAggregationInput(
    val foods: List<FoodEntry>,
    val water: List<WaterEntry>,
    val workoutBurns: List<WorkoutSession>,
    val calorieGoal: Int,
    val proteinGoal: Int = 0,
    val waterTrackingEnabled: Boolean,
    val waterGoalMl: Int,
    val weekStart: LocalDate,
    val today: LocalDate,
    val zoneId: ZoneId,
    /** Days with a workout from Health Connect; empty unless the person counts those. */
    val healthWorkoutDays: Set<LocalDate> = emptySet()
)

/** Pure, deterministic conversion from local diary data to the public aggregate contract. */
object WeeklyChallengeAggregator {
    private const val DAILY_ACTIVITY_KCAL_CAP = 2_000

    fun enabledPeriodScores(periods: Set<ChallengePeriod>, input: WeeklyChallengeAggregationInput): List<ChallengePeriodScore> =
        ChallengePeriod.entries.filter { it != ChallengePeriod.WEEKLY && it in periods }.map { periodScore(it, input) }

    fun periodScore(period: ChallengePeriod, input: WeeklyChallengeAggregationInput): ChallengePeriodScore {
        val start = period.startFor(input.today)
        val days = start..input.today
        val foods = input.foods.groupBy { it.timestamp.atZone(input.zoneId).toLocalDate() }
        val water = input.water.groupBy { it.date.atZone(input.zoneId).toLocalDate() }
        val moved = input.workoutBurns.asSequence().filter { (it.caloriesBurned ?: 0) > 0 }
            .mapNotNull { runCatching { LocalDate.parse(it.diaryDateKey) }.getOrNull() }.toSet()
        var activity = 0
        var nutrition = 0
        var consistency = 0
        var hydration = 0
        var balanced = 0
        var streak = 0
        var longest = 0
        var day = start
        while (day in days) {
            val entries = foods[day]
            val withinGoal = input.calorieGoal > 0 && entries != null &&
                entries.sumOf { it.calories.toLong().coerceAtLeast(0) }.toDouble() in
                (input.calorieGoal * 0.85)..(input.calorieGoal * 1.15)
            val hydrated = input.waterTrackingEnabled && input.waterGoalMl > 0 &&
                (water[day]?.sumOf { it.milliliters.toLong().coerceAtLeast(0) } ?: 0L) >= input.waterGoalMl
            val habits = listOf(day in moved, withinGoal, entries != null, hydrated).count { it }
            if (day in moved) activity++
            if (withinGoal) nutrition++
            if (entries != null) consistency++
            if (hydrated) hydration++
            if (habits >= 3) balanced++
            streak = if (habits >= 2) streak + 1 else 0
            longest = maxOf(longest, streak)
            day = day.plusDays(1)
        }
        return ChallengePeriodScore(period, start.toString(), activity, nutrition, consistency, hydration, balanced, longest, acceptedRules = true)
    }

    /** Points for one day; see shared/challenge/README.md. Water that isn't tracked has goal 0. */
    fun dayPoints(
        foodsLogged: Int,
        calories: Long,
        calorieGoal: Int,
        protein: Long,
        proteinGoal: Int,
        workedOut: Boolean,
        waterMl: Long,
        waterGoalMl: Int
    ): WeeklyChallengePoints {
        val logged = foodsLogged > 0
        return WeeklyChallengePoints(
            activity = if (workedOut) ACTIVITY_POINTS else 0,
            nutrition = if (logged) caloriePoints(calories, calorieGoal) + share(protein, proteinGoal, PROTEIN_POINTS) else 0,
            consistency = if (logged) CONSISTENCY_POINTS else 0,
            hydration = share(waterMl, waterGoalMl, HYDRATION_POINTS)
        )
    }

    private fun caloriePoints(eaten: Long, goal: Int): Int {
        if (goal <= 0 || eaten <= 0) return 0
        return Math.floorDiv(127L * goal - 500L * abs(eaten - goal), 4L * goal).coerceIn(0L, CALORIE_POINTS.toLong()).toInt()
    }

    private fun share(amount: Long, goal: Int, full: Int): Int {
        if (goal <= 0 || amount <= 0) return 0
        return ((2L * full * amount + goal) / (2L * goal)).coerceAtMost(full.toLong()).toInt()
    }

    /** The seven days of a week with what was logged and what it is worth. Days after today are empty. */
    fun week(input: WeeklyChallengeAggregationInput): WeeklyChallengeWeekScore {
        val end = minOf(WeeklyChallengeWeek.endFor(input.weekStart), input.today)
        fun counts(day: LocalDate) = !day.isBefore(input.weekStart) && !day.isAfter(end)

        val foods = input.foods.groupBy { it.timestamp.atZone(input.zoneId).toLocalDate() }.filterKeys(::counts)
        val waterGoal = if (input.waterTrackingEnabled) input.waterGoalMl else 0
        val water = input.water.groupBy { it.date.atZone(input.zoneId).toLocalDate() }.filterKeys(::counts)
        val burns = input.workoutBurns
            .mapNotNull { session ->
                val calories = session.caloriesBurned?.takeIf { it > 0 } ?: return@mapNotNull null
                val day = runCatching { LocalDate.parse(session.diaryDateKey) }.getOrNull() ?: return@mapNotNull null
                if (counts(day)) day to calories.toLong() else null
            }
            .groupBy({ it.first }, { it.second })

        val days = (0L..6L).map { offset ->
            val date = input.weekStart.plusDays(offset)
            val eaten = foods[date].orEmpty()
            val calories = eaten.sumOf { it.calories.toLong() }
            val protein = floor(eaten.sumOf { it.protein } + 0.5).toLong()
            val drunk = water[date].orEmpty().sumOf { it.milliliters.toLong() }
            val workedOut = date in burns || (counts(date) && date in input.healthWorkoutDays)
            WeeklyChallengeDayScore(
                date = date,
                foodsLogged = eaten.size,
                calories = calories,
                protein = protein,
                workedOut = workedOut,
                waterMl = drunk,
                points = dayPoints(
                    eaten.size, calories, input.calorieGoal, protein, input.proteinGoal, workedOut, drunk, waterGoal
                )
            )
        }

        val activityDays = days.count { it.workedOut }
        val nutritionDays = days.count { day ->
            day.foodsLogged > 0 && input.calorieGoal > 0 &&
                day.calories.toDouble() in input.calorieGoal * 0.85..input.calorieGoal * 1.15
        }
        val consistencyDays = days.count { it.foodsLogged > 0 }
        val hydrationDays = days.count { waterGoal > 0 && it.waterMl >= waterGoal }
        return WeeklyChallengeWeekScore(
            days = days,
            aggregate = WeeklyChallengeAggregate(
                weekStart = input.weekStart.toString(),
                overallPoints = activityDays + nutritionDays + consistencyDays + hydrationDays,
                activityDays = activityDays,
                nutritionDays = nutritionDays,
                consistencyDays = consistencyDays,
                hydrationDays = hydrationDays,
                // Fud AI's own workouts only: Health Connect ones count as a day, never with their calories.
                activityKcal = burns.values.sumOf { it.sum().coerceAtMost(DAILY_ACTIVITY_KCAL_CAP.toLong()) }.toInt(),
                points = days.fold(WeeklyChallengePoints()) { sum, day -> sum + day.points }
            )
        )
    }

    fun aggregate(input: WeeklyChallengeAggregationInput): WeeklyChallengeAggregate = week(input).aggregate

    const val CONSISTENCY_POINTS = 20
    private const val CALORIE_POINTS = 25
    private const val PROTEIN_POINTS = 15
    const val NUTRITION_POINTS = CALORIE_POINTS + PROTEIN_POINTS
    const val ACTIVITY_POINTS = 25
    const val HYDRATION_POINTS = 15
    const val DAY_POINTS = CONSISTENCY_POINTS + NUTRITION_POINTS + ACTIVITY_POINTS + HYDRATION_POINTS
}

/** One day as the Challenge page shows it. */
data class WeeklyChallengeDayScore(
    val date: LocalDate,
    val foodsLogged: Int = 0,
    val calories: Long = 0,
    /** The day's sum in whole grams, rounded half up. */
    val protein: Long = 0,
    val workedOut: Boolean = false,
    val waterMl: Long = 0,
    val points: WeeklyChallengePoints = WeeklyChallengePoints()
)

data class WeeklyChallengeWeekScore(val days: List<WeeklyChallengeDayScore>, val aggregate: WeeklyChallengeAggregate) {
    val points: WeeklyChallengePoints get() = aggregate.points ?: WeeklyChallengePoints()

    companion object {
        fun empty(weekStart: LocalDate) = WeeklyChallengeWeekScore(
            (0L..6L).map { WeeklyChallengeDayScore(weekStart.plusDays(it)) }, WeeklyChallengeAggregate.empty(weekStart)
        )
    }
}
