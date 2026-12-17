package com.apoorvdarshan.calorietracker.models

import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionGoalParityTest {
    @Serializable
    private data class Example(
        val name: String,
        val gender: Gender,
        val age: Int,
        val heightCm: Double,
        val weightKg: Double,
        val activityLevel: ActivityLevel,
        val goal: WeightGoal,
        val bodyFatPercentage: Double?,
        val weeklyChangeKg: Double?,
        val customCalories: Int? = null,
        val customProtein: Int? = null,
        val customFat: Int? = null,
        val bmr: Double,
        val tdee: Double,
        val adjustment: Int,
        val calories: Int,
        val protein: Int,
        val carbs: Int,
        val fat: Int,
        val effectiveProtein: Int,
        val effectiveCarbs: Int,
        val effectiveFat: Int
    )

    @Test
    fun nativeGoalsMatchSharedExamples() {
        val file = File("../../shared/nutrition-goals/examples.json")
        val examples = Json.decodeFromString<List<Example>>(file.readText())
        assertTrue(examples.isNotEmpty())
        for (example in examples) {
            val birthday = LocalDate.now().minusYears(example.age.toLong()).minusMonths(1)
            val profile = UserProfile(
                birthday = birthday.atStartOfDay(ZoneId.systemDefault()).toInstant(),
                gender = example.gender,
                heightCm = example.heightCm,
                weightKg = example.weightKg,
                activityLevel = example.activityLevel,
                goal = example.goal,
                bodyFatPercentage = example.bodyFatPercentage,
                weeklyChangeKg = example.weeklyChangeKg,
                customCalories = example.customCalories,
                customProtein = example.customProtein,
                customFat = example.customFat
            )
            val name = example.name
            assertEquals("$name: age", example.age, profile.age)
            assertEquals("$name: bmr", example.bmr, profile.bmr, 1e-6)
            assertEquals("$name: tdee", example.tdee, profile.tdee, 1e-6)
            assertEquals("$name: calorieAdjustment", example.adjustment, profile.calorieAdjustment)
            assertEquals("$name: dailyCalories", example.calories, profile.dailyCalories)
            assertEquals("$name: proteinGoal", example.protein, profile.proteinGoal)
            assertEquals("$name: carbsGoal", example.carbs, profile.carbsGoal)
            assertEquals("$name: fatGoal", example.fat, profile.fatGoal)
            assertEquals("$name: effectiveCalories", example.customCalories ?: example.calories, profile.effectiveCalories)
            assertEquals("$name: effectiveProtein", example.effectiveProtein, profile.effectiveProtein)
            assertEquals("$name: effectiveCarbs", example.effectiveCarbs, profile.effectiveCarbs)
            assertEquals("$name: effectiveFat", example.effectiveFat, profile.effectiveFat)
        }
    }
}
