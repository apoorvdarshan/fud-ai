package com.apoorvdarshan.calorietracker.models

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** A set that counts: at least one rep, with or without a weight. */
data class GymSet(val reps: Int, val weightKg: Double?) {
    val volumeKg: Double get() = (weightKg ?: 0.0) * reps

    /** Epley, for 1 to 12 reps; above that it is a poor guess. */
    val estimatedMaxKg: Double?
        get() = when {
            weightKg == null || reps !in 1..12 -> null
            reps == 1 -> weightKg
            else -> weightKg * (1 + reps / 30.0)
        }
}

data class GymExercise(val itemId: String, val name: String, val muscles: List<String>, val sets: List<GymSet>)

/** A day with at least one counted set, and only the exercises that have one. */
data class GymDay(val date: LocalDate, val exercises: List<GymExercise>)

/** What was done in a week, or on average in several. */
data class GymTotals(val workouts: Double = 0.0, val sets: Double = 0.0, val volumeKg: Double = 0.0)

data class GymWeek(val start: LocalDate, val totals: GymTotals = GymTotals())

/** [average] is null when the four weeks before had no workout at all. */
data class GymComparison(val thisWeek: GymTotals, val average: GymTotals?)

data class GymMuscle(val name: String, val sets: Int, val setsPerWeek: Double)

data class GymTrainedExercise(val itemId: String, val name: String, val lastDay: LocalDate)

data class GymRecord(val date: LocalDate, val value: Double, val set: GymSet? = null)

data class GymRecords(
    val heaviest: GymRecord? = null,
    val bestEstimated: GymRecord? = null,
    val mostReps: GymRecord? = null,
    val bestVolume: GymRecord? = null
)

data class GymPoint(val date: LocalDate, val value: Double)

data class GymExerciseStats(
    /** The points are an estimated one-rep max in kg; false when they are reps. */
    val chartsEstimatedMax: Boolean,
    val points: List<GymPoint>,
    val records: GymRecords
)

/** Everything Progress's Strength section shows for one time range. */
data class GymOverview(
    val comparison: GymComparison,
    val weeks: List<GymWeek>,
    val muscles: List<GymMuscle>,
    val exercises: List<GymTrainedExercise>
)

/** Strength training over time, by the rules in shared/gym-stats/README.md. Mirrors iOS. */
object GymStats {
    /** Completed workouts don't say what is cardio, so it is looked up where the exercises come from. */
    fun cardioIds(state: WorkoutPersistedState, libraryCardioIds: Set<String>): Set<String> =
        (state.userExercises.asSequence() + state.customActivities + state.dayPlans.values.asSequence().flatMap { it.exercises })
            .filter { it.isCardio && it.itemId.isNotEmpty() }
            .mapTo(libraryCardioIds.toMutableSet()) { it.itemId }

    /** Every day with a counted set up to [today], oldest first, from the workouts the lift history uses. */
    fun days(state: WorkoutPersistedState, cardioIds: Set<String>, today: LocalDate = LocalDate.now()): List<GymDay> =
        state.completedSessions.groupBy { it.diaryDateKey }.mapNotNull { (key, sessions) ->
            val date = WorkoutDate.parse(key)?.takeIf { it <= today } ?: return@mapNotNull null
            val exercises = ExerciseLiftHistory.preferredSession(sessions)?.exercises.orEmpty().mapNotNull { exercise ->
                if (exercise.itemId in cardioIds) return@mapNotNull null
                val sets = exercise.sets.mapNotNull(::countedSet)
                if (sets.isEmpty()) null else GymExercise(exercise.itemId, exercise.name, exercise.targetMuscles, sets)
            }
            if (exercises.isEmpty()) null else GymDay(date, exercises)
        }.sortedBy { it.date }

    private fun countedSet(set: CompletedSet): GymSet? {
        val reps = set.reps.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        val weight = set.weight.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
        return GymSet(reps, weight?.let { if (set.weightUnit == WorkoutWeightUnit.KG) it else it / POUNDS_PER_KILOGRAM })
    }

    fun inUnit(kg: Double, unit: WorkoutWeightUnit): Double =
        if (unit == WorkoutWeightUnit.KG) kg else kg * POUNDS_PER_KILOGRAM

    /** The section is hidden until there is a counted set in the last year. */
    fun hasRecentWork(days: List<GymDay>, today: LocalDate = LocalDate.now()): Boolean =
        days.lastOrNull()?.let { it.date >= today.minusYears(1) } == true

    fun overview(
        days: List<GymDay>,
        start: LocalDate,
        end: LocalDate,
        firstDayOfWeek: DayOfWeek,
        today: LocalDate = LocalDate.now()
    ): GymOverview {
        val inRange = days.filter { it.date in start..end }
        // The time before the first workout ever would only water the average down.
        val from = days.firstOrNull()?.let { maxOf(start, it.date) } ?: start
        return GymOverview(
            comparison = comparison(days, firstDayOfWeek, today),
            weeks = weeks(days, start, end, firstDayOfWeek),
            muscles = muscles(inRange, ((ChronoUnit.DAYS.between(from, end) + 1) / 7.0).coerceAtLeast(1.0)),
            exercises = exercises(inRange)
        )
    }

