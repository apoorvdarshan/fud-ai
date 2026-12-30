package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Rowing
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.CardioDistance
import com.apoorvdarshan.calorietracker.models.CardioDistanceEntry
import com.apoorvdarshan.calorietracker.models.CardioDistanceProgress
import com.apoorvdarshan.calorietracker.models.CardioDistanceWeek
import com.apoorvdarshan.calorietracker.models.CardioRate
import com.apoorvdarshan.calorietracker.models.CardioSport
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppChip
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.workouts.CardioText
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Weekly distance and the pace or speed of each week, one sport at a time (iOS CardioDistanceSection). */
@Composable
internal fun CardioDistanceSection(
    entries: List<CardioDistanceEntry>,
    start: LocalDate,
    end: LocalDate,
    metric: Boolean,
    firstDayOfWeek: DayOfWeek
) {
    val resources = LocalResources.current
    val sports = remember(entries) { CardioDistanceProgress.sports(entries) }
    var chosen by rememberSaveable { mutableStateOf<CardioSport?>(null) }
    val sport = chosen?.takeIf { it in sports } ?: sports.firstOrNull() ?: return
    val weeks = remember(entries, sport, start, end, firstDayOfWeek) {
        CardioDistanceProgress.weeks(entries, sport, start, end, firstDayOfWeek)
    }
    val comparison = remember(entries, sport, firstDayOfWeek) {
        CardioDistanceProgress.comparison(entries, sport, firstDayOfWeek)
    }
    val averageTitle = stringResource(
        if (sport.rate == CardioRate.SPEED) R.string.cardio_average_speed else R.string.cardio_average_pace
    )
    fun distance(meters: Double) = CardioText.distance(resources, meters, sport, metric)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AppCardHeader(stringResource(R.string.cardio_distance))
        if (sports.size > 1) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sports.forEach { option ->
                    AppChip(
                        stringResource(CardioText.sportName(option)), option == sport, { chosen = option },
                        icon = option.icon, color = AppMeaning.EnergyBurn
                    )
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(sport.icon, null, tint = AppMeaning.EnergyBurn, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(CardioText.sportName(sport)),
                    color = AppMeaning.EnergyBurn, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }

        val whole = CardioDistanceWeek(
            start, timedMeters = weeks.sumOf { it.timedMeters }, timedSeconds = weeks.sumOf { it.timedSeconds }
        ).rate(sport.rate, metric)
        StatColumns(
            listOfNotNull(
                stringResource(R.string.challenge_weekly_breakdown) to distance(comparison.thisWeek),
                stringResource(R.string.cardio_four_week_average) to distance(comparison.average),
                whole?.let { averageTitle to CardioText.rate(resources, sport.rate, it, metric) }
            )
        )
        if (comparison.thisWeek > 0 || comparison.average > 0) {
            val difference = comparison.thisWeek - comparison.average
            val shown = CardioDistance.input(abs(difference), CardioDistance.unit(sport, metric))
            ProgressNote(
                when {
                    shown.isEmpty() || shown == "0" -> stringResource(R.string.cardio_week_same)
                    difference > 0 -> stringResource(R.string.cardio_week_more, distance(difference))
                    else -> stringResource(R.string.cardio_week_less, distance(-difference))
                }
            )
        }

        if (weeks.isEmpty()) {
            AppEmptyState(sport.icon, stringResource(R.string.cardio_no_distance), color = AppMeaning.EnergyBurn)
        } else {
            DistanceChart(weeks, sport, metric)
            ProgressNote(stringResource(R.string.cardio_chart_note))
            if (weeks.any { it.rate(sport.rate, metric) != null }) {
                AppCardHeader(averageTitle, Modifier.padding(top = 8.dp))
                RateChart(weeks, sport, metric)
                if (sport.rate != CardioRate.SPEED) ProgressNote(stringResource(R.string.cardio_pace_note))
            }
        }
    }
}

private val CardioSport.icon: ImageVector
    get() = when (this) {
        CardioSport.RUN -> Icons.AutoMirrored.Filled.DirectionsRun
        CardioSport.WALK -> Icons.AutoMirrored.Filled.DirectionsWalk
        CardioSport.RIDE -> Icons.AutoMirrored.Filled.DirectionsBike
        CardioSport.SWIM -> Icons.Filled.Pool
        CardioSport.ROW -> Icons.Filled.Rowing
        CardioSport.OTHER -> Icons.Filled.FitnessCenter
    }

@Composable
private fun DistanceChart(weeks: List<CardioDistanceWeek>, sport: CardioSport, metric: Boolean) {
    val resources = LocalResources.current
    val color = AppMeaning.EnergyBurn
    val unit = CardioDistance.unit(sport, metric)
    val values = weeks.map { it.meters / unit.meters }
    val ticks = remember(values) { niceAxisTicks(0.0, values.max(), count = 5, coverBounds = true) }
    WeekChart(
        weeks, ticks, ::formatTick,
        title = stringResource(R.string.cardio_distance),
        valueText = { CardioText.distance(resources, weeks[it].meters, sport, metric) }
    ) { centre, slot, selected ->
        drawBars(values.map { it / ticks.last() }, centre, slot, color, selected)
    }
}

