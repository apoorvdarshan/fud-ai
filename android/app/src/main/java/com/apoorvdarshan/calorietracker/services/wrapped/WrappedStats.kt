package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Fud AI Wrapped 2026 (shared/wrapped/README.md): when it shows and what it says. Pure, with
 * the clock and time zone passed in, so every rule can be tested; the cards only format it.
 */
object Wrapped2026 {
    const val YEAR = 2026
    val SEASON_START: LocalDate = LocalDate.of(2026, 12, 1)
    val SEASON_END: LocalDate = LocalDate.of(2027, 1, 31)
    const val MIN_DAYS_LOGGED = 7
    const val KCAL_PER_PIZZA = 2_000
    const val STREAK_MASTER_DAYS = 30
    const val EXPLORER_FOODS = 100

    /** The season, in local dates: 1 December 2026 to 31 January 2027, both included. */
    fun isInSeason(today: LocalDate): Boolean = !today.isBefore(SEASON_START) && !today.isAfter(SEASON_END)

    fun isEligible(onboarded: Boolean, daysLogged: Int): Boolean = onboarded && daysLogged >= MIN_DAYS_LOGGED

    /**
     * Opens by itself once: in the season, for someone eligible, until Close on the last card,
     * and never once the person has hidden Wrapped.
     */
    fun shouldShowAutomatically(today: LocalDate, onboarded: Boolean, completed: Boolean, daysLogged: Int, hidden: Boolean = false): Boolean =
        isInSeason(today) && !hidden && !completed && isEligible(onboarded, daysLogged)

    /** The Progress banner: in the season, for someone eligible who has not hidden Wrapped (completed or not). */
    fun showsBanner(today: LocalDate, onboarded: Boolean, daysLogged: Int, hidden: Boolean): Boolean =
        isInSeason(today) && !hidden && isEligible(onboarded, daysLogged)

    /** From 1 January 2026 00:00 to now, or to the end of 2026, whichever is earlier (local time). */
    fun yearStart(zone: ZoneId): Instant = LocalDate.of(YEAR, 1, 1).atStartOfDay(zone).toInstant()

    fun yearEnd(now: Instant, zone: ZoneId): Instant {
        val endOfYear = LocalDateTime.of(YEAR, 12, 31, 23, 59, 59, 999_999_999).atZone(zone).toInstant()
        return if (now.isBefore(endOfYear)) now else endOfYear
    }

    fun compute(input: WrappedInput, now: Instant, zone: ZoneId): WrappedStats {
        val start = yearStart(zone)
        val end = yearEnd(now, zone)
        fun inYear(instant: Instant) = !instant.isBefore(start) && !instant.isAfter(end)
        fun day(instant: Instant): LocalDate = instant.atZone(zone).toLocalDate()

        val foods = input.foods.filter { inYear(it.timestamp) }.sortedBy { it.timestamp }
        val foodsByDay = foods.groupBy { day(it.timestamp) }
        val loggedDays = foodsByDay.keys.sorted()
        val daysLogged = loggedDays.size
        val firstDay = LocalDate.of(YEAR, 1, 1)
        val daysElapsed = (ChronoUnit.DAYS.between(firstDay, day(end)) + 1).toInt().coerceAtLeast(1)
        val percent = (daysLogged * 100.0 / daysElapsed).roundToInt().coerceIn(0, 100)

        val totalKcal = foods.sumOf { it.calories.toLong().coerceAtLeast(0) }
        val pizzas = (totalKcal.toDouble() / KCAL_PER_PIZZA).roundToLong().coerceAtLeast(1)

        // Top foods: same food however it is spaced or capitalised; newest spelling wins.
        val byName = foods.filter { it.name.isNotBlank() }.groupBy { it.name.trim().lowercase() }
        val topFoods = byName.values
            .map { group -> group.maxBy { it.timestamp }.let { latest -> Triple(latest.name.trim(), group.size, latest.timestamp) } }
            .sortedWith(compareByDescending<Triple<String, Int, Instant>> { it.second }.thenByDescending { it.third })
            .take(5)
            .map { TopFood(it.first, it.second) }

        // Favourite meal: most entries; a tie goes to the earlier meal of the day.
        val favoriteMeal = foods.groupingBy { it.mealType }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<MealType, Int>> { it.value }.thenBy { it.key.ordinal })
            .firstOrNull()?.key

        // When the day starts: the hour of each day's first entry, most common, ties earlier.
        val firstHours = foodsByDay.values.map { entries -> entries.minBy { it.timestamp }.timestamp.atZone(zone).hour }
        val firstLogHour = firstHours.groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()?.key
        val badge = firstLogHour?.let { RhythmBadge.forHour(it) }

