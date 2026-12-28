package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutDayPlan
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * The user's profile, formulas, forecast and data overview that ground Coach's answers.
 * Coach's system prompt and the voice assistant's instructions both carry it, so the two
 * always describe the user the same way. Model input, so it is not localized.
 */
object CoachContext {
    /** Which day food and water are on, while that is not the calendar's day (#860); else empty. */
    internal fun foodDayLine(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val today = now.atZone(zone).toLocalDate()
        val foodDate = DiaryDay.today(now, zone)
        if (foodDate == today) return ""
        return AiPrompts.text(
            "coach.food_day",
            "day_start" to CoachAppData.clock(DiaryDay.startMinutes), "food_date" to foodDate, "today" to today
        )
    }

    fun summaryLines(
        profile: UserProfile,
        weights: List<WeightEntry>,
        bodyFats: List<BodyFatEntry>,
        measurements: List<BodyMeasurement> = emptyList(),
        foods: List<FoodEntry>,
        fastingSessions: List<FastingSession> = emptyList(),
        heightMetric: Boolean,
        weightMetric: Boolean,
        workoutSessions: List<WorkoutSession> = emptyList(),
        workoutPlans: List<WorkoutDayPlan> = emptyList(),
        /** False when there are no workout tools to call. */
        workoutAccess: Boolean = true,
        energyUnit: EnergyUnit = EnergyUnit.Default
    ): List<String> {
        fun wUnit(kg: Double): String =
            if (weightMetric) String.format(Locale.US, "%.1f kg", kg)
            else String.format(Locale.US, "%.1f lbs", kg * 2.20462)

        val bmrFormula = when {
            profile.usesBodyFatForBMR -> "Katch-McArdle (uses body fat %)"
            profile.bodyFatPercentage != null -> "Mifflin-St Jeor (user disabled the body-fat override in Settings)"
            else -> "Mifflin-St Jeor (body fat not set)"
        }

        val lines = mutableListOf<String>()
        lines.add("## User profile")
        lines.add("- Sex: ${profile.gender.name.lowercase()}")
        lines.add("- Age: ${profile.age}")
        val heightStr = if (heightMetric) String.format(Locale.US, "%.0f cm", profile.heightCm)
        else String.format(Locale.US, "%.1f in", profile.heightCm / 2.54)
        lines.add("- Height: $heightStr")
        lines.add("- Current weight: ${wUnit(profile.weightKg)}")
        lines.add("- Activity: ${activityEnglish(profile.activityLevel)}")
        if (profile.trainsOutsideApp) lines.add(AiPrompts.text("coach.trains_elsewhere"))
        lines.add("- Goal: ${goalEnglish(profile.goal)}")
        profile.goalWeightKg?.let { lines.add("- Goal weight: ${wUnit(it)}") }
        profile.bodyFatPercentage?.let { lines.add("- Body fat: ${(it * 100).toInt()}%") }
        profile.goalBodyFatPercentage?.let { lines.add("- Goal body fat: ${(it * 100).toInt()}%") }
        // Data stays kcal; a kJ user is answered in kJ. Nothing changes for kcal users.
        energyUnit.aiReplyInstruction(toolArguments = true)?.let { lines.add("- $it") }
        lines.add("")
        lines.add("## Formulas in use")
        lines.add("- BMR: $bmrFormula. Current BMR ≈ ${profile.bmr.toInt()} kcal/day")
        lines.add("- TDEE: BMR × activity multiplier ≈ ${profile.tdee.toInt()} kcal/day")
        val maintenance = CoachAppDataSource.maintenance(profile, foods, weights)
        lines.add(
            AiPrompts.text(
                "coach.maintenance",
                "calories" to maintenance.calories,
                "basis" to if (maintenance.isFromLogs) "from their food and weight logs" else "a starting estimate from their profile"
            )
        )
        lines.add("- Calorie goal: ${profile.effectiveCalories} kcal/day")
        lines.add("- Macro targets: ${profile.effectiveProtein}g protein, ${profile.effectiveCarbs}g carbs, ${profile.effectiveFat}g fat")
        lines.add("")
        lines.addAll(CoachForecast.lines(profile, foods, weights, weightMetric))
        lines.add("")
        lines.add(
            AiPrompts.text(
                "coach.data_available",
                "weight_count" to weights.size,
                "body_fat_count" to bodyFats.size,
                "food_count" to foods.size,
                "fasting_count" to fastingSessions.size
            )
        )
        if (workoutAccess) lines.add(
            AiPrompts.text("coach.workouts_available", "workout_count" to workoutSessions.size, "plan_count" to workoutPlans.size)
        )
        measurements.maxByOrNull { it.date }?.promptSummary(profile.gender, profile.heightCm)?.let { summary ->
            lines.add("")
            lines.add(AiPrompts.text("coach.measurements", "measurements" to summary))
        }
        return lines
    }

    fun activityEnglish(level: ActivityLevel): String = when (level) {
        ActivityLevel.SEDENTARY -> "Sedentary"
        ActivityLevel.LIGHT -> "Light"
        ActivityLevel.MODERATE -> "Moderate"
        ActivityLevel.ACTIVE -> "Active"
        ActivityLevel.VERY_ACTIVE -> "Very Active"
        ActivityLevel.EXTRA_ACTIVE -> "Extra Active"
    }

    fun goalEnglish(goal: WeightGoal): String = when (goal) {
        WeightGoal.LOSE -> "Lose Weight"
        WeightGoal.MAINTAIN -> "Maintain"
        WeightGoal.GAIN -> "Gain Weight"
    }
}
