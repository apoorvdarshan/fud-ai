package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.insights.ActivityReason
import com.apoorvdarshan.calorietracker.services.insights.DietQuality
import com.apoorvdarshan.calorietracker.services.insights.DietQualityComponent
import com.apoorvdarshan.calorietracker.services.insights.DietQualityGrade
import com.apoorvdarshan.calorietracker.services.insights.DietQualityPeriodResult
import com.apoorvdarshan.calorietracker.services.insights.DietReason
import com.apoorvdarshan.calorietracker.services.insights.HealthAgeComparison
import com.apoorvdarshan.calorietracker.services.insights.HealthAgeSnapshot
import com.apoorvdarshan.calorietracker.services.insights.HealthInsightsFormat
import com.apoorvdarshan.calorietracker.services.insights.HealthInsightsInputs
import com.apoorvdarshan.calorietracker.services.insights.HealthInsightsWindow
import com.apoorvdarshan.calorietracker.services.insights.WaterReason
import com.apoorvdarshan.calorietracker.services.insights.WeightReason
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

// ── State ───────────────────────────────────────────────────────────

/**
 * The health age card's contents, computed off the main thread from the last 28 days. Null
 * while Settings › Health age is off, for people under 18 or without a height and weight, and
 * until the first computation finishes. Steps are read from Health Connect only when step
 * access is already granted ([stepsReadable]); this never asks for a permission.
 */
@Composable
internal fun rememberHealthAgeSnapshot(
    container: AppContainer,
    profile: UserProfile?,
    weights: List<WeightEntry>,
    bodyFats: List<BodyFatEntry>,
    foods: List<FoodEntry>,
    stepsReadable: Boolean?,
    foregroundEpoch: Int
): HealthAgeSnapshot? {
    val enabled by container.prefs.showHealthAge.collectAsState(initial = false)
    val sessions by container.workoutRepository.completedSessions.collectAsState(initial = emptyList())
    val imported by container.importedHealthWorkoutRepository.workouts.collectAsState(initial = emptyList())
    val water by container.waterRepository.entries.collectAsState(initial = emptyList())
    val waterTracking by container.prefs.waterTrackingEnabled.collectAsState(initial = false)
    val waterGoal by container.prefs.waterDailyGoalMl.collectAsState(initial = 2_000)
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()

    var stepDays by remember { mutableStateOf<List<Pair<LocalDate, Int>>?>(null) }
    LaunchedEffect(enabled, stepsReadable, today, foregroundEpoch) {
        if (!enabled || stepsReadable != true) {
            stepDays = null
            return@LaunchedEffect
        }
        val window = HealthInsightsWindow.endingOn(today)
        val days = container.health.readDailyStepTotals(window.start, window.end)
        ensureActive()
        stepDays = days
    }

    val snapshot by produceState<HealthAgeSnapshot?>(
        null, enabled, profile, weights, bodyFats, foods, sessions, imported, water, waterTracking, waterGoal, stepDays, today
    ) {
        val p = profile
        value = if (!enabled || p == null) null else withContext(Dispatchers.Default) {
            val input = HealthInsightsInputs.input(
                profile = p,
                today = today,
                zone = zone,
                weights = weights,
                bodyFats = bodyFats,
                sessions = sessions,
                imported = imported,
                foods = foods,
                stepDays = stepDays,
                water = water,
                waterTrackingEnabled = waterTracking,
                waterGoalMl = waterGoal
            )
            HealthInsightsInputs.snapshot(input, waterTracking)
        }
    }
    return snapshot
}

/** A diet quality result and the window it was scored for. */
internal data class DietQualityWindowResult(
    val start: LocalDate,
    val end: LocalDate,
    val zone: ZoneId,
    val result: DietQualityPeriodResult
) {
    /** False while the score of a newly picked window is still being worked out. */
    fun isFor(start: LocalDate, end: LocalDate, zone: ZoneId): Boolean =
        this.start == start && this.end == end && this.zone == zone
}

/**
 * The diet quality score of the window Progress shows, computed off the main thread. Null while
 * Settings › Diet quality score is off and until the first computation finishes. A new window
 * keeps the previous result until its own score is ready, so the list does not jump; check
 * [DietQualityWindowResult.isFor] before showing it as the current window's.
 */
@Composable
internal fun rememberDietQualityPeriod(
    container: AppContainer,
    foods: List<FoodEntry>,
    start: LocalDate,
    end: LocalDate,
    zone: ZoneId
): DietQualityWindowResult? {
    val enabled by container.prefs.showDietQualityScore.collectAsState(initial = false)
    val result by produceState<DietQualityWindowResult?>(null, enabled, foods, start, end, zone) {
        if (!enabled) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            DietQualityWindowResult(start, end, zone, DietQuality.scoreRange(foods, start, end, zone))
        }
    }
    return result
}

