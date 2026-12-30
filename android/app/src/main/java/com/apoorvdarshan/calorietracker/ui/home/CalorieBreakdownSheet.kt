package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.debug.SampleDataSeeder
import com.apoorvdarshan.calorietracker.services.CalorieBreakdown
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber
import kotlin.math.abs
import kotlin.math.roundToInt

private const val HEALTH_CONNECT = "Health Connect"

@Composable
internal fun calorieBreakdownTitle(isToday: Boolean): String =
    stringResource(if (isToday) R.string.calorie_breakdown_title_today else R.string.calorie_breakdown_title_day)

/** Opened from Home's calorie dial: the sums behind the numbers there, each with its source (#880). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalorieBreakdownSheet(container: AppContainer, ui: HomeUiState, isToday: Boolean, onDismiss: () -> Unit) {
    val profile = ui.profile ?: return
    val adaptive by container.prefs.adaptiveGoalsEnabled.collectAsState(initial = false)
    val energyBurn by container.prefs.healthEnergyGoalsEnabled.collectAsState(initial = false)
    val workouts by remember(ui.date) { container.workoutRepository.caloriesBurned(ui.date) }.collectAsState(initial = null)
    val energy = ui.healthEnergy?.takeIf { it.first == ui.date }?.second
        ?: if (BuildConfig.DEBUG) SampleDataSeeder.homeActivity(ui.date, ui.todayEntries)?.energy else null
    val maintenance = ui.maintenance?.takeIf { it.date == ui.date }
    val breakdown = CalorieBreakdown.of(
        CalorieBreakdown.Input(
            goal = profile.effectiveCalories,
            isSaved = profile.customCalories != null,
            planMaintenance = profile.planMaintenance,
            planFromLogs = profile.planMaintenanceFromLogs,
            profileMaintenance = profile.maintenanceBreakdown.maintenanceCalories,
            dailyChange = profile.calorieAdjustment,
            currentMaintenance = ui.maintenance?.current ?: 0,
            dayMaintenance = maintenance?.calories ?: 0,
            eaten = ui.caloriesToday,
            activeEnergy = energy?.activeCalories,
            totalEnergy = energy?.totalCalories,
            bmr = profile.bmr.roundToInt(),
            loggedWorkouts = workouts,
            deficitSource = ui.homeDeficitSource,
            adaptiveGoals = adaptive,
            energyBurnGoals = energyBurn
        ),
        LocalEnergyUnit.current
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .testTag("calorieBreakdown")
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppLayout.SideMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
        ) {
            Text(
                calorieBreakdownTitle(isToday),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            GoalCard(breakdown, isToday)
            DayCard(breakdown, isToday)
            HomeCard(breakdown, isToday, isMaintenanceSaved = maintenance?.isSaved == true)
            Note(stringResource(R.string.calorie_breakdown_estimates))
        }
    }
}

// ── Cards ────────────────────────────────────────────────────────────

@Composable
private fun GoalCard(breakdown: CalorieBreakdown, isToday: Boolean) {
    Card(stringResource(R.string.calorie_breakdown_goal_title)) {
        Line(
            stringResource(R.string.home_maintenance), breakdown.maintenance.formattedWholeNumber(),
            sourceText(breakdown.maintenanceSource)
        )
        breakdown.lines.forEach { Line(stepTitle(it), signed(it.amount), stepSource(it.step)) }
        Total(stringResource(R.string.progress_stat_goal), breakdown.goal)
        if (!isToday) Note(stringResource(R.string.calorie_breakdown_old_goal))
        Note(stringResource(R.string.calorie_breakdown_includes_activity))
        when (breakdown.energyBurn) {
            CalorieBreakdown.EnergyBurn.OFF -> Unit
            CalorieBreakdown.EnergyBurn.UNTIL_LOGS ->
                Note(stringResource(R.string.calorie_breakdown_energy_burn_until_logs, HEALTH_CONNECT))
            CalorieBreakdown.EnergyBurn.REPLACED_BY_LOGS -> Note(stringResource(R.string.calorie_breakdown_energy_burn_logs))
        }
        if (breakdown.updatesWeekly) {
            Note(stringResource(R.string.calorie_breakdown_weekly, stringResource(R.string.settings_adaptive_goals)))
        }
    }
}

@Composable
private fun DayCard(breakdown: CalorieBreakdown, isToday: Boolean) {
    Card(stringResource(if (isToday) R.string.calorie_breakdown_today else R.string.calorie_breakdown_that_day)) {
        val left = breakdown.left
        if (left != null) {
            Line(stringResource(R.string.progress_stat_goal), breakdown.goal.formattedWholeNumber())
            Eaten(breakdown)
            Total(
                stringResource(if (left < 0) R.string.calorie_breakdown_over else R.string.calorie_breakdown_left),
                abs(left)
            )
        } else {
            Line(stringResource(R.string.calorie_breakdown_eaten), breakdown.eaten.formattedWholeNumber())
        }
        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
        val burned = breakdown.burned
        if (burned != null) {
            BurnedLines(breakdown, burned)
        } else {
            breakdown.loggedWorkouts?.let {
                Line(
                    stringResource(R.string.calorie_breakdown_workouts), it.formattedWholeNumber(),
                    stringResource(R.string.calorie_breakdown_source_workouts)
                )
            }
            Note(stringResource(R.string.calorie_breakdown_not_measured))
        }
    }
}

@Composable
private fun BurnedLines(breakdown: CalorieBreakdown, burned: CalorieBreakdown.Burned) {
    val measured = stringResource(R.string.calorie_breakdown_source_measured, HEALTH_CONNECT)
    burned.resting?.let {
        Line(
            stringResource(R.string.calorie_breakdown_resting), it.formattedWholeNumber(),
            if (burned.restingFromProfile) stringResource(R.string.calorie_breakdown_source_resting_profile) else measured
        )
    }
    burned.active?.let {
        val amount = if (burned.resting != null) signed(it) else it.formattedWholeNumber()
        Line(stringResource(R.string.calorie_breakdown_active), amount, measured)
    }
    burned.total?.let {
        val title = stringResource(R.string.calorie_breakdown_burned)
        if (burned.active == null) Line(title, it.formattedWholeNumber(), measured) else Total(title, it)
    }
    burned.difference?.let {
        Eaten(breakdown)
        Balance(it)
    }
}

@Composable
private fun HomeCard(breakdown: CalorieBreakdown, isToday: Boolean, isMaintenanceSaved: Boolean) {
    val maintenance = breakdown.homeMaintenance ?: return
    val difference = breakdown.homeDifference ?: return
    Card(stringResource(R.string.home_deficit_title)) {
        val source = when {
            !isToday && isMaintenanceSaved -> stringResource(R.string.calorie_breakdown_source_saved)
            isToday && breakdown.maintenanceSource != CalorieBreakdown.Source.PROFILE -> sourceText(breakdown.maintenanceSource)
            else -> sourceText(CalorieBreakdown.Source.CURRENT)
        }
        Line(stringResource(R.string.home_maintenance), maintenance.formattedWholeNumber(), source)
        Eaten(breakdown)
        Balance(difference)
        Note(stringResource(R.string.calorie_breakdown_home_note))
    }
}

// ── Words ────────────────────────────────────────────────────────────

@Composable
private fun sourceText(source: CalorieBreakdown.Source): String = stringResource(
    when (source) {
        CalorieBreakdown.Source.LOGS -> R.string.settings_maintenance_from_logs
        CalorieBreakdown.Source.STARTING -> R.string.settings_maintenance_starting
        CalorieBreakdown.Source.PLAN -> R.string.calorie_breakdown_source_plan
        CalorieBreakdown.Source.PROFILE -> R.string.calorie_breakdown_source_profile
        CalorieBreakdown.Source.CURRENT -> R.string.calorie_breakdown_source_current
    }
)

@Composable
private fun stepTitle(line: CalorieBreakdown.Line): String = stringResource(
    when (line.step) {
        CalorieBreakdown.Step.CHANGE ->
            if (line.amount < 0) R.string.calorie_breakdown_lose else R.string.calorie_breakdown_gain
        CalorieBreakdown.Step.MINIMUM, CalorieBreakdown.Step.MAXIMUM -> R.string.calorie_breakdown_limit
        CalorieBreakdown.Step.ROUNDING -> R.string.calorie_breakdown_rounding
        CalorieBreakdown.Step.OWN -> R.string.calorie_breakdown_own
    }
)

@Composable
private fun stepSource(step: CalorieBreakdown.Step): String? {
    val unit = LocalEnergyUnit.current
    return when (step) {
        CalorieBreakdown.Step.CHANGE -> stringResource(R.string.calorie_breakdown_source_pace)
        CalorieBreakdown.Step.MINIMUM -> stringResource(
            R.string.calorie_breakdown_source_minimum,
            stringResource(unit.valueFormatRes, unit.displayValue(CalorieBreakdown.MIN_GOAL))
        )
        CalorieBreakdown.Step.MAXIMUM -> stringResource(
            R.string.calorie_breakdown_source_maximum,
            stringResource(unit.valueFormatRes, unit.displayValue(CalorieBreakdown.MAX_GOAL))
        )
        CalorieBreakdown.Step.ROUNDING -> null
        CalorieBreakdown.Step.OWN -> stringResource(R.string.calorie_breakdown_source_own)
    }
}

// ── Lines ────────────────────────────────────────────────────────────

/** Kept together, so the sign stays in front in right-to-left languages. */
private fun signed(amount: Int): String =
    "\u2066${if (amount < 0) "−" else "+"}\u202F${abs(amount).formattedWholeNumber()}\u2069"

