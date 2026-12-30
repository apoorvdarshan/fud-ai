package com.apoorvdarshan.calorietracker.ui.workouts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.CardioDistance
import com.apoorvdarshan.calorietracker.models.CardioSport
import com.apoorvdarshan.calorietracker.models.CardioTimeInput
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate

/** A cardio card's distance and time, and the pace or speed they make. Nothing for an exercise without a distance. */
@Composable
internal fun CardioDistanceFields(
    exercise: PlannedExercise,
    editingDate: LocalDate,
    metric: Boolean,
    onDistance: (Double?) -> Unit,
    onSeconds: (Double?) -> Unit
) {
    val sport = CardioDistance.sport(exercise.itemId) ?: return
    val savedSeconds = exercise.timer?.savedSeconds ?: 0.0
    // A timer that is counting or paused owns the time until it is stopped.
    val timerOwnsTime = exercise.timer?.let { it.hasStarted && !it.isSaved } == true
    val unitName = stringResource(CardioText.unit(CardioDistance.unit(sport, metric)))
    val distance: @Composable (Modifier) -> Unit = { modifier ->
        LabeledFields("${stringResource(R.string.cardio_distance)} ($unitName)", modifier) {
            CardioDistanceField(exercise.distance, sport, metric, onDistance, Modifier.weight(1f))
        }
    }
    val duration: @Composable (Modifier) -> Unit = { modifier ->
        LabeledFields(stringResource(R.string.cardio_duration), modifier) {
            CardioTimeFields(savedSeconds, onSeconds, enabled = !timerOwnsTime)
        }
    }
    key(exercise.id, editingDate) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (stacksForLargeText) {
                distance(Modifier.fillMaxWidth())
                duration(Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    distance(Modifier.weight(1f))
                    duration(Modifier.weight(1.5f))
                }
            }
            CardioRateLine(sport, exercise.distance, savedSeconds, metric)
        }
    }
}

/** "Pace 5:00 /km", once there is a distance and a time. */
@Composable
internal fun CardioRateLine(sport: CardioSport, meters: Double?, seconds: Double?, metric: Boolean) {
    val rate = CardioText.rate(LocalResources.current, sport, meters, seconds, metric) ?: return
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp).semantics(mergeDescendants = true) {},
        // Side by side at the start: the page's round + button floats over the end.
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(CardioText.rateName(sport.rate)),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp
        )
        Text(rate, color = AppColors.Calorie, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
    }
}

/** The distance of a cardio exercise in the text logger's review, under its minutes. */
@Composable
internal fun CardioDraftDistance(
    sport: CardioSport,
    meters: Double?,
    minutes: String,
    metric: Boolean,
    enabled: Boolean,
    onDistance: (Double?) -> Unit
) {
    val unitName = stringResource(CardioText.unit(CardioDistance.unit(sport, metric)))
    LabeledFields("${stringResource(R.string.cardio_distance)} ($unitName)", Modifier.fillMaxWidth()) {
        CardioDistanceField(meters, sport, metric, onDistance, Modifier.weight(1f), enabled)
    }
    CardioRateLine(sport, meters, minutes.replace(',', '.').toDoubleOrNull()?.let { it * 60 }, metric)
}

@Composable
private fun LabeledFields(label: String, modifier: Modifier, fields: @Composable RowScope.() -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            // The boxes say it themselves.
            modifier = Modifier.clearAndSetSemantics {}
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = fields)
    }
}

/** What is typed stays as typed until the box is left, then it shows what was saved. */
@Composable
internal fun CardioDistanceField(
    meters: Double?,
    sport: CardioSport,
    metric: Boolean,
    onDistance: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val unit = CardioDistance.unit(sport, metric)
    val label = "${stringResource(R.string.cardio_distance)} (${stringResource(CardioText.unit(unit))})"
    val focusManager = LocalFocusManager.current
    var typed by remember(unit) { mutableStateOf<String?>(null) }
    WorkoutSetField(
        value = typed ?: CardioDistance.input(meters, unit),
        editingKey = unit,
        sanitize = { proposed, previous -> CardioDistance.sanitizeInput(proposed, previous, unit) },
        onValueChange = {
            typed = it
            onDistance(CardioDistance.metersFromInput(it, unit))
        },
        placeholder = "0",
        keyboardType = if (unit.decimals > 0) KeyboardType.Decimal else KeyboardType.Number,
        imeAction = ImeAction.Done,
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        enabled = enabled,
        modifier = modifier
            .onFocusChanged { if (!it.hasFocus) typed = null }
            .semantics { contentDescription = label }
    )
}

/** Hours, minutes and seconds, always in that order from left to right like a clock. */
@Composable
private fun RowScope.CardioTimeFields(savedSeconds: Double, onSeconds: (Double?) -> Unit, enabled: Boolean) {
    val focusManager = LocalFocusManager.current
    var typed by remember { mutableStateOf<CardioTimeInput?>(null) }
    val shown = typed ?: CardioTimeInput.from(savedSeconds)
    fun change(next: CardioTimeInput) {
        typed = next
        onSeconds(next.totalSeconds)
    }
    val boxes: List<@Composable () -> Unit> = listOf(
        { TimeBox(shown.hours, "0", stringResource(R.string.cardio_hours), enabled) { change(shown.copy(hours = it)) } },
        { TimeBox(shown.minutes, "00", stringResource(R.string.workout_text_minutes), enabled) { change(shown.copy(minutes = it)) } },
        {
            TimeBox(
                shown.seconds, "00", stringResource(R.string.cardio_seconds), enabled,
                ImeAction.Done, KeyboardActions(onDone = { focusManager.clearFocus() })
            ) { change(shown.copy(seconds = it)) }
        }
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.weight(1f).onFocusChanged { if (!it.hasFocus) typed = null },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            boxes.forEachIndexed { index, box ->
                if (index > 0) Text(
                    ":",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clearAndSetSemantics {}
                )
                Row(Modifier.weight(1f)) { box() }
            }
        }
    }
}

@Composable
private fun TimeBox(
    value: String,
    placeholder: String,
    label: String,
    enabled: Boolean,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    onValueChange: (String) -> Unit
) = WorkoutSetField(
    value = value,
    onValueChange = onValueChange,
    placeholder = placeholder,
    keyboardType = KeyboardType.Number,
    imeAction = imeAction,
    keyboardActions = keyboardActions,
    enabled = enabled,
    sanitize = { proposed, _ -> CardioTimeInput.sanitize(proposed) },
    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }
)