// ── Health age ──────────────────────────────────────────────────────

@Composable
internal fun HealthAgeCard(snapshot: HealthAgeSnapshot) {
    val locale = LocalConfiguration.current.locales[0]
    val estimate = snapshot.estimate
    val age = snapshot.input.ageYears
    val secondary = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    var showSheet by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.testTag("progress.healthAge"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.health_insights_age_title),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        val comparison = when (HealthInsightsFormat.comparison(estimate, age)) {
            HealthAgeComparison.YOUNGER -> stringResource(R.string.health_insights_younger)
            HealthAgeComparison.OLDER -> stringResource(R.string.health_insights_older)
            HealthAgeComparison.MATCHES -> stringResource(R.string.health_insights_matches)
        }
        val headline = HealthInsightsFormat.wholeNumber(estimate.wholeYears, locale)
        val yourAge = stringResource(R.string.health_insights_your_age, age)
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = "$headline, $yourAge, $comparison"
            },
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                // The theme color for every result: "older" is a plain number, not an alarm.
                Text(headline, fontSize = 40.sp, fontWeight = FontWeight.Bold, color = AppColors.Calorie)
                Spacer(Modifier.width(12.dp))
                Text(yourAge, fontSize = 15.sp, color = secondary, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(comparison, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_weight),
                estimate.weightYears,
                weightReasonText(HealthInsightsFormat.weightReason(snapshot), locale)
            )
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_activity),
                estimate.activityYears,
                activityReasonText(HealthInsightsFormat.activityReason(snapshot), locale)
            )
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_diet),
                estimate.dietYears,
                dietReasonText(HealthInsightsFormat.dietReason(snapshot))
            )
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_water),
                estimate.waterYears,
                waterReasonText(HealthInsightsFormat.waterReason(snapshot))
            )
        }
        estimate.sinceStartYears?.let { since ->
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    stringResource(R.string.health_insights_since_start, ltr(HealthInsightsFormat.signedYears(since, locale))),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(stringResource(R.string.health_insights_since_start_caption), fontSize = 13.sp, color = secondary)
            }
        }
        HowCalculatedButton { showSheet = true }
        InsightsFootnote(stringResource(R.string.health_insights_age_footer))
    }
    if (showSheet) {
        HowCalculatedSheet(
            paragraphs = listOf(
                stringResource(R.string.health_insights_age_sheet_intro),
                stringResource(R.string.health_insights_age_sheet_weight),
                stringResource(R.string.health_insights_age_sheet_activity),
                stringResource(R.string.health_insights_age_sheet_diet),
                stringResource(R.string.health_insights_age_sheet_water),
                stringResource(R.string.health_insights_age_sheet_limits)
            ),
            onDismiss = { showSheet = false }
        )
    }
}

