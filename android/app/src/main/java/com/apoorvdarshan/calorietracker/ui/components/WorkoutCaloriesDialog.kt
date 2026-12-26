package com.apoorvdarshan.calorietracker.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/**
 * Why the calorie goal doesn't grow with a workout. Shown once to people who already use the app,
 * and from its row in Settings.
 *
 * @param onOpenEnergyBurn null when Energy Burn is already on: there is nothing to suggest then.
 */
@Composable
internal fun WorkoutCaloriesDialog(onGotIt: () -> Unit, onOpenEnergyBurn: (() -> Unit)?, onDismissRequest: () -> Unit) {
    FudGlassDialog(onDismissRequest = onDismissRequest) {
        // Long translations and large text scroll; the buttons below stay in view.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.workout_calories_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Part(
                Icons.Outlined.TrackChanges, AppColors.Calorie,
                R.string.workout_calories_goal_title, R.string.workout_calories_goal_text
            )
            Part(
                Icons.Outlined.MonitorWeight, AppMeaning.Body,
                R.string.workout_calories_logs_title, R.string.workout_calories_logs_text
            )
            Part(
                Icons.Outlined.Watch, AppMeaning.EnergyBurn,
                R.string.workout_calories_watch_title, R.string.workout_calories_watch_text
            )
            if (onOpenEnergyBurn != null) {
                Part(
                    Icons.Outlined.LocalFireDepartment, AppMeaning.EnergyBurn,
                    R.string.workout_calories_energy_title, R.string.workout_calories_energy_text
                )
            }
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.fud_camera_tip_dismiss),
            onPrimary = onGotIt,
            dismissText = stringResource(R.string.settings_energy_goals),
            onDismiss = onOpenEnergyBurn
        )
    }
}

@Composable
private fun Part(icon: ImageVector, color: Color, @StringRes title: Int, @StringRes text: Int) {
    val words = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
        }
    }
    val readTogether = Modifier.semantics(mergeDescendants = true) {}
    if (stacksForLargeText) {
        Column(readTogether) {
            AppIconTile(icon, color = color)
            Spacer(Modifier.height(8.dp))
            words()
        }
    } else {
        Row(readTogether) {
            AppIconTile(icon, color = color)
            Spacer(Modifier.width(12.dp))
            words()
        }
    }
}
