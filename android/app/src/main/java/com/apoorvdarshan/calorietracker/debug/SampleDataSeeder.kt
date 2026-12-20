package com.apoorvdarshan.calorietracker.debug

import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.health.HealthDailyEnergy
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.random.Random

/**
 * Debug builds only: brings a test phone's diary up to date with realistic sample days (foods,
 * weigh-ins, water), so Progress, Health and Wrapped have data. It fills the year from 1 January
 * up to now; days with foods logged by hand are left alone, and sample days from an earlier run
 * are rebuilt in place. Foods carry fiber, sugar, fats and sodium, so the Health tab can score them. Run with `adb shell am start -n <debug pkg>/<launcher> --ez debug_seed_sample true`.
 *
 * Seeded rows get stable ids derived from their date, so running it again rebuilds them and never
 * duplicates. Entries logged by hand are kept. Nothing is written to Health
 * Connect.
 */
object SampleDataSeeder {
    fun homeSampleNote(day: LocalDate) = "Fud AI Debug: sample meal and activity for $day"

    data class HomeActivity(val energy: HealthDailyEnergy, val steps: Int)

    /** Display-only fallback for the debug seeder's --ez home_only true dates. */
    fun homeActivity(day: LocalDate, meals: List<FoodEntry>): HomeActivity? {
        // Copying a meal to another day must not copy its demo activity.
        val note = homeSampleNote(day)
        if (meals.none { it.customNote == note }) return null
        val random = Random(day.toEpochDay())
        val steps = random.nextInt(3_000, 12_000)
        val active = 120 + steps / 24
        return HomeActivity(HealthDailyEnergy(active, 1_620 + active), steps)
    }

    /**
     * One sample food. Besides macros it carries fiber, sugar (and added sugar), saturated and
     * unsaturated fat, sodium and omega-3 where it has any, so the Health tab's diet quality
     * score can judge a seeded day (shared/health-insights: a day needs 50 of 100 points
     * judgeable; macros alone give only the 10 protein points).
     */
    private data class Food(
        val name: String, val emoji: String, val kcal: Int,
        val p: Double, val c: Double, val f: Double, val meal: MealType,
        val fiber: Double, val sugar: Double, val addedSugar: Double,
        val satFat: Double, val sodiumMg: Double, val omega3: Double = 0.0
    )

    private val breakfasts = listOf(
        Food("Greek yogurt with berries", "🫐", 260, 18.0, 30.0, 6.0, MealType.BREAKFAST, 3.0, 20.0, 6.0, 3.5, 80.0),
        Food("Oatmeal with banana", "🥣", 340, 11.0, 62.0, 6.0, MealType.BREAKFAST, 8.0, 16.0, 2.0, 1.2, 10.0),
        Food("Masala dosa", "🥞", 420, 9.0, 58.0, 16.0, MealType.BREAKFAST, 5.0, 4.0, 1.0, 4.0, 650.0),
        Food("Scrambled eggs on toast", "🍳", 380, 22.0, 30.0, 18.0, MealType.BREAKFAST, 2.5, 4.0, 2.0, 6.0, 520.0),
        Food("Poha", "🍚", 300, 6.0, 52.0, 8.0, MealType.BREAKFAST, 3.0, 3.0, 1.0, 1.0, 400.0),
    )
    private val lunches = listOf(
        Food("Chicken rice bowl", "🍗", 620, 42.0, 70.0, 16.0, MealType.LUNCH, 4.0, 6.0, 3.0, 4.0, 850.0),
        Food("Dal tadka with rice", "🍛", 540, 20.0, 82.0, 12.0, MealType.LUNCH, 11.0, 5.0, 0.0, 3.0, 700.0),
        Food("Paneer wrap", "🌯", 560, 26.0, 52.0, 26.0, MealType.LUNCH, 5.0, 6.0, 2.0, 12.0, 900.0),
        Food("Chicken salad", "🥗", 420, 36.0, 18.0, 22.0, MealType.LUNCH, 6.0, 7.0, 2.0, 4.5, 600.0),
        Food("Rajma chawal", "🫘", 580, 21.0, 92.0, 11.0, MealType.LUNCH, 14.0, 5.0, 0.0, 2.0, 650.0),
    )
    private val dinners = listOf(
        Food("Grilled salmon with vegetables", "🐟", 560, 40.0, 24.0, 32.0, MealType.DINNER, 6.0, 6.0, 0.0, 6.0, 450.0, omega3 = 2.5),
        Food("Roti with chicken curry", "🍛", 640, 38.0, 60.0, 24.0, MealType.DINNER, 7.0, 6.0, 1.0, 7.0, 950.0),
        Food("Margherita pizza", "🍕", 780, 30.0, 92.0, 30.0, MealType.DINNER, 4.0, 9.0, 3.0, 14.0, 1600.0),
        Food("Palak paneer with roti", "🥬", 590, 27.0, 50.0, 30.0, MealType.DINNER, 8.0, 5.0, 0.0, 14.0, 800.0),
        Food("Vegetable biryani", "🍚", 620, 14.0, 98.0, 18.0, MealType.DINNER, 7.0, 6.0, 1.0, 5.0, 900.0),
    )
    private val snacks = listOf(
        Food("Protein shake", "🥤", 180, 25.0, 8.0, 3.0, MealType.SNACK, 1.0, 5.0, 2.0, 1.0, 150.0),
        Food("Apple", "🍎", 95, 0.5, 25.0, 0.3, MealType.SNACK, 4.4, 19.0, 0.0, 0.1, 2.0),
        Food("Masala chai", "🫖", 110, 3.0, 16.0, 4.0, MealType.SNACK, 0.0, 14.0, 10.0, 2.5, 50.0),
        Food("Almonds", "🥜", 170, 6.0, 6.0, 15.0, MealType.SNACK, 3.5, 1.2, 0.0, 1.1, 0.0, omega3 = 0.0),
    )