/** The line goes up for faster, so a pace is drawn upside down. */
@Composable
private fun RateChart(weeks: List<CardioDistanceWeek>, sport: CardioSport, metric: Boolean) {
    val resources = LocalResources.current
    val color = AppMeaning.EnergyBurn
    val rate = sport.rate
    val rates = weeks.map { it.rate(rate, metric) }
    val ticks = remember(rates) { cardioRateTicks(rate, rates.filterNotNull()) }
    WeekChart(
        weeks, ticks, tickText = { CardioDistance.rateText(rate, abs(it), resources.configuration.locales[0]) },
        title = stringResource(CardioText.rateName(rate)),
        valueText = { index -> rates[index]?.let { CardioText.rate(resources, rate, it, metric) } }
    ) { centre, _, selected ->
        val points = rates.mapIndexedNotNull { index, value ->
            value?.let {
                val height = if (rate == CardioRate.SPEED) it else -it
                index to Offset(centre(index), size.height - ((height - ticks.first()) / (ticks.last() - ticks.first())).toFloat() * size.height)
            }
        }
        val path = Path().apply {
            points.forEachIndexed { index, (_, point) -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
        }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val radius = (if (points.size > 26) 1.8 else 3.2).dp.toPx()
        points.forEach { (index, point) -> drawCircle(color, if (index == selected) radius * 1.6f else radius, point) }
    }
}

/**
 * Even steps around [rates], lowest on the chart first. A pace goes in steps that read well as
 * minutes and seconds, and is negative so that a smaller one ends up higher.
 */
internal fun cardioRateTicks(rate: CardioRate, rates: List<Double>): List<Double> {
    if (rate == CardioRate.SPEED) {
        val low = rates.min()
        val high = rates.max()
        val margin = maxOf((high - low) * 0.15, 0.5)
        return niceAxisTicks((low - margin).coerceAtLeast(0.0), high + margin, count = 5, coverBounds = true)
    }
    val low = rates.min()
    val high = rates.max()
    val margin = maxOf((high - low) * 0.15, 5.0)
    val from = (low - margin).coerceAtLeast(0.0)
    val to = high + margin
    val steps = listOf(5, 10, 15, 30, 60, 120, 300, 600, 1_200, 1_800, 3_600)
    val step = steps.firstOrNull { (to - from) / it <= 4 }?.toDouble() ?: (ceil((to - from) / 4 / 3_600) * 3_600)
    val first = floor(from / step).toLong()
    val last = ceil(to / step).toLong()
    return (last downTo first).map { -it * step }
}

/** One place per week on the shared plot. A tap or a sideways drag shows a week's value. */
@Composable
private fun WeekChart(
    weeks: List<CardioDistanceWeek>,
    ticks: List<Double>,
    tickText: (Double) -> String,
    title: String,
    valueText: (Int) -> String?,
    draw: DrawScope.(centre: (Int) -> Float, slot: Float, selected: Int?) -> Unit
) {
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val axisWidth = chartAxisWidth(44.dp)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val dateFormat = remember { mediumDateFormatter() }
    var selectedIndex by remember(weeks) { mutableStateOf<Int?>(null) }
    val selected = selectedIndex?.takeIf { it in weeks.indices && valueText(it) != null }
    val spoken = title + ". " + weeks.indices.filter { weeks[it].meters > 0 }
        .mapNotNull { index -> valueText(index)?.let { "${dateFormat.format(weeks[index].start)}: $it" } }
        .joinToString("; ")
    ProgressPlot(
        ticks, axisWidth, tickText,
        dates = { BarDateLabels(weeks.map { it.start }, Modifier.padding(end = axisWidth)) }
    ) {
        val plotWidth = with(density) { maxWidth.toPx() }
        val (startX, barWidth, gap) = calorieBarGeometry(plotWidth, weeks.size, with(density) { MaxBarWidth.toPx() })
        fun centre(index: Int) = startX + index * (barWidth + gap) + barWidth / 2f
        fun select(x: Float) {
            val index = calorieBarIndexAt(x, startX, barWidth, gap, weeks.size) ?: return
            if (index != selectedIndex) {
                selectedIndex = index
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = spoken }
                .pointerInput(weeks, plotWidth) {
                    detectTapGestures { offset ->
                        val index = calorieBarIndexAt(offset.x, startX, barWidth, gap, weeks.size)
                        if (index == null || index == selectedIndex) selectedIndex = null else select(offset.x)
                    }
                }
                .pointerInput(weeks, plotWidth) { scrubHorizontally(onMove = ::select, onEnd = { selectedIndex = null }) }
        ) {
            val span = ticks.last() - ticks.first()
            ticks.forEach { tick ->
                val y = size.height - ((tick - ticks.first()) / span).toFloat() * size.height
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            draw(::centre, barWidth + gap, selected)
            selected?.let { drawInspector(centre(it), y = null, surface = Color.Unspecified) }
        }
        selected?.let { index ->
            ProgressChartBubble(dateFormat.format(weeks[index].start), valueText(index).orEmpty(), centre(index))
        }
    }
}
