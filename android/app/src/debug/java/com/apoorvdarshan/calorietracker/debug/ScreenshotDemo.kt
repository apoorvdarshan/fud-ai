package com.apoorvdarshan.calorietracker.debug

import android.os.Build
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.ChatMessage
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.models.PlannedSet
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutDayPlan
import com.apoorvdarshan.calorietracker.models.WorkoutPersistedState
import com.apoorvdarshan.calorietracker.models.WorkoutTabMode
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import com.apoorvdarshan.calorietracker.services.voice.DraftItem
import com.apoorvdarshan.calorietracker.services.voice.DraftTotals
import com.apoorvdarshan.calorietracker.services.voice.LiveProvider
import com.apoorvdarshan.calorietracker.services.voice.OrbMode
import com.apoorvdarshan.calorietracker.services.voice.VoiceAssistantController
import com.apoorvdarshan.calorietracker.services.voice.VoiceCard
import com.apoorvdarshan.calorietracker.services.voice.VoiceChange
import com.apoorvdarshan.calorietracker.services.voice.VoicePhase
import com.apoorvdarshan.calorietracker.services.voice.VoiceUiState
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * The sample day behind the store screenshots, the same one iOS has in ScreenshotMode.swift.
 * It REPLACES the diary, so it refuses to run anywhere but an emulator.
 *
 *   adb push scripts/screenshots/demo-photos/. /sdcard/Android/data/<debug package>/files/ScreenshotDemo/
 *   adb shell am start -n <debug package>/com.apoorvdarshan.calorietracker.debug.DebugSeedDataActivity --es screenshots seed
 *   (`--es screenshots voice` shows a sample Live Voice conversation in the open app)
 */
internal class ScreenshotDemo(private val application: FudAIApp) {
    private val container get() = application.container
    private val today = LocalDate.now()

    private fun at(day: Int, hour: Int, minute: Int) =
        today.minusDays(day.toLong()).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant()

    private fun photo(name: String, id: UUID): String? =
        File(application.getExternalFilesDir("ScreenshotDemo"), "$name.jpg").takeIf { it.exists() }
            ?.let { container.imageStore.storeBytes(it.readBytes(), id) }

    suspend fun run(what: String): String {
        check(Build.HARDWARE == "ranchu") { "The screenshot demo replaces the diary; emulators only" }
        if (what == "voice") showVoice() else seed()
        return "Screenshot demo: $what"
    }

