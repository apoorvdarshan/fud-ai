package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EggAlt
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private fun percentText(percent: Int): String =
    NumberFormat.getPercentInstance(Locale.getDefault()).format(percent / 100.0)

// -- 12: Building the plan --------------------------------------------------------------

/** Ticks off what the plan is made of. The last tick waits for the numbers, however long they
 *  take. The effect ends with the page, so it can't move onboarding along later. */
@Composable
internal fun BuildingPlanStep(ready: Boolean, onComplete: () -> Unit) {
    val items = listOf(
        R.string.settings_estimated_maintenance to Icons.Outlined.Speed,
        R.string.macro_calories to Icons.Outlined.LocalFireDepartment,
        R.string.macro_protein to Icons.Outlined.EggAlt,
        R.string.macro_carbs to Icons.Outlined.Grain,
        R.string.macro_fat to Icons.Outlined.WaterDrop
    )
    var finished by rememberSaveable { mutableIntStateOf(0) }
    val isReady by rememberUpdatedState(ready)
    val complete by rememberUpdatedState(onComplete)
    LaunchedEffect(Unit) {
        while (finished < items.size - 1) {
            delay(600)
            finished++
        }
        snapshotFlow { isReady }.first { it }
        delay(600)
        finished = items.size
        delay(600)
        complete()
    }

    OnboardingPage(
        title = stringResource(R.string.onboarding_building_setting_up),
        subtitle = stringResource(R.string.onboarding_building_finalizing)
    ) {
        ProgressRing(
            fraction = finished / items.size.toFloat(),
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 20.dp)
        )
        OnboardingCard(padding = 20.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items.forEachIndexed { index, (label, icon) ->
                    Row(
                        Modifier.semantics(mergeDescendants = true) { selected = index < finished },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(16.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        OnboardingCheckmark(checked = index < finished)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressRing(fraction: Float, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(fraction, tween(400), label = "plan_progress")
    val track = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f)
    val accent = AppColors.Calorie
    // Grows with the text inside it.
    val size = 168.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(12.dp.toPx(), cap = StrokeCap.Round)
            val topLeft = Offset(stroke.width / 2, stroke.width / 2)
            val arc = Size(this.size.width - stroke.width, this.size.height - stroke.width)
            drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arc, style = stroke)
            if (shown > 0f) {
                drawArc(accent, -90f, 360f * shown, useCenter = false, topLeft = topLeft, size = arc, style = stroke)
            }
        }
        Text(percentText((shown * 100).toInt()), fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold)
    }
}

// -- 13: Plan ---------------------------------------------------------------------------

private enum class PlanField(
    @get:StringRes val labelRes: Int,
    @get:StringRes val unitRes: Int,
    val rows: IntProgression,
    val value: (PlanValues) -> Int,
    val change: PlanValues.(Int) -> PlanValues
) {
    CALORIES(R.string.macro_calories, R.string.unit_kcal, 800..5_000 step 10, { it.calories }, { withCalories(it) }),
    PROTEIN(R.string.macro_protein, R.string.unit_g, 20..300, { it.protein }, { withProtein(it) }),
    CARBS(R.string.macro_carbs, R.string.unit_g, 0..500, { it.carbs }, { withCarbs(it) }),
    FAT(R.string.macro_fat, R.string.unit_g, 10..200, { it.fat }, { withFat(it) })
}

@Composable
internal fun PlanReadyStep(
    state: OnboardingState,
    onChange: ((PlanValues) -> PlanValues) -> Unit,
    onReset: () -> Unit,
    onShowMethods: () -> Unit,
    onFinish: () -> Unit
) {
    val plan = state.plan ?: return
    var editing by rememberSaveable { mutableStateOf<PlanField?>(null) }
    val haptics = LocalHapticFeedback.current
    val toggle = { field: PlanField ->
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        editing = if (editing == field) null else field
    }

    OnboardingPage(
        title = stringResource(R.string.onboarding_plan_title),
        subtitle = stringResource(R.string.onboarding_plan_subtitle),
        footer = {
            OnboardingFooter(text = stringResource(R.string.action_get_started), onClick = onFinish) {
                if (state.planEdited) {
                    OnboardingQuietButton(stringResource(R.string.action_reset), onClick = { editing = null; onReset() })
                }
            }
        }
    ) {
        OnboardingCard(selected = editing == PlanField.CALORIES, padding = 0.dp) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { toggle(PlanField.CALORIES) }
                    .testTag("onboarding.plan.calories")
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    plan.calories.formattedWholeNumber(),
                    fontSize = 56.sp,
                    lineHeight = 64.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.Calorie,
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.onboarding_plan_daily_calories),
                        style = MaterialTheme.typography.bodyLarge,
                        color = secondaryColor()
                    )
                    Spacer(Modifier.width(6.dp))
                    EditMark()
                }
            }
            ValueEditor(PlanField.CALORIES.takeIf { it == editing }, plan, onChange, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        }

        MacroCards(plan = plan, editing = editing, onClick = toggle)
        AnimatedVisibility(
            visible = editing != null && editing != PlanField.CALORIES,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            OnboardingCard { ValueEditor(editing.takeIf { it != PlanField.CALORIES }, plan, onChange) }
        }

        BreakdownCard(state)
        if (plan.calories < OnboardingRules.LOWEST_ADVISED_CALORIES) {
            OnboardingNotice(
                title = stringResource(R.string.onboarding_plan_doctor_title),
                text = stringResource(R.string.onboarding_plan_doctor_message)
            )
        }

        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp)) {
            // Adaptive Goals is on by default for new installs, so say so up front.
            Text(
                stringResource(R.string.onboarding_plan_adaptive_note),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryColor()
            )
            Row(
                Modifier
                    .clickable(role = Role.Button, onClick = onShowMethods)
                    .testTag("onboarding.plan.methods")
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.health_insights_how_calculated),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie
                )
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = AppColors.Calorie,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun EditMark() {
    Icon(
        Icons.Outlined.Edit,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f),
        modifier = Modifier.size(14.dp)
    )
}

