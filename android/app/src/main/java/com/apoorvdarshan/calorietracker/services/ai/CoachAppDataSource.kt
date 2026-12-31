package com.apoorvdarshan.calorietracker.services.ai

import android.content.res.Configuration
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.importedWorkoutTypeLabel
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import com.apoorvdarshan.calorietracker.services.challenge.weeklyChallengeInputs
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.insights.DietQuality
import com.apoorvdarshan.calorietracker.services.insights.DietQualityComponent
import com.apoorvdarshan.calorietracker.services.insights.DietQualityGrade
import com.apoorvdarshan.calorietracker.services.insights.DietReason
import com.apoorvdarshan.calorietracker.services.insights.HealthInsightsFormat
import com.apoorvdarshan.calorietracker.services.insights.HealthInsightsInputs
import com.apoorvdarshan.calorietracker.services.insights.HealthInsightsWindow
import com.apoorvdarshan.calorietracker.services.insights.WaterReason
import com.apoorvdarshan.calorietracker.services.voice.VoiceToolExecutor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Reads the app's stores for the lookups in [CoachAppData]. Coach chat and Live Voice share it.
 * It only reads: no new permission is asked for, and nothing about other Challenge participants,
 * API keys or server addresses is ever part of an answer.
 */
class CoachAppDataSource(private val container: AppContainer) : CoachAppDataReader {
    private val prefs = container.prefs

    override suspend fun answer(name: String, from: String?, to: String?): Map<String, Any?>? {
        if (name !in CoachAppData.toolNames) return null
        val zone = ZoneId.systemDefault()
        // Food and water are on the diary's day, which can start later than the calendar's.
        val isDiary = name == "get_nutrition_totals" || name == "get_water_history"
        val today = if (isDiary) DiaryDay.today(zone = zone) else LocalDate.now(zone)
        val days = CoachAppData.Days.of(from, to, today)
        return withContext(Dispatchers.Default) {
            when (name) {
                "get_nutrition_totals" -> CoachAppData.answer(nutrition(days, zone), days)
                "get_water_history" -> CoachAppData.answer(water(days, zone), days)
                "get_steps" -> CoachAppData.answer(steps(days), days)
                "get_health_workouts" -> CoachAppData.answer(healthWorkouts(zone), days)
                "get_body_measurements" ->
                    CoachAppData.answer(measurements(zone), days.takeUnless { from.isNullOrBlank() && to.isNullOrBlank() })
                "get_saved_foods" -> CoachAppData.answer(savedFoods(zone))
                "get_insights" -> CoachAppData.answer(insights(today, zone))
                "get_app_guide" -> CoachAppData.guide(settings())
                else -> null
            }
        }
    }

    // MARK: - Logs

    private suspend fun profile(): UserProfile? = container.profileRepository.current()

    private suspend fun nutrition(days: CoachAppData.Days, zone: ZoneId): CoachAppData.Nutrition {
        val profile = profile()
        val goals = prefs.optionalNutrientGoals.first()
        return CoachAppData.Nutrition(
            calories = profile?.effectiveCalories ?: 0,
            protein = profile?.effectiveProtein ?: 0,
            carbs = profile?.effectiveCarbs ?: 0,
            fat = profile?.effectiveFat ?: 0,
            goals = OptionalNutrient.entries.map {
                CoachAppData.Nutrition.Goal(goalKey(it), goals.goalFor(it), isLimit = it in LIMITS)
            },
            days = nutritionDays(container.foodRepository.loggedEntries.first(), days, zone)
        )
    }

    private suspend fun water(days: CoachAppData.Days, zone: ZoneId) = CoachAppData.Water(
        isTracked = prefs.waterTrackingEnabled.first(),
        goalMl = prefs.waterDailyGoalMl.first(),
        days = container.waterRepository.entries.first()
            .groupBy { it.date.atZone(zone).toLocalDate() }
            .filterKeys { it in days.from..days.to }
            .map { (day, entries) -> CoachAppData.Amount(day.toString(), entries.sumOf { it.milliliters }) }
    )

