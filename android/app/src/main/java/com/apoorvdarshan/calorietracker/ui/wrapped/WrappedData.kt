package com.apoorvdarshan.calorietracker.ui.wrapped

import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.UpdateAsk
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.services.wrapped.Wrapped2026
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedInput
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedLaunchPlan
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The year's numbers plus the units the person reads them in. */
data class WrappedData(
    val stats: WrappedStats,
    val energyUnit: EnergyUnit,
    val waterUnit: WaterUnit,
    val weightMetric: Boolean
)

/** What the launch chain should do about Wrapped on this launch. */
sealed interface WrappedLaunchStep {
    data object None : WrappedLaunchStep
    data class ShowWrapped(val data: WrappedData) : WrappedLaunchStep
    /** Known to qualify: open the stories now, over their loading screen, and read the year. */
    data object ShowWrappedWhileLoading : WrappedLaunchStep
    data class ShowFollowUps(val step: Int) : WrappedLaunchStep
}

object WrappedLoader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val inFlightLock = Mutex()
    private var inFlight: Pair<AppContainer, Deferred<WrappedData>>? = null

    /**
     * The year, read from the app's own stores (nothing leaves the phone). Callers that ask while
     * a read is already running (the launch check, the pop-up chain, the Progress banner, the
     * reminder) share it instead of each reading the whole diary again. Each read also records
     * whether the person qualifies, so the next launch can open the stories at once.
     */
    suspend fun load(container: AppContainer, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): WrappedData {
        val read = inFlightLock.withLock {
            inFlight?.takeIf { (owner, read) -> owner === container && read.isActive }?.second
                ?: scope.async { read(container, now, zone) }.also { inFlight = container to it }
        }
        return read.await()
    }

    private suspend fun read(container: AppContainer, now: Instant, zone: ZoneId): WrappedData =
        withContext(Dispatchers.Default) {
            val prefs = container.prefs
            val profile = container.profileRepository.profile.first()
            val input = WrappedInput(
                foods = container.foodRepository.loggedEntries.first(),
                water = container.waterRepository.entries.first(),
                waterTrackingEnabled = prefs.waterTrackingEnabled.first(),
                waterGoalMl = prefs.waterDailyGoalMl.first(),
                weights = container.weightRepository.entries.first(),
                weightGoal = profile?.goal ?: WeightGoal.MAINTAIN,
                goalWeightKg = profile?.goalWeightKg,
                proteinGoal = profile?.effectiveProtein,
                workoutSessions = container.workoutRepository.completedSessions.first(),
                importedWorkouts = container.importedHealthWorkoutRepository.workouts.first()
            )
            val data = WrappedData(
                stats = Wrapped2026.compute(input, now, zone),
                energyUnit = prefs.energyUnit.first(),
                waterUnit = prefs.waterUnit.first(),
                weightMetric = prefs.weightUnit.first() == "kg"
            )
            if (Wrapped2026.isInSeason(now.atZone(zone).toLocalDate())) {
                runCatching { prefs.setWrapped2026Eligible(data.stats.daysLogged >= Wrapped2026.MIN_DAYS_LOGGED) }
            }
            data
        }

    /**
     * Wrapped while it is due, else the pop-ups after it that were not moved past yet
     * ([WrappedLaunchPlan]). Only reads the year when it is not already known that the person
     * qualifies.
     */
    suspend fun launchStep(container: AppContainer, today: LocalDate = LocalDate.now()): WrappedLaunchStep {
        if (!Wrapped2026.isInSeason(today)) return WrappedLaunchStep.None
        // One read of the store: on a long diary each separate read waits behind the decoding.
        val saved = container.prefs.wrapped2026LaunchPrefs()
        val plan = WrappedLaunchPlan.plan(
            today = today,
            onboarded = saved.onboarded,
            hidden = saved.hidden,
            completed = saved.completed,
            nextFollowUpStep = WrappedFollowUp.nextStep(saved.followUpStep, saved.asked),
            knownEligible = saved.eligible
        )
        return when (plan) {
            WrappedLaunchPlan.Plan.Nothing -> WrappedLaunchStep.None
            is WrappedLaunchPlan.Plan.FollowUps -> WrappedLaunchStep.ShowFollowUps(plan.step)
            WrappedLaunchPlan.Plan.OpenWhileLoading -> WrappedLaunchStep.ShowWrappedWhileLoading
            WrappedLaunchPlan.Plan.LoadThenDecide -> {
                val data = runCatching { load(container) }.getOrNull() ?: return WrappedLaunchStep.None
                if (Wrapped2026.shouldShowAutomatically(today, onboarded = true, completed = false, daysLogged = data.stats.daysLogged)) {
                    WrappedLaunchStep.ShowWrapped(data)
                } else WrappedLaunchStep.None
            }
        }
    }

    /** For the Progress banner: the data while the season lasts and the person qualifies. */
    suspend fun bannerData(container: AppContainer, today: LocalDate = LocalDate.now()): WrappedData? {
        if (!Wrapped2026.isInSeason(today) || !container.prefs.hasCompletedOnboarding.first()) return null
        if (container.prefs.wrapped2026Hidden.first()) return null
        val data = runCatching { load(container) }.getOrNull() ?: return null
        return data.takeIf { Wrapped2026.showsBanner(today, onboarded = true, daysLogged = it.stats.daysLogged, hidden = false) }
    }
}

