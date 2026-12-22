package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.WeightPrediction
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val GoalGreen = Color(0xFF34C759)
internal val AwayOrange = Color(0xFFFF9500)

/** Weights and dates as the forecast shows them, shared by Progress and Home. */
class WeightForecastFormat(val usesPounds: Boolean, val today: LocalDate = LocalDate.now()) {
    private val unit get() = if (usesPounds) "lbs" else "kg"

    /** Whole numbers stay whole ("80 kg"); a goal like 75.2 keeps its decimal. */
    fun weight(kg: Double): String {
        val value = if (usesPounds) kg * WeightPrediction.POUNDS_PER_KILOGRAM else kg
        val whole = abs(value - value.roundToInt()) < 0.05
        val number = NumberFormat.getNumberInstance().apply {
            minimumFractionDigits = if (whole) 0 else 1
            maximumFractionDigits = if (whole) 0 else 1
        }
        return "${number.format(value)} $unit"
    }

    fun date(daysFromToday: Int): String {
        val date = today.plusDays(daysFromToday.toLong())
        // The year only once the month and day could be misread as this year's.
        return (if (abs(daysFromToday) < 330) monthDayFormatter() else mediumDateFormatter()).format(date)
    }
}

/** Progress: where weight is heading on the calorie goal and at the last three weeks' average,
 *  when the next whole kilogram or pound is reached, and when the goal is. Mirrors the iOS
 *  `WeightForecastCard`. */
@Composable
fun WeightForecastCard(
    summary: WeightPrediction.Summary,
    pastWeights: List<WeightEntry>,
    goalKg: Double?,
    useMetric: Boolean,
) {
    val format = remember(useMetric) { WeightForecastFormat(usesPounds = !useMetric) }
    Column(Modifier.fillMaxWidth().testTag("progress.weightForecast"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ShowChart, null, tint = AppColors.Calorie, modifier = Modifier.size(20.dp))
            Spacer8()
            Text(stringResource(R.string.weight_forecast_title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        when (val result = summary.result) {
            is WeightPrediction.Result.Locked -> Locked(result)
            is WeightPrediction.Result.Ready -> Ready(result.forecast, summary.goalShiftDays, pastWeights, goalKg, format)
        }
    }
}

@Composable
private fun Spacer8() = androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))

@Composable
private fun secondary() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)

@Composable
private fun Locked(result: WeightPrediction.Result.Locked) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.weight_forecast_locked), fontSize = 15.sp, color = secondary())
        Text(
            stringResource(
                R.string.weight_forecast_progress,
                min(result.completeDays, WeightPrediction.MINIMUM_INTAKE_DAYS),
                min(result.weighInDays, WeightPrediction.MINIMUM_WEIGH_IN_DAYS),
            ),
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie
        )
    }
}

@Composable
private fun Ready(
    forecast: WeightPrediction.Forecast,
    shift: Int?,
    pastWeights: List<WeightEntry>,
    goalKg: Double?,
    format: WeightForecastFormat,
) {
    ForecastChart(forecast, pastWeights, goalKg, horizonDays(forecast), format)
    Legend(forecast)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NextTile(forecast, format, Modifier.weight(1f))
        if (goalKg != null && forecast.goal != WeightPrediction.GoalStatus.None) {
            GoalTile(forecast, goalKg, format, Modifier.weight(1f))
        }
    }
    forecast.todayExtra?.let { TodayExtraNote(it, forecast, goalKg, format) }
    if (forecast.habit.worse) HabitWarning(forecast.habit)
    val goal = forecast.goal
    if (shift != null && goal is WeightPrediction.GoalStatus.OnTrack) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("progress.weightForecast.shift")) {
            val (icon, tint) = when {
                shift > 0 -> Icons.AutoMirrored.Filled.TrendingUp to AwayOrange
                shift < 0 -> Icons.AutoMirrored.Filled.TrendingDown to GoalGreen
                else -> Icons.Filled.DragHandle to GoalGreen
            }
            Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.weight_forecast_last_week, format.date(goal.days - shift)),
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = secondary()
            )
        }
    }
    Text(stringResource(R.string.weight_forecast_footnote), fontSize = 11.sp, color = secondary(), lineHeight = 14.sp)
}

private fun kcal(value: Double): String = NumberFormat.getIntegerInstance().format(value.roundToInt())

/** Orange when the recent average is behind the goal, otherwise grey. */
@Composable
private fun habitColor(forecast: WeightPrediction.Forecast) = if (forecast.habit.worse) AwayOrange else secondary()

