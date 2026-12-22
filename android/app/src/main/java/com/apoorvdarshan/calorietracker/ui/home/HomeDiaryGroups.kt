package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.CurrentMealSchedule
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import java.time.Instant
import java.time.ZoneId

internal sealed interface HomeDiaryItem {
    val stableId: String
    val timestamp: Instant
    val meal: MealType

    data class Food(val entry: FoodEntry) : HomeDiaryItem {
        override val stableId: String = "food-${entry.id}"
        override val timestamp: Instant = entry.timestamp
        override val meal: MealType = entry.mealType
    }

    data class Water(val entry: WaterEntry) : HomeDiaryItem {
        override val stableId: String = "water-${entry.id}"
        override val timestamp: Instant = entry.date
        override val meal: MealType = CurrentMealSchedule.value.mealTypeAt(
            entry.date.atZone(ZoneId.systemDefault()).toLocalTime()
        )
    }

    data class Fasting(val session: FastingSession) : HomeDiaryItem {
        override val stableId: String = "fasting-${session.id}"
        override val timestamp: Instant = session.endedAt ?: session.startedAt
        override val meal: MealType = CurrentMealSchedule.value.mealTypeAt(
            timestamp.atZone(ZoneId.systemDefault()).toLocalTime()
        )
    }
}

internal data class HomeDiaryMealGroup(
    val id: String,
    val meal: MealType,
    val items: List<HomeDiaryItem>
) {
    val foodEntries: List<FoodEntry>
        get() = items.mapNotNull { (it as? HomeDiaryItem.Food)?.entry }
    val totalCalories: Int get() = foodEntries.sumOf { it.calories }
    val totalProtein: Double get() = foodEntries.sumOf { it.protein }
    val totalCarbs: Double get() = foodEntries.sumOf { it.carbs }
    val totalFat: Double get() = foodEntries.sumOf { it.fat }
}

internal fun homeDiaryMealGroups(
    foodEntries: List<FoodEntry>,
    waterEntries: List<WaterEntry>,
    fastingSessions: List<FastingSession> = emptyList(),
    sortOrder: FoodLogSortOrder
): List<HomeDiaryMealGroup> {
    val items = buildList {
        foodEntries.forEach { add(HomeDiaryItem.Food(it)) }
        waterEntries.forEach { add(HomeDiaryItem.Water(it)) }
        fastingSessions.forEach { add(HomeDiaryItem.Fasting(it)) }
    }.sortedByDescending { it.timestamp }

    return when (sortOrder) {
        FoodLogSortOrder.STANDARD -> {
            val grouped = items.groupBy { it.meal }
            listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK, MealType.OTHER)
                .mapNotNull { meal ->
                    val mealItems = grouped[meal].orEmpty()
                    if (mealItems.isEmpty()) null else HomeDiaryMealGroup(
                        id = "standard-${meal.name}",
                        meal = meal,
                        items = mealItems
                    )
                }
        }
        FoodLogSortOrder.LATEST_MEALS_FIRST -> latestDiaryMealRuns(items)
    }
}

private fun latestDiaryMealRuns(items: List<HomeDiaryItem>): List<HomeDiaryMealGroup> {
    val groups = mutableListOf<HomeDiaryMealGroup>()
    var currentMeal: MealType? = null
    val currentItems = mutableListOf<HomeDiaryItem>()

    fun appendCurrentGroup() {
        val meal = currentMeal ?: return
        if (currentItems.isEmpty()) return
        groups += HomeDiaryMealGroup(
            id = "latest-${groups.size}-${meal.name}-${currentItems.first().stableId}",
            meal = meal,
            items = currentItems.toList()
        )
    }

    for (item in items) {
        if (item.meal == currentMeal) {
            currentItems += item
        } else {
            appendCurrentGroup()
            currentMeal = item.meal
            currentItems.clear()
            currentItems += item
        }
    }

    appendCurrentGroup()
    return groups
}