        val proteinTotal = foods.sumOf { it.protein.takeIf { p -> p.isFinite() && p > 0 } ?: 0.0 }
        val averageProtein = if (daysLogged > 0) proteinTotal / daysLogged else 0.0

        val streak = longestStreak(loggedDays)

        val monthCounts = foods.groupingBy { day(it.timestamp).month }.eachCount()
        val busiestMonth = monthCounts.entries
            .sortedWith(compareByDescending<Map.Entry<Month, Int>> { it.value }.thenByDescending { it.key.value })
            .firstOrNull()
        val daysPerMonth = (1..12).map { month -> loggedDays.count { it.monthValue == month } }

        val water = if (!input.waterTrackingEnabled) null else {
            val entries = input.water.filter { inYear(it.date) && it.milliliters > 0 }
            if (entries.isEmpty()) null else {
                val perDay = entries.groupBy { day(it.date) }.mapValues { (_, list) -> list.sumOf { it.milliliters.toLong() } }
                WaterStats(
                    totalMilliliters = perDay.values.sum(),
                    daysGoalReached = perDay.values.count { it >= input.waterGoalMl.coerceAtLeast(1) },
                    daysWithWater = perDay.size
                )
            }
        }

        val weighIns = input.weights.filter { inYear(it.date) && it.weightKg.isFinite() && it.weightKg > 0 }.sortedBy { it.date }
        val weight = if (weighIns.size < 2) null else {
            val first = weighIns.first().weightKg
            val last = weighIns.last().weightKg
            WeightStats(first, last, weighIns.size, weightTrend(first, last, input.weightGoal, input.goalWeightKg))
        }

        // Workouts count on their diary day, as on iOS: a calculated workout's startedAt is when
        // it was calculated, not the day it belongs to.
        val lastDay = day(end)
        fun inYearDiary(key: String): Boolean {
            val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return false
            return date.year == YEAR && !date.isAfter(lastDay)
        }
        val sessions = input.workoutSessions.filter { inYearDiary(it.diaryDateKey) }
        val imported = input.importedWorkouts.filter { inYearDiary(it.diaryDateKey) }
        val workouts = if (sessions.isEmpty() && imported.isEmpty()) null else WorkoutStats(
            sessions = sessions.size + imported.size,
            minutes = sessions.sumOf { it.durationMinutes.toLong() } + imported.sumOf { it.durationMinutes.toLong() }
        )

        // A rule that needs a feature the person doesn't use (water tracking, protein) is skipped.
        val personality = when {
            (streak?.days ?: 0) >= STREAK_MASTER_DAYS -> Personality.STREAK_MASTER
            (input.proteinGoal ?: 0) > 0 && proteinTotal > 0 && averageProtein >= input.proteinGoal!! -> Personality.PROTEIN_PRO
            water != null && water.daysGoalReached * 2 >= water.daysWithWater -> Personality.HYDRATION_HERO
            badge == RhythmBadge.EARLY_BIRD -> Personality.EARLY_BIRD
            byName.size >= EXPLORER_FOODS -> Personality.EXPLORER
            else -> Personality.CURIOUS_FOODIE
        }

        return WrappedStats(
            daysLogged = daysLogged,
            meals = foods.size,
            daysElapsed = daysElapsed,
            percentOfDays = percent,
            daysPerMonth = daysPerMonth,
            totalKcal = totalKcal,
            pizzas = pizzas,
            topFoods = topFoods,
            distinctFoods = byName.size,
            favoriteMeal = favoriteMeal,
            firstLogHour = firstLogHour,
            badge = badge,
            totalProteinGrams = proteinTotal.roundToLong(),
            averageProteinGrams = averageProtein.roundToInt(),
            longestStreak = streak,
            busiestMonth = busiestMonth?.key,
            busiestMonthEntries = busiestMonth?.value ?: 0,
            water = water,
            weight = weight,
            workouts = workouts,
            personality = personality
        )
    }

    /** Longest run of consecutive days; between equal runs the later one. */
    fun longestStreak(sortedDays: List<LocalDate>): Streak? {
        if (sortedDays.isEmpty()) return null
        var best = Streak(1, sortedDays.first(), sortedDays.first())
        var runStart = sortedDays.first()
        var runLength = 1
        for (index in 1 until sortedDays.size) {
            val previous = sortedDays[index - 1]
            val current = sortedDays[index]
            if (current == previous) continue
            if (current == previous.plusDays(1)) runLength++ else {
                runStart = current
                runLength = 1
            }
            if (runLength >= best.days) best = Streak(runLength, runStart, current)
        }
        return best
    }

    /**
     * Only good news, the same rule on both platforms. With a goal weight at least
     * [MIN_WEIGHT_CHANGE_KG] from the first weigh-in, it counts when the year ended at least that
     * much closer to the goal weight (an overshoot that ends farther away does not). Otherwise
     * the lose / gain goal decides by direction, and maintain is never a change to celebrate.
     * Anything else is told without a number.
     */
    fun weightTrend(firstKg: Double, lastKg: Double, goal: WeightGoal, goalWeightKg: Double?): WeightTrend {
        val towards = if (goalWeightKg != null && goalWeightKg > 0 && abs(goalWeightKg - firstKg) >= MIN_WEIGHT_CHANGE_KG) {
            abs(lastKg - goalWeightKg) <= abs(firstKg - goalWeightKg) - MIN_WEIGHT_CHANGE_KG
        } else when (goal) {
            WeightGoal.LOSE -> lastKg <= firstKg - MIN_WEIGHT_CHANGE_KG
            WeightGoal.GAIN -> lastKg >= firstKg + MIN_WEIGHT_CHANGE_KG
            else -> false
        }
        return if (towards) WeightTrend.TOWARDS_GOAL else WeightTrend.NEUTRAL
    }

    private const val MIN_WEIGHT_CHANGE_KG = 0.05
}