@Composable
private fun HealthAgeFactorRow(label: String, years: Double, reason: String) {
    val locale = LocalConfiguration.current.locales[0]
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.Calorie.copy(alpha = 0.055f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(reason, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        Spacer(Modifier.width(12.dp))
        Text(ltr(HealthInsightsFormat.signedYears(years, locale)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun weightReasonText(reason: WeightReason, locale: Locale): String = when (reason) {
    is WeightReason.Bmi -> stringResource(R.string.health_insights_reason_bmi, HealthInsightsFormat.decimal1(reason.bmi, locale))
    is WeightReason.BodyFat -> stringResource(R.string.health_insights_reason_body_fat, reason.percent)
}

@Composable
private fun activityReasonText(reason: ActivityReason, locale: Locale): String = when (reason) {
    is ActivityReason.Workouts ->
        stringResource(R.string.health_insights_reason_workouts, HealthInsightsFormat.wholeNumber(reason.minutesPerWeek, locale))
    is ActivityReason.Steps ->
        stringResource(R.string.health_insights_reason_steps, HealthInsightsFormat.wholeNumber(reason.perDay, locale))
    ActivityReason.Level -> stringResource(R.string.health_insights_reason_activity_level)
}

@Composable
private fun dietReasonText(reason: DietReason): String = when (reason) {
    is DietReason.Score -> stringResource(R.string.health_insights_reason_diet_score, reason.score)
    DietReason.NotEnoughDays -> stringResource(R.string.health_insights_reason_diet_not_enough)
}

@Composable
private fun waterReasonText(reason: WaterReason): String = when (reason) {
    is WaterReason.Percent -> stringResource(R.string.health_insights_reason_water_percent, reason.percent)
    WaterReason.TrackingOff -> stringResource(R.string.health_insights_reason_water_off)
    WaterReason.NotEnoughLogs -> stringResource(R.string.health_insights_reason_water_not_enough)
}

// ── Diet quality ────────────────────────────────────────────────────

internal fun DietQualityComponent.labelRes(): Int = when (this) {
    DietQualityComponent.FIBER -> R.string.health_insights_component_fiber
    DietQualityComponent.FAT_QUALITY -> R.string.health_insights_component_fat_quality
    DietQualityComponent.MICRONUTRIENTS -> R.string.health_insights_component_micronutrients
    DietQualityComponent.PROTEIN -> R.string.health_insights_component_protein
    DietQualityComponent.OMEGA3 -> R.string.health_insights_component_omega3
    DietQualityComponent.ADDED_SUGAR -> R.string.health_insights_component_added_sugar
    DietQualityComponent.SATURATED_FAT -> R.string.health_insights_component_saturated_fat
    DietQualityComponent.SODIUM -> R.string.health_insights_component_sodium
}

internal fun DietQualityGrade.labelRes(): Int = when (this) {
    DietQualityGrade.EXCELLENT -> R.string.health_insights_grade_excellent
    DietQualityGrade.GOOD -> R.string.health_insights_grade_good
    DietQualityGrade.FAIR -> R.string.health_insights_grade_fair
    DietQualityGrade.NEEDS_WORK -> R.string.health_insights_grade_needs_work
}

/** Dimmed while not [current]: a newly picked window keeps the previous result until its own is scored. */
@Composable
internal fun DietQualityCard(result: DietQualityPeriodResult, current: Boolean = true) {
    val locale = LocalConfiguration.current.locales[0]
    val secondary = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    var showSheet by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.testTag("progress.dietQuality"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.health_insights_diet_title),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        val rounded = result.rounded
        val grade = result.grade
        Column(Modifier.alpha(if (current) 1f else 0.45f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (rounded == null || grade == null) {
                Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.health_insights_diet_not_enough), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                }
            } else {
                val score = HealthInsightsFormat.wholeNumber(rounded, locale)
                val outOf = stringResource(R.string.health_insights_out_of_100)
                val gradeText = stringResource(grade.labelRes())
                val days = pluralStringResource(R.plurals.health_insights_scored_days, result.scoredDays, result.scoredDays)
                Column(
                    Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$score $outOf, $gradeText, $days" },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(score, fontSize = 40.sp, fontWeight = FontWeight.Bold, color = AppColors.Calorie)
                        Spacer(Modifier.width(8.dp))
                        Text(outOf, fontSize = 15.sp, color = secondary, modifier = Modifier.padding(bottom = 8.dp))
                        Spacer(Modifier.weight(1f))
                        Text(gradeText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Text(days, fontSize = 13.sp, color = secondary)
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((component, value) in result.components) {
                        key(component) { DietComponentBar(stringResource(component.labelRes()), value) }
                    }
                }
                result.lowest?.let {
                    Text(
                        stringResource(R.string.health_insights_furthest, stringResource(it.labelRes())),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        HowCalculatedButton { showSheet = true }
        InsightsFootnote(stringResource(R.string.health_insights_diet_footer))
    }
    if (showSheet) {
        HowCalculatedSheet(
            paragraphs = listOf(
                stringResource(R.string.health_insights_diet_sheet_intro),
                stringResource(R.string.health_insights_diet_sheet_parts),
                stringResource(R.string.health_insights_diet_sheet_days),
                stringResource(R.string.health_insights_diet_sheet_labels),
                stringResource(R.string.health_insights_diet_sheet_limits)
            ),
            onDismiss = { showSheet = false }
        )
    }
}

@Composable
private fun DietComponentBar(label: String, value: Double) {
    val percent = (value.coerceIn(0.0, 1.0) * 100).roundToInt()
    val description = stringResource(R.string.health_insights_component_a11y, label, percent)
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        BoxWithConstraints(Modifier.fillMaxWidth().height(8.dp)) {
            val width = maxWidth
            Box(
                Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    .background(AppColors.Calorie.copy(alpha = 0.12f))
            )
            Box(
                Modifier
                    .width((width * value.coerceIn(0.0, 1.0).toFloat()).coerceAtLeast(6.dp))
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(AppColors.CalorieGradient)
            )
        }
    }
}

// ── Shared pieces ───────────────────────────────────────────────────

/** Keeps a signed number's sign on its left in right-to-left text ("+1.0", not "1.0+"). */
private fun ltr(text: String): String = "\u2066$text\u2069"

@Composable
private fun HowCalculatedButton(onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.health_insights_how_calculated),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AppColors.Calorie
        )
    }
}

@Composable
private fun InsightsFootnote(text: String) {
    Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HowCalculatedSheet(paragraphs: List<String>, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetSurface = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetSurface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.health_insights_how_calculated),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done), color = AppColors.Calorie) }
            }
            Spacer(Modifier.height(12.dp))
            FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 16.dp) {
                Column(
                    Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    paragraphs.forEach { Text(it, fontSize = 15.sp) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}