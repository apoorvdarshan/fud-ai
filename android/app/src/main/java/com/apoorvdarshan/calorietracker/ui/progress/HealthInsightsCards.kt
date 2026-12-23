package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.SlantedSegmentBar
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
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.text.NumberFormat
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
    var showSheet by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.testTag("progress.healthAge"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppCardHeader(stringResource(R.string.health_insights_age_title))
        val comparison = when (HealthInsightsFormat.comparison(estimate, age)) {
            HealthAgeComparison.YOUNGER -> stringResource(R.string.health_insights_younger)
            HealthAgeComparison.OLDER -> stringResource(R.string.health_insights_older)
            HealthAgeComparison.MATCHES -> stringResource(R.string.health_insights_matches)
        }
        val headline = HealthInsightsFormat.wholeNumber(estimate.wholeYears, locale)
        val yourAge = stringResource(R.string.health_insights_your_age, age)
        Row(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$headline, $yourAge, $comparison" },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The theme color for every result: "older" is a plain number, not an alarm.
            HeadlineNumber(headline)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(yourAge, fontSize = 15.sp, lineHeight = 20.sp, color = progressGrey)
                Text(comparison, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        val weight = HealthInsightsFormat.weightReason(snapshot)
        val activity = HealthInsightsFormat.activityReason(snapshot)
        val diet = HealthInsightsFormat.dietReason(snapshot)
        val water = HealthInsightsFormat.waterReason(snapshot)
        Column {
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_weight), Icons.Filled.MonitorWeight, AppMeaning.Body,
                estimate.weightYears, weightReasonText(weight, locale)
            )
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_activity), Icons.AutoMirrored.Filled.DirectionsRun, AppMeaning.EnergyBurn,
                estimate.activityYears, activityReasonText(activity, locale)
            )
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_diet), Icons.Filled.Restaurant, AppMeaning.Food,
                estimate.dietYears, dietReasonText(diet), known = diet is DietReason.Score
            )
            HealthAgeFactorRow(
                stringResource(R.string.health_insights_factor_water), Icons.Filled.WaterDrop, AppMeaning.Water,
                estimate.waterYears, waterReasonText(water), known = water is WaterReason.Percent
            )
        }
        estimate.sinceStartYears?.let { since ->
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    stringResource(R.string.health_insights_since_start, ltr(HealthInsightsFormat.signedYears(since, locale))),
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                ProgressNote(stringResource(R.string.health_insights_since_start_caption))
            }
        }
        ProgressNote(stringResource(R.string.health_insights_age_footer))
        HowCalculatedButton { showSheet = true }
    }
    if (showSheet) {
        HowCalculatedSheet(
            paragraphs = listOf(
                stringResource(R.string.health_insights_age_sheet_intro),
                stringResource(R.string.health_insights_age_sheet_weight),
                stringResource(R.string.health_insights_age_sheet_activity),
                stringResource(R.string.calc_health_age_outside_workouts),
                stringResource(R.string.health_insights_age_sheet_diet),
                stringResource(R.string.health_insights_age_sheet_water),
                stringResource(R.string.health_insights_age_sheet_limits)
            ),
            onDismiss = { showSheet = false }
        )
    }
}

/** The one big number of a Health card. */
@Composable
private fun HeadlineNumber(text: String) = Text(
    text,
    style = MaterialTheme.typography.displayLarge,
    fontSize = 48.sp,
    lineHeight = 52.sp,
    fontWeight = FontWeight.Bold,
    color = AppColors.Calorie
)

/** A quiet dash while there is nothing to go on: 0.0 would read as a result. */
@Composable
private fun HealthAgeFactorRow(
    label: String, icon: ImageVector, color: Color, years: Double, reason: String, known: Boolean = true
) {
    val locale = LocalConfiguration.current.locales[0]
    AppRow(label, Modifier.semantics(mergeDescendants = true) {}, icon, color, subtitle = reason) {
        Text(
            if (known) ltr(HealthInsightsFormat.signedYears(years, locale)) else "–",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = if (known) MaterialTheme.colorScheme.onSurface else progressGrey
        )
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
    var showSheet by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.testTag("progress.dietQuality"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppCardHeader(stringResource(R.string.health_insights_diet_title))
        val rounded = result.rounded
        val grade = result.grade
        Column(Modifier.alpha(if (current) 1f else 0.45f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (rounded == null || grade == null) {
                AppEmptyState(Icons.Filled.Restaurant, stringResource(R.string.health_insights_diet_not_enough), color = AppMeaning.Food)
            } else {
                val score = HealthInsightsFormat.wholeNumber(rounded, locale)
                val outOf = stringResource(R.string.health_insights_out_of_100)
                val gradeText = stringResource(grade.labelRes())
                val days = pluralStringResource(R.plurals.health_insights_scored_days, result.scoredDays, result.scoredDays)
                Column(
                    Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$score $outOf, $gradeText, $days" },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HeadlineNumber(score)
                        Text(
                            outOf, fontSize = 15.sp, color = progressGrey,
                            modifier = Modifier.weight(1f).padding(start = 8.dp, end = 8.dp)
                        )
                        AppStatusTag(gradeText, color = AppColors.Calorie)
                    }
                    ProgressNote(days)
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((component, value) in result.components) {
                        key(component) { DietComponentBar(stringResource(component.labelRes()), value) }
                    }
                }
                result.lowest?.let {
                    Text(
                        stringResource(R.string.health_insights_furthest, stringResource(it.labelRes())),
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        ProgressNote(stringResource(R.string.health_insights_diet_footer))
        HowCalculatedButton { showSheet = true }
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
    val percentText = NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).format(percent / 100.0)
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row {
            Text(label, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
            Text(percentText, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
        }
        SlantedSegmentBar(
            value.coerceIn(0.0, 1.0).toFloat(), listOf(AppColors.Calorie), height = 6.dp, count = 20,
            track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
        )
    }
}

// ── Shared pieces ───────────────────────────────────────────────────

/** Keeps a signed number's sign on its left in right-to-left text ("+1.0", not "1.0+"). */
private fun ltr(text: String): String = "\u2066$text\u2069"

@Composable
private fun HowCalculatedButton(onClick: () -> Unit) {
    Row(
        Modifier
            .reaching(9.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 9.dp)
            .heightIn(min = 30.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.health_insights_how_calculated),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.Calorie
        )
    }
}

@Composable
private fun HowCalculatedSheet(paragraphs: List<String>, onDismiss: () -> Unit) {
    ProgressSheet(stringResource(R.string.health_insights_how_calculated), onDismiss) {
        Column(Modifier.heightIn(max = 620.dp).verticalScroll(rememberScrollState())) {
            AppCard(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // The last one is what the numbers can't say.
                paragraphs.dropLast(1).forEach { Text(it, fontSize = 16.sp, lineHeight = 23.sp) }
                Text(paragraphs.last(), fontSize = 16.sp, lineHeight = 23.sp, color = progressGrey)
            }
        }
    }
}
