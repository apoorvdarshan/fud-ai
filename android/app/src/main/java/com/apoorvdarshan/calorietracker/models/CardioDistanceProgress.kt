package com.apoorvdarshan.calorietracker.models

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** One workout with a distance, logged by hand or imported. */
data class CardioDistanceEntry(
    val sport: CardioSport,
    val day: LocalDate,
    val meters: Double,
    /** Null when only the distance is known; it then counts for the week's distance, not its pace. */
    val seconds: Double?
)

data class CardioDistanceWeek(
    val start: LocalDate,
    val meters: Double = 0.0,
    /** Distance and time of the workouts that have both. */
    val timedMeters: Double = 0.0,
    val timedSeconds: Double = 0.0
) {
    fun rate(rate: CardioRate, metric: Boolean): Double? {
        if (timedMeters <= 0.0 || timedSeconds <= 0.0) return null
        return CardioDistance.rateOf(rate, timedMeters, timedSeconds, metric)
    }
}

data class CardioDistanceComparison(val thisWeek: Double, val average: Double)

/** The numbers of Progress's Distance section, by the rules in shared/cardio/README.md. Mirrors iOS. */
object CardioDistanceProgress {
    /** Every workout with a distance up to [today], one that was also imported only once. */
    fun entries(
        plans: Map<String, WorkoutDayPlan>,
        sessions: List<WorkoutSession>,
        imported: List<ImportedHealthWorkout>,
        today: LocalDate = LocalDate.now()
    ): List<CardioDistanceEntry> {
        fun day(key: String) = WorkoutDate.parse(key)?.takeIf { it <= today }

        val logged = mutableListOf<CardioDistanceEntry>()
        for ((key, plan) in plans) {
            val withDistance = plan.exercises.filter { it.distance != null }
            if (withDistance.isEmpty()) continue
            val day = day(key) ?: continue
            withDistance.mapNotNullTo(logged) { exercise ->
                val sport = CardioDistance.sport(exercise.itemId) ?: return@mapNotNullTo null
                CardioDistanceEntry(sport, day, exercise.distance!!, exercise.timer?.savedSeconds?.takeIf { it > 0 })
            }
        }
        // The diary is what is edited; a completed workout only speaks for a day the diary no longer has.
        sessions.filter { it.diaryDateKey !in plans }.groupBy { it.diaryDateKey }.forEach { (key, ofDay) ->
            val day = day(key) ?: return@forEach
            val session = ofDay.maxWith(compareBy<WorkoutSession> { it.healthSyncVersion ?: 0 }.thenBy { it.completedAt })
            session.exercises.mapNotNullTo(logged) { exercise ->
                val sport = CardioDistance.sport(exercise.itemId) ?: return@mapNotNullTo null
                val meters = exercise.distance ?: return@mapNotNullTo null
                CardioDistanceEntry(sport, day, meters, exercise.durationSeconds?.takeIf { it.isFinite() && it > 0 })
            }
        }

        val recorded = imported.mapNotNull { workout ->
            val meters = workout.distance ?: return@mapNotNull null
            val sport = workout.cardioSport ?: return@mapNotNull null
            val day = workout.diaryDate?.takeIf { it <= today } ?: return@mapNotNull null
            CardioDistanceEntry(sport, day, meters, workout.durationSeconds.toDouble().takeIf { it > 0 })
        }
        // An imported workout stands for one logged by hand, so a second run of the same length stays.
        for (workout in recorded) {
            logged.filter {
                it.sport == workout.sport && it.day == workout.day && abs(it.meters - workout.meters) <= workout.meters * 0.1
            }.minByOrNull { abs(it.meters - workout.meters) }?.let(logged::remove)
        }
        return (logged + recorded).sortedBy { it.day }
    }

    /** The sports of the last year, the one with the most workouts first. None hides the section. */
    fun sports(entries: List<CardioDistanceEntry>, today: LocalDate = LocalDate.now()): List<CardioSport> {
        val counts = entries.filter { it.day >= today.minusYears(1) }.groupingBy { it.sport }.eachCount()
        // The order of the enum breaks ties.
        return CardioSport.entries.filter { it in counts }.sortedByDescending { counts[it] }
    }

    /** Every week from [start] to [end], whole, from the first one with a workout on. Weeks without one are there with 0. */
    fun weeks(
        entries: List<CardioDistanceEntry>,
        sport: CardioSport,
        start: LocalDate,
        end: LocalDate,
        firstDayOfWeek: DayOfWeek
    ): List<CardioDistanceWeek> {
        val range = weekStart(start, firstDayOfWeek)..weekStart(end, firstDayOfWeek)
        val byWeek = entries.filter { it.sport == sport }
            .groupBy { weekStart(it.day, firstDayOfWeek) }
            .filterKeys { it in range }
            .mapValues { (week, workouts) ->
                val timed = workouts.filter { it.seconds != null }
                CardioDistanceWeek(week, workouts.sumOf { it.meters }, timed.sumOf { it.meters }, timed.sumOf { it.seconds ?: 0.0 })
            }
        val first = byWeek.keys.minOrNull() ?: return emptyList()
        return generateSequence(first) { it.plusWeeks(1) }.takeWhile { it <= range.endInclusive }
            .map { byWeek[it] ?: CardioDistanceWeek(it) }.toList()
    }

    /** This week's meters, and the average of the four weeks before with empty weeks as 0. */
    fun comparison(
        entries: List<CardioDistanceEntry>,
        sport: CardioSport,
        firstDayOfWeek: DayOfWeek,
        today: LocalDate = LocalDate.now()
    ): CardioDistanceComparison {
        val thisWeek = weekStart(today, firstDayOfWeek)
        val ofSport = entries.filter { it.sport == sport }
        return CardioDistanceComparison(
            thisWeek = ofSport.filter { it.day >= thisWeek }.sumOf { it.meters },
            average = ofSport.filter { it.day >= thisWeek.minusWeeks(4) && it.day < thisWeek }.sumOf { it.meters } / 4
        )
    }

    private fun weekStart(day: LocalDate, firstDayOfWeek: DayOfWeek): LocalDate =
        day.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
}