@Composable
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    AppCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppCardHeader(title)
        content()
    }
}

@Composable
private fun Eaten(breakdown: CalorieBreakdown) = Line(
    stringResource(R.string.calorie_breakdown_eaten),
    // Nothing eaten is still taken off: "− 0".
    if (breakdown.eaten == 0) "\u2066−\u202F${0.formattedWholeNumber()}\u2069" else signed(-breakdown.eaten)
)

@Composable
private fun Balance(difference: Int) = Total(
    stringResource(
        when {
            difference > 0 -> R.string.home_deficit
            difference < 0 -> R.string.home_surplus
            else -> R.string.home_balanced
        }
    ),
    abs(difference)
)

@Composable
private fun Total(title: String, amount: Int) =
    Line(title, "= ${stringResource(LocalEnergyUnit.current.valueFormatRes, amount)}", isTotal = true)

@Composable
private fun Line(title: String, value: String, source: String? = null, isTotal: Boolean = false) {
    val weight = if (isTotal) FontWeight.Bold else FontWeight.Medium
    val words = @Composable { modifier: Modifier ->
        Column(modifier) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = weight)
            if (source != null) {
                Text(
                    source, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    val amount = @Composable {
        Text(
            value, style = MaterialTheme.typography.bodyLarge, fontWeight = weight,
            color = if (isTotal) AppColors.Calorie else MaterialTheme.colorScheme.onSurface
        )
    }
    val readTogether = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    if (stacksForLargeText) {
        Column(readTogether) { words(Modifier); amount() }
    } else {
        Row(readTogether, horizontalArrangement = Arrangement.spacedBy(12.dp)) { words(Modifier.weight(1f)); amount() }
    }
}

@Composable
private fun Note(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
)
