package com.apoorvdarshan.calorietracker.debug

import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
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
 * weigh-ins, water), so Progress, Health and Wrapped have data. It fills the days after the last
 * fully logged day (3+ foods) up to now, or the whole year from 1 January when the diary is empty;
 * days that already have food are left alone. Run with `adb shell am start -n <debug pkg>/<launcher> --ez debug_seed_sample true`.
 *
 * Seeded rows get stable ids derived from their date, so running it again only adds the days that
 * are new and never duplicates. Entries logged by hand are kept. Nothing is written to Health
 * Connect.
 */
object SampleDataSeeder {
    private data class Food(
        val name: String, val emoji: String, val kcal: Int,
        val p: Double, val c: Double, val f: Double, val meal: MealType
    )

    private val breakfasts = listOf(
        Food("Greek yogurt with berries", "🫐", 260, 18.0, 30.0, 6.0, MealType.BREAKFAST),
        Food("Oatmeal with banana", "🥣", 340, 11.0, 62.0, 6.0, MealType.BREAKFAST),
        Food("Masala dosa", "🥞", 420, 9.0, 58.0, 16.0, MealType.BREAKFAST),
        Food("Scrambled eggs on toast", "🍳", 380, 22.0, 30.0, 18.0, MealType.BREAKFAST),
        Food("Poha", "🍚", 300, 6.0, 52.0, 8.0, MealType.BREAKFAST),
    )
    private val lunches = listOf(
        Food("Chicken rice bowl", "🍗", 620, 42.0, 70.0, 16.0, MealType.LUNCH),
        Food("Dal tadka with rice", "🍛", 540, 20.0, 82.0, 12.0, MealType.LUNCH),
        Food("Paneer wrap", "🌯", 560, 26.0, 52.0, 26.0, MealType.LUNCH),
        Food("Chicken salad", "🥗", 420, 36.0, 18.0, 22.0, MealType.LUNCH),
        Food("Rajma chawal", "🫘", 580, 21.0, 92.0, 11.0, MealType.LUNCH),
    )
    private val dinners = listOf(
        Food("Grilled salmon with vegetables", "🐟", 560, 40.0, 24.0, 32.0, MealType.DINNER),
        Food("Roti with chicken curry", "🍛", 640, 38.0, 60.0, 24.0, MealType.DINNER),
        Food("Margherita pizza", "🍕", 780, 30.0, 92.0, 30.0, MealType.DINNER),
        Food("Palak paneer with roti", "🥬", 590, 27.0, 50.0, 30.0, MealType.DINNER),
        Food("Vegetable biryani", "🍚", 620, 14.0, 98.0, 18.0, MealType.DINNER),
    )
    private val snacks = listOf(
        Food("Protein shake", "🥤", 180, 25.0, 8.0, 3.0, MealType.SNACK),
        Food("Apple", "🍎", 95, 0.5, 25.0, 0.3, MealType.SNACK),
        Food("Masala chai", "🫖", 110, 3.0, 16.0, 4.0, MealType.SNACK),
        Food("Almonds", "🥜", 170, 6.0, 6.0, 15.0, MealType.SNACK),
    )

    private fun id(kind: String, day: LocalDate, n: Int): UUID =
        UUID.nameUUIDFromBytes("fudai-sample-$kind-$day-$n".toByteArray())

    suspend fun seed(container: AppContainer, zone: ZoneId = ZoneId.systemDefault()): String {
        val now = Instant.now()
        val today = LocalDate.now(zone)
        val existingFoods = container.prefs.foodEntries.first()
        val foodsPerDay = existingFoods.groupingBy { it.timestamp.atZone(zone).toLocalDate() }.eachCount()
        val lastFullDay = foodsPerDay.filter { it.value >= 3 && !it.key.isAfter(today) }.keys.maxOrNull()
        val start = lastFullDay?.plusDays(1) ?: LocalDate.of(today.year, 1, 1)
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
                val picks = buildList {
                    add(breakfasts[rnd.nextInt(breakfasts.size)] to 7 * 60 + rnd.nextInt(90))
                    add(lunches[rnd.nextInt(lunches.size)] to 13 * 60 + rnd.nextInt(60))
                    if (rnd.nextInt(100) < 70) add(snacks[rnd.nextInt(snacks.size)] to 16 * 60 + rnd.nextInt(90))
                    add(dinners[rnd.nextInt(dinners.size)] to 20 * 60 + rnd.nextInt(60))
                }
                picks.forEachIndexed { n, (food, minute) ->
                    val at = day.atStartOfDay(zone).plusMinutes(minute.toLong()).toInstant()
                    if (!at.isAfter(now)) {
                        foods += FoodEntry(
                            id = id("food", day, n), name = food.name, calories = food.kcal,
                            protein = food.p, carbs = food.c, fat = food.f, timestamp = at,
                            emoji = food.emoji, source = FoodSource.MANUAL, mealType = food.meal
                        )
                    }
                }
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