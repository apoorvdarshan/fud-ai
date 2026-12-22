package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Man
import androidx.compose.material.icons.outlined.SportsKabaddi
import androidx.compose.material.icons.outlined.Woman
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import com.apoorvdarshan.calorietracker.ui.components.UnitToggle
import com.apoorvdarshan.calorietracker.ui.settings.SettingHelpButton
import java.time.LocalDate
import java.time.Period

/** The Continue most pages end with. */
@Composable
private fun ContinueFooter(onContinue: () -> Unit, enabled: Boolean = true) {
    OnboardingFooter(text = stringResource(R.string.action_continue), onClick = onContinue, enabled = enabled)
}

/** Nothing is chosen at first: a wrong default would give a wrong calorie goal. */
@Composable
internal fun GenderStep(selected: Gender?, onSelect: (Gender) -> Unit, onContinue: () -> Unit) {
    OnboardingPage(
        title = stringResource(R.string.onboarding_gender_title),
        subtitle = stringResource(R.string.onboarding_gender_subtitle),
        footer = { ContinueFooter(onContinue, enabled = selected != null) }
    ) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(OnboardingLayout.Spacing)
        ) {
            for (gender in Gender.choices) {
                OnboardingTile(
                    icon = when (gender) {
                        Gender.MALE -> Icons.Outlined.Man
                        Gender.FEMALE -> Icons.Outlined.Woman
                        Gender.OTHER -> Icons.Outlined.Accessibility
                    },
                    title = stringResource(gender.displayNameRes),
                    selected = gender == selected,
                    onClick = { onSelect(gender) },
                    modifier = Modifier.weight(1f),
                    iconSize = 64.dp,
                    minHeight = 152.dp
                )
            }
        }
    }
}