data class WrappedInput(
    val foods: List<FoodEntry>,
    val water: List<WaterEntry> = emptyList(),
    val waterTrackingEnabled: Boolean = false,
    val waterGoalMl: Int = 2_000,
    val weights: List<WeightEntry> = emptyList(),
    val weightGoal: WeightGoal = WeightGoal.MAINTAIN,
    val goalWeightKg: Double? = null,
    /** Daily protein goal in grams; null or 0 when unknown. */
    val proteinGoal: Int? = null,
    val workoutSessions: List<WorkoutSession> = emptyList(),
    val importedWorkouts: List<ImportedHealthWorkout> = emptyList()
)

data class TopFood(val name: String, val count: Int)

data class Streak(val days: Int, val start: LocalDate, val end: LocalDate)

data class WaterStats(val totalMilliliters: Long, val daysGoalReached: Int, val daysWithWater: Int)

enum class WeightTrend { TOWARDS_GOAL, NEUTRAL }

data class WeightStats(val firstKg: Double, val lastKg: Double, val weighIns: Int, val trend: WeightTrend) {
    val changeKg: Double get() = abs(lastKg - firstKg)
}

data class WorkoutStats(val sessions: Int, val minutes: Long)

enum class RhythmBadge {
    EARLY_BIRD, ON_TIME, LATE_STARTER;

    companion object {
        /** Before 9:00 early, 9:00 to 11:59 on time, from 12:00 late. */
        fun forHour(hour: Int): RhythmBadge = when {
            hour < 9 -> EARLY_BIRD
            hour < 12 -> ON_TIME
            else -> LATE_STARTER
        }
    }
}

enum class Personality { STREAK_MASTER, PROTEIN_PRO, HYDRATION_HERO, EARLY_BIRD, EXPLORER, CURIOUS_FOODIE }

/**
 * At most eight, in this order; a card without its data, or for a feature the person doesn't
 * use, is left out (see [WrappedStats.cards]).
 */
enum class WrappedCard { INTRO, LOGS, FOOD, TOP_FOODS, RHYTHM, BEYOND, PERSONALITY, SUMMARY }

data class WrappedStats(
    val daysLogged: Int,
    val meals: Int,
    val daysElapsed: Int,
    val percentOfDays: Int,
    /** Days with food logged in each month, January first. */
    val daysPerMonth: List<Int>,
    val totalKcal: Long,
    val pizzas: Long,
    val topFoods: List<TopFood>,
    val distinctFoods: Int,
    val favoriteMeal: MealType?,
    val firstLogHour: Int?,
    val badge: RhythmBadge?,
    val totalProteinGrams: Long,
    val averageProteinGrams: Int,
    val longestStreak: Streak?,
    val busiestMonth: Month?,
    val busiestMonthEntries: Int,
    val water: WaterStats?,
    val weight: WeightStats?,
    val workouts: WorkoutStats?,
    val personality: Personality
) {
    val cards: List<WrappedCard>
        get() = WrappedCard.entries.filter { card ->
            when (card) {
                WrappedCard.LOGS -> daysLogged > 0
                WrappedCard.FOOD -> totalKcal > 0 || totalProteinGrams > 0
                WrappedCard.TOP_FOODS -> distinctFoods >= 3
                WrappedCard.RHYTHM -> firstLogHour != null && favoriteMeal != null && busiestMonth != null
                WrappedCard.BEYOND -> water != null || weight != null || workouts != null
                WrappedCard.INTRO, WrappedCard.PERSONALITY, WrappedCard.SUMMARY -> true
            }
        }

    /** The streak line (logs card, summary) only from two days in a row. */
    val showsStreak: Boolean get() = (longestStreak?.days ?: 0) >= 2
}