    private suspend fun stepsReadable(): Boolean = prefs.healthConnectEnabled.first() && container.health.hasStepsRead()

    private suspend fun steps(days: CoachAppData.Days): CoachAppData.Steps {
        if (!stepsReadable()) return CoachAppData.Steps(isConnected = false, days = emptyList())
        return CoachAppData.Steps(
            isConnected = true,
            days = container.health.readDailyStepTotals(days.from, days.to)
                .map { (day, steps) -> CoachAppData.Amount(day.toString(), steps) }
        )
    }

    private suspend fun healthWorkouts(zone: ZoneId): CoachAppData.HealthWorkouts {
        // The model reads English, whatever language the app is in.
        val english = container.appContext.createConfigurationContext(
            Configuration(container.appContext.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        )
        val workouts = container.importedHealthWorkoutRepository.workouts.first()
        return CoachAppData.HealthWorkouts(
            isConnected = prefs.healthConnectEnabled.first() || container.coros.isConnected() || workouts.isNotEmpty(),
            workouts = workouts.map { workout ->
                val start = workout.startedAt.atZone(zone)
                CoachAppData.HealthWorkouts.Workout(
                    day = workout.diaryDateKey,
                    time = if (workout.startTimeKnown) CoachAppData.clock(start.hour * 60 + start.minute) else null,
                    activity = english.getString(importedWorkoutTypeLabel(workout.exerciseType)),
                    minutes = workout.durationMinutes,
                    calories = workout.activeCalories,
                    distanceMeters = workout.distance,
                    source = workout.sourceName ?: workout.deviceName
                )
            }
        )
    }

    private suspend fun measurements(zone: ZoneId): List<CoachAppData.Measurement> {
        val profile = profile()
        return container.bodyMeasurementRepository.entries.first().filter { it.hasAnyValue }.map { entry ->
            CoachAppData.Measurement(
                day = entry.date.atZone(zone).toLocalDate().toString(),
                values = listOf(
                    "neck_cm" to entry.neckCm,
                    "waist_cm" to entry.waistCm,
                    "hips_cm" to entry.hipsCm,
                    "chest_cm" to entry.chestCm,
                    "upper_arm_cm" to entry.upperArmCm,
                    "thigh_cm" to entry.thighCm,
                    "calf_cm" to entry.calfCm,
                    "wrist_cm" to entry.wristCm,
                    "waist_to_hip" to entry.waistToHipRatio,
                    "waist_to_height" to profile?.let { entry.waistToHeightRatio(it.heightCm) },
                    "navy_body_fat_percent" to profile?.let { entry.usNavyBodyFatPercent(it.gender, it.heightCm) }
                ).mapNotNull { (key, value) -> value?.let { key to it } }.toMap(),
                frame = profile?.let { entry.wristFrame(it.gender, it.heightCm) }?.label?.lowercase(Locale.ROOT)
            )
        }
    }

    private suspend fun savedFoods(zone: ZoneId): CoachAppData.SavedFoods {
        fun saved(entry: FoodEntry) = CoachAppData.SavedFoods.Food(
            name = entry.name,
            calories = entry.calories,
            protein = entry.protein,
            carbs = entry.carbs,
            fat = entry.fat,
            serving = VoiceToolExecutor.servingText(entry)
        )
        val now = Instant.now()
        return CoachAppData.SavedFoods(
            favorites = container.foodRepository.favorites.first().map(::saved),
            repeating = container.repeatingFoods.foods.first().map {
                CoachAppData.SavedFoods.Repeating(
                    food = saved(it.food),
                    meal = it.mealType.name.lowercase(Locale.ROOT),
                    weekdays = it.scheduledDays.map { day -> day.value }.sorted(),
                    minuteOfDay = it.minuteOfDay,
                    isPaused = it.paused
                )
            },
            planned = container.foodRepository.entries.first()
                .filter { FoodPlanning.isPlanned(it, now, zone) }
                .sortedBy { it.timestamp }
                .map {
                    CoachAppData.SavedFoods.Planned(
                        food = saved(it),
                        meal = it.mealType.name.lowercase(Locale.ROOT),
                        day = it.timestamp.atZone(zone).toLocalDate().toString()
                    )
                }
        )
    }

    // MARK: - What the app works out

    private suspend fun insights(today: LocalDate, zone: ZoneId): CoachAppData.Insights {
        val foods = container.foodRepository.loggedEntries.first()
        val weights = container.weightRepository.entries.first()
        val profile = profile()
        val isDietShown = prefs.showDietQualityScore.first()
        val isHealthAgeShown = prefs.showHealthAge.first()
        val maintenance = profile?.let { maintenance(it, foods, weights, today, zone) }
        val diaryToday = DiaryDay.today(zone = zone)
        val loggedDays = foods.mapTo(HashSet()) { it.timestamp.atZone(zone).toLocalDate() }
        val challenge = container.weeklyChallengeRepository.stateSnapshot()
        val (thisWeek, lastWeek) = container.weeklyChallengeInputs().first().weeks(today, zone)
        return CoachAppData.Insights(
            streakDays = streak(loggedDays, diaryToday),
            hasLoggedToday = diaryToday in loggedDays,
            maintenance = maintenance?.calories ?: 0,
            maintenanceFromLogs = maintenance?.isFromLogs == true,
            calorieGoal = profile?.effectiveCalories ?: 0,
            isDietShown = isDietShown,
            dietLast7Days = if (isDietShown) diet(foods, today.minusDays(6), today, zone) else null,
            dietLast28Days = if (isDietShown) diet(foods, today.minusDays(27), today, zone) else null,
            isHealthAgeShown = isHealthAgeShown,
            healthAge = profile?.takeIf { isHealthAgeShown }?.let { healthAge(it, foods, weights, today, zone) },
            challenge = CoachAppData.Insights.Challenge(
                isJoined = challenge.profile != null && !challenge.pendingRemoteDeletion,
                weekStart = thisWeek.aggregate.weekStart,
                points = CoachAppData.Insights.Challenge.Points(
                    workouts = thisWeek.points.activity,
                    nutrition = thisWeek.points.nutrition,
                    logging = thisWeek.points.consistency,
                    water = thisWeek.points.hydration
                ),
                lastWeekTotal = lastWeek.points.total
            )
        )
    }

    private fun diet(foods: List<FoodEntry>, start: LocalDate, end: LocalDate, zone: ZoneId): CoachAppData.Insights.Diet? {
        val result = DietQuality.scoreRange(foods, start, end, zone)
        val score = result.rounded ?: return null
        return CoachAppData.Insights.Diet(
            score = score,
            grade = when (DietQuality.grade(score)) {
                DietQualityGrade.EXCELLENT -> "excellent"
                DietQualityGrade.GOOD -> "good"
                DietQualityGrade.FAIR -> "fair"
                DietQualityGrade.NEEDS_WORK -> "needs work"
            },
            scoredDays = result.scoredDays,
            weakest = when (result.lowest) {
                null -> null
                DietQualityComponent.FIBER -> "fiber"
                DietQualityComponent.FAT_QUALITY -> "fat quality"
                DietQualityComponent.MICRONUTRIENTS -> "vitamins and minerals"
                DietQualityComponent.PROTEIN -> "protein"
                DietQualityComponent.OMEGA3 -> "omega-3"
                DietQualityComponent.ADDED_SUGAR -> "added sugar"
                DietQualityComponent.SATURATED_FAT -> "saturated fat"
                DietQualityComponent.SODIUM -> "sodium"
            }
        )
    }

    private suspend fun healthAge(
        profile: UserProfile,
        foods: List<FoodEntry>,
        weights: List<WeightEntry>,
        today: LocalDate,
        zone: ZoneId
    ): CoachAppData.Insights.HealthAge? {
        val window = HealthInsightsWindow.endingOn(today)
        val tracksWater = prefs.waterTrackingEnabled.first()
        val input = HealthInsightsInputs.input(
            profile = profile,
            today = today,
            zone = zone,
            weights = weights,
            bodyFats = container.bodyFatRepository.entries.first(),
            sessions = container.workoutRepository.completedSessions.first(),
            imported = container.importedHealthWorkoutRepository.workouts.first(),
            foods = foods,
            stepDays = if (stepsReadable()) container.health.readDailyStepTotals(window.start, window.end) else null,
            water = container.waterRepository.entries.first(),
            waterTrackingEnabled = tracksWater,
            waterGoalMl = prefs.waterDailyGoalMl.first()
        )
        val snapshot = HealthInsightsInputs.snapshot(input, tracksWater) ?: return null
        val estimate = snapshot.estimate
        return CoachAppData.Insights.HealthAge(
            years = estimate.wholeYears,
            age = input.ageYears,
            factors = listOf(
                CoachAppData.Insights.HealthAge.Factor("weight", estimate.weightYears, isKnown = true),
                CoachAppData.Insights.HealthAge.Factor("activity", estimate.activityYears, isKnown = true),
                CoachAppData.Insights.HealthAge.Factor(
                    "diet", estimate.dietYears, isKnown = HealthInsightsFormat.dietReason(snapshot) is DietReason.Score
                ),
                CoachAppData.Insights.HealthAge.Factor(
                    "water", estimate.waterYears, isKnown = HealthInsightsFormat.waterReason(snapshot) is WaterReason.Percent
                )
            )
        )
    }

    // MARK: - Settings

    /** iOS gives the same names, with a reminder for each meal instead of one for food. */
    private suspend fun settings(): Map<String, Any?> {
        val profile = profile()
        /** "07:30", or "off". */
        suspend fun reminder(on: Flow<Boolean>, hour: Flow<Int>, minute: Flow<Int>): String =
            if (on.first()) CoachAppData.clock(hour.first() * 60 + minute.first()) else "off"
        suspend fun reminder(on: Flow<Boolean>): String = if (on.first()) "08:00" else "off"
        val tracksWater = prefs.waterTrackingEnabled.first()
        val repeat = prefs.waterReminderSchedule.first()
        val meals = prefs.mealSchedule.first()
        return linkedMapOf(
            "notifications_allowed_in_app" to prefs.notificationsEnabled.first(),
            "reminders" to linkedMapOf(
                "food_log" to reminder(prefs.streakReminderEnabled, prefs.streakReminderHour, prefs.streakReminderMinute),
                "daily_summary" to reminder(prefs.dailySummaryEnabled, prefs.dailySummaryHour, prefs.dailySummaryMinute),
                "log_weight" to reminder(prefs.weightReminderEnabled),
                "log_body_fat" to reminder(prefs.bodyFatReminderEnabled),
                "water" to when {
                    !tracksWater || !prefs.waterReminderEnabled.first() -> "off"
                    repeat.repeats -> "every ${repeat.intervalHours} h from ${CoachAppData.clock(repeat.startMinute)} " +
                        "to ${CoachAppData.clock(repeat.endMinute)}"
                    else -> reminder(prefs.waterReminderEnabled, prefs.waterReminderHour, prefs.waterReminderMinute)
                }
            ),
            "meals_start_at" to linkedMapOf(
                "breakfast" to CoachAppData.clock(meals.breakfastStartMinutes),
                "lunch" to CoachAppData.clock(meals.lunchStartMinutes),
                "dinner" to CoachAppData.clock(meals.dinnerStartMinutes),
                "snack" to CoachAppData.clock(meals.snackStartMinutes)
            ),
            "day_starts_at" to CoachAppData.clock(prefs.dayStartMinutes.first()),
            "weight_unit" to prefs.weightUnit.first(),
            "height_unit" to prefs.heightUnit.first(),
            "energy_unit" to prefs.energyUnit.first().storageValue,
            "week_starts_on" to if (prefs.weekStartsOnMonday.first()) "Monday" else "Sunday",
            "water_tracking" to tracksWater,
            "water_goal_ml" to prefs.waterDailyGoalMl.first(),
            "fasting_tracking" to prefs.fastingTrackingEnabled.first(),
            "adaptive_goals" to prefs.adaptiveGoalsEnabled.first(),
            "energy_burn_goals" to prefs.healthEnergyGoalsEnabled.first(),
            "works_out_outside_app" to (profile?.trainsOutsideApp == true),
            "health_data_connected" to prefs.healthConnectEnabled.first(),
            "cloud_backup" to prefs.cloudBackupEnabled.first(),
            "ai_access" to if (prefs.aiAccessMode.first() == AiAccessMode.HOSTED) "Fud AI plan or free scans" else "own API key",
            "allergen_sensitivities" to profile?.allergenSensitivities.orEmpty(),
            "hidden_tabs" to prefs.hiddenTabs.first().sorted()
        )
    }

    data class Maintenance(val calories: Int, val isFromLogs: Boolean)

    companion object {
        /** Nutrients whose goal is a most. The others are aims. The same as iOS's `goalStyle`. */
        private val LIMITS = setOf(
            OptionalNutrient.SUGAR, OptionalNutrient.ADDED_SUGAR, OptionalNutrient.SATURATED_FAT,
            OptionalNutrient.CHOLESTEROL, OptionalNutrient.CAFFEINE, OptionalNutrient.SODIUM, OptionalNutrient.TRANS_FAT
        )

        /** "fiber_g", as [CoachTools.nutrients] names what a food has. */
        internal fun goalKey(nutrient: OptionalNutrient): String = nutrient.food.exportKey

        internal fun nutritionDays(
            foods: List<FoodEntry>,
            days: CoachAppData.Days,
            zone: ZoneId
        ): List<CoachAppData.Nutrition.Day> = foods
            .groupBy { it.timestamp.atZone(zone).toLocalDate() }
            .filterKeys { it in days.from..days.to }
            .map { (day, entries) ->
                val nutrients = HashMap<String, Double>()
                for (entry in entries) {
                    CoachTools.nutrients(entry).forEach { (key, value) -> nutrients.merge(key, value, Double::plus) }
                }
                CoachAppData.Nutrition.Day(
                    day = day.toString(),
                    calories = entries.sumOf { it.calories },
                    protein = entries.sumOf { it.protein },
                    carbs = entries.sumOf { it.carbs },
                    fat = entries.sumOf { it.fat },
                    nutrients = nutrients
                )
            }

        /** Days in a row with food. Before the first food of the day the run up to yesterday still stands. */
        internal fun streak(loggedDays: Set<LocalDate>, today: LocalDate): Int =
            generateSequence(if (today in loggedDays) today else today.minusDays(1)) { it.minusDays(1) }
                .takeWhile { it in loggedDays }.count()

        /** The maintenance figure Home and Settings show, and whether it comes from the user's logs yet. */
        fun maintenance(
            profile: UserProfile,
            foods: List<FoodEntry>,
            weights: List<WeightEntry>,
            today: LocalDate = LocalDate.now(),
            zone: ZoneId = ZoneId.systemDefault()
        ): Maintenance {
            profile.planMaintenance?.let { return Maintenance(it, profile.planMaintenanceFromLogs == true) }
            EmpiricalMaintenance.estimate(profile, foods, weights, today, zone)?.let { return Maintenance(it.calories, true) }
            return Maintenance(profile.maintenanceBreakdown.maintenanceCalories, false)
        }
    }
}