    private fun id(kind: String, day: LocalDate, n: Int): UUID =
        UUID.nameUUIDFromBytes("fudai-sample-$kind-$day-$n".toByteArray())

    /** A logged sample day's meals (3 or 4), up to [now]. [rnd] is the day's own random source. */
    internal fun foodsFor(day: LocalDate, rnd: Random, zone: ZoneId, now: Instant): List<FoodEntry> {
        val picks = buildList {
            add(breakfasts[rnd.nextInt(breakfasts.size)] to 7 * 60 + rnd.nextInt(90))
            add(lunches[rnd.nextInt(lunches.size)] to 13 * 60 + rnd.nextInt(60))
            if (rnd.nextInt(100) < 70) add(snacks[rnd.nextInt(snacks.size)] to 16 * 60 + rnd.nextInt(90))
            add(dinners[rnd.nextInt(dinners.size)] to 20 * 60 + rnd.nextInt(60))
        }
        return picks.mapIndexedNotNull { n, (food, minute) ->
            val at = day.atStartOfDay(zone).plusMinutes(minute.toLong()).toInstant()
            if (at.isAfter(now)) return@mapIndexedNotNull null
            val unsaturated = (food.f - food.satFat).coerceAtLeast(0.0)
            FoodEntry(
                id = id("food", day, n), name = food.name, calories = food.kcal,
                protein = food.p, carbs = food.c, fat = food.f, timestamp = at,
                emoji = food.emoji, source = FoodSource.MANUAL, mealType = food.meal,
                fiber = food.fiber, sugar = food.sugar, addedSugar = food.addedSugar,
                saturatedFat = food.satFat,
                monounsaturatedFat = Math.round(unsaturated * 6) / 10.0,
                polyunsaturatedFat = Math.round(unsaturated * 4) / 10.0,
                sodium = food.sodiumMg, omega3 = food.omega3
            )
        }
    }

    suspend fun seed(container: AppContainer, zone: ZoneId = ZoneId.systemDefault()): String {
        val now = Instant.now()
        val today = LocalDate.now(zone)
        val existingFoods = container.prefs.foodEntries.first()
        // Sample rows from an earlier run are rebuilt (same ids, now with micronutrients), so
        // only the person's own foods keep a day out of the sample.
        fun isSample(entry: FoodEntry): Boolean {
            val day = entry.timestamp.atZone(zone).toLocalDate()
            return (0..3).any { id("food", day, it) == entry.id }
        }
        val foodsPerDay = existingFoods.filterNot(::isSample).groupingBy { it.timestamp.atZone(zone).toLocalDate() }.eachCount()
        val start = LocalDate.of(today.year, 1, 1)
        val lastWeighIn = container.prefs.weightEntries.first().maxOfOrNull { it.date.atZone(zone).toLocalDate() }
        val totalDays = ChronoUnit.DAYS.between(start, today).coerceAtLeast(1).toDouble()
        val profileWeight = container.prefs.weightEntries.first().maxByOrNull { it.date }?.weightKg
            ?: container.profileRepository.profile.first()?.weightKg ?: 72.0
        val foods = mutableListOf<FoodEntry>()
        val water = mutableListOf<WaterEntry>()
        val weights = mutableListOf<WeightEntry>()
        var day = start
        while (!day.isAfter(today)) {
            val rnd = Random(day.toEpochDay())
            // About 86% of days logged, with an unbroken run over the last three weeks.
            val logged = (foodsPerDay[day] ?: 0) == 0 && (day.isAfter(today.minusDays(21)) || rnd.nextInt(100) < 86)
            if (logged) {
                foods += foodsFor(day, rnd, zone, now)
                repeat(4 + rnd.nextInt(5)) { n ->
                    val at = day.atStartOfDay(zone).plusHours(8L + n * 2).toInstant()
                    if (!at.isAfter(now)) {
                        water += WaterEntry(id = id("water", day, n), date = at, milliliters = 250 + 50 * rnd.nextInt(4))
                    }
                }
            }
            // A weigh-in each Monday, drifting gently down from the last recorded weight.
            if (day.dayOfWeek == DayOfWeek.MONDAY && (lastWeighIn == null || day.isAfter(lastWeighIn))) {
                val progress = ChronoUnit.DAYS.between(start, day) / totalDays
                val noise = (Random(day.toEpochDay() * 31).nextDouble() - 0.5) * 0.6
                val kg = profileWeight - 0.4 * progress * (totalDays / 30.0) + noise
                val at = day.atStartOfDay(zone).plusHours(7).toInstant()
                if (!at.isAfter(now)) {
                    weights += WeightEntry(id = id("weight", day, 0), date = at, weightKg = Math.round(kg * 10) / 10.0)
                }
            }
            day = day.plusDays(1)
        }
        val sampleIds = (foods.map { it.id } + water.map { it.id } + weights.map { it.id }).toSet()
        val keptFoods = existingFoods.filter { it.id !in sampleIds }
        val keptWater = container.prefs.waterEntries.first().filter { it.id !in sampleIds }
        val keptWeights = container.prefs.weightEntries.first().filter { it.id !in sampleIds }
        container.prefs.setFoodEntries((keptFoods + foods).sortedBy { it.timestamp })
        container.prefs.setWaterEntries((keptWater + water).sortedBy { it.date })
        container.weightRepository.replaceAll((keptWeights + weights).sortedBy { it.date })
        container.prefs.setWaterTrackingEnabled(true)
        return "seeded $start..$today: ${foods.size} foods, ${water.size} water, ${weights.size} weigh-ins; kept ${keptFoods.size} own foods"
    }
}
