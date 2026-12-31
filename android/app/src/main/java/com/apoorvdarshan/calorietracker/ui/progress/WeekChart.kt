package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.LocalDate

/** One place per week on the shared plot, [weeks] being their first days. A tap or a sideways drag
 *  shows a week's value. TalkBack reads the weeks that [hasValue]. */
@Composable
internal fun WeekChart(
    weeks: List<LocalDate>,
    ticks: List<Double>,
    tickText: (Double) -> String,
    title: String,
    hasValue: (Int) -> Boolean,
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
    val spoken = title + ". " + weeks.indices.filter(hasValue)
        .mapNotNull { index -> valueText(index)?.let { "${dateFormat.format(weeks[index])}: $it" } }
        .joinToString("; ")
    ProgressPlot(
        ticks, axisWidth, tickText,
        dates = { BarDateLabels(weeks, Modifier.padding(end = axisWidth)) }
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
            ProgressChartBubble(dateFormat.format(weeks[index]), valueText(index).orEmpty(), centre(index))
        }
    }
}