/** Which line is which: the calorie goal, and the last three weeks' average. */
@Composable
private fun Legend(forecast: WeightPrediction.Forecast) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem(AppColors.Calorie, stringResource(R.string.weight_forecast_legend_plan, kcal(forecast.habit.plannedCalories)))
        LegendItem(habitColor(forecast), stringResource(R.string.weight_forecast_legend_habit, kcal(forecast.habit.intake)))
    }
}

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(
            Modifier.width(14.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(color)
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = secondary(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WarningRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AwayOrange.copy(alpha = 0.08f))
            .padding(10.dp)
            .testTag(tag)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top
    ) {
        Icon(icon, null, tint = AwayOrange, modifier = Modifier.size(14.dp).padding(top = 1.dp))
        androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp)
    }
}

/** Today's calories past the goal, and how far they move the date. */
@Composable
private fun TodayExtraNote(extra: WeightPrediction.TodayExtra, forecast: WeightPrediction.Forecast, goalKg: Double?, format: WeightForecastFormat) {
    val goal = forecast.goal
    val days = if (extra.isGoal && goal is WeightPrediction.GoalStatus.OnTrack) goal.days else forecast.next?.days
    val kg = if (extra.isGoal) goalKg else forecast.next?.kg
    if (days == null || kg == null) return
    WarningRow(
        Icons.Filled.Restaurant, "progress.weightForecast.todayExtra",
        stringResource(
            R.string.weight_forecast_today_extra, kcal(extra.kilocalories), format.weight(kg),
            format.date(days - extra.days), format.date(days),
        )
    )
}

/** The last three weeks' average is behind the calorie goal. */
@Composable
private fun HabitWarning(habit: WeightPrediction.Habit) {
    val res = if (habit.intake > habit.plannedCalories) R.string.weight_forecast_habit_over else R.string.weight_forecast_habit_under
    WarningRow(Icons.Filled.Warning, "progress.weightForecast.habit", stringResource(res, kcal(habit.intake), kcal(habit.plannedCalories)))
}

/** Under the calorie goal's next weight: when the last three weeks' average reaches it, or the
 *  weight that average leads to instead. */
@Composable
private fun HabitNextLine(forecast: WeightPrediction.Forecast, format: WeightForecastFormat) {
    val habit = forecast.habit
    val next = habit.next
    val days = next?.days
    if (habit.nextDays == null && next != null && days != null) {
        Text(
            stringResource(R.string.weight_forecast_habit_next, format.weight(next.kg), format.date(days)),
            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = habitColor(forecast), maxLines = 2
        )
    } else if (forecast.next != null) {
        HabitLine(forecast, habit.nextDays, null, format)
    }
}

/** The date at the last three weeks' average, under the calorie goal's. */
@Composable
private fun HabitLine(forecast: WeightPrediction.Forecast, days: Int?, levelsOffKg: Double?, format: WeightForecastFormat) {
    val text = when {
        days != null -> stringResource(R.string.weight_forecast_habit_date, format.date(days))
        levelsOffKg != null -> stringResource(R.string.weight_forecast_habit_levels, format.weight(levelsOffKg))
        else -> stringResource(R.string.weight_forecast_habit_not_reached)
    }
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = habitColor(forecast), maxLines = 2)
}

@Composable
private fun HabitGoalLine(forecast: WeightPrediction.Forecast, format: WeightForecastFormat) {
    when (val goal = forecast.habit.goal) {
        is WeightPrediction.GoalStatus.OnTrack -> HabitLine(forecast, goal.days, null, format)
        WeightPrediction.GoalStatus.LevelsOff -> HabitLine(forecast, null, forecast.habit.levelOffKg, format)
        WeightPrediction.GoalStatus.Away, WeightPrediction.GoalStatus.BeyondHorizon -> HabitLine(forecast, null, null, format)
        WeightPrediction.GoalStatus.None, WeightPrediction.GoalStatus.Reached -> Unit
    }
}

private fun horizonDays(forecast: WeightPrediction.Forecast): Int {
    val goal = forecast.goal
    if (goal is WeightPrediction.GoalStatus.OnTrack) {
        val habitDays = (forecast.habit.goal as? WeightPrediction.GoalStatus.OnTrack)?.days ?: 0
        return max(goal.latest ?: goal.days, habitDays).coerceIn(30, 365)
    }
    val next = forecast.next?.latest ?: forecast.next?.days ?: forecast.habit.next?.days
    return next?.let { (it * 3).coerceIn(30, 180) } ?: 60
}

