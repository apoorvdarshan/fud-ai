package com.apoorvdarshan.calorietracker.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.ui.components.HomeDeficitPicker
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// -- 9: Notifications -------------------------------------------------------------------

/** Continue asks for the permission and goes on with either answer. The cards are the reminders
 *  that it sets up, in the words and at the times the app sends them. */
@Composable
internal fun NotificationsStep(hasBodyFat: Boolean, onAnswer: (Boolean) -> Unit) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        onAnswer(granted)
    }
    val allow = {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onAnswer(true)
        } else if (!asking) {
            asking = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    OnboardingPage(
        title = stringResource(R.string.onboarding_notifications_title),
        subtitle = stringResource(R.string.onboarding_notifications_subtitle),
        footer = {
            OnboardingFooter(text = stringResource(R.string.action_continue), onClick = allow) {
                OnboardingQuietButton(stringResource(R.string.workout_rest_skip), onClick = { onAnswer(false) })
            }
        }
    ) {
        ReminderCard(
            Icons.Outlined.Restaurant, hour = 19,
            title = stringResource(R.string.notif_streak_title), text = stringResource(R.string.notif_streak_text)
        )
        ReminderCard(
            Icons.Outlined.MonitorWeight, hour = 8,
            title = stringResource(R.string.notif_weight_log_title), text = stringResource(R.string.notif_weight_log_text)
        )
        // Only sent to people who gave their body fat.
        if (hasBodyFat) {
            ReminderCard(
                Icons.Outlined.Percent, hour = 8,
                title = stringResource(R.string.notif_body_fat_log_title), text = stringResource(R.string.notif_body_fat_log_text)
            )
        }
    }
}

@Composable
private fun ReminderCard(icon: ImageVector, hour: Int, title: String, text: String) {
    val context = LocalContext.current
    val time = remember(hour) { DateTimeFormatter.ofPattern(clockTimePattern(context)).format(LocalTime.of(hour, 0)) }
    OnboardingCard(interaction = Modifier.semantics(mergeDescendants = true) { }) {
        Row {
            Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row {
                    Text(
                        title,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).alignByBaseline()
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(time, fontSize = 13.sp, color = secondaryColor(), modifier = Modifier.alignByBaseline())
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, color = secondaryColor())
            }
        }
    }
}

// -- 10: Health Connect -----------------------------------------------------------------

/** The main button connects and goes on, as on iPhone. Once connected it only goes on. */
@Composable
internal fun HealthConnectStep(
    container: AppContainer,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    val hcLauncher = rememberLauncherForActivityResult(
        container.health.permissionRequestContract()
    ) { granted ->
        // Every downstream read/write path checks its own permission. A partial grant is a
        // valid connection and must not trap the user in a repeated permission loop.
        onToggle(granted.any { it in container.health.permissions })
        onContinue()
    }
    val context = LocalContext.current
    val available = remember { container.health.isAvailable() }
    val unavailableMessage = stringResource(R.string.onboarding_health_unavailable)
    // Some devices refuse Health Connect's permission or settings screen with a
    // SecurityException (Play vitals, 7.2); say so instead of crashing onboarding.
    fun openHealthConnect(open: () -> Unit) {
        runCatching(open).onFailure { error ->
            Log.w("Onboarding", "Health Connect screen refused to open", error)
            Toast.makeText(context, unavailableMessage, Toast.LENGTH_SHORT).show()
        }
    }
    OnboardingPage(
        title = stringResource(R.string.onboarding_health_title),
        subtitle = stringResource(R.string.onboarding_health_subtitle),
        footer = {
            if (available && !enabled) {
                OnboardingFooter(
                    text = stringResource(R.string.onboarding_health_connect),
                    onClick = { openHealthConnect { hcLauncher.launch(container.health.connectPermissions) } }
                ) {
                    OnboardingQuietButton(stringResource(R.string.workout_rest_skip), onClick = onContinue)
                }
            } else {
                OnboardingFooter(text = stringResource(R.string.action_continue), onClick = onContinue) {
                    if (available) {
                        OnboardingQuietButton(
                            text = stringResource(R.string.settings_manage_health_access),
                            onClick = { openHealthConnect { context.startActivity(container.health.manageAccessIntent()) } }
                        )
                    }
                }
            }
        }
    ) {
        OnboardingCard(padding = 20.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OnboardingFeatureRow(Icons.Outlined.Restaurant, stringResource(R.string.onboarding_health_feature_nutrition))
                OnboardingFeatureRow(Icons.Outlined.MonitorWeight, stringResource(R.string.onboarding_health_feature_weight))
                OnboardingFeatureRow(Icons.Outlined.Accessibility, stringResource(R.string.onboarding_health_feature_body))
                OnboardingFeatureRow(Icons.AutoMirrored.Outlined.DirectionsWalk, stringResource(R.string.onboarding_health_feature_steps))
            }
            if (enabled || !available) {
                OnboardingCardDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val color = if (available) AppColors.Calorie else secondaryColor()
                    Icon(
                        if (available) Icons.Filled.CheckCircle else Icons.Outlined.Info,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        if (available) stringResource(R.string.onboarding_health_connected) else unavailableMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = color
                    )
                }
            }
        }
    }
}

// -- Deficit on Home --------------------------------------------------------------------

@Composable
internal fun HomeDeficitStep(
    selected: HomeDeficitSource,
    healthConnected: Boolean,
    onSelect: (HomeDeficitSource) -> Unit,
    onContinue: () -> Unit
) {
    OnboardingPage(
        title = stringResource(R.string.home_deficit_question),
        subtitle = stringResource(R.string.home_deficit_subtitle),
        footer = { OnboardingFooter(text = stringResource(R.string.action_continue), onClick = onContinue) }
    ) {
        HomeDeficitPicker(selected, healthConnected, onSelect)
    }
}
