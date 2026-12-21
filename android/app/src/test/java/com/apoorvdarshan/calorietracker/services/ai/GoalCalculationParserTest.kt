package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalCalculationParserTest {
    @Test
    fun combinedPlanValidatesMaintenanceAndAllNutrients() {
        val profile = UserProfile.Default.copy(goal = WeightGoal.LOSE, weeklyChangeKg = 0.5)
        val local = GoalCalculation.local(profile, null, 2550)
        assertEquals(2000, local.calories)
        assertEquals(local.calories, local.protein * 4 + local.carbs * 4 + local.fat * 9)
        assertEquals(null, local.nutrients)
        assertEquals(2600, GoalCalculation.local(profile, 2600, 2550).maintenance)
        assertEquals(profile.tdee.toInt(), GoalCalculation.local(profile, null, null).maintenance)
        val nutrients = OptionalNutrient.values().associate {
            (if (it == OptionalNutrient.OMEGA3) "omega_3" else it.name.lowercase()) to it.defaultGoal
        }.toMutableMap()
        nutrients["fiber"] = 35
        fun parse(maintenance: Int): GoalCalculation {
            val targets = nutrients.entries.joinToString(",") { "\"${it.key}\":${it.value}" }
            val payload = """{"maintenance":$maintenance,"calories":2000,"protein":${local.protein},"carbs":${local.carbs},"fat":${local.fat},"nutrients":{$targets}}"""
            return FoodJsonParser.parseGoalCalculation(payload, profile, combined = true)
        }
        val result = parse(2550)
        assertEquals(2550, result.appliedTo(profile).planMaintenance)
        val first = OptionalNutrientGoals.Default.edited(OptionalNutrient.SODIUM, 1200).applying(checkNotNull(result.nutrients))
        assertEquals(35, first.fiber)
        val encoded = Json.encodeToString(OptionalNutrientGoals.serializer(), first)
        val second = Json.decodeFromString<OptionalNutrientGoals>(encoded).applying(OptionalNutrientGoals.Default)
        assertEquals(30, second.fiber)
        assertEquals(1200, second.sodium)
        assertTrue(runCatching { parse(2000) }.isFailure)
        nutrients.remove("iron")
        assertTrue(runCatching { parse(2550) }.isFailure)
    }

    @Test
    fun requiresEveryCalorieAndMacroField() {
        val incomplete = """{"calories":2000,"protein":150,"carbs":200}"""

        val failure = runCatching { FoodJsonParser.parseGoalCalculation(incomplete) }.exceptionOrNull()

        assertTrue(failure is AiError.InvalidResponse)
    }

    @Test
    fun rejectsExtremeOrZeroMacroPlansInsteadOfClampingThem() {
        val extreme = runCatching {
            FoodJsonParser.parseGoalCalculation(
                """{"calories":801,"protein":999,"carbs":999,"fat":999,"reason":"test"}"""
            )
        }.exceptionOrNull()
        val zero = runCatching {
            FoodJsonParser.parseGoalCalculation(
                """{"calories":2000,"protein":0,"carbs":500,"fat":0}"""
            )
        }.exceptionOrNull()
        val normalizedToZeroFat = runCatching {
            FoodJsonParser.parseGoalCalculation(
                """{"calories":800,"protein":200,"carbs":0,"fat":10}"""
            )
        }.exceptionOrNull()

        assertTrue(extreme is AiError.InvalidResponse)
        assertTrue(zero is AiError.InvalidResponse)
        assertTrue(normalizedToZeroFat is AiError.InvalidResponse)

        val profileMismatch = runCatching {
            FoodJsonParser.parseGoalCalculation(
                """{"calories":2000,"protein":300,"carbs":110,"fat":40}""",
                UserProfile()
            )
        }.exceptionOrNull()
        assertTrue(profileMismatch is AiError.InvalidResponse)
        val calorieMismatch = runCatching {
            FoodJsonParser.parseGoalCalculation(
                """{"calories":6000,"protein":112,"carbs":1289,"fat":44}""",
                UserProfile()
            )
        }.exceptionOrNull()
        assertTrue(calorieMismatch is AiError.InvalidResponse)
    }

    @Test
    fun normalizesSmallRoundingDriftButRejectsIncoherentCarbArithmetic() {
        val result = FoodJsonParser.parseGoalCalculation(
            """{"calories":2000,"protein":150,"carbs":215,"fat":61}"""
        )

        assertEquals(215, result.carbs)
        assertEquals(2000, 4 * result.protein + 4 * result.carbs + 9 * result.fat)

        val incoherent = runCatching {
            FoodJsonParser.parseGoalCalculation(
                """{"calories":2000,"protein":150,"carbs":7,"fat":60}"""
            )
        }.exceptionOrNull()
        assertTrue(incoherent is AiError.InvalidResponse)
    }
}