    private suspend fun seed() {
        val prefs = container.prefs
        // Otherwise the next launch works out a new calorie goal over the sample one.
        prefs.setAdaptiveGoalsEnabled(false)
        container.profileRepository.save(
            (container.profileRepository.current() ?: UserProfile.Default).copy(
                name = "Alex", gender = Gender.MALE,
                birthday = LocalDate.of(1996, 3, 14).atStartOfDay(ZoneId.systemDefault()).toInstant(),
                heightCm = 178.0, weightKg = 78.4, activityLevel = ActivityLevel.MODERATE, goal = WeightGoal.LOSE,
                goalWeightKg = 72.0, weeklyChangeKg = 0.5, bodyFatPercentage = 0.221,
                customCalories = 1924, customProtein = 141, customCarbs = 220, customFat = 53
            )
        )
        prefs.setOnboardingCompleted(true)
        prefs.setFoodLogSortOrder("standard")
        prefs.setAppearanceMode("dark")
        prefs.setWrapped2026Hidden(true)
        prefs.setWaterTrackingEnabled(true)
        prefs.setWaterDailyGoalMl(2500)
        prefs.setFastingTrackingEnabled(true)
        prefs.setWeightUnit("kg")

        val yogurt = UUID.fromString("5c0ffee0-0000-4000-8000-000000000001")
        val turkey = UUID.fromString("5c0ffee0-0000-4000-8000-000000000002")
        val burger = UUID.fromString("5c0ffee0-0000-4000-8000-000000000003")
        val entries = mutableListOf(
            FoodEntry(
                id = yogurt, name = "Greek Yogurt with Blueberries, Granola, and Honey",
                calories = 375, protein = 17.0, carbs = 52.0, fat = 11.0, timestamp = at(0, 8, 12),
                imageFilename = photo("yogurt", yogurt), source = FoodSource.SNAP_FOOD, mealType = MealType.BREAKFAST,
                sugar = 31.0, addedSugar = 9.0, fiber = 4.0, saturatedFat = 4.8, monounsaturatedFat = 3.1,
                polyunsaturatedFat = 1.9, cholesterol = 15.0, sodium = 95.0, potassium = 420.0, transFat = 0.0,
                calcium = 260.0, iron = 1.4, magnesium = 52.0, zinc = 1.9, vitaminA = 45.0, vitaminC = 9.0,
                vitaminD = 0.1, vitaminB12 = 1.1, vitaminE = 1.6, vitaminK = 16.0, folate = 34.0, omega3 = 0.2,
                servingSizeGrams = 330.0
            ),
            FoodEntry(
                name = "Café Latte", calories = 134, protein = 7.0, carbs = 11.0, fat = 7.0, timestamp = at(0, 8, 20),
                emoji = "☕️", source = FoodSource.TEXT_INPUT, mealType = MealType.BREAKFAST, sugar = 11.0,
                saturatedFat = 4.3, cholesterol = 24.0, caffeine = 128.0, sodium = 105.0, calcium = 270.0,
                vitaminB12 = 1.1, servingSizeGrams = 245.0
            ),
            FoodEntry(
                id = turkey, name = "Roasted Turkey Breast with Asparagus and Butter",
                calories = 430, protein = 48.0, carbs = 6.0, fat = 23.0, timestamp = at(0, 13, 5),
                imageFilename = photo("turkey", turkey), source = FoodSource.SNAP_FOOD, mealType = MealType.LUNCH,
                sugar = 2.0, fiber = 3.0, saturatedFat = 11.0, cholesterol = 145.0, sodium = 410.0, potassium = 690.0,
                iron = 3.1, zinc = 3.6, vitaminA = 120.0, vitaminK = 48.0, folate = 75.0, servingSizeGrams = 330.0
            ),
            FoodEntry(
                name = "Apple and Cottage Cheese", calories = 210, protein = 14.0, carbs = 28.0, fat = 5.0,
                timestamp = at(0, 16, 30), emoji = "🍎", source = FoodSource.TEXT_INPUT, mealType = MealType.SNACK,
                sugar = 22.0, fiber = 4.0, saturatedFat = 3.0, sodium = 360.0, potassium = 300.0, calcium = 95.0,
                vitaminC = 8.0, servingSizeGrams = 282.0
            )
        )
        for (day in 1..70) {
            val meals = buildList {
                add(breakfasts[day % 2]); add(lunches[(day / 2) % 2]); add(dinners[day % 3])
                if (day % 4 != 0) add(shake)
            }
            meals.forEachIndexed { index, meal ->
                val wobble = ((day * 37 + index * 11) % 13 - 6) / 100.0
                entries += FoodEntry(
                    name = meal.name, calories = (meal.kcal * (1 + wobble)).roundToInt(), protein = meal.protein,
                    carbs = meal.carbs, fat = meal.fat, timestamp = at(day, meal.hour, meal.minute), emoji = meal.emoji,
                    source = FoodSource.TEXT_INPUT, mealType = meal.type
                )
            }
        }
        entries += FoodEntry(
            id = burger, name = "Cheeseburger, French Fries, and Coca-Cola", calories = 1120, protein = 42.0,
            carbs = 132.0, fat = 46.0, timestamp = at(3, 19, 30), imageFilename = photo("burger", burger),
            source = FoodSource.SNAP_FOOD, mealType = MealType.DINNER
        )
        prefs.setFoodEntries(entries.sortedBy { it.timestamp })

        prefs.setWeightEntries((120 downTo 0).filter { it % 2 == 0 || it < 14 }.map { day ->
            val noise = (sin(day * 1.7) * 0.3 + sin(day * 0.45) * 0.2) * min(1.0, day / 21.0)
            WeightEntry(date = at(day, 7, 30), weightKg = ((78.4 + day * 0.05 + noise) * 10).roundToInt() / 10.0)
        })
        prefs.setBodyFatEntries((119 downTo 0 step 7).map { day ->
            BodyFatEntry(date = at(day, 7, 35), bodyFatFraction = 0.221 + day * 0.00023)
        })
        prefs.setFastingSessions(listOf(FastingSession(startedAt = at(1, 20, 0), endedAt = at(0, 8, 5), goalMinutes = 12 * 60)))
        prefs.setWaterEntries(listOf(
            WaterEntry(date = at(0, 8, 0), milliliters = 500), WaterEntry(date = at(0, 11, 30), milliliters = 500),
            WaterEntry(date = at(0, 14, 0), milliliters = 250), WaterEntry(date = at(0, 16, 45), milliliters = 500)
        ))

        val library = ExerciseRepository.get(application).exercises
        val planned = lifts.mapNotNull { (name, sets) ->
            library.firstOrNull { it.name == name }?.let { item ->
                PlannedExercise(
                    itemId = item.id, name = item.name, level = item.level, imagePaths = item.imagePaths, force = item.force,
                    mechanic = item.mechanic, category = item.category, equipment = item.equipment,
                    primaryMuscles = item.primaryMuscles, secondaryMuscles = item.secondaryMuscles,
                    instructions = item.instructions,
                    sets = sets.map { (weight, reps) -> PlannedSet(weight = weight, weightUnit = WorkoutWeightUnit.KG, reps = reps) }
                )
            }
        }
        prefs.setWorkoutState(WorkoutPersistedState(
            dayPlans = mapOf(today.toString() to WorkoutDayPlan(dateKey = today.toString(), exercises = planned)),
            mode = WorkoutTabMode.LOG
        ))

        prefs.setChatHistory(listOf(
            ChatMessage(role = ChatMessage.Role.USER, content = "How am I doing this week?", timestamp = at(0, 17, 2)),
            ChatMessage(role = ChatMessage.Role.ASSISTANT, timestamp = at(0, 17, 2), content =
                "Nice week, Alex. You averaged 1,926 kcal a day, right on your 1,924 target, and logged every day.\n\n" +
                    "Your weight trend is down about 0.3 kg this week, on pace for 72 kg in about 18 weeks. Dinners are where " +
                    "most of your carbs land, so a palm-sized portion of chicken or fish there would raise protein without adding calories."),
            ChatMessage(role = ChatMessage.Role.USER, content = "What should I eat for dinner to hit my protein?", timestamp = at(0, 17, 4)),
            ChatMessage(role = ChatMessage.Role.ASSISTANT, timestamp = at(0, 17, 4), content =
                "You have 775 kcal and 55 g of protein left today. Options that fit:\n\n" +
                    "• 180 g grilled salmon with rice and greens: about 560 kcal, 44 g protein\n" +
                    "• Chicken stir-fry with vegetables: about 520 kcal, 46 g protein\n" +
                    "• Add a Greek yogurt for dessert for 17 g more")
        ))
    }