@Composable
private fun MacroCards(plan: PlanValues, editing: PlanField?, onClick: (PlanField) -> Unit) {
    val (protein, carbs, fat) = plan.shares
    val cards: @Composable (Modifier) -> Unit = { modifier ->
        MacroCard(PlanField.PROTEIN, plan, protein, editing, onClick, modifier)
        MacroCard(PlanField.CARBS, plan, carbs, editing, onClick, modifier)
        MacroCard(PlanField.FAT, plan, fat, editing, onClick, modifier)
    }
    // Three columns get too narrow for the names at the largest text sizes.
    if (LocalDensity.current.fontScale > 1.4f) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { cards(Modifier) }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            cards(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun MacroCard(
    field: PlanField,
    plan: PlanValues,
    share: Int,
    editing: PlanField?,
    onClick: (PlanField) -> Unit,
    modifier: Modifier
) {
    OnboardingCard(
        modifier = modifier.testTag("onboarding.plan.${field.name.lowercase(Locale.ROOT)}"),
        selected = field == editing,
        padding = 12.dp,
        interaction = Modifier.clickable(role = Role.Button) { onClick(field) }
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                stringResource(field.labelRes),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryColor(),
                textAlign = TextAlign.Center
            )
            Text(
                "${field.value(plan).formattedWholeNumber()} ${stringResource(field.unitRes)}",
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(percentText(share), fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie)
                Spacer(Modifier.width(5.dp))
                EditMark()
            }
        }
    }
}

/** The wheel of [field], in place under its value. */
@Composable
private fun ValueEditor(
    field: PlanField?,
    plan: PlanValues,
    onChange: ((PlanValues) -> PlanValues) -> Unit,
    modifier: Modifier = Modifier
) {
    // Keeps the last wheel while it folds away.
    var last by remember { mutableStateOf(field) }
    if (field != null) last = field
    AnimatedVisibility(
        visible = field != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        last?.let { shown ->
            key(shown) {
                val value = shown.value(plan)
                // Always with the current value among them, and the same rows while it's open.
                val rows = remember { (shown.rows + value).distinct().sorted() }
                Column(modifier) {
                    OnboardingValueWheel(
                        rows = rows,
                        selected = value,
                        unit = stringResource(shown.unitRes),
                        onChange = { picked -> onChange { shown.change(it, picked) } }
                    )
                }
            }
        }
    }
}

/** How the calories add up. Maintaining has no change, target or date. */
@Composable
private fun BreakdownCard(state: OnboardingState) {
    val metric = state.weightMetric
    val maintenance = state.calculatedPlan?.maintenance ?: state.buildProfile().tdee.toInt()
    OnboardingCard {
        // kcal, like the calories above.
        OnboardingValueRow(
            stringResource(R.string.settings_estimated_maintenance),
            stringResource(EnergyUnit.KCAL.valueFormatRes, maintenance)
        )
        if (state.goal != WeightGoal.MAINTAIN) {
            val weekly = if (state.goal == WeightGoal.LOSE) -state.weeklyChangeKg else state.weeklyChangeKg
            OnboardingCardDivider()
            OnboardingValueRow(stringResource(R.string.settings_weekly_change), weightChangeText(weekly, metric, maxDecimals = 2))
            OnboardingCardDivider()
            OnboardingValueRow(stringResource(R.string.settings_goal_weight), weightText(state.shownGoalWeightKg, metric))
            OnboardingCardDivider()
            OnboardingValueRow(stringResource(R.string.label_date), goalDateText(state.daysToGoal))
        }
    }
}
