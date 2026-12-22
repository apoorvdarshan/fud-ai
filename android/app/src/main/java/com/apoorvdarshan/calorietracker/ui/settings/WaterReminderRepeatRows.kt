package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WaterReminderSchedule
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.WheelPicker
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * The rows under the Water Reminder switch (#815): how often it repeats and, when it repeats
 * during the day, the hours it covers and what that adds up to. Nothing is drawn until the
 * saved schedule has loaded, so the rows never flash the defaults.
 */
@Composable
internal fun WaterReminderRepeatRows(vm: SettingsViewModel) {
    val saved by vm.waterReminderSchedule.collectAsState()
    val schedule = saved ?: return
    WaterReminderRepeatRows(schedule = schedule, onChange = vm::setWaterReminderSchedule)
}

private enum class WaterReminderEdge { FROM, UNTIL }

@Composable
private fun WaterReminderRepeatRows(schedule: WaterReminderSchedule, onChange: (WaterReminderSchedule) -> Unit) {
    val context = LocalContext.current
    // The phone's own 12- or 24-hour clock, as the Meal Times sheet shows its times.
    val formatter = remember(context) { DateTimeFormatter.ofPattern(clockTimePattern(context)) }
    fun time(minuteOfDay: Int): String = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60).format(formatter)
    var editing by remember { mutableStateOf<WaterReminderEdge?>(null) }

    HorizontalDivider()
    WaterReminderRepeatRow(schedule, onChange)
    if (schedule.repeats) {
        HorizontalDivider()
        Box(Modifier.testTag("settings.waterReminder.from")) {
            SettingRow(
                label = stringResource(R.string.water_reminders_from),
                value = time(schedule.startMinute),
                icon = Icons.Outlined.Schedule
            ) { editing = WaterReminderEdge.FROM }
        }
        HorizontalDivider()
        Box(Modifier.testTag("settings.waterReminder.until")) {
            SettingRow(
                label = stringResource(R.string.water_reminders_until),
                value = time(schedule.endMinute),
                icon = Icons.Outlined.Schedule
            ) { editing = WaterReminderEdge.UNTIL }
        }
        val slots = schedule.slots()
        Text(
            text = if (slots.size == 1) {
                stringResource(R.string.water_reminders_summary_single, time(slots.first()))
            } else {
                pluralStringResource(
                    R.plurals.water_reminders_summary,
                    slots.size,
                    slots.size,
                    time(slots.first()),
                    time(slots.last())
                )
            },
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier
                .testTag("settings.waterReminder.summary")
                // Read out when a choice above changes what the day adds up to.
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }

    when (editing) {
        WaterReminderEdge.FROM -> WaterReminderTimeDialog(
            title = stringResource(R.string.water_reminders_from),
            initialMinute = schedule.startMinute,
            label = ::time,
            onConfirm = {
                editing = null
                if (it != schedule.startMinute) onChange(schedule.withStart(it))
            },
            onDismiss = { editing = null }
        )
        WaterReminderEdge.UNTIL -> WaterReminderTimeDialog(
            title = stringResource(R.string.water_reminders_until),
            initialMinute = schedule.endMinute,
            label = ::time,
            onConfirm = {
                editing = null
                if (it != schedule.endMinute) onChange(schedule.withEnd(it))
            },
            onDismiss = { editing = null }
        )
        null -> Unit
    }
}

/** "Repeat" with its menu of the five choices; the one in use is ticked. */
@Composable
private fun WaterReminderRepeatRow(schedule: WaterReminderSchedule, onChange: (WaterReminderSchedule) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.testTag("settings.waterReminder.repeat")) {
        SettingRow(
            label = stringResource(R.string.water_reminders_repeat),
            value = stringResource(waterReminderRepeatLabel(schedule.intervalHours)),
            icon = Icons.Filled.Repeat,
            inlineMenu = true
        ) { expanded = true }
        GlassDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            WaterReminderSchedule.INTERVAL_OPTIONS.forEach { hours ->
                val isCurrent = hours == schedule.intervalHours
                DropdownMenuItem(
                    text = { Text(stringResource(waterReminderRepeatLabel(hours))) },
                    onClick = {
                        expanded = false
                        if (!isCurrent) onChange(schedule.withInterval(hours))
                    },
                    trailingIcon = if (isCurrent) {
                        { Icon(Icons.Filled.Check, contentDescription = null, tint = AppColors.Calorie) }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .testTag("settings.waterReminder.repeat.$hours")
                        .semantics { selected = isCurrent }
                )
            }
        }
    }
}

/** The name of a Repeat choice; an interval this build does not offer reads as once a day. */
@StringRes
internal fun waterReminderRepeatLabel(intervalHours: Int): Int = when (intervalHours) {
    1 -> R.string.water_reminders_every_hour
    2 -> R.string.water_reminders_every_2_hours
    3 -> R.string.water_reminders_every_3_hours
    4 -> R.string.water_reminders_every_4_hours
    else -> R.string.water_reminders_once_a_day
}

/** A wheel of times, like the one the Meal Times sheet uses, in a dialog titled From or Until. */
@Composable
private fun WaterReminderTimeDialog(
    title: String,
    initialMinute: Int,
    label: (Int) -> String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var picked by remember(initialMinute) { mutableIntStateOf(initialMinute) }
    val options = remember(initialMinute) { WaterReminderSchedule.pickerMinutes(initialMinute) }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        WheelPicker(
            items = options,
            selected = picked,
            onSelect = { picked = it },
            modifier = Modifier.fillMaxWidth().testTag("settings.waterReminder.timeWheel"),
            label = label
        )
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            onPrimary = { onConfirm(picked) },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}