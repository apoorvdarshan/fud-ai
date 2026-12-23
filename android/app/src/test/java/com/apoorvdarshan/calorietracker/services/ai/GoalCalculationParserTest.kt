package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        val fromLogs = GoalCalculation.local(profile, 2600, 2550)
        assertEquals(2550, fromLogs.maintenance)
        assertTrue(fromLogs.fromLogs)
        val fromMeasured = GoalCalculation.local(profile, 2600, null)
        assertEquals(2600, fromMeasured.maintenance)
        assertFalse(fromMeasured.fromLogs)
        assertEquals(profile.tdee.toInt(), GoalCalculation.local(profile, null, null).maintenance)
        // The AI isn't asked for the later nutrients, so an answer without them is complete.
        val nutrients = OptionalNutrient.values().filter { it.isInGoalCalculation }.associate {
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
        val first = OptionalNutrientGoals.Default.edited(OptionalNutrient.SODIUM, 1200).edited(OptionalNutrient.COPPER, 14)
            .applying(checkNotNull(result.nutrients))
        assertEquals(35, first.fiber)
        assertEquals(1.4, first.goalFor(OptionalNutrient.COPPER), 0.0)
        assertEquals(1.2, first.goalFor(OptionalNutrient.THIAMIN), 0.0)
        val encoded = Json.encodeToString(OptionalNutrientGoals.serializer(), first)
        val second = Json.decodeFromString<OptionalNutrientGoals>(encoded).applying(OptionalNutrientGoals.Default)
        assertEquals(30, second.fiber)
        assertEquals(1200, second.sodium)
        assertTrue(runCatching { parse(2000) }.isFailure)
        nutrients.remove("iron")
        assertTrue(runCatching { parse(2550) }.isFailure)
    }

    @Test
    fun trainingOutsideTheAppOnlyLiftsALowEnergyBurnUntilThereAreLogs() {
        val off = UserProfile.Default
        val on = off.copy(trainsOutsideApp = true)
        val formula = off.tdee.toInt()
        assertEquals(formula - 400, off.startingEnergyBurn(formula - 400))
        assertEquals(null, on.startingEnergyBurn(formula - 400))
        assertEquals(formula + 200, on.startingEnergyBurn(formula + 200))
        assertEquals(formula, GoalCalculation.local(on, formula - 400, null).maintenance)
        assertEquals(formula + 200, GoalCalculation.local(on, formula + 200, null).maintenance)
        assertEquals(formula - 300, GoalCalculation.local(on, formula + 200, formula - 300).maintenance)
        assertNotEquals(off.goalInputSignature, on.goalInputSignature)
        assertFalse(off.goalInputSignature.contains("trainsOutsideApp"))
    }

    @Test
    fun theAiStaysWithinTheMarginOfTheLogs() {
        val profile = UserProfile.Default
        val learned = EmpiricalMaintenance(2400, 2390, 100, 42, 40, 12, 0.0)
        val targets = OptionalNutrient.values().joinToString(",") {
            "\"${if (it == OptionalNutrient.OMEGA3) "omega_3" else it.name.lowercase()}\":${it.defaultGoal}"
        }
        fun settled(stated: Int): GoalCalculation {
            val local = GoalCalculation.local(profile, null, stated)
            return FoodJsonParser.parseGoalCalculation(
                """{"maintenance":$stated,"calories":${local.calories},"protein":${local.protein},"carbs":${local.carbs},"fat":${local.fat},"nutrients":{$targets}}""",
                profile, combined = true, learned = learned
            )
        }
        assertEquals(2450, settled(2450).maintenance)
        val high = settled(2600)
        assertEquals(2500, high.maintenance)
        assertEquals(2500 + profile.calorieAdjustment, high.calories)
        assertEquals(high.calories, high.protein * 4 + high.carbs * 4 + high.fat * 9)
        assertEquals(true, high.appliedTo(profile).planMaintenanceFromLogs)
    }

    @Test
    fun profilesSavedBeforeTheSettingStillDecode() {
        val decoded = Json.decodeFromString<UserProfile>("{}")
        assertFalse(decoded.trainsOutsideApp)
        assertEquals(null, decoded.planMaintenanceFromLogs)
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
