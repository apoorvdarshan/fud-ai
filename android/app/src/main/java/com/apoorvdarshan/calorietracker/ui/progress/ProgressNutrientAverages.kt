package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.ui.components.SlantedSegmentBar
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.valueWithUnit
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun MacroAveragesSection(
    avgProtein: Double, avgCarbs: Double, avgFat: Double,
    proteinGoal: Int, carbsGoal: Int, fatGoal: Int
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.progress_macro_averages), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        MacroProgressRow(stringResource(R.string.macro_protein), avgProtein, proteinGoal, stringResource(R.string.unit_g))
        MacroProgressRow(stringResource(R.string.macro_carbs), avgCarbs, carbsGoal, stringResource(R.string.unit_g))
        MacroProgressRow(stringResource(R.string.macro_fat), avgFat, fatGoal, stringResource(R.string.unit_g))
    }
}

internal data class ProgressFoodRangeStats(
    val dailyCalories: List<Pair<LocalDate, Int>>,
    val avgProtein: Double,
    val avgCarbs: Double,
    val avgFat: Double,
    val nutrientItems: List<NutrientAverageItem>
)

/** [endDay] is the newest local day in the window (today unless the user is browsing
 *  a past period); the window covers [dayCount] days up to it. */
internal fun computeProgressFoodRangeStats(
    foods: List<FoodEntry>,
    dayCount: Int,
    endDay: LocalDate = LocalDate.now(),
    zone: ZoneId,
    profile: com.apoorvdarshan.calorietracker.models.UserProfile?,
    optionalGoals: OptionalNutrientGoals
): ProgressFoodRangeStats {
    val rangeStart = endDay.minusDays((dayCount - 1).toLong())
    val buckets = linkedMapOf<LocalDate, MutableList<FoodEntry>>()
    for (entry in foods) {
        val day = entry.timestamp.atZone(zone).toLocalDate()
        if (day < rangeStart || day > endDay) continue
        buckets.getOrPut(day) { mutableListOf() }.add(entry)
    }

    val nutrients = HomeTopNutrient.entries.filter {
        it != HomeTopNutrient.PROTEIN && it != HomeTopNutrient.CARBS && it != HomeTopNutrient.FAT
    }
    val dailyCalories = mutableListOf<Pair<LocalDate, Int>>()
    var totalP = 0.0
    var totalC = 0.0
    var totalF = 0.0
    var loggedDays = 0
    val nutrientTotals = mutableMapOf<HomeTopNutrient, Double>().withDefault { 0.0 }

    for (day in buckets.keys.sorted()) {
        val dayEntries = buckets[day].orEmpty()
        if (dayEntries.isEmpty()) continue
        val calories = dayEntries.sumOf { it.calories }
        if (calories > 0) dailyCalories.add(day to calories)
        totalP += dayEntries.sumOf { it.protein }
        totalC += dayEntries.sumOf { it.carbs }
        totalF += dayEntries.sumOf { it.fat }
        loggedDays += 1
        for (nutrient in nutrients) {
            nutrientTotals[nutrient] = nutrientTotals.getValue(nutrient) + nutrient.current(dayEntries)
        }
    }

    if (loggedDays == 0) {
        return ProgressFoodRangeStats(dailyCalories, 0.0, 0.0, 0.0, emptyList())
    }
    val divisor = loggedDays.toDouble()
    val nutrientItems = nutrients.mapNotNull { nutrient ->
        val average = nutrientTotals.getValue(nutrient) / divisor
        val goal = nutrient.goal(profile, optionalGoals)
        if (average < 0.05 && goal == 0) null
        else NutrientAverageItem(
            key = nutrient.storageKey,
            labelRes = nutrient.displayNameRes,
            current = average,
            goal = goal,
            unitRes = nutrient.unitRes
        )
    }
    return ProgressFoodRangeStats(
        dailyCalories = dailyCalories,
        avgProtein = totalP / divisor,
        avgCarbs = totalC / divisor,
        avgFat = totalF / divisor,
        nutrientItems = nutrientItems
    )
}

@Composable
internal fun ProgressNutritionLoadingCard() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = AppColors.Calorie
        )
        Text(
            stringResource(R.string.progress_loading_nutrition),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    }
}

internal data class NutrientAverageItem(
    val key: String,
    val labelRes: Int,
    val current: Double,
    val goal: Int,
    val unitRes: Int
)

@Composable
internal fun NutrientAveragesSection(items: List<NutrientAverageItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.progress_nutrient_averages), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        items.forEach { item ->
            key(item.key) {
                MacroProgressRow(
                    label = stringResource(item.labelRes),
                    current = item.current,
                    goal = item.goal,
                    unit = stringResource(item.unitRes)
                )
            }
        }
    }
}

@Composable
private fun MacroProgressRow(label: String, current: Double, goal: Int, unit: String) {
    val progress = if (goal > 0) (current.toFloat() / goal).coerceIn(0f, 1f) else 0f
    val valueText = if (goal > 0) {
        "${valueWithUnit(MacroValueFormatter.display(current), unit)} / ${valueWithUnit(goal.toString(), unit)}"
    } else {
        valueWithUnit(MacroValueFormatter.display(current), unit)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(
                valueText,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        SlantedSegmentBar(progress, AppColors.CalorieGradientColors, height = 8.dp, count = 16)
    }
}