    /** Every week from [start] to [end], whole, from the first one with a workout on. Weeks without one are there with 0. */
    fun weeks(days: List<GymDay>, start: LocalDate, end: LocalDate, firstDayOfWeek: DayOfWeek): List<GymWeek> {
        val range = weekStart(start, firstDayOfWeek)..weekStart(end, firstDayOfWeek)
        val byWeek = days.groupBy { weekStart(it.date, firstDayOfWeek) }.filterKeys { it in range }
        val first = byWeek.keys.minOrNull() ?: return emptyList()
        return generateSequence(first) { it.plusWeeks(1) }.takeWhile { it <= range.endInclusive }
            .map { GymWeek(it, totals(byWeek[it].orEmpty())) }.toList()
    }

    /** This week, and the average of the four weeks before with empty weeks as 0. */
    fun comparison(days: List<GymDay>, firstDayOfWeek: DayOfWeek, today: LocalDate = LocalDate.now()): GymComparison {
        val thisWeek = weekStart(today, firstDayOfWeek)
        val before = days.filter { it.date >= thisWeek.minusWeeks(4) && it.date < thisWeek }
        return GymComparison(
            thisWeek = totals(days.filter { it.date >= thisWeek }),
            average = if (before.isEmpty()) null else totals(before).let {
                GymTotals(it.workouts / 4, it.sets / 4, it.volumeKg / 4)
            }
        )
    }

    private fun totals(days: List<GymDay>): GymTotals {
        val sets = days.flatMap { day -> day.exercises.flatMap { it.sets } }
        return GymTotals(days.size.toDouble(), sets.size.toDouble(), sets.sumOf { it.volumeKg })
    }

    /** The sets of each main muscle, most first. */
    fun muscles(days: List<GymDay>, weeks: Double): List<GymMuscle> {
        val sets = mutableMapOf<String, Int>()
        for (exercise in days.flatMap { it.exercises }) {
            exercise.muscles.filter { it.isNotBlank() }.distinct()
                .forEach { sets[it] = (sets[it] ?: 0) + exercise.sets.size }
        }
        return sets.map { (name, count) -> GymMuscle(name, count, count / weeks) }
            .sortedWith(compareByDescending<GymMuscle> { it.sets }.thenBy { it.name })
    }

    /** Every exercise once, the one trained last first, with the name it had then. */
    fun exercises(days: List<GymDay>): List<GymTrainedExercise> =
        days.sortedByDescending { it.date }
            .flatMap { day -> day.exercises.map { GymTrainedExercise(it.itemId, it.name, day.date) } }
            .distinctBy { it.itemId.ifEmpty { ExerciseLiftHistory.normalizedName(it.name) } }

    /** The chart and the records of one exercise over all [days], or null when it has no counted set. */
    fun exercise(days: List<GymDay>, itemId: String, name: String): GymExerciseStats? {
        val setsByDay = days.mapNotNull { day ->
            val sets = day.exercises.filter { ExerciseLiftHistory.matches(itemId, name, it.itemId, it.name) }.flatMap { it.sets }
            if (sets.isEmpty()) null else day.date to sets
        }
        if (setsByDay.isEmpty()) return null
        val hasWeight = setsByDay.any { (_, sets) -> sets.any { it.weightKg != null } }
        return GymExerciseStats(
            chartsEstimatedMax = hasWeight,
            points = setsByDay.mapNotNull { (date, sets) ->
                val value = if (hasWeight) sets.mapNotNull { it.estimatedMaxKg }.maxOrNull() else sets.maxOf { it.reps }.toDouble()
                value?.let { GymPoint(date, it) }
            },
            records = GymRecords(
                heaviest = record(setsByDay, { it.weightKg }, { it.reps.toDouble() }),
                bestEstimated = record(setsByDay, { it.estimatedMaxKg }),
                mostReps = record(setsByDay, { it.reps.toDouble() }, { it.weightKg ?: 0.0 }),
                bestVolume = setsByDay.map { (date, sets) -> GymRecord(date, sets.sumOf { it.volumeKg }) }
                    .filter { it.value > 0 }
                    .reduceOrNull { best, next -> if (next.value > best.value + TIE) next else best }
            )
        )
    }

    /** The set with the highest [value], then the highest [second]. The earliest one keeps a tie. */
    private fun record(
        setsByDay: List<Pair<LocalDate, List<GymSet>>>,
        value: (GymSet) -> Double?,
        second: (GymSet) -> Double = { 0.0 }
    ): GymRecord? {
        var best: GymRecord? = null
        for ((date, sets) in setsByDay) for (set in sets) {
            val current = value(set) ?: continue
            val previous = best
            val ahead = if (previous == null) 1.0 else current - previous.value
            if (ahead > TIE || (ahead > -TIE && second(set) > second(previous!!.set!!) + TIE)) {
                best = GymRecord(date, current, set)
            }
        }
        return best
    }

    private fun weekStart(day: LocalDate, firstDayOfWeek: DayOfWeek): LocalDate =
        day.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))

    private const val POUNDS_PER_KILOGRAM = 2.204_622_621_8

    /** Closer than this is the same weight: sums and pounds don't come out exact. */
    private const val TIE = 1e-6
}
