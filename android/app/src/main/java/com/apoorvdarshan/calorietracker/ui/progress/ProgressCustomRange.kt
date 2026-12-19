package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The dates picked for the Progress "Custom" range (#831), a cut or a bulk say:
 * whole local days, [start] through [end].
 */
internal data class CustomProgressRange(val start: LocalDate, val end: LocalDate) {
    /** Days covered, counting both the first and the last. */
    val dayCount: Int get() = (end.toEpochDay() - start.toEpochDay()).toInt() + 1

    companion object {
        /** [start]..[end] cut down to what the date pickers allow: nothing before
         *  [earliest], nothing after [today], and never a start after the end. */
        fun clamped(
            start: LocalDate,
            end: LocalDate,
            earliest: LocalDate,
            today: LocalDate = LocalDate.now()
        ): CustomProgressRange {
            val first = minOf(earliest, today)
            val clampedEnd = end.coerceIn(first, today)
            return CustomProgressRange(start.coerceIn(first, clampedEnd), clampedEnd)
        }

        /** Keeps the dates across a saved state, the way the selected range is kept. */
        val Saver: Saver<CustomProgressRange?, LongArray> = Saver(
            save = { range -> range?.let { longArrayOf(it.start.toEpochDay(), it.end.toEpochDay()) } },
            restore = { CustomProgressRange(LocalDate.ofEpochDay(it[0]), LocalDate.ofEpochDay(it[1])) }
        )
    }
}

/**
 * The chosen dates under the range picker while Custom is selected. Tapping it
 * reopens the date pickers.
 */
@Composable
internal fun CustomRangeBar(range: CustomProgressRange, onEdit: () -> Unit) {
    val context = LocalContext.current
    val label = remember(range) { formatProgressPeriod(context, range.start, range.end) }
    val description = stringResource(R.string.progress_range_custom)
    FudGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
        padding = 0.dp
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onEdit)
                // Read as "Custom range, <dates>": the dates alone do not say what they are.
                .semantics { contentDescription = description }
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Filled.DateRange,
                contentDescription = null,
                tint = AppColors.Calorie,
                modifier = Modifier.size(20.dp)
            )
            Text(
                label,
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                Icons.Filled.Edit,
                contentDescription = null,
                tint = AppColors.Calorie,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Start and end dates for the Custom range. Each calendar is bounded by the other
 * date, so the start can never pass the end, and the end stops at today.
 *
 * @param earliest how far back the start may go: the first recorded data.
 */
@Composable
internal fun CustomRangeDialog(
    initial: CustomProgressRange,
    earliest: LocalDate,
    onConfirm: (CustomProgressRange) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { LocalDate.now() }
    var start by remember { mutableStateOf(initial.start) }
    var end by remember { mutableStateOf(initial.end) }
    // Which date's calendar is open: true for the start, false for the end.
    var pickingStart by remember { mutableStateOf<Boolean?>(null) }
    val dayFormatter = remember { mediumDateFormatter() }

    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.progress_range_custom), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        CustomRangeDateRow(stringResource(R.string.export_from), start.format(dayFormatter)) { pickingStart = true }
        CustomRangeDateRow(stringResource(R.string.export_to), end.format(dayFormatter)) { pickingStart = false }
        Text(
            stringResource(R.string.progress_range_custom_note),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
        )
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            onPrimary = { onConfirm(CustomProgressRange(start, end)) },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }

    pickingStart?.let { forStart ->
        key(forStart) {
            BoundedDatePickerDialog(
                initial = if (forStart) start else end,
                // The calendar must be able to show the date it opens on.
                first = if (forStart) minOf(earliest, start) else start,
                last = if (forStart) end else maxOf(today, end),
                onPick = { picked ->
                    if (forStart) start = picked else end = picked
                    pickingStart = null
                },
                onDismiss = { pickingStart = null }
            )
        }
    }
}

@Composable
private fun CustomRangeDateRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 17.sp, color = AppColors.Calorie, fontWeight = FontWeight.Medium)
    }
}

/** The Material calendar, offering only the days from [first] through [last]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BoundedDatePickerDialog(
    initial: LocalDate,
    first: LocalDate,
    last: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    // Material date-picker values represent calendar days at UTC midnight.
    fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.utcMillis(),
        yearRange = first.year..last.year,
        selectableDates = remember(first, last) {
            val min = first.utcMillis()
            val max = last.utcMillis()
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in min..max
                override fun isSelectableYear(year: Int) = year in first.year..last.year
            }
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { millis ->
                        onPick(Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate())
                    }
                },
                enabled = state.selectedDateMillis != null
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    ) {
        DatePicker(state, title = null, headline = null, showModeToggle = false)
    }
}