@Composable
private fun rangeText(earliest: Int?, latest: Int?, format: WeightForecastFormat): String? = when {
    earliest == null -> null
    latest == null -> stringResource(R.string.weight_forecast_from, format.date(earliest))
    earliest == latest -> null
    else -> "${format.date(earliest)} – ${format.date(latest)}"
}

@Composable
private fun Tile(title: String, tag: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.Calorie.copy(alpha = 0.055f))
            .padding(10.dp)
            .testTag(tag)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = secondary(), maxLines = 1)
        content()
    }
}

@Composable
private fun BigValue(text: String) =
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun DateValue(text: String) =
    Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie, maxLines = 2)

@Composable
private fun SmallValue(text: String) = Text(text, fontSize = 11.sp, color = secondary(), maxLines = 2)

@Composable
private fun Status(text: String, color: Color) = Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)

@Composable
private fun NextTile(forecast: WeightPrediction.Forecast, format: WeightForecastFormat, modifier: Modifier) {
    Tile(stringResource(R.string.weight_forecast_next), "progress.weightForecast.next", modifier) {
        val next = forecast.next
        val days = next?.days
        when {
            next != null && days != null -> {
                BigValue(format.weight(next.kg))
                DateValue("≈ ${format.date(days)}")
                rangeText(next.earliest, next.latest, format)?.let { SmallValue(it) }
                HabitNextLine(forecast, format)
            }
            forecast.direction == 0 -> {
                BigValue(format.weight(forecast.todayKg))
                DateValue(stringResource(R.string.weight_forecast_steady))
                HabitNextLine(forecast, format)
            }
            else -> {
                BigValue(format.weight(forecast.levelOffKg))
                DateValue(stringResource(R.string.weight_forecast_levels_here))
            }
        }
    }
}

@Composable
private fun GoalTile(forecast: WeightPrediction.Forecast, goalKg: Double, format: WeightForecastFormat, modifier: Modifier) {
    Tile(stringResource(R.string.weight_forecast_goal), "progress.weightForecast.goal", modifier) {
        BigValue(format.weight(goalKg))
        when (val goal = forecast.goal) {
            is WeightPrediction.GoalStatus.OnTrack -> {
                DateValue("≈ ${format.date(goal.days)}")
                rangeText(goal.earliest, goal.latest, format)?.let { SmallValue(it) }
                HabitGoalLine(forecast, format)
            }
            WeightPrediction.GoalStatus.Reached -> Status(stringResource(R.string.weight_forecast_reached), GoalGreen)
            WeightPrediction.GoalStatus.Away -> Status(stringResource(R.string.weight_forecast_away), AwayOrange)
            WeightPrediction.GoalStatus.LevelsOff ->
                Status(stringResource(R.string.weight_forecast_levels_near, format.weight(forecast.levelOffKg)), AwayOrange)
            WeightPrediction.GoalStatus.BeyondHorizon -> Status(stringResource(R.string.weight_forecast_beyond), AwayOrange)
            WeightPrediction.GoalStatus.None -> Unit
        }
        val goal = forecast.goal
        if (goal == WeightPrediction.GoalStatus.Away || goal == WeightPrediction.GoalStatus.LevelsOff ||
            goal == WeightPrediction.GoalStatus.BeyondHorizon) {
            HabitGoalLine(forecast, format)
        }
    }
}

