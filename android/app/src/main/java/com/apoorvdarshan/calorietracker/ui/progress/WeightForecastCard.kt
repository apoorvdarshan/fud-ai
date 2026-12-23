package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.WeightPrediction
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

    /** A date that moves to the next line as a whole. */
    fun unbrokenDate(daysFromToday: Int): String = date(daysFromToday).replace(' ', '\u00A0')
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
    // Each size's own line height; the theme's is made for body text and spreads small lines apart.
    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified)) {
        Column(Modifier.fillMaxWidth().testTag("progress.weightForecast"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppCardHeader(stringResource(R.string.weight_forecast_title))
            when (val result = summary.result) {
                is WeightPrediction.Result.Locked -> Locked(result)
                is WeightPrediction.Result.Ready -> Ready(result.forecast, summary.goalShiftDays, pastWeights, goalKg, format)
            }
        }
    }
}

@Composable
private fun Locked(result: WeightPrediction.Result.Locked) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.weight_forecast_locked), fontSize = 15.sp, color = progressGrey)
        Text(
            stringResource(
                R.string.weight_forecast_progress,
                min(result.completeDays, WeightPrediction.MINIMUM_INTAKE_DAYS),
                min(result.weighInDays, WeightPrediction.MINIMUM_WEIGH_IN_DAYS),
            ),
            fontSize = 15.sp, fontWeight = FontWeight.Bold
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
    val hasGoal = goalKg != null && forecast.goal != WeightPrediction.GoalStatus.None
    if (stacksForLargeText) {
        NextTile(forecast, format, Modifier.fillMaxWidth())
        if (hasGoal) GoalTile(forecast, goalKg, format, Modifier.fillMaxWidth())
    } else {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NextTile(forecast, format, Modifier.weight(1f).fillMaxHeight())
            if (hasGoal) GoalTile(forecast, goalKg, format, Modifier.weight(1f).fillMaxHeight())
        }
    }
    forecast.todayExtra?.let { TodayExtraNote(it, forecast, goalKg, format) }
    if (forecast.habit.worse) HabitWarning(forecast.habit)
    val goal = forecast.goal
    if (shift != null && goal is WeightPrediction.GoalStatus.OnTrack) {
        Row(
            Modifier.testTag("progress.weightForecast.shift"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val (icon, tint) = when {
                shift > 0 -> Icons.AutoMirrored.Filled.TrendingUp to AwayOrange
                shift < 0 -> Icons.AutoMirrored.Filled.TrendingDown to ChartGoalGreen
                else -> Icons.Filled.DragHandle to ChartGoalGreen
            }
            Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                stringResource(R.string.weight_forecast_last_week, format.date(goal.days - shift)),
                fontSize = 13.sp, fontWeight = FontWeight.Medium, color = progressGrey
            )
        }
    }
    ProgressNote(stringResource(R.string.weight_forecast_footnote))
}

private fun kcal(value: Double): String = NumberFormat.getIntegerInstance().format(value.roundToInt())

/** Orange when the recent average is behind the goal, otherwise grey. */
@Composable
private fun habitColor(forecast: WeightPrediction.Forecast) = if (forecast.habit.worse) AwayOrange else progressGrey

/** Which line is which: the calorie goal, and the last three weeks' average. */
@Composable
private fun Legend(forecast: WeightPrediction.Forecast) {
    // Wraps to a second line on narrow phones and in longer languages.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LegendItem(AppColors.Calorie, stringResource(R.string.weight_forecast_legend_plan, kcal(forecast.habit.plannedCalories)))
        LegendItem(habitColor(forecast), stringResource(R.string.weight_forecast_legend_habit, kcal(forecast.habit.intake)))
    }
}

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendDash(color)
        Text(text, fontSize = 12.sp, color = progressGrey, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LegendDash(color: Color) = Box(Modifier.width(14.dp).height(3.dp).clip(CircleShape).background(color))

@Composable
private fun WarningRow(icon: ImageVector, tag: String, text: String) {
    Row(
        Modifier.fillMaxWidth().testTag(tag).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconTile(icon, color = AppMeaning.Warning)
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp)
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
            stringResource(R.string.weight_forecast_habit_next, format.weight(next.kg), format.unbrokenDate(days)),
            fontSize = 12.sp, lineHeight = 16.sp, color = progressGrey, maxLines = 3
        )
    } else if (forecast.next != null) {
        HabitLine(habit.nextDays, null, format)
    }
}

