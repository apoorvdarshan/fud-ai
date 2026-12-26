package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.models.WeightGoal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingRulesTest {

    private fun walk(goal: WeightGoal, offersStudy: Boolean = true): List<OnboardingStep> =
        generateSequence(OnboardingStep.WELCOME) { OnboardingRules.next(it, goal, offersStudy) }.toList()

    @Test
    fun theWeightStudyIsSkippedUnlessItTakesPeople() {
        assertFalse(OnboardingStep.WEIGHT_STUDY in walk(WeightGoal.LOSE, offersStudy = false))
        assertEquals(OnboardingStep.HOME_DEFICIT, OnboardingRules.previous(OnboardingStep.PROVIDER, WeightGoal.LOSE))
        assertEquals(OnboardingStep.WEIGHT_STUDY, OnboardingRules.previous(OnboardingStep.PROVIDER, WeightGoal.LOSE, true))
    }

    @Test
    fun theDeficitPageComesRightAfterHealthForEveryone() {
        for (goal in WeightGoal.entries) for (offersStudy in listOf(true, false)) {
            assertEquals(OnboardingStep.HOME_DEFICIT, OnboardingRules.next(OnboardingStep.HEALTH_CONNECT, goal, offersStudy))
            assertEquals(OnboardingStep.HEALTH_CONNECT, OnboardingRules.previous(OnboardingStep.HOME_DEFICIT, goal, offersStudy))
        }
        assertEquals(OnboardingStep.WEIGHT_STUDY, OnboardingRules.next(OnboardingStep.HOME_DEFICIT, WeightGoal.LOSE, true))
        assertEquals(OnboardingStep.PROVIDER, OnboardingRules.next(OnboardingStep.HOME_DEFICIT, WeightGoal.LOSE))
    }

    @Test
    fun losingAndGainingSeeEveryPage() {
        assertEquals(OnboardingStep.entries, walk(WeightGoal.LOSE))
        assertEquals(OnboardingStep.entries, walk(WeightGoal.GAIN))
    }

    @Test
    fun maintainingSkipsTargetAndPaceBothWays() {
        assertEquals(OnboardingStep.entries - setOf(OnboardingStep.GOAL_WEIGHT, OnboardingStep.GOAL_SPEED), walk(WeightGoal.MAINTAIN))
        assertEquals(OnboardingStep.GOAL, OnboardingRules.previous(OnboardingStep.NOTIFICATIONS, WeightGoal.MAINTAIN))
        assertEquals(OnboardingStep.GOAL_SPEED, OnboardingRules.previous(OnboardingStep.NOTIFICATIONS, WeightGoal.LOSE))
    }

    @Test
    fun thePlanGoesBackToTheAiPageAndBuildingHasNoWayBack() {
        assertEquals(OnboardingStep.PROVIDER, OnboardingRules.previous(OnboardingStep.PLAN_READY, WeightGoal.LOSE))
        assertNull(OnboardingRules.previous(OnboardingStep.BUILDING_PLAN, WeightGoal.LOSE))
        assertNull(OnboardingRules.previous(OnboardingStep.WELCOME, WeightGoal.LOSE))
    }

    @Test
    fun progressOnlyGrows() {
        for (goal in WeightGoal.entries) {
            val progress = walk(goal).map(OnboardingRules::progress)
            assertEquals(0f, progress.first(), 0f)
            assertEquals(1f, progress.last(), 0f)
            assertEquals(progress.sorted(), progress)
        }
    }

    @Test
    fun birthdaysStayOnTheWheels() {
        val today = LocalDate.of(2026, 2, 28)
        assertEquals(LocalDate.of(2013, 2, 28), OnboardingRules.latestBirthday(today))
        // A date from Health Connect can be too young, or in the future.
        assertEquals(LocalDate.of(2013, 2, 28), OnboardingRules.birthdayOnWheels(LocalDate.of(2020, 5, 1), today))
        assertEquals(LocalDate.of(1920, 1, 1), OnboardingRules.birthdayOnWheels(LocalDate.of(1890, 5, 1), today))
        assertEquals(LocalDate.of(1998, 5, 1), OnboardingRules.birthdayOnWheels(LocalDate.of(1998, 5, 1), today))
    }

    @Test
    fun aTargetUnderTheHealthyRangeIsPointedOut() {
        // 18.5 at 175 cm is 56.7 kg.
        assertTrue(OnboardingRules.isBelowHealthyWeight(56.6, 175.0))
        assertFalse(OnboardingRules.isBelowHealthyWeight(56.7, 175.0))
        assertFalse(OnboardingRules.isBelowHealthyWeight(56.6, 0.0))
    }

    @Test
    fun daysAndDateToTheGoal() {
        assertEquals(70, OnboardingRules.daysToGoal(70.0, 65.0, 0.5))
        assertEquals(35, OnboardingRules.daysToGoal(65.0, 70.0, 1.0))
        assertEquals(0, OnboardingRules.daysToGoal(70.0, 65.0, 0.0))
        assertEquals(LocalDate.of(2027, 1, 10), OnboardingRules.goalDate(10, LocalDate.of(2026, 12, 31)))
    }

    private val plan = PlanValues(calories = 2000, protein = 150, carbs = 200, fat = 66)

    /** Within the 4 kcal that whole grams of carbs can't split. */
    private fun assertAddsUp(values: PlanValues) {
        val total = values.protein * 4 + values.carbs * 4 + values.fat * 9
        assertTrue("$values adds up to $total", values.calories - total in 0..3)
    }

    @Test
    fun caloriesProteinAndFatMoveTheCarbs() {
        assertAddsUp(plan.withCalories(2300))
        assertAddsUp(plan.withProtein(180))
        assertAddsUp(plan.withFat(50))
        assertEquals(2000, plan.withProtein(180).calories)
        assertEquals(2000, plan.withFat(50).calories)
        assertEquals(150, plan.withCalories(2300).protein)
        assertEquals(66, plan.withCalories(2300).fat)
    }

    @Test
    fun carbsMoveTheCalories() {
        val changed = plan.withCarbs(250)
        assertEquals(150 * 4 + 250 * 4 + 66 * 9, changed.calories)
        assertEquals(150, changed.protein)
        assertEquals(66, changed.fat)
    }

    @Test
    fun carbsNeverGoBelowZero() {
        assertEquals(0, plan.withCalories(800).carbs)
        // Nothing is lost on the way: going back up brings the carbs back.
        assertAddsUp(plan.withCalories(800).withCalories(2000))
    }

    @Test
    fun sharesAddUpToAHundred() {
        for (values in listOf(plan, PlanValues(1500, 100, 100, 77), PlanValues(900, 33, 34, 35), plan.withCalories(800))) {
            val (protein, carbs, fat) = values.shares
            assertEquals(100, protein + carbs + fat)
        }
        assertEquals(Triple(0, 0, 0), PlanValues(0, 0, 0, 0).shares)
    }
}
