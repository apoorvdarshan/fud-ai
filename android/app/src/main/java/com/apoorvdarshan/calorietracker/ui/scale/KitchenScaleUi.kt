package com.apoorvdarshan.calorietracker.ui.scale

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.services.scale.KitchenScaleAmount
import com.apoorvdarshan.calorietracker.services.scale.KitchenScaleManager
import com.apoorvdarshan.calorietracker.services.scale.KitchenScaleModel
import com.apoorvdarshan.calorietracker.services.scale.KitchenScalePhase
import com.apoorvdarshan.calorietracker.services.scale.KitchenScaleState
import com.apoorvdarshan.calorietracker.services.scale.ScaleAvailability
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.settings.settingsGrey
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.text.NumberFormat
import kotlin.math.abs
import kotlinx.coroutines.flow.first

/**
 * The small button under a food amount. Bluetooth is first asked for when it is tapped.
 *
 * Android 11 and older only find Bluetooth devices for an app that holds Location. That is never
 * asked for here, so the button only shows there when it was allowed for the bathroom scale.
 */
@Composable
internal fun KitchenScaleButton(
    modifier: Modifier = Modifier,
    /** The unit the amount is typed in. */
    unit: ServingUnitOption = ServingUnitOption.grams,
    onUse: (Double) -> Unit
) {
    val container = (LocalContext.current.applicationContext as? FudAIApp)?.container ?: return
    val radio = container.kitchenScaleRadio
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && radio.missingPermissions().isNotEmpty()) return
    val focusManager = LocalFocusManager.current
    var showsScale by rememberSaveable { mutableStateOf(false) }
    // Without the permission the sheet says what is missing, and how to put it right.
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { showsScale = true }
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button) {
                focusManager.clearFocus(force = true)
                val missing = radio.missingPermissions()
                if (missing.isEmpty()) showsScale = true else permissions.launch(missing)
            }
            .heightIn(min = 48.dp)
            .testTag("food.kitchenScale"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.MonitorWeight, null, tint = AppColors.Calorie, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.kitchen_scale_use), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie)
    }
    if (showsScale) {
        KitchenScaleSheet(container, KitchenScaleAmount.unitFor(unit), onUse, onDismiss = { showsScale = false })
    }
}