/** The date at the last three weeks' average, under the calorie goal's. */
@Composable
private fun HabitLine(days: Int?, levelsOffKg: Double?, format: WeightForecastFormat) {
    val text = when {
        days != null -> stringResource(R.string.weight_forecast_habit_date, format.unbrokenDate(days))
        levelsOffKg != null -> stringResource(R.string.weight_forecast_habit_levels, format.weight(levelsOffKg))
        else -> stringResource(R.string.weight_forecast_habit_not_reached)
    }
    SmallValue(text)
}

@Composable
private fun HabitGoalLine(forecast: WeightPrediction.Forecast, format: WeightForecastFormat) {
    when (val goal = forecast.habit.goal) {
        is WeightPrediction.GoalStatus.OnTrack -> HabitLine(goal.days, null, format)
        WeightPrediction.GoalStatus.LevelsOff -> HabitLine(null, forecast.habit.levelOffKg, format)
        WeightPrediction.GoalStatus.Away, WeightPrediction.GoalStatus.BeyondHorizon -> HabitLine(null, null, format)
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

/** [mark] is the color the weight has on the chart: the dot of the next one, the goal's dashed line. */
@Composable
private fun Tile(mark: Color, title: String, tag: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(AppLayout.FieldCorner))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .padding(12.dp)
            .testTag(tag)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendDash(mark)
            Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = progressGrey, maxLines = 1)
        }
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
private fun SmallValue(text: String) = Text(text, fontSize = 12.sp, lineHeight = 16.sp, color = progressGrey, maxLines = 3)

