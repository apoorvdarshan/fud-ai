package com.apoorvdarshan.calorietracker.services.challenge

import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeWeek
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What the Weekly Challenge is worked out from, with the goals Home shows now. */
data class WeeklyChallengeInputs(
    val foods: List<FoodEntry> = emptyList(),
    val water: List<WaterEntry> = emptyList(),
    val workoutBurns: List<WorkoutSession> = emptyList(),
    val healthWorkouts: List<ImportedHealthWorkout> = emptyList(),
    /** "Count workouts from Health Connect". */
    val countHealthWorkouts: Boolean = false,
    val healthConnected: Boolean = false,
    val calorieGoal: Int = 0,
    val proteinGoal: Int = 0,
    val waterTrackingEnabled: Boolean = false,
    val waterGoalMl: Int = 0,
    val waterUnit: WaterUnit = WaterUnit.Default
) {
    /** Whether there is anything for [countHealthWorkouts] to count, now or later. */
    val canCountHealthWorkouts: Boolean get() = healthConnected || healthWorkouts.isNotEmpty()

    fun week(weekStart: LocalDate, today: LocalDate, zone: ZoneId): WeeklyChallengeWeekScore =
        WeeklyChallengeAggregator.week(
            WeeklyChallengeAggregationInput(
                foods = foods,
                water = water,
                workoutBurns = workoutBurns,
                calorieGoal = calorieGoal,
                proteinGoal = proteinGoal,
                waterTrackingEnabled = waterTrackingEnabled,
                waterGoalMl = waterGoalMl,
                weekStart = weekStart,
                today = today,
                zoneId = zone,
                healthWorkoutDays = if (countHealthWorkouts) {
                    healthWorkouts.mapNotNullTo(mutableSetOf()) { it.diaryDate }
                } else {
                    emptySet()
                }
            )
        )

    /** This week so far, then last week. */
    fun weeks(today: LocalDate, zone: ZoneId): Pair<WeeklyChallengeWeekScore, WeeklyChallengeWeekScore> {
        val monday = WeeklyChallengeWeek.startFor(today)
        return week(monday, today, zone) to week(monday.minusWeeks(1), today, zone)
    }
}

/**
 * For people who joined: sends the week's totals when they changed since they were last sent, as
 * the app opens and closes, so the rankings don't wait for the Challenge page. Says nothing when
 * it fails.
 */
internal suspend fun AppContainer.sendWeeklyChallengeScoreIfChanged() = withContext(Dispatchers.Default) {
    if (!weeklyChallengeRepository.wantsQuietSend()) return@withContext
    val (thisWeek, lastWeek) = weeklyChallengeInputs().first().weeks(LocalDate.now(), ZoneId.systemDefault())
    weeklyChallengeRepository.sendIfChanged(thisWeek.aggregate, lastWeek.aggregate)
}

/** Food planned for later days isn't in it. */
internal fun AppContainer.weeklyChallengeInputs(): Flow<WeeklyChallengeInputs> {
    val diary = combine(
        foodRepository.loggedEntries, waterRepository.entries,
        workoutRepository.burnSessions, importedHealthWorkoutRepository.workouts
    ) { foods, water, burns, imported ->
        WeeklyChallengeInputs(foods, water, burns, imported)
    }
    val waterSettings = combine(prefs.waterTrackingEnabled, prefs.waterDailyGoalMl, prefs.waterUnit, ::Triple)
    val counted = weeklyChallengeRepository.state.map { it.countHealthWorkouts }.distinctUntilChanged()
    return combine(
        diary, profileRepository.profile, waterSettings, counted, prefs.healthConnectEnabled
    ) { inputs, profile, (tracking, goal, unit), countHealthWorkouts, healthConnected ->
        inputs.copy(
            countHealthWorkouts = countHealthWorkouts,
            healthConnected = healthConnected,
            calorieGoal = profile?.effectiveCalories ?: 0,
            proteinGoal = profile?.effectiveProtein ?: 0,
            waterTrackingEnabled = tracking,
            waterGoalMl = goal,
            waterUnit = unit
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)
}