/** Finds a kitchen scale, shows its weight as it changes, and hands a steady one back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KitchenScaleSheet(container: AppContainer, unit: ServingUnitOption, onUse: (Double) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val manager = remember {
        KitchenScaleManager(
            scope, container.kitchenScaleRadio,
            remembered = { container.prefs.kitchenScale.first() },
            remember = container.prefs::setKitchenScale
        )
    }
    // Lets go of the scale while Fud AI is out of sight, so its own app can reach it.
    LifecycleStartEffect(manager) {
        manager.start()
        onStopOrDispose { manager.stop() }
    }
    val state by manager.state.collectAsState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        KitchenScaleContent(state, unit, manager, onUse = {
            onUse(it)
            onDismiss()
        }, onCancel = onDismiss)
    }
}

@Composable
internal fun KitchenScaleContent(
    state: KitchenScaleState,
    unit: ServingUnitOption,
    manager: KitchenScaleManager,
    onUse: (Double) -> Unit,
    onCancel: () -> Unit
) {
    val isLive = state.phase == KitchenScalePhase.CONNECTED && !state.isUnreadable
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppLayout.SideMargin)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.kitchen_scale_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
            )
            TextButton(onClick = onCancel, modifier = Modifier.testTag("kitchenScale.cancel")) {
                Text(stringResource(R.string.action_cancel), color = AppColors.Calorie)
            }
        }
        AppCard {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val problem = problemText(state.availability)
                when {
                    problem != null -> Problem(problem, state.availability)
                    isLive -> Live(state, unit, manager, onUse)
                    else -> Search(state, manager)
                }
            }
        }
        if (!isLive) Supported()
    }
}

// -- The weight ------------------------------------------------------------------------------

@Composable
private fun Live(state: KitchenScaleState, unit: ServingUnitOption, manager: KitchenScaleManager, onUse: (Double) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val grams = state.weight.grams
    Text(
        grams?.let { amount(it, unit) } ?: "–",
        style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
        fontSize = 52.sp,
        lineHeight = 60.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        color = if (grams == null) settingsGrey else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("kitchenScale.weight")
    )
    if (grams != null) {
        AppStatusTag(
            stringResource(if (state.isSettled) R.string.kitchen_scale_steady else R.string.kitchen_scale_settling),
            icon = if (state.isSettled) Icons.Filled.CheckCircle else Icons.Filled.MoreHoriz,
            color = if (state.isSettled) AppMeaning.Food else AppMeaning.Warning
        )
    }
    val usable = KitchenScaleAmount.usable(grams, state.isSettled)
    AppPrimaryButton(
        stringResource(R.string.kitchen_scale_use_weight, amount(maxOf(grams ?: 0.0, 0.0), unit)),
        onClick = {
            usable?.let {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onUse(it)
            }
        },
        modifier = Modifier.testTag("kitchenScale.use"),
        enabled = usable != null
    )
    AppSecondaryButton(
        stringResource(R.string.kitchen_scale_tare),
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            manager.tare()
        },
        modifier = Modifier.testTag("kitchenScale.tare"),
        enabled = grams != null
    )
    Note(stringResource(R.string.kitchen_scale_tare_note))
    OtherScale(manager)
}

private fun amount(grams: Double, unit: ServingUnitOption): String {
    val value = grams / unit.gramsPerUnit
    val number = NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = if (unit.isGramUnit || abs(value) >= 10) 1 else 2
    }
    return number.format(value) + " " + unit.unit
}

// -- Finding the scale -------------------------------------------------------------------------

@Composable
private fun Search(state: KitchenScaleState, manager: KitchenScaleManager) {
    val haptic = LocalHapticFeedback.current
    val scale = state.scale
    when {
        state.isUnreadable -> Notice(stringResource(R.string.kitchen_scale_unreadable), "kitchenScale.unreadable")
        state.phase == KitchenScalePhase.LOST -> Notice(stringResource(R.string.kitchen_scale_lost), "kitchenScale.lost")
        state.searchIsLong && state.found.isEmpty() -> Notice(stringResource(R.string.kitchen_scale_not_found), "kitchenScale.notFound")
    }
    if (state.unreadableName != null && scale == null) {
        Notice(stringResource(R.string.kitchen_scale_not_yet, state.unreadableName))
    }
    if (!state.isUnreadable) {
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AppColors.Calorie)
            Text(
                stringResource(
                    if (state.phase == KitchenScalePhase.CONNECTING) R.string.kitchen_scale_connecting else R.string.kitchen_scale_searching
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = settingsGrey
            )
        }
    }
    if (scale != null) {
        AppRow(scale.name, icon = Icons.Filled.MonitorWeight, subtitle = scale.model.soldAs)
        OtherScale(manager)
    } else {
        state.found.forEach { found ->
            AppRow(
                found.name,
                Modifier
                    .clickable(role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        manager.use(found)
                    }
                    .testTag("kitchenScale.found"),
                icon = Icons.Filled.MonitorWeight,
                subtitle = stringResource(R.string.kitchen_scale_tap_to_use)
            )
        }
    }
    if (!state.isUnreadable && state.phase != KitchenScalePhase.CONNECTING) Note(stringResource(R.string.kitchen_scale_search_note))
}

@Composable
private fun OtherScale(manager: KitchenScaleManager) = TextButton(
    onClick = manager::useAnotherScale,
    modifier = Modifier.testTag("kitchenScale.other")
) {
    Text(stringResource(R.string.kitchen_scale_other), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie)
}

@Composable
private fun Supported() = AppCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    AppCardHeader(stringResource(R.string.kitchen_scale_supported))
    Note(stringResource(R.string.kitchen_scale_supported_note))
    KitchenScaleModel.entries.forEach { Text(it.soldAs, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun Note(text: String) =
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = settingsGrey, modifier = Modifier.fillMaxWidth())

@Composable
private fun Notice(text: String, tag: String = "") = Row(
    Modifier.fillMaxWidth().testTag(tag),
    horizontalArrangement = Arrangement.spacedBy(8.dp)
) {
    Icon(Icons.Filled.Warning, null, tint = AppMeaning.Warning, modifier = Modifier.size(20.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
}

/** Why the scale can't be heard right now, with the way out where there is one. */
@Composable
private fun Problem(text: String, availability: ScaleAvailability) {
    val context = LocalContext.current
    Notice(text, "kitchenScale.problem")
    val settings = when (availability) {
        ScaleAvailability.POWERED_OFF -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        ScaleAvailability.UNAUTHORIZED ->
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        ScaleAvailability.LOCATION_OFF -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        else -> return
    }
    AppSecondaryButton(stringResource(R.string.voice_action_open_settings), onClick = {
        // A phone without that settings screen simply keeps the message.
        runCatching { context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    })
}

@Composable
private fun problemText(availability: ScaleAvailability): String? = when (availability) {
    ScaleAvailability.POWERED_OFF -> stringResource(R.string.kitchen_scale_problem_off)
    ScaleAvailability.UNAUTHORIZED, ScaleAvailability.NEEDS_LOCATION_PERMISSION -> stringResource(R.string.kitchen_scale_problem_unauthorized)
    ScaleAvailability.LOCATION_OFF -> stringResource(R.string.bluetooth_scale_problem_location_off)
    ScaleAvailability.UNSUPPORTED -> stringResource(R.string.kitchen_scale_problem_unsupported)
    ScaleAvailability.UNKNOWN, ScaleAvailability.READY -> null
}