/** What becomes of the goal: the color is on the icon, the words stay easy to read. */
@Composable
private fun Status(text: String, icon: ImageVector = Icons.Filled.Warning, color: Color = AppMeaning.Warning) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        Text(text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun NextTile(forecast: WeightPrediction.Forecast, format: WeightForecastFormat, modifier: Modifier) {
    Tile(AppColors.Calorie, stringResource(R.string.weight_forecast_next), "progress.weightForecast.next", modifier) {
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
    Tile(ChartGoalGreen, stringResource(R.string.weight_forecast_goal), "progress.weightForecast.goal", modifier) {
        BigValue(format.weight(goalKg))
        when (val goal = forecast.goal) {
            is WeightPrediction.GoalStatus.OnTrack -> {
                DateValue("≈ ${format.date(goal.days)}")
                rangeText(goal.earliest, goal.latest, format)?.let { SmallValue(it) }
                HabitGoalLine(forecast, format)
            }
            WeightPrediction.GoalStatus.Reached ->
                Status(stringResource(R.string.weight_forecast_reached), Icons.Filled.CheckCircle, ChartGoalGreen)
            WeightPrediction.GoalStatus.Away -> Status(stringResource(R.string.weight_forecast_away))
            WeightPrediction.GoalStatus.LevelsOff ->
                Status(stringResource(R.string.weight_forecast_levels_near, format.weight(forecast.levelOffKg)))
            WeightPrediction.GoalStatus.BeyondHorizon -> Status(stringResource(R.string.weight_forecast_beyond))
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
                val ago = ChronoUnit.DAYS.between(day, format.today)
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
    val pad = max((high - low) * 0.06, 0.5)
    val ticks = remember(low, high) { weightAxisTicks(low - pad, high + pad) }
    val yMin = ticks.first()
    val yMax = ticks.last()
    val xMin = min(past.firstOrNull()?.first ?: 0.0, -7.0)
    val xMax = horizonDays.toDouble()
    val dayMarks = remember(xMin, horizonDays, format) { forecastDayMarks(format.today, xMin.roundToInt(), horizonDays) }
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val todayColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    val surface = MaterialTheme.colorScheme.surface
    val measurer = rememberTextMeasurer()
    val labelStyle = LocalTextStyle.current.copy(fontSize = 11.sp, lineHeight = 14.sp, color = progressGrey)
    val yLabels = ticks.map { measurer.measure(formatTick(it), labelStyle, maxLines = 1) }
    val xLabels = dayMarks.map { it to measurer.measure(format.date(it), labelStyle, maxLines = 1) }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clearAndSetSemantics { contentDescription = "" }
    ) {
        // Weights down the right side and dates along the bottom, outside the plot.
        val gutter = 8.dp.toPx()
        val top = yLabels.first().size.height / 2f
        val plotWidth = size.width - yLabels.maxOf { it.size.width } - gutter
        val bottom = size.height - (xLabels.maxOfOrNull { it.second.size.height } ?: 0) - gutter
        fun x(day: Double) = ((day - xMin) / (xMax - xMin) * plotWidth).toFloat()
        fun y(value: Double) = (top + (yMax - value) / (yMax - yMin) * (bottom - top)).toFloat()
        val lineWidth = 2.dp.toPx()
        fun dash(on: Float, off: Float) = PathEffect.dashPathEffect(floatArrayOf(on.dp.toPx(), off.dp.toPx()))
        fun line(points: List<Pair<Double, Double>>) = Path().apply {
            points.forEachIndexed { i, (day, value) -> if (i == 0) moveTo(x(day), y(value)) else lineTo(x(day), y(value)) }
        }

        ticks.zip(yLabels).forEach { (tick, label) ->
            drawLine(gridColor, Offset(0f, y(tick)), Offset(plotWidth, y(tick)), strokeWidth = 1f)
            drawText(label, topLeft = Offset(plotWidth + gutter, y(tick) - label.size.height / 2f))
        }
        var labelEnd = Float.NEGATIVE_INFINITY
        xLabels.forEach { (day, label) ->
            val at = x(day.toDouble())
            drawLine(gridColor, Offset(at, top), Offset(at, bottom), strokeWidth = 1f, pathEffect = dash(3f, 4f))
            val left = (at - label.size.width / 2f).coerceAtLeast(0f)
            if (left > labelEnd && left + label.size.width <= size.width) {
                drawText(label, topLeft = Offset(left, bottom + gutter))
                labelEnd = left + label.size.width + gutter
            }
        }

        // The forecast's range.
        val band = Path().apply {
            future.forEachIndexed { i, (day, _, range) -> if (i == 0) moveTo(x(day), y(range.second)) else lineTo(x(day), y(range.second)) }
            future.asReversed().forEach { (day, _, range) -> lineTo(x(day), y(range.first)) }
            close()
        }
        drawPath(band, AppColors.Calorie.copy(alpha = 0.12f))
        drawLine(todayColor, Offset(x(0.0), top), Offset(x(0.0), bottom), strokeWidth = 1.dp.toPx(), pathEffect = dash(2f, 3f))
        goal?.let {
            drawLine(ChartGoalGreen.copy(alpha = 0.7f), Offset(0f, y(it)), Offset(plotWidth, y(it)), strokeWidth = 1.5.dp.toPx(), pathEffect = dash(6f, 4f))
        }

        if (past.size >= 2) {
            drawPath(smoothTrendPath(past.map { (day, value) -> Offset(x(day), y(value)) }), AppColors.Calorie,
                style = Stroke(width = lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (past.size <= 14) past.forEach { (day, value) -> drawCircle(AppColors.Calorie, 2.6.dp.toPx(), Offset(x(day), y(value))) }
        drawPath(line(habitFuture), habitLineColor, style = Stroke(width = lineWidth, cap = StrokeCap.Round, pathEffect = dash(2f, 4f)))
        drawPath(line(future.map { it.first to it.second }), AppColors.Calorie,
            style = Stroke(width = lineWidth, cap = StrokeCap.Round, pathEffect = dash(5f, 4f)))
        next?.let { (day, value) ->
            drawCircle(surface, 5.5.dp.toPx(), Offset(x(day), y(value)))
            drawCircle(AppColors.Calorie, 3.6.dp.toPx(), Offset(x(day), y(value)))
        }
    }
}

/** Days from today to mark under the chart: the first of each month, every few months on a long
 *  range, or every week or two on a short one. */
internal fun forecastDayMarks(today: LocalDate, first: Int, last: Int): List<Int> {
    val span = last - first
    if (span < 90) return (first..last step if (span < 45) 7 else 14).toList()
    val start = today.plusDays(first.toLong())
    val months = generateSequence(start.withDayOfMonth(1).let { if (it < start) it.plusMonths(1) else it }) { it.plusMonths(1) }
        .map { ChronoUnit.DAYS.between(today, it).toInt() }
        .takeWhile { it <= last }
        .toList()
    val step = (months.size + 4) / 5
    return months.filterIndexed { i, _ -> i % step == 0 }
}