@Composable
internal fun BirthdayStep(current: LocalDate, onChange: (LocalDate) -> Unit, onContinue: () -> Unit) {
    val today = remember { LocalDate.now() }
    OnboardingPage(
        title = stringResource(R.string.onboarding_birthday_title),
        subtitle = stringResource(R.string.onboarding_birthday_subtitle),
        footer = { ContinueFooter(onContinue) }
    ) {
        OnboardingLabeledCard(stringResource(R.string.settings_birthday)) {
            OnboardingDateWheel(selected = current, latest = OnboardingRules.latestBirthday(today), onSelect = onChange)
            OnboardingCardDivider()
            Text(
                stringResource(R.string.health_insights_your_age, Period.between(current, today).years),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun OnboardingCardDivider() {
    HorizontalDivider(
        Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f)
    )
}

@Composable
internal fun HeightWeightStep(
    cm: Int,
    kg: Double,
    heightMetric: Boolean,
    weightMetric: Boolean,
    onHeightChange: (Int) -> Unit,
    onWeightChange: (Double) -> Unit,
    onToggle: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    OnboardingPage(
        title = stringResource(R.string.onboarding_height_weight_title),
        subtitle = stringResource(R.string.onboarding_height_weight_subtitle),
        footer = { ContinueFooter(onContinue) }
    ) {
        // Each card reads its own unit setting, so ft/in with kg stays possible. The switch
        // shows Metric only when both are, and writes both.
        UnitToggle(
            leftLabel = stringResource(R.string.onboarding_imperial),
            rightLabel = stringResource(R.string.onboarding_metric),
            isLeft = !(heightMetric && weightMetric),
            onSelect = { imperial -> onToggle(!imperial) },
            modifier = Modifier.fillMaxWidth()
        )
        OnboardingLabeledCard(stringResource(R.string.onboarding_height)) {
            OnboardingHeightWheel(
                cm = cm,
                metric = heightMetric,
                cmUnit = stringResource(R.string.unit_cm),
                feetUnit = stringResource(R.string.unit_ft),
                inchUnit = stringResource(R.string.unit_in),
                onChange = onHeightChange
            )
        }
        OnboardingLabeledCard(stringResource(R.string.onboarding_weight)) {
            OnboardingWeightWheel(
                kg = kg,
                metric = weightMetric,
                unit = stringResource(if (weightMetric) R.string.unit_kg else R.string.unit_lbs),
                onChange = onWeightChange
            )
        }
    }
}

@Composable
internal fun BodyFatStep(
    bodyFat: Double?,
    goalBodyFat: Double?,
    onChange: (Double?) -> Unit,
    onGoalChange: (Double?) -> Unit,
    onContinue: () -> Unit
) {
    OnboardingPage(
        title = stringResource(R.string.onboarding_body_fat_title),
        subtitle = stringResource(R.string.onboarding_body_fat_subtitle),
        footer = { ContinueFooter(onContinue) }
    ) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(OnboardingLayout.Spacing)
        ) {
            OnboardingTile(
                icon = Icons.Filled.Check,
                title = stringResource(R.string.onboarding_yes),
                selected = bodyFat != null,
                onClick = { if (bodyFat == null) onChange(0.20) },
                modifier = Modifier.weight(1f),
                minHeight = 76.dp
            )
            OnboardingTile(
                icon = Icons.Filled.Close,
                title = stringResource(R.string.onboarding_no),
                selected = bodyFat == null,
                onClick = { if (bodyFat != null) onChange(null) },
                modifier = Modifier.weight(1f),
                minHeight = 76.dp
            )
        }
        if (bodyFat != null) {
            OnboardingLabeledCard(stringResource(R.string.progress_stat_current)) {
                OnboardingBodyFatWheel(fraction = bodyFat, onChange = onChange)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.onboarding_body_fat_ranges),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = secondaryColor(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            GoalBodyFatCard(bodyFat = bodyFat, goal = goalBodyFat, onChange = onGoalChange)
        } else {
            OnboardingCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Calculate, contentDescription = null, tint = secondaryColor(), modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(
                        stringResource(R.string.onboarding_body_fat_no_worries).onOneLine(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryColor()
                    )
                }
            }
        }
    }
}

/** The optional goal. It only draws a line in Progress and never changes the calorie math. */
@Composable
private fun GoalBodyFatCard(bodyFat: Double, goal: Double?, onChange: (Double?) -> Unit) {
    // Starts at the current value, so there is little to scroll.
    val toggle = { on: Boolean -> onChange(if (on) bodyFat else null) }
    OnboardingCard {
        SwitchRow(checked = goal != null, onCheckedChange = toggle) {
            OnboardingCardLabel(stringResource(R.string.onboarding_goal_optional), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        if (goal != null) {
            OnboardingBodyFatWheel(fraction = goal, onChange = onChange)
        } else {
            Text(
                stringResource(R.string.onboarding_goal_set_later),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryColor()
            )
        }
    }
}

/** A label and the app's switch; the whole row is one touch target. */
@Composable
private fun SwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    label: @Composable RowScope.() -> Unit
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch) { on ->
                haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(on)
            }
            .padding(contentPadding)
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        label()
        Spacer(Modifier.width(12.dp))
        GlassSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun ActivityStep(
    selected: ActivityLevel,
    trainsOutsideApp: Boolean,
    onSelect: (ActivityLevel) -> Unit,
    onTrainsOutsideAppChange: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    // The largest text and low windows need the height for the list, so the switch then scrolls with it.
    val pinsSwitch = LocalDensity.current.fontScale <= 1.5f && LocalConfiguration.current.screenHeightDp >= 600
    val switchCard: @Composable () -> Unit = {
        OutsideWorkoutsCard(checked = trainsOutsideApp, onCheckedChange = onTrainsOutsideAppChange)
    }
    OnboardingPage(
        title = stringResource(R.string.onboarding_activity_title),
        subtitle = stringResource(R.string.onboarding_activity_subtitle),
        footer = {
            OnboardingFooter(
                text = stringResource(R.string.action_continue),
                onClick = onContinue,
                accessory = switchCard.takeIf { pinsSwitch }
            )
        }
    ) {
        for (level in ActivityLevel.entries) {
            // "What it means\nSteps a day"
            val lines = stringResource(level.subtitleRes).split('\n', limit = 2)
            OnboardingChoiceCard(
                icon = activityIcon(level),
                title = stringResource(level.displayNameRes),
                selected = level == selected,
                onClick = { onSelect(level) },
                detail = lines.first(),
                selectedDetail = lines.getOrNull(1),
                compact = true
            )
        }
        if (!pinsSwitch) switchCard()
    }
}

/** The row from Settings, with its explanation behind the "i", so the list keeps its height. */
@Composable
private fun OutsideWorkoutsCard(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val title = stringResource(R.string.settings_trains_outside_app)
    OnboardingCard(padding = 0.dp) {
        SwitchRow(
            checked,
            onCheckedChange,
            Modifier.testTag("onboarding.trainsOutsideApp"),
            PaddingValues(horizontal = OnboardingLayout.CardPadding, vertical = 8.dp)
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                SettingHelpButton(title, stringResource(R.string.settings_help_trains_outside_app))
            }
        }
    }
}

private fun activityIcon(level: ActivityLevel): ImageVector = when (level) {
    ActivityLevel.SEDENTARY -> Icons.Outlined.Chair
    ActivityLevel.LIGHT -> Icons.AutoMirrored.Outlined.DirectionsWalk
    ActivityLevel.MODERATE -> Icons.AutoMirrored.Outlined.DirectionsRun
    ActivityLevel.ACTIVE -> Icons.Outlined.LocalFireDepartment
    ActivityLevel.VERY_ACTIVE -> Icons.Outlined.FitnessCenter
    ActivityLevel.EXTRA_ACTIVE -> Icons.Outlined.SportsKabaddi
}