/** Recent weigh-ins, then the forecast as a dashed line inside its range. */
@Composable
private fun ForecastChart(
    forecast: WeightPrediction.Forecast,
    pastWeights: List<WeightEntry>,
    goalKg: Double?,
    horizonDays: Int,
    format: WeightForecastFormat,
) {
    val shown = { kg: Double -> if (format.usesPounds) kg * WeightPrediction.POUNDS_PER_KILOGRAM else kg }
    val zone = ZoneId.systemDefault()
    val past = remember(pastWeights, format) {
        pastWeights.groupBy { it.date.atZone(zone).toLocalDate() }
            .mapNotNull { (day, readings) ->
                val ago = java.time.temporal.ChronoUnit.DAYS.between(day, format.today)
                if (ago !in 0..WeightPrediction.WEIGHT_WINDOW_DAYS.toLong()) null
                else -ago.toDouble() to shown(readings.map { it.weightKg }.average())
            }
            .sortedBy { it.first }
    }
    val step = max(1, horizonDays / 40)
    val future = remember(forecast, horizonDays, format) {
        // From the last weigh-in, so the dashed line joins the weigh-ins with no gap.
        ((-forecast.todayOffset until horizonDays step step) + horizonDays).map { day ->
            val a = shown(forecast.weight(day.toDouble(), -1.0))
            val b = shown(forecast.weight(day.toDouble(), 1.0))
            Triple(day.toDouble(), shown(forecast.weight(day.toDouble())), min(a, b) to max(a, b))
        }
    }
    val habitFuture = remember(forecast, horizonDays, format) {
        ((0 until horizonDays step step) + horizonDays).map { day -> day.toDouble() to shown(forecast.weight(day.toDouble(), habit = true)) }
    }
    val habitLineColor = habitColor(forecast)
    val next = forecast.next?.let { target -> target.days?.takeIf { it <= horizonDays }?.let { it.toDouble() to shown(target.kg) } }
    val goal = goalKg?.let(shown)
    val values = past.map { it.second } + future.flatMap { listOf(it.third.first, it.third.second) } +
        habitFuture.map { it.second } + listOfNotNull(goal)
    val low = values.minOrNull() ?: 0.0
    val high = values.maxOrNull() ?: 1.0
    val pad = max((high - low) * 0.12, 1.0)
    val yMin = low - pad
    val yMax = high + pad
    val xMin = min(past.firstOrNull()?.first ?: 0.0, -7.0)
    val xMax = horizonDays.toDouble()
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val todayColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    val surface = MaterialTheme.colorScheme.surface
    val labels = listOf(xMin, xMax).map { format.date(it.roundToInt()) }
    val axisLabelColor = secondary()

    Column(Modifier.clearAndSetSemantics { contentDescription = "" }) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AppColors.Calorie.copy(alpha = 0.025f))
        ) {
            fun x(day: Double) = ((day - xMin) / (xMax - xMin) * size.width).toFloat()
            fun y(value: Double) = ((yMax - value) / (yMax - yMin) * size.height).toFloat()
            for (i in 1..3) {
                val gy = size.height * i / 4f
                drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
            }
            // Range band.
            val band = Path().apply {
                future.forEachIndexed { i, (day, _, range) -> if (i == 0) moveTo(x(day), y(range.second)) else lineTo(x(day), y(range.second)) }
                future.asReversed().forEach { (day, _, range) -> lineTo(x(day), y(range.first)) }
                close()
            }
            drawPath(band, AppColors.Calorie.copy(alpha = 0.12f))
            drawLine(todayColor, Offset(x(0.0), 0f), Offset(x(0.0), size.height), strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            goal?.let {
                drawLine(GoalGreen.copy(alpha = 0.7f), Offset(0f, y(it)), Offset(size.width, y(it)), strokeWidth = 3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            }
            if (past.size >= 2) {
                val line = Path().apply {
                    past.forEachIndexed { i, (day, value) -> if (i == 0) moveTo(x(day), y(value)) else lineTo(x(day), y(value)) }
                }
                drawPath(line, AppColors.Calorie, style = Stroke(width = 4f, cap = StrokeCap.Round))
            }
            past.forEach { (day, value) -> drawCircle(AppColors.Calorie, 5f, Offset(x(day), y(value))) }
            val habitPath = Path().apply {
                habitFuture.forEachIndexed { i, (day, value) -> if (i == 0) moveTo(x(day), y(value)) else lineTo(x(day), y(value)) }
            }
            drawPath(habitPath, habitLineColor, style = Stroke(width = 4f, cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 10f))))
            val dashed = Path().apply {
                future.forEachIndexed { i, (day, value, _) -> if (i == 0) moveTo(x(day), y(value)) else lineTo(x(day), y(value)) }
            }
            drawPath(dashed, AppColors.Calorie, style = Stroke(width = 4f, cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
            next?.let { (day, value) ->
                drawCircle(surface, 11f, Offset(x(day), y(value)))
                drawCircle(AppColors.Calorie, 7f, Offset(x(day), y(value)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            labels.forEachIndexed { i, label ->
                Text(
                    label, fontSize = 11.sp, color = axisLabelColor, maxLines = 1,
                    modifier = Modifier.weight(1f),
                    textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start
                        else androidx.compose.ui.text.style.TextAlign.End
                )
            }
        }
    }
}