    /** Draws a finished turn without a session: no microphone, no provider. */
    private suspend fun showVoice() {
        val voice = container.voiceAssistant
        set(voice, "_cards", listOf(
            VoiceCard.Draft(
                id = "draft", draftId = "screenshot", isWorkout = false, title = "Eggs & latte",
                items = listOf(DraftItem("2 large eggs", "100 g", 156, 13.0, 0.0, 11.0), DraftItem("Café latte", "245 g", 134, 7.0, 11.0, 7.0)),
                totals = DraftTotals(290, 20.0, 11.0, 18.0), logged = true
            ),
            VoiceCard.Undo(
                id = "undo", change = VoiceChange.LogFood("Eggs & latte", 290, MealType.BREAKFAST, today),
                expiresAtMillis = System.currentTimeMillis() + 600_000, windowMillis = 600_000
            )
        ))
        set(voice, "_ui", VoiceUiState(
            visible = true, expanded = true, phase = VoicePhase.LIVE, orb = OrbMode.SPEAKING, provider = LiveProvider.GEMINI,
            userCaption = "Log two eggs and a latte for breakfast.",
            assistantCaption = "Done, logged to breakfast. That's 290 calories with 20 grams of protein.",
            mascot = container.prefs.voiceMascotPreferences.first().profile
        ))
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> set(voice: VoiceAssistantController, field: String, value: T) {
        val state = VoiceAssistantController::class.java.getDeclaredField(field).apply { isAccessible = true }.get(voice)
        (state as MutableStateFlow<T>).value = value
    }

    private class Meal(
        val name: String, val emoji: String, val type: MealType, val kcal: Int,
        val protein: Double, val carbs: Double, val fat: Double, val hour: Int, val minute: Int
    )

    private companion object {
        val breakfasts = listOf(
            Meal("Overnight Oats with Banana", "🥣", MealType.BREAKFAST, 410, 26.0, 62.0, 9.0, 8, 5),
            Meal("Scrambled Eggs on Toast", "🍳", MealType.BREAKFAST, 430, 28.0, 30.0, 22.0, 8, 30)
        )
        val lunches = listOf(
            Meal("Chicken Burrito Bowl", "🌯", MealType.LUNCH, 640, 46.0, 68.0, 20.0, 13, 10),
            Meal("Turkey Sandwich", "🥪", MealType.LUNCH, 520, 36.0, 50.0, 18.0, 12, 45)
        )
        val dinners = listOf(
            Meal("Salmon with Rice and Broccoli", "🍣", MealType.DINNER, 610, 42.0, 58.0, 22.0, 19, 40),
            Meal("Chicken Stir-Fry with Vegetables", "🥘", MealType.DINNER, 560, 44.0, 48.0, 20.0, 20, 0),
            Meal("Spaghetti Bolognese", "🍝", MealType.DINNER, 680, 36.0, 82.0, 22.0, 19, 15)
        )
        val shake = Meal("Protein Shake", "🥤", MealType.SNACK, 180, 30.0, 6.0, 3.0, 16, 15)
        val lifts = listOf(
            "Barbell Bench Press - Medium Grip" to listOf("60" to "10", "70" to "8", "70" to "8", "75" to "6"),
            "Barbell Full Squat" to listOf("80" to "8", "90" to "6", "90" to "6"),
            "Bent Over Barbell Row" to listOf("60" to "10", "65" to "8", "65" to "8")
        )
    }
}
