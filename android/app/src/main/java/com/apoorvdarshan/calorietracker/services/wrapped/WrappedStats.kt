package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sign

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

    /** Opens by itself once: in the season, for someone eligible, until Close on the last card. */
    fun shouldShowAutomatically(today: LocalDate, onboarded: Boolean, completed: Boolean, daysLogged: Int): Boolean =
        isInSeason(today) && !completed && isEligible(onboarded, daysLogged)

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
        val bestProteinDay = foodsByDay
            .map { (date, entries) -> date to entries.sumOf { it.protein.takeIf { p -> p.isFinite() && p > 0 } ?: 0.0 } }
            .sortedWith(compareByDescending<Pair<LocalDate, Double>> { it.second }.thenBy { it.first })
            .firstOrNull()
            ?.takeIf { it.second > 0 }
            ?.let { DayAmount(it.first, it.second.roundToInt()) }
        val averageProtein = if (daysLogged > 0) proteinTotal / daysLogged else 0.0

        val streak = longestStreak(loggedDays)

        val monthCounts = foods.groupingBy { day(it.timestamp).month }.eachCount()
        val busiestMonth = monthCounts.entries
            .sortedWith(compareByDescending<Map.Entry<Month, Int>> { it.value }.thenByDescending { it.key.value })
            .firstOrNull()
        val weekdayCounts = foods.groupingBy { day(it.timestamp).dayOfWeek }.eachCount()
        val busiestWeekday = weekdayCounts.entries
            .sortedWith(compareByDescending<Map.Entry<DayOfWeek, Int>> { it.value }.thenBy { it.key.value })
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

        val sessions = input.workoutSessions.filter { inYear(it.startedAt) }
        val imported = input.importedWorkouts.filter { inYear(it.startedAt) }
        val workouts = if (sessions.isEmpty() && imported.isEmpty()) null else WorkoutStats(
            sessions = sessions.size + imported.size,
            minutes = sessions.sumOf { it.durationMinutes.toLong() } + imported.sumOf { it.durationMinutes.toLong() }
        )

        val personality = when {
            (streak?.days ?: 0) >= STREAK_MASTER_DAYS -> Personality.STREAK_MASTER
            (input.proteinGoal ?: 0) > 0 && daysLogged > 0 && averageProtein >= input.proteinGoal!! -> Personality.PROTEIN_PRO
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
            bestProteinDay = bestProteinDay,
            averageProteinGrams = averageProtein.roundToInt(),
            longestStreak = streak,
            busiestMonth = busiestMonth?.key,
            busiestMonthEntries = busiestMonth?.value ?: 0,
            busiestWeekday = busiestWeekday?.key,
            busiestWeekdayEntries = busiestWeekday?.value ?: 0,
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
     * Only good news: the change counts as progress when it heads the way the goal weight (or,
     * without one, the lose / gain goal) points. Anything else is told without a number.
     */
    fun weightTrend(firstKg: Double, lastKg: Double, goal: WeightGoal, goalWeightKg: Double?): WeightTrend {
        val change = lastKg - firstKg
        if (abs(change) < MIN_WEIGHT_CHANGE_KG) return WeightTrend.NEUTRAL
        val wanted = when {
            goalWeightKg != null && goalWeightKg > 0 && abs(goalWeightKg - firstKg) >= MIN_WEIGHT_CHANGE_KG ->
                sign(goalWeightKg - firstKg)
            goal == WeightGoal.LOSE -> -1.0
            goal == WeightGoal.GAIN -> 1.0
            else -> 0.0
        }
        return if (wanted != 0.0 && sign(change) == wanted) WeightTrend.TOWARDS_GOAL else WeightTrend.NEUTRAL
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

data class DayAmount(val date: LocalDate, val grams: Int)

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

/** The fixed order; a card without its data is left out (see [WrappedStats.cards]). */
enum class WrappedCard { INTRO, DAYS, ENERGY, TOP_FOODS, RHYTHM, PROTEIN, STREAK, BUSIEST, WATER, WEIGHT, WORKOUTS, PERSONALITY, SUMMARY }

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
    val bestProteinDay: DayAmount?,
    val averageProteinGrams: Int,
    val longestStreak: Streak?,
    val busiestMonth: Month?,
    val busiestMonthEntries: Int,
    val busiestWeekday: DayOfWeek?,
    val busiestWeekdayEntries: Int,
    val water: WaterStats?,
    val weight: WeightStats?,
    val workouts: WorkoutStats?,
    val personality: Personality
) {
    val cards: List<WrappedCard>
        get() = WrappedCard.entries.filter { card ->
            when (card) {
                WrappedCard.TOP_FOODS -> distinctFoods >= 3
                WrappedCard.RHYTHM -> firstLogHour != null && favoriteMeal != null
                WrappedCard.PROTEIN -> bestProteinDay != null
                WrappedCard.STREAK -> (longestStreak?.days ?: 0) >= 2
                WrappedCard.BUSIEST -> busiestMonth != null && busiestWeekday != null
                WrappedCard.WATER -> water != null
                WrappedCard.WEIGHT -> weight != null
                WrappedCard.WORKOUTS -> workouts != null
                else -> true
            }
        }
}