/** Which Wrapped is on screen: the first showing (pop-ups after Close) or a replay without them. */
enum class WrappedShowing { NONE, FIRST, REPLAY }

/**
 * The four pop-ups after the summary card, in order. One whose [ask] another update pop-up
 * already made is left out.
 */
enum class WrappedFollowUp(val ask: UpdateAsk? = null) {
    FOLLOW(UpdateAsk.FOLLOW),
    SUPPORT(UpdateAsk.SUPPORT),
    PLANS,
    RATE;

    companion object {
        /** The first pop-up from [step] (how many were moved past) on that is left to show, or null. */
        fun nextStep(step: Int, askedBefore: Set<UpdateAsk>): Int? =
            entries.drop(step).firstOrNull { it.ask !in askedBefore }?.ordinal
    }
}

/**
 * Debug builds only: "adb shell am start ... --ez debug_wrapped true" opens Wrapped with sample
 * data ("debug_wrapped_card" starts at a card, "debug_wrapped_followup" at one of the pop-ups,
 * "debug_wrapped_sparse" uses a light diary, "debug_wrapped_real" this phone's own data).
 * Nothing it shows is saved.
 */
object WrappedDebug {
    data class Request(val startCard: Int = 0, val followUp: Int? = null, val sparse: Boolean = false, val real: Boolean = false)

    val request = MutableStateFlow<Request?>(null)

    fun sample(sparse: Boolean = false, zone: ZoneId = ZoneId.systemDefault()): WrappedData {
        val foods = mutableListOf<FoodEntry>()
        val names = listOf("Greek yogurt", "Banana", "Chicken rice bowl", "Oat latte", "Avocado toast", "Paneer tikka", "Masala dosa", "Salmon poke")
        var date = LocalDate.of(2026, 1, 1)
        var index = 0
        while (date.isBefore(LocalDate.of(2026, 12, 16))) {
            val skip = if (sparse) index % 3 != 0 else (index % 11 == 5 || (date.monthValue == 4 && date.dayOfMonth < 20))
            if (!skip) {
                val meals = if (sparse) 1 else 3 + index % 2
                repeat(meals) { meal ->
                    val hour = listOf(7, 13, 20, 16)[meal]
                    val name = names[(index * 3 + meal * 5) % names.size]
                    foods += FoodEntry(
                        name = name,
                        calories = 380 + (index * 37 + meal * 91) % 420,
                        protein = 18.0 + (index * 7 + meal * 5) % 30,
                        carbs = 40.0,
                        fat = 15.0,
                        timestamp = LocalDateTime.of(date, java.time.LocalTime.of(hour, 10)).atZone(zone).toInstant(),
                        source = FoodSource.MANUAL,
                        mealType = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK)[meal]
                    )
                }
            }
            index++
            date = date.plusDays(1)
        }
        val water = if (sparse) emptyList() else (0 until 300).map {
            WaterEntry(date = LocalDate.of(2026, 1, 1).plusDays(it.toLong()).atTime(10, 0).atZone(zone).toInstant(), milliliters = 1_600 + (it * 53) % 900)
        }
        val weights = if (sparse) emptyList() else (0 until 12).map {
            WeightEntry(date = LocalDate.of(2026, 1 + it, 3).atTime(7, 0).atZone(zone).toInstant(), weightKg = 84.0 - it * 0.55)
        }
        val workouts = if (sparse) emptyList() else (0 until 64).map {
            val start = LocalDate.of(2026, 1, 2).plusDays(it * 5L).atTime(18, 0).atZone(zone).toInstant()
            WorkoutSession(diaryDateKey = "2026-01-01", startedAt = start, completedAt = start.plusSeconds(2_700), durationSeconds = 2_700, exercises = emptyList())
        }
        val input = WrappedInput(
            foods = foods, water = water, waterTrackingEnabled = !sparse, waterGoalMl = 2_000,
            weights = weights, weightGoal = WeightGoal.LOSE, proteinGoal = 140, workoutSessions = workouts
        )
        val now = LocalDate.of(2026, 12, 16).atTime(12, 0).atZone(zone).toInstant()
        return WrappedData(Wrapped2026.compute(input, now, zone), EnergyUnit.KCAL, WaterUnit.MILLILITERS, weightMetric = true)
    }
}
