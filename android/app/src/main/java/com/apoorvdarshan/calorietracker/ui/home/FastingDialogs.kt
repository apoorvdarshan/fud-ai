package com.apoorvdarshan.calorietracker.ui.home

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import com.apoorvdarshan.calorietracker.ui.util.localizedDatePattern
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun FastingGoalDialog(
    title: String,
    initialMinutes: Int,
    confirmLabel: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var hours by remember(initialMinutes) { mutableIntStateOf((initialMinutes / 60).coerceIn(1, 168)) }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIconTile(Icons.Outlined.Timer, color = AppMeaning.Fasting)
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            stringResource(R.string.fasting_choose_goal),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { hours = (hours - 1).coerceAtLeast(1) }) {
                Text("−", fontSize = 28.sp, color = AppColors.Calorie)
            }
            Text("$hours ${stringResource(R.string.fasting_hours)}", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { hours = (hours + 1).coerceAtMost(168) }) {
                Text("+", fontSize = 28.sp, color = AppColors.Calorie)
            }
        }
        FudGlassDialogActions(
            primaryText = confirmLabel,
            onPrimary = { onConfirm(hours * 60) },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun FastingSessionDialog(
    session: FastingSession,
    onSave: (FastingSession) -> Unit,
    onEndNow: (FastingSession) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var startedAt by remember(session.id) { mutableStateOf(session.startedAt) }
    var endedAt by remember(session.id) { mutableStateOf(session.endedAt ?: Instant.now()) }
    var goalHours by remember(session.id) { mutableIntStateOf((session.goalMinutes / 60).coerceIn(1, 168)) }
    val dateTimeFormatter = remember(context) {
        DateTimeFormatter.ofPattern("${localizedDatePattern("yMMMd") ?: "MMM d, yyyy"} • ${clockTimePattern(context)}", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }

    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(
            stringResource(if (session.isActive) R.string.fasting_active else R.string.fasting_edit),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        FastingEditorRow(
            label = stringResource(R.string.fasting_started),
            value = dateTimeFormatter.format(startedAt),
            onClick = { showInstantPicker(context, startedAt) { startedAt = it } }
        )
        if (!session.isActive) {
            FastingEditorRow(
                label = stringResource(R.string.fasting_ended),
                value = dateTimeFormatter.format(endedAt),
                onClick = { showInstantPicker(context, endedAt) { endedAt = maxOf(it, startedAt) } }
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_fasting_goal), fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { goalHours = (goalHours - 1).coerceAtLeast(1) }) { Text("−", color = AppColors.Calorie) }
                Text(stringResource(R.string.settings_fasting_goal_value, goalHours), fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { goalHours = (goalHours + 1).coerceAtMost(168) }) { Text("+", color = AppColors.Calorie) }
            }
        }

        if (session.isActive) {
            AppSecondaryButton(
                stringResource(R.string.fasting_end),
                onClick = { onEndNow(session.copy(startedAt = startedAt, goalMinutes = goalHours * 60)) },
                icon = Icons.Filled.Stop
            )
        }
        TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Delete, contentDescription = null, tint = Color(0xFFFF453A))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(if (session.isActive) R.string.fasting_cancel else R.string.fasting_delete),
                color = Color(0xFFFF453A)
            )
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_save),
            onPrimary = {
                onSave(
                    session.copy(
                        startedAt = startedAt,
                        endedAt = if (session.isActive) null else maxOf(endedAt, startedAt),
                        goalMinutes = goalHours * 60
                    )
                )
            },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}

@Composable
private fun FastingEditorRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppLayout.FieldCorner))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
    }
}

private fun showInstantPicker(context: android.content.Context, initial: Instant, onPicked: (Instant) -> Unit) {
    val zone = ZoneId.systemDefault()
    val value = initial.atZone(zone)
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    onPicked(ZonedDateTime.of(year, month + 1, day, hour, minute, 0, 0, zone).toInstant())
                },
                value.hour,
                value.minute,
                android.text.format.DateFormat.is24HourFormat(context)
            ).show()
        },
        value.year,
        value.monthValue - 1,
        value.dayOfMonth
    ).show()
}
