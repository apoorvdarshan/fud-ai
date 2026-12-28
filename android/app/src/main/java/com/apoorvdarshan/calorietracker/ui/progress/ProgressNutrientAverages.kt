package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.NutrientAmount
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.amountText
import com.apoorvdarshan.calorietracker.ui.components.homeNumber
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.nutrientColor
import com.apoorvdarshan.calorietracker.ui.util.valueWithUnit
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun MacroAveragesSection(
    avgProtein: Double, avgCarbs: Double, avgFat: Double,
    proteinGoal: Int, carbsGoal: Int, fatGoal: Int
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        AppCardHeader(stringResource(R.string.progress_macro_averages))
        MacroProgressRow(stringResource(R.string.macro_protein), avgProtein, proteinGoal.toDouble(), stringResource(R.string.unit_g), nutrientColor(HomeTopNutrient.PROTEIN))
        MacroProgressRow(stringResource(R.string.macro_carbs), avgCarbs, carbsGoal.toDouble(), stringResource(R.string.unit_g), nutrientColor(HomeTopNutrient.CARBS))
        MacroProgressRow(stringResource(R.string.macro_fat), avgFat, fatGoal.toDouble(), stringResource(R.string.unit_g), nutrientColor(HomeTopNutrient.FAT))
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
    optionalGoals: OptionalNutrientGoals
): ProgressFoodRangeStats {
    val rangeStart = endDay.minusDays((dayCount - 1).toLong())
    val buckets = linkedMapOf<LocalDate, MutableList<FoodEntry>>()
    for (entry in foods) {
        val day = entry.timestamp.atZone(zone).toLocalDate()
        if (day < rangeStart || day > endDay) continue
        buckets.getOrPut(day) { mutableListOf() }.add(entry)
    }

    val dailyCalories = mutableListOf<Pair<LocalDate, Int>>()
    var totalP = 0.0
    var totalC = 0.0
    var totalF = 0.0
    var loggedDays = 0
    // A nutrient that no food has is missing here: nobody knows it, which isn't none.
    val nutrientTotals = mutableMapOf<FoodNutrient, Double>()

    for (day in buckets.keys.sorted()) {
        val dayEntries = buckets[day].orEmpty()
        if (dayEntries.isEmpty()) continue
        val calories = dayEntries.sumOf { it.calories }
        if (calories > 0) dailyCalories.add(day to calories)
        totalP += dayEntries.sumOf { it.protein }
        totalC += dayEntries.sumOf { it.carbs }
        totalF += dayEntries.sumOf { it.fat }
        loggedDays += 1
        val known = dayEntries.map(MealMicronutrientSnapshot::from)
        for (nutrient in FoodNutrient.entries) {
            nutrient.total(known)?.let { nutrientTotals.merge(nutrient, it, Double::plus) }
        }
    }

    if (loggedDays == 0) {
        return ProgressFoodRangeStats(dailyCalories, 0.0, 0.0, 0.0, emptyList())
    }
    val divisor = loggedDays.toDouble()
    val nutrientItems = FoodNutrient.entries.mapNotNull { nutrient ->
        val goal = optionalGoals.goalFor(nutrient.goal ?: return@mapNotNull null)
        val average = (nutrientTotals[nutrient] ?: return@mapNotNull null) / divisor
        if (goal == 0.0 && average < (if (nutrient.isTrace) 0.005 else 0.05)) null
        else NutrientAverageItem(nutrient, average, goal)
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
            color = progressGrey
        )
    }
}

internal data class NutrientAverageItem(val nutrient: FoodNutrient, val current: Double, val goal: Double)

@Composable
internal fun NutrientAveragesSection(items: List<NutrientAverageItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        AppCardHeader(stringResource(R.string.progress_nutrient_averages))
        items.forEach { item ->
            key(item.nutrient) {
                MacroProgressRow(
                    label = stringResource(item.nutrient.displayNameRes),
                    current = item.current,
                    goal = item.goal,
                    unit = stringResource(item.nutrient.unitRes),
                    color = nutrientColor(item.nutrient),
                    food = item.nutrient
                )
            }
        }
    }
}

@Composable
private fun MacroProgressRow(label: String, current: Double, goal: Double, unit: String, color: Color, food: FoodNutrient? = null) {
    val progress = if (goal > 0) (current / goal).toFloat().coerceIn(0f, 1f) else 0f
    // Vitamins such as B1 come in tenths and hundredths.
    val small = food?.takeIf { it.isTrace }
    // This card has no thousands separators.
    val amount = valueWithUnit(
        if (small != null) NutrientAmount.text(current, grouped = false) else MacroValueFormatter.display(current), unit
    )
    val goalText = MacroValueFormatter.display(goal)
    val grey = progressGrey
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // A long name moves what's over below it, so neither is cut.
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.alignByBaseline())
                // How far past the goal, in Home's words.
                if (goal > 0 && current - goal >= (if (small != null) 0.005 else 0.05)) Text(
                    stringResource(R.string.home_macro_over_format, valueWithUnit(small?.amountText(current - goal) ?: homeNumber(current - goal), unit)),
                    fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alignByBaseline()
                )
            }
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(amount) }
                    if (goal > 0) withStyle(SpanStyle(color = grey)) { append(" / ${valueWithUnit(goalText, unit)}") }
                },
                fontSize = 15.sp,
                lineHeight = 20.sp
            )
        }
        // Plain, unlike Home's: a long list of slanted segments is hard to read.
        Box(
            Modifier.fillMaxWidth().height(6.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), CircleShape)
        ) {
            if (progress > 0f) Box(
                Modifier.fillMaxWidth(progress).widthIn(min = 6.dp).fillMaxHeight().background(color, CircleShape)
            )
        }
    }
}
