package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.GoalEnergyMath
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.WeightJump
import com.apoorvdarshan.calorietracker.services.WeightPrediction
import com.apoorvdarshan.calorietracker.services.WeightPrediction.forecast
import com.apoorvdarshan.calorietracker.services.WeightTrendLine
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The weight forecast as Coach and Live Voice are told it: the numbers of the Progress card, so
 * both give the same dates. Model input, so it is not localized. The iOS app's `CoachForecast`
 * writes the same lines.
 */
object CoachForecast {
    fun lines(
        profile: UserProfile,
        foods: List<FoodEntry>,
        weights: List<WeightEntry>,
        weightMetric: Boolean,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<String> {
        val factor = if (weightMetric) 1.0 else WeightPrediction.POUNDS_PER_KILOGRAM
        val unit = if (weightMetric) "kg" else "lbs"
        fun weight(kg: Double) = String.format(Locale.US, "%.1f %s", kg * factor, unit)

        val lines = mutableListOf<String>()
        val result = WeightPrediction.make(profile, foods, weights, usesPounds = !weightMetric, today = today, zone = zone)
        val forecast = result.forecast
        if (result is WeightPrediction.Result.Locked) {
            lines.add(AiPrompts.text("coach.forecast_locked", "food_days" to result.completeDays, "weigh_in_days" to result.weighInDays))
        } else if (forecast != null) {
            fun outlook(next: WeightPrediction.Target?, goal: WeightPrediction.GoalStatus, levelOffKg: Double, atHabit: Boolean) = buildList {
                if (next != null && !next.isGoal) next.days?.let { add("${weight(next.kg)} around ${today.plusDays(it.toLong())}") }
                val status = status(goal, weight(levelOffKg), today)
                profile.goalWeightKg?.let { if (status != null) add("goal weight ${weight(it)} $status") }
                listOf(30, 60, 90).forEach { add("${weight(forecast.weight(it.toDouble(), habit = atHabit))} in $it days") }
            }.joinToString("; ")
            val habit = forecast.habit
            lines.add(
                AiPrompts.text(
                    "coach.forecast",
                    "food_days" to forecast.completeDays,
                    "weigh_in_days" to forecast.weighInDays,
                    "weight_today" to weight(forecast.todayKg),
                    "plan_calories" to habit.plannedCalories.roundToInt(),
                    "plan_balance" to balance(forecast.dailyBalance),
                    "plan" to outlook(forecast.next, forecast.goal, forecast.levelOffKg, atHabit = false),
                    "recent_calories" to habit.intake.roundToInt(),
                    "recent_balance" to balance(habit.dailyBalance),
                    "recent" to outlook(habit.next, habit.goal, habit.levelOffKg, atHabit = true),
                )
            )
        }

        WeightTrendLine.weeklyChangeKg(weights, today, zone)?.let { observed ->
            lines.add(String.format(Locale.US, "- Observed change on the scale over the last 3 weeks: %+.2f %s/week", observed * factor, unit))
            // Maintenance from the logs already takes in food that wasn't logged.
            if (forecast != null && profile.planMaintenanceFromLogs != true &&
                !WeightPrediction.basis(profile, foods, weights, today, zone).isFromLogs &&
                abs(forecast.habit.dailyBalance * 7 / GoalEnergyMath.KILOCALORIES_PER_KILOGRAM - observed) > 0.3
            ) {
                lines.add(AiPrompts.text("coach.trends_disagree"))
            }
        }
        WeightJump.make(profile, foods, weights, today, zone)?.let {
            lines.add(AiPrompts.text("coach.weight_jump", "change" to String.format(Locale.US, "%+.1f %s", it.changeKg * factor, unit)))
        }
        return lines
    }

    private fun balance(kilocalories: Double): String = kilocalories.roundToInt().let { if (it > 0) "+$it" else "$it" }

    private fun status(goal: WeightPrediction.GoalStatus, levelOff: String, today: LocalDate): String? = when (goal) {
        WeightPrediction.GoalStatus.None -> null
        WeightPrediction.GoalStatus.Reached -> "reached"
        WeightPrediction.GoalStatus.Away -> "not reached, their weight moves away from it"
        WeightPrediction.GoalStatus.LevelsOff -> "not reached, their weight levels off near $levelOff"
        WeightPrediction.GoalStatus.BeyondHorizon -> "more than 2 years away"
        is WeightPrediction.GoalStatus.OnTrack -> buildString {
            append("around ${today.plusDays(goal.days.toLong())} (in ${goal.days} days")
            goal.earliest?.let { append(", ${today.plusDays(it.toLong())} at the earliest") }
            goal.latest?.let { append(", ${today.plusDays(it.toLong())} at the latest") }
            append(")")
        }
    }
}
