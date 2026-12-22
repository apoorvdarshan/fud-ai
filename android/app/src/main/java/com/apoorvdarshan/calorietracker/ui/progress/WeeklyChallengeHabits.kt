package com.apoorvdarshan.calorietracker.ui.progress

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeAggregator
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeDayScore
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.TextStyle

/** The four habits that give points, in the order the page shows them. */
internal enum class ChallengeHabit(
    val category: WeeklyChallengeCategory,
    val icon: ImageVector,
    @get:StringRes val label: Int,
    @get:StringRes val rule: Int,
    val dayPoints: Int
) {
    FOOD(
        WeeklyChallengeCategory.CONSISTENCY, Icons.Filled.Restaurant,
        R.string.challenge_habit_food, R.string.challenge_rule_food, WeeklyChallengeAggregator.CONSISTENCY_POINTS
    ),
    NUTRITION(
        WeeklyChallengeCategory.NUTRITION, Icons.Filled.LocalFireDepartment,
        R.string.challenge_habit_nutrition, R.string.challenge_rule_nutrition, WeeklyChallengeAggregator.NUTRITION_POINTS
    ),
    WORKOUT(
        WeeklyChallengeCategory.ACTIVITY, Icons.Filled.FitnessCenter,
        R.string.health_exercise_workout, R.string.challenge_rule_workout, WeeklyChallengeAggregator.ACTIVITY_POINTS
    ),
    WATER(
        WeeklyChallengeCategory.HYDRATION, Icons.Filled.WaterDrop,
        R.string.water, R.string.challenge_rule_water, WeeklyChallengeAggregator.HYDRATION_POINTS
    );

    /** The iPhone app's green, orange and blue. Too light for text, so only for icons and bars. */
    val color: Color
        @Composable get() {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            return when (this) {
                FOOD -> if (dark) Color(0xFF30D158) else Color(0xFF34C759)
                NUTRITION -> AppColors.Calorie
                WORKOUT -> if (dark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
                WATER -> if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
            }
        }
}

/** At these text sizes a line of two or three things is laid out below each other. */
internal val usesLargeText: Boolean @Composable get() = LocalDensity.current.fontScale > 1.3f

@Composable
internal fun challengePoints(points: Int): String = pluralStringResource(R.plurals.challenge_points, points, points)

/** "312 points" with the number in [numberSize]. */
@Composable
internal fun challengePointsStyled(points: Int, numberSize: TextUnit): AnnotatedString {
    val text = challengePoints(points)
    val number = String.format(LocalConfiguration.current.locales[0], "%d", points)
    return buildAnnotatedString {
        append(text)
        val at = text.indexOf(number)
        if (at >= 0) addStyle(SpanStyle(fontSize = numberSize, fontWeight = FontWeight.Bold), at, at + number.length)
    }
}

@Composable
internal fun ChallengeCardTitle(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    modifier = modifier.semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.Bold
)

/** The week as seven columns, each filled to that day's points out of 100. */
@Composable
internal fun ChallengeWeekCard(title: String, days: List<WeeklyChallengeDayScore>, today: LocalDate) {
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 18.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ChallengeCardTitle(title, Modifier.weight(1f))
                Text(
                    text = challengePoints(days.sumOf { it.points.total }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val running = days.any { it.date == today }
                days.forEach { day -> DayColumn(day, today, strong = !running || day.date == today, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayColumn(day: WeeklyChallengeDayScore, today: LocalDate, strong: Boolean, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val name = remember(day.date, locale) { day.date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale) }
    val letter = remember(day.date, locale) { day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale) }
    val toCome = day.date.isAfter(today)
    val isToday = day.date == today
    val points = day.points.total
    val spoken = if (toCome) name else "$name, ${challengePoints(points)}"
    // A seventh of the card is all there is: "100" has to fit at every text size.
    val scale = LocalDensity.current.fontScale
    val size = (13f * scale.coerceAtMost(1.35f) / scale).sp
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = if (toCome) "" else String.format(locale, "%d", points),
            fontSize = size,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
            color = if (points > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
        Box(
            Modifier
                .width(20.dp)
                .height(104.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (toCome) 0.04f else 0.08f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(points / WeeklyChallengeAggregator.DAY_POINTS.toFloat())
                    .background(AppColors.Calorie.copy(alpha = if (strong) 1f else 0.55f))
            )
        }
        Box(
            Modifier
                .clip(CircleShape)
                .background(if (isToday) AppColors.Calorie else Color.Transparent)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = letter,
                fontSize = size,
                lineHeight = size * 1.35f,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                color = if (isToday) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** What today is worth so far, habit by habit, and what is still open. */
@Composable
internal fun ChallengeTodayCard(ui: WeeklyChallengeUiState, actions: WeeklyChallengeActions) {
    val day = ui.todayScore ?: return
    val inputs = ui.inputs
    val whole = remember { NumberFormat.getIntegerInstance() }
    val energy = LocalEnergyUnit.current
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 18.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChallengeCardTitle(stringResource(R.string.widget_today), Modifier.weight(1f))
                Text(
                    text = stringResource(
                        R.string.challenge_score_of, day.points.total, WeeklyChallengeAggregator.DAY_POINTS
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            HabitRow(
                ChallengeHabit.FOOD, day,
                if (day.foodsLogged > 0) {
                    pluralStringResource(R.plurals.challenge_foods, day.foodsLogged, day.foodsLogged)
                } else {
                    stringResource(R.string.challenge_nothing_logged)
                }
            )
            HabitRow(
                ChallengeHabit.NUTRITION, day,
                stringResource(
                    R.string.challenge_nutrition_now,
                    whole.format(energy.displayValue(day.calories.toInt())), energyText(inputs.calorieGoal),
                    whole.format(day.protein), whole.format(inputs.proteinGoal)
                ).replace(" · ", "\u00A0· ") // A new line never starts with the dot.
            )
            HabitRow(
                ChallengeHabit.WORKOUT, day,
                stringResource(if (day.workedOut) R.string.challenge_workout_done else R.string.challenge_workout_not_yet)
            )
            if (inputs.canCountHealthWorkouts && !inputs.countHealthWorkouts) {
                HealthWorkoutsSwitch(false, actions.countHealthWorkouts)
            }
            if (inputs.waterTrackingEnabled) {
                HabitRow(
                    ChallengeHabit.WATER, day,
                    stringResource(
                        R.string.challenge_water_now,
                        inputs.waterUnit.displayValue(day.waterMl.toInt()), inputs.waterUnit.format(inputs.waterGoalMl)
                    )
                )
            } else {
                HabitRow(ChallengeHabit.WATER, day, stringResource(R.string.challenge_water_off)) {
                    TextButton(onClick = actions.turnOnWater) {
                        Text(stringResource(R.string.cloud_backup_turn_on), color = AppColors.Calorie)
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitRow(
    habit: ChallengeHabit,
    day: WeeklyChallengeDayScore,
    now: String,
    action: (@Composable () -> Unit)? = null
) {
    val points = day.points.of(habit.category)
    val full = points >= habit.dayPoints
    val score: @Composable () -> Unit = {
        if (action != null) {
            action()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (full) {
                    Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(18.dp), tint = habit.color)
                }
                Text(
                    text = stringResource(R.string.challenge_score_of, points, habit.dayPoints),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (points > 0) FontWeight.Bold else FontWeight.Medium,
                    color = if (points > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HabitIcon(habit)
        Column(Modifier.weight(1f)) {
            Text(stringResource(habit.label), style = MaterialTheme.typography.titleMedium)
            Text(
                text = now,
                // Two even lines rather than one word left over.
                style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (usesLargeText) score()
        }
        if (!usesLargeText) score()
    }
}

@Composable
private fun HabitIcon(habit: ChallengeHabit) {
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(habit.color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(habit.icon, contentDescription = null, Modifier.size(20.dp), tint = habit.color)
    }
}

@Composable
private fun HealthWorkoutsSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.challenge_count_health_workouts), style = MaterialTheme.typography.labelLarge)
            Text(
                text = stringResource(R.string.challenge_count_health_workouts_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        GlassSwitch(checked = on, onCheckedChange = null)
    }
}

/**
 * The four habits, what each is worth and how. [onToggle] is null where it always stays open.
 * [healthWorkouts] is the switch to stop counting Health Connect workouts, once they count.
 */
@Composable
internal fun ChallengePointsCard(
    open: Boolean,
    onToggle: (() -> Unit)?,
    healthWorkouts: ((Boolean) -> Unit)? = null
) {
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 0.dp) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (onToggle == null) Modifier
                        else Modifier.clickable(onClick = onToggle).semantics {
                            if (open) collapse { onToggle(); true } else expand { onToggle(); true }
                        }
                    )
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChallengeCardTitle(stringResource(R.string.challenge_points_title), Modifier.weight(1f))
                if (onToggle != null) {
                    Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
                }
            }
            if (open) {
                Column(
                    Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ChallengeHabit.entries.forEach { habit ->
                        HabitRule(habit)
                        if (habit == ChallengeHabit.WORKOUT && healthWorkouts != null) {
                            HealthWorkoutsSwitch(true, healthWorkouts)
                        }
                    }
                    Text(
                        text = stringResource(R.string.challenge_rule_total),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun HabitRule(habit: ChallengeHabit) {
    val worth: @Composable () -> Unit = {
        Text(
            challengePoints(habit.dayPoints),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HabitIcon(habit)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(habit.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (!usesLargeText) worth()
            }
            if (usesLargeText) worth()
            Text(
                text = stringResource(habit.rule),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
