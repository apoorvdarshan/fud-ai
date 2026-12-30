package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.SouthEast
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.services.CalorieBalanceDirection
import com.apoorvdarshan.calorietracker.services.WeightPrediction
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.rememberLaunchFill
import com.apoorvdarshan.calorietracker.ui.progress.WeightForecastFormat
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber

// ── Calorie hero ─────────────────────────────────────────────────────

@Composable
internal fun CalorieHero(
    current: Int,
    goal: Int,
    energy: HomeEnergySummary,
    steps: Int?,
    /** Where weight is heading. Opens Progress. */
    forecast: HomeForecast? = null,
    onForecastTap: () -> Unit = {},
    /** Opens the sums behind the dial. Null on a planned day, which has none. */
    explain: HomeExplain? = null
) {
    val energyUnit = LocalEnergyUnit.current
    val burn = when {
        energy.burned != null -> stringResource(R.string.home_burned, energyUnit.number(energy.burned))
        energy.activeBurn != null ->
            "${stringResource(R.string.weekly_recap_active_burn)}: ${energyUnit.number(energy.activeBurn)}"
        else -> null
    }
    val stepLabel = steps?.let { pluralStringResource(R.plurals.home_daily_steps, it, it.formattedWholeNumber()) }
    val estimates = buildList<HomeEstimate> {
        energy.maintenance?.let {
            add(HomeEstimate(energyUnit.number(it), stringResource(R.string.home_maintenance)))
        }
        energy.balance?.let { balance ->
            val label = when (balance.direction) {
                CalorieBalanceDirection.DEFICIT -> R.string.home_deficit
                CalorieBalanceDirection.SURPLUS -> R.string.home_surplus
                CalorieBalanceDirection.BALANCED -> R.string.home_balanced
            }
            add(HomeEstimate(energyUnit.number(balance.differenceCalories), stringResource(label), balance.direction))
        }
    }
    val hasActivity = burn != null || stepLabel != null
    // Kept here, above the two layouts below, so switching between them never refills the dial.
    val ratio = if (goal > 0) (current.toFloat() / goal).coerceIn(0f, 1f) else 0f
    val fill = rememberLaunchFill(ratio)
    val dialFill = { fill.value }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val style = LocalTextStyle.current.copy(
            fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium
        )
        // Measure the actual translated labels before placing the four rows beside the dial.
        val available = with(density) { (maxWidth - DialWidth - 10.dp - 20.dp).roundToPx() }
        fun fits(text: String, weight: FontWeight = FontWeight.Medium) =
            measurer.measure(text, style.copy(fontWeight = weight), softWrap = false).size.width <= available
        val sideBySide = (estimates.isNotEmpty() || hasActivity || forecast != null) &&
            listOfNotNull(burn, stepLabel, forecast?.text).all(::fits) &&
            estimates.all { fits(it.value, FontWeight.Bold) && fits(it.label) }
        ProvideTextStyle(style) {
            if (sideBySide) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CalorieDial(current, goal, dialFill, explain)
                    val gap = if (density.fontScale > 1.15f) 4.dp else 8.dp
                    Column(Modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(gap)) {
                        estimates.forEach { EnergyValue(it, wrap = !fits(it.text, FontWeight.Bold)) }
                        if (estimates.isNotEmpty() && hasActivity) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
                        }
                        HomeActivitySummary(burn, stepLabel)
                        if (forecast != null) {
                            if (estimates.isNotEmpty() || hasActivity) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
                            }
                            ForecastValue(forecast, onForecastTap)
                        }
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CalorieDial(current, goal, dialFill, explain)
                    if (estimates.isNotEmpty()) SummaryRow { estimates.forEach { EnergyValue(it) } }
                    if (hasActivity) SummaryRow { HomeActivitySummary(burn, stepLabel) }
                    if (forecast != null) ForecastValue(forecast, onForecastTap)
                }
            }
        }
    }
}

private val DialWidth = 188.dp

