package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.models.WeightGoal
import java.time.LocalDate
import kotlin.math.abs

/** The onboarding rules that need no screen. Keep in step with OnboardingRules.swift on iPhone. */
internal object OnboardingRules {

    // -- Page order ---------------------------------------------------------------------

    /**
     * Maintaining has no target to reach, so it has no target weight and no pace. The weight study is
     * shown only while it takes people, and to adults (WeightStudy).
     */
    fun isSkipped(step: OnboardingStep, goal: WeightGoal, offersStudy: Boolean = false): Boolean =
        if (step == OnboardingStep.WEIGHT_STUDY) !offersStudy
        else goal == WeightGoal.MAINTAIN && (step == OnboardingStep.GOAL_WEIGHT || step == OnboardingStep.GOAL_SPEED)

    fun next(after: OnboardingStep, goal: WeightGoal, offersStudy: Boolean = false): OnboardingStep? =
        OnboardingStep.entries.firstOrNull { it > after && !isSkipped(it, goal, offersStudy) }

    /** Null where there is no way back. The plan goes back to the AI page, not to the building page. */
    fun previous(before: OnboardingStep, goal: WeightGoal, offersStudy: Boolean = false): OnboardingStep? = when (before) {
        OnboardingStep.WELCOME, OnboardingStep.BUILDING_PLAN -> null
        OnboardingStep.PLAN_READY -> OnboardingStep.PROVIDER
        else -> OnboardingStep.entries.lastOrNull { it < before && !isSkipped(it, goal, offersStudy) }
    }

    fun progress(step: OnboardingStep): Float =
        step.ordinal.toFloat() / (OnboardingStep.entries.size - 1)

    // -- Birthday -----------------------------------------------------------------------

    const val MINIMUM_AGE = 13L
    const val EARLIEST_BIRTH_YEAR = 1920

    fun latestBirthday(today: LocalDate = LocalDate.now()): LocalDate = today.minusYears(MINIMUM_AGE)

    /** The nearest date the wheels can show. */
    fun birthdayOnWheels(date: LocalDate, today: LocalDate = LocalDate.now()): LocalDate =
        date.coerceIn(LocalDate.of(EARLIEST_BIRTH_YEAR, 1, 1), latestBirthday(today))

    // -- Target weight ------------------------------------------------------------------

    enum class TargetProblem { LOSE_NEEDS_LOWER, GAIN_NEEDS_HIGHER }

    fun targetProblem(goal: WeightGoal, currentKg: Double, targetKg: Double): TargetProblem? = when (goal) {
        WeightGoal.LOSE -> TargetProblem.LOSE_NEEDS_LOWER.takeUnless { targetKg < currentKg }
        WeightGoal.GAIN -> TargetProblem.GAIN_NEEDS_HIGHER.takeUnless { targetKg > currentKg }
        WeightGoal.MAINTAIN -> null
    }

    /** WHO's lower limit of the healthy range for adults. */
    const val LOWEST_HEALTHY_BMI = 18.5

    fun isBelowHealthyWeight(targetKg: Double, heightCm: Double): Boolean {
        if (targetKg <= 0 || heightCm <= 0) return false
        val meters = heightCm / 100
        return targetKg / (meters * meters) < LOWEST_HEALTHY_BMI
    }

    // -- Pace ---------------------------------------------------------------------------

    fun daysToGoal(currentKg: Double, targetKg: Double, weeklyKg: Double): Int =
        if (weeklyKg > 0) (abs(targetKg - currentKg) / weeklyKg * 7).toInt() else 0

    fun goalDate(days: Int, today: LocalDate = LocalDate.now()): LocalDate = today.plusDays(days.toLong())

    // -- Plan ---------------------------------------------------------------------------

    /** Below this the plan asks people to talk to a doctor. */
    const val LOWEST_ADVISED_CALORIES = 1_200
}

/** The four numbers of the plan. Changing one keeps calories and macros adding up. */
data class PlanValues(val calories: Int, val protein: Int, val carbs: Int, val fat: Int) {

    fun withCalories(value: Int) = copy(calories = value).withCarbsFromTheRest()
    fun withProtein(value: Int) = copy(protein = value).withCarbsFromTheRest()
    fun withFat(value: Int) = copy(fat = value).withCarbsFromTheRest()

    /** The one macro that moves the total. */
    fun withCarbs(value: Int) = copy(carbs = value, calories = protein * 4 + value * 4 + fat * 9)

    /** Carbs take what the calories leave after protein and fat. */
    private fun withCarbsFromTheRest() = copy(carbs = maxOf(0, (calories - protein * 4 - fat * 9) / 4))

    /** Protein's, carbs' and fat's part of the calories, in whole percents that add up to 100. */
    val shares: Triple<Int, Int, Int>
        get() {
            val energy = listOf(protein * 4, carbs * 4, fat * 9)
            val total = energy.sum()
            if (total <= 0) return Triple(0, 0, 0)
            val percents = energy.map { it * 100 / total }.toMutableList()
            // Rounding down leaves up to two points; they go to the largest remainders.
            energy.indices.sortedByDescending { energy[it] * 100 % total }
                .take(100 - percents.sum())
                .forEach { percents[it]++ }
            return Triple(percents[0], percents[1], percents[2])
        }
}