@Composable
private fun CalorieDial(current: Int, goal: Int, fill: () -> Float, explain: HomeExplain?) {
    val energyUnit = LocalEnergyUnit.current
    val shownCurrent = energyUnit.displayValue(current)
    val shownGoal = energyUnit.displayValue(goal)
    val formattedCurrent = shownCurrent.formattedWholeNumber()
    val statusText = when {
        goal <= 0 -> stringResource(R.string.home_macro_no_goal)
        current < goal -> stringResource(
            energyUnit.pick(R.string.home_kcal_left_format, R.string.home_kj_left_format),
            (shownGoal - shownCurrent).formattedWholeNumber()
        )
        current > goal -> stringResource(R.string.home_macro_over_format, (shownCurrent - shownGoal).formattedWholeNumber())
        else -> stringResource(R.string.home_macro_goal_reached)
    }
    val fillColor = AppColors.Calorie
    val textColor = MaterialTheme.colorScheme.onSurface
    val trackColor = textColor.copy(alpha = 0.1f)

    Box(
        modifier = Modifier.width(DialWidth).then(
            // The mark below is what TalkBack finds; the dial's own numbers stay readable.
            if (explain == null) Modifier else Modifier.pointerInput(explain) { detectTapGestures { explain.open() } }
        ),
        contentAlignment = Alignment.TopCenter
    ) {
        if (explain != null) {
            Icon(
                Icons.Outlined.Info, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("home.calorieBreakdown")
                    .size(16.dp)
                    .semantics {
                        contentDescription = explain.title
                        role = Role.Button
                        onClick { explain.open(); true }
                    }
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f)
        ) {
            val stroke = 11.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.width - stroke)
            val topLeft = Offset(inset, inset)
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.5.dp.toPx(), 5.dp.toPx()), 0f)
            drawArc(
                color = trackColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt, pathEffect = dash)
            )
            drawArc(
                color = fillColor,
                startAngle = 180f,
                sweepAngle = 180f * fill(),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt, pathEffect = dash)
            )
        }

        // Centered readout, sitting inside the dome
        Column(
            modifier = Modifier.padding(top = 21.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // The dome's numbers carry no unit, so its heading names the unit in use.
            Text(
                stringResource(
                    if (energyUnit == EnergyUnit.KJ) R.string.home_kilojoules else R.string.widget_calories
                ).uppercase(LocalConfiguration.current.locales[0]),
                modifier = Modifier.widthIn(max = 82.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(6.sp, 12.sp, 0.5.sp),
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                formattedCurrent,
                modifier = Modifier.widthIn(max = 148.dp),
                autoSize = TextAutoSize.StepBased(18.sp, 42.sp, 1.sp),
                style = TextStyle(
                    color = fillColor,
                    fontSize = 42.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            val goalLabel = stringResource(R.string.progress_stat_goal)
            Text(
                text = buildAnnotatedString {
                    if (goal > 0 && current != goal) {
                        append("$goalLabel ${shownGoal.formattedWholeNumber()}")
                        append(if (LocalDensity.current.fontScale > 1.15f) " · " else "  ·  ")
                    }
                    withStyle(SpanStyle(color = textColor, fontWeight = FontWeight.Bold)) { append(statusText) }
                },
                modifier = Modifier.widthIn(max = 164.dp),
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** What a tap on the dial opens, and what TalkBack calls it. */
internal class HomeExplain(val title: String, val open: () -> Unit)

private data class HomeEstimate(val value: String, val label: String, val direction: CalorieBalanceDirection? = null) {
    val text = "$value $label"
}

@Composable
private fun HomeActivitySummary(burn: String?, steps: String?) {
    if (burn != null) ActivityValue(Icons.Filled.LocalFireDepartment, burn)
    if (steps != null) ActivityValue(Icons.AutoMirrored.Outlined.DirectionsWalk, steps)
}

@Composable
private fun SummaryRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

@Composable
private fun EnergyValue(estimate: HomeEstimate, wrap: Boolean = false) {
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = if (wrap) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        when (estimate.direction) {
            CalorieBalanceDirection.DEFICIT -> Icon(Icons.Filled.SouthEast, null, Modifier.size(16.dp), tint = AppColors.Calorie)
            CalorieBalanceDirection.SURPLUS -> Icon(Icons.Filled.NorthEast, null, Modifier.size(16.dp), tint = AppColors.Calorie)
            else -> Text(
                if (estimate.direction == null) "≈" else "=",
                Modifier.width(16.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = AppColors.Calorie, textAlign = TextAlign.Center
            )
        }
        val valueStyle = SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
        Text(
            buildAnnotatedString {
                withStyle(valueStyle) { append(estimate.value) }
                append(if (wrap) "\n" else " ")
                append(estimate.label)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** The forecast line: "80 kg · Jan 3", or "Holding steady". [warning]: where recent eating leads,
 *  when that is not what the goal is for. */
internal data class HomeForecast(val text: String, val description: String, val warning: Boolean)

@Composable
internal fun homeForecast(forecast: WeightPrediction.Forecast, format: WeightForecastFormat): HomeForecast =
    when (val line = forecast.homeLine) {
        is WeightPrediction.HomeLine.Plan -> {
            val (weight, date) = format.weight(line.kg) to format.date(line.days)
            HomeForecast("$weight · $date", stringResource(R.string.weight_forecast_home_a11y, weight, date), false)
        }
        is WeightPrediction.HomeLine.Habit -> {
            val (weight, date) = format.weight(line.kg) to format.date(line.days)
            HomeForecast("$weight · $date", stringResource(R.string.weight_forecast_habit_next, weight, date), forecast.habit.worse)
        }
        WeightPrediction.HomeLine.Steady -> {
            val steady = stringResource(R.string.weight_forecast_steady)
            HomeForecast(steady, "${stringResource(R.string.weight_forecast_title)}, $steady", false)
        }
    }

/** Where weight is heading, tapping through to Progress. */
@Composable
private fun ForecastValue(forecast: HomeForecast, onClick: () -> Unit) {
    Row(
        Modifier
            .testTag("home.weightForecast")
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = forecast.description
                role = Role.Button
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(Icons.Filled.MonitorWeight, contentDescription = null, tint = if (forecast.warning) AppMeaning.Warning else AppMeaning.Body, modifier = Modifier.size(16.dp))
        Text(forecast.text, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun ActivityValue(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, tint = AppMeaning.EnergyBurn, modifier = Modifier.size(16.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
