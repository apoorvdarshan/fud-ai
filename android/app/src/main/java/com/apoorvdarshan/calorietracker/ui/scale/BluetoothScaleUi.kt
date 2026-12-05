package com.apoorvdarshan.calorietracker.ui.scale

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.scale.BluetoothScaleManager
import com.apoorvdarshan.calorietracker.services.scale.BluetoothScaleState
import com.apoorvdarshan.calorietracker.services.scale.PairedScale
import com.apoorvdarshan.calorietracker.services.scale.ScaleAvailability
import com.apoorvdarshan.calorietracker.services.scale.ScaleCandidate
import com.apoorvdarshan.calorietracker.services.scale.ScaleDecoder
import com.apoorvdarshan.calorietracker.services.scale.ScaleFamily
import com.apoorvdarshan.calorietracker.services.scale.ScaleNotice
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.settings.SectionCard
import com.apoorvdarshan.calorietracker.ui.settings.ToggleRow
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale

/** Text shared by the Bluetooth scale screens. */
object BluetoothScaleText {
    /** A weight in the user's unit, the way the rest of the app writes one: "72.35 kg" or "159.5 lbs". */
    fun weight(kilograms: Double, metric: Boolean): String =
        if (metric) {
            // One decimal, and a second one only where the scale gave it.
            val text = String.format(Locale.US, "%.2f", kilograms)
            (if (text.endsWith("0")) text.dropLast(1) else text) + " kg"
        } else {
            String.format(Locale.US, "%.1f lbs", kilograms * ScaleDecoder.POUNDS_PER_KILOGRAM)
        }

    /** A body-fat fraction as the app writes one: "17.1%". */
    fun percent(fraction: Double): String = String.format(Locale.US, "%.1f%%", fraction * 100)

    /** One line per brand, without the repeats of formats that share a brand. [standard]
     *  stands for the scales that follow the Bluetooth standard and have no brand to show. */
    fun supportedNames(standard: String): List<String> =
        ScaleFamily.entries.map { it.brand ?: standard }.distinct()

    /** What tells one copied report from another: the app, the phone and the moment. */
    fun detailsHeader(now: Instant = Instant.now()): String =
        "Fud AI ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} · " +
            "${Build.MANUFACTURER} ${Build.MODEL} · $now"
}

/** The brand a scale format is known by; scales that follow the Bluetooth standard have
 *  none, so they get a generic name. */
@Composable
private fun familyName(family: ScaleFamily): String =
    family.brand ?: stringResource(R.string.bluetooth_scale_standard)

/** Why the scale cannot be heard right now; empty when nothing is in the way. */
@Composable
private fun problemText(availability: ScaleAvailability): String = when (availability) {
    ScaleAvailability.POWERED_OFF -> stringResource(R.string.bluetooth_scale_problem_off)
    ScaleAvailability.UNAUTHORIZED -> stringResource(R.string.bluetooth_scale_problem_unauthorized)
    ScaleAvailability.NEEDS_LOCATION_PERMISSION -> stringResource(R.string.bluetooth_scale_problem_location_permission)
    ScaleAvailability.LOCATION_OFF -> stringResource(R.string.bluetooth_scale_problem_location_off)
    ScaleAvailability.UNSUPPORTED -> stringResource(R.string.bluetooth_scale_problem_unsupported)
    ScaleAvailability.UNKNOWN, ScaleAvailability.READY -> ""
}

/** The system screen where the problem is put right, where there is one. */
private fun problemSettings(context: Context, availability: ScaleAvailability): Intent? = when (availability) {
    ScaleAvailability.POWERED_OFF -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    ScaleAvailability.UNAUTHORIZED, ScaleAvailability.NEEDS_LOCATION_PERMISSION ->
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    ScaleAvailability.LOCATION_OFF -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    ScaleAvailability.UNSUPPORTED, ScaleAvailability.UNKNOWN, ScaleAvailability.READY -> null
}

/**
 * Runs an action that is about to use Bluetooth, asking for the permission first when it
 * is missing. The action runs either way: without the permission the screen then says
 * what is missing, and how to put it right.
 */
@Composable
private fun rememberBluetoothGate(container: AppContainer): (action: () -> Unit) -> Unit {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        container.bluetoothScale.radioChanged()
        pending?.invoke()
        pending = null
    }
    return { action ->
        val missing = container.scaleRadio.missingPermissions()
        if (missing.isEmpty()) {
            action()
        } else {
            pending = action
            launcher.launch(missing)
        }
    }
}

// -- Settings ------------------------------------------------------------------------------

/** What the Bluetooth Scale row in Settings shows beside its name. */
@Composable
fun bluetoothScaleSummary(state: BluetoothScaleState): String {
    val scale = state.pairedScale ?: return stringResource(R.string.bluetooth_scale_set_up)
    return if (state.isEnabled) familyName(scale.family) else stringResource(R.string.voice_off)
}

/** Settings › Health & Data › Bluetooth Scale: turn the feature on, choose the scale, and
 *  see which scales can be read. */
@Composable
fun BluetoothScaleSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val manager = container.bluetoothScale
    DisposableEffect(manager) {
        manager.setWatched(true)
        onDispose {
            manager.setWatched(false)
            manager.endSearch()
        }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = BottomNavScrollPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onBack)
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = AppColors.Calorie,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.nav_settings), color = AppColors.Calorie, fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                Text(
                    stringResource(R.string.bluetooth_scale_title),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            item { BluetoothScaleSettingsBody(container) }
        }
    }
}

/** The settings themselves, shared by the Settings screen and the weigh-in sheet. */
@Composable
private fun BluetoothScaleSettingsBody(container: AppContainer, modifier: Modifier = Modifier) {
    val manager = container.bluetoothScale
    val state by manager.state.collectAsState()
    val weightUnit by container.prefs.weightUnit.collectAsState(initial = "kg")
    val metric = weightUnit == "kg"
    val withBluetooth = rememberBluetoothGate(container)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        WithFooter(stringResource(R.string.bluetooth_scale_enable_footer)) {
            SectionCard {
                ToggleRow(
                    label = stringResource(R.string.bluetooth_scale_enable),
                    checked = state.isEnabled,
                    icon = Icons.Outlined.MonitorWeight,
                    switchModifier = Modifier.testTag("bluetoothScale.enabled"),
                    onChange = { enabled ->
                        // With a scale already chosen, turning it on starts listening.
                        if (enabled && state.pairedScale != null) withBluetooth { manager.setEnabled(true) } else manager.setEnabled(enabled)
                    }
                )
            }
        }
        if (state.isEnabled) {
            MyScaleSection(state, metric, manager, onFind = { withBluetooth { manager.beginSearch() } })
            val trained by container.prefs.bluetoothScaleTrained.collectAsState(initial = false)
            val scope = rememberCoroutineScope()
            WithFooter(stringResource(R.string.bluetooth_scale_trained_footer)) {
                SectionCard(title = stringResource(R.string.progress_metric_body_fat)) {
                    ToggleRow(
                        label = stringResource(R.string.bluetooth_scale_trained),
                        checked = trained,
                        icon = Icons.Outlined.FitnessCenter,
                        switchModifier = Modifier.testTag("bluetoothScale.trained"),
                        onChange = { on -> scope.launch { container.prefs.setBluetoothScaleTrained(on) } }
                    )
                }
            }
        }
        WithFooter(
            stringResource(R.string.bluetooth_scale_supported_footer) + " " + stringResource(R.string.bluetooth_scale_body_fat_note)
        ) {
            SectionCard(title = stringResource(R.string.bluetooth_scale_supported)) {
                BluetoothScaleText.supportedNames(stringResource(R.string.bluetooth_scale_standard)).forEachIndexed { index, name ->
                    if (index > 0) HorizontalDivider()
                    Text(
                        name,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp)
                    )
                }
            }
        }
        DetailsSection(manager)
    }
}

@Composable
private fun WithFooter(footer: String?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        content()
        if (footer != null) {
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun MyScaleSection(state: BluetoothScaleState, metric: Boolean, manager: BluetoothScaleManager, onFind: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val paired = state.pairedScale
    val footer = when {
        paired != null || !state.isSearching -> null
        state.candidates.isEmpty() -> stringResource(R.string.bluetooth_scale_wake_hint)
        else -> stringResource(R.string.bluetooth_scale_pick_hint)
    }
    WithFooter(footer) {
        SectionCard(title = stringResource(R.string.bluetooth_scale_my_scale)) {
            when {
                paired != null -> {
                    PairedRow(paired, state, metric)
                    HorizontalDivider()
                    ActionRow(
                        stringResource(R.string.bluetooth_scale_forget),
                        color = MaterialTheme.colorScheme.error,
                        tag = "bluetoothScale.forget",
                        onClick = manager::forgetScale
                    )
                }
                state.isSearching -> {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AppColors.Calorie)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.bluetooth_scale_searching),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                    Problem(state.availability, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
                    state.candidates.sortedByDescending { it.signal }.forEach { candidate ->
                        HorizontalDivider()
                        CandidateRow(candidate, metric) {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            manager.pair(candidate)
                        }
                    }
                    HorizontalDivider()
                    ActionRow(stringResource(R.string.bluetooth_scale_stop), color = AppColors.Calorie, onClick = manager::endSearch)
                }
                else -> {
                    ActionRow(
                        stringResource(R.string.bluetooth_scale_find),
                        color = AppColors.Calorie,
                        tag = "bluetoothScale.find",
                        bold = true,
                        onClick = onFind
                    )
                    Problem(state.availability, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun ActionRow(text: String, color: Color, tag: String? = null, bold: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp)
    )
}

@Composable
private fun PairedRow(scale: PairedScale, state: BluetoothScaleState, metric: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(familyName(scale.family), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (scale.name.isNotEmpty()) Caption(scale.name)
            if (problemText(state.availability).isNotEmpty()) {
                Problem(state.availability)
            } else {
                Caption(stringResource(R.string.bluetooth_scale_ready))
            }
        }
        state.liveWeightKg?.let { LiveWeight(it, metric) }
    }
}

@Composable
private fun CandidateRow(candidate: ScaleCandidate, metric: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("bluetoothScale.candidate")
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(familyName(candidate.family), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (candidate.name.isNotEmpty()) Caption(candidate.name)
            if (candidate.weightKg == null) Caption(stringResource(R.string.bluetooth_scale_tap_to_use))
        }
        candidate.weightKg?.let { LiveWeight(it, metric) }
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
}

@Composable
private fun LiveWeight(weightKg: Double, metric: Boolean) {
    Text(
        BluetoothScaleText.weight(weightKg, metric),
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.Calorie,
        modifier = Modifier.padding(start = 12.dp)
    )
}

/** Why the scale cannot be heard right now, with the way out where there is one. */
@Composable
private fun Problem(availability: ScaleAvailability, modifier: Modifier = Modifier, centered: Boolean = false) {
    val text = problemText(availability)
    if (text.isEmpty()) return
    val context = LocalContext.current
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Text(
            text,
            style = if (centered) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            color = ProblemColor,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start
        )
        problemSettings(context, availability)?.let { settings ->
            Text(
                stringResource(R.string.voice_action_open_settings),
                style = if (centered) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.Calorie,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) {
                        // A phone without that settings screen simply keeps the message.
                        runCatching { context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    .padding(vertical = 4.dp)
            )
        }
    }
}

private val ProblemColor = Color(0xFFFF9500)

@Composable
private fun DetailsSection(manager: BluetoothScaleManager) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var copiedAt by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(copiedAt) {
        if (copiedAt != null) {
            delay(2_000)
            copiedAt = null
        }
    }
    WithFooter(stringResource(R.string.bluetooth_scale_details_footer)) {
        SectionCard(title = stringResource(R.string.bluetooth_scale_not_listed)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText("Bluetooth scale details", manager.searchDetails(BluetoothScaleText.detailsHeader()))
                        )
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        copiedAt = System.nanoTime()
                    }
                    .testTag("bluetoothScale.copyDetails")
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.bluetooth_scale_copy_details),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppColors.Calorie,
                    modifier = Modifier.weight(1f)
                )
                if (copiedAt != null) {
                    Text(
                        stringResource(R.string.bluetooth_scale_copied),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                    )
                }
            }
        }
    }
}

// -- Progress ------------------------------------------------------------------------------

/**
 * "From Scale", beside Log Weight in Progress while the feature is on: the words where
 * there is room for them beside the other button, the scale alone where there is not.
 * The card it sits in presents the weigh-in, not this button: turning the feature off in
 * there takes the button away, and the sheet must not go with it.
 */
@Composable
fun BluetoothScaleLogButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.bluetooth_scale_from_scale)
    SubcomposeLayout(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("progress.bluetoothScale")
            .clearAndSetSemantics { contentDescription = label }
    ) { constraints ->
        val words = subcompose("words") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.MonitorWeight, null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie, maxLines = 1, softWrap = false)
            }
        }.first().measure(Constraints())
        val shown = if (words.width <= constraints.maxWidth) {
            words
        } else {
            subcompose("icon") {
                Icon(Icons.Filled.MonitorWeight, null, tint = AppColors.Calorie, modifier = Modifier.size(20.dp))
            }.first().measure(Constraints())
        }
        layout(shown.width, shown.height) { shown.place(0, 0) }
    }
}

/**
 * "From Scale": the weigh-in itself. It says whether the scale is being heard, shows the
 * weight as it is read, and answers it ("Logged … Undo") right there, because the app-wide
 * card is behind the sheet. Its settings open inside it, so a scale can be chosen and
 * stepped on without leaving.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BluetoothScaleWeighInSheet(container: AppContainer, onDismiss: () -> Unit) {
    val manager = container.bluetoothScale
    val state by manager.state.collectAsState()
    val weightUnit by container.prefs.weightUnit.collectAsState(initial = "kg")
    val metric = weightUnit == "kg"
    var showsSettings by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(manager) {
        manager.setWeighInSheetOpen(true)
        onDispose {
            manager.setWeighInSheetOpen(false)
            manager.endSearch()
        }
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showsSettings) {
                    IconButton(
                        onClick = {
                            manager.endSearch()
                            showsSettings = false
                        },
                        modifier = Modifier.testTag("bluetoothScale.weighIn.back")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.bluetooth_scale_from_scale),
                            tint = AppColors.Calorie
                        )
                    }
                } else {
                    IconButton(onClick = { showsSettings = true }, modifier = Modifier.testTag("bluetoothScale.weighIn.settings")) {
                        Icon(
                            Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.bluetooth_scale_title),
                            tint = AppColors.Calorie
                        )
                    }
                }
                Text(
                    stringResource(if (showsSettings) R.string.bluetooth_scale_title else R.string.bluetooth_scale_from_scale),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                )
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("bluetoothScale.weighIn.done")) {
                    Text(stringResource(R.string.action_done), color = AppColors.Calorie)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (showsSettings) {
                // A scale chosen here can report a weight while this page covers the
                // weigh-in, so what it leaves to answer is shown here too.
                state.notice?.let { notice ->
                    NoticeInSheet(notice, metric, manager)
                    Spacer(Modifier.height(12.dp))
                }
                BluetoothScaleSettingsBody(
                    container,
                    Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)
                )
            } else {
                WeighIn(state, metric, manager, onSetUp = { showsSettings = true })
            }
        }
    }
}

@Composable
private fun WeighIn(state: BluetoothScaleState, metric: Boolean, manager: BluetoothScaleManager, onSetUp: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(Icons.Filled.MonitorWeight, null, tint = AppColors.Calorie, modifier = Modifier.size(44.dp))
        when {
            // Nothing to listen to yet: the way to choose a scale.
            !state.isEnabled || state.pairedScale == null -> {
                Text(
                    stringResource(R.string.bluetooth_scale_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
                Text(
                    stringResource(if (state.isEnabled) R.string.bluetooth_scale_find else R.string.bluetooth_scale_set_up),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AppColors.Calorie)
                        .clickable(role = Role.Button, onClick = onSetUp)
                        .testTag("bluetoothScale.weighIn.setUp")
                        .defaultMinSize(minHeight = 46.dp)
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                )
            }
            problemText(state.availability).isNotEmpty() -> Problem(state.availability, centered = true)
            else -> {
                val weightKg = state.liveWeightKg
                Text(
                    weightKg?.let { BluetoothScaleText.weight(it, metric) } ?: "–",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (weightKg == null) 0.3f else 1f),
                    modifier = Modifier.testTag("bluetoothScale.weighIn.weight")
                )
                state.loggedBodyFat?.let { bodyFat ->
                    Text(
                        stringResource(R.string.progress_metric_body_fat) + " " + BluetoothScaleText.percent(bodyFat),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("bluetoothScale.weighIn.bodyFat")
                    )
                }
                if (state.bodyFatUnreadable) {
                    Text(
                        stringResource(R.string.bluetooth_scale_barefoot),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ProblemColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("bluetoothScale.weighIn.barefoot")
                    )
                }
                if (state.weighInComplete) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.CheckCircle, null, tint = AppColors.Calorie, modifier = Modifier.size(18.dp))
                        Text(
                            stringResource(R.string.bluetooth_scale_step_off),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Calorie
                        )
                    }
                } else if (weightKg == null) {
                    // With a weight on the display there is nothing left to ask for.
                    Text(
                        stringResource(if (state.hearsScale) R.string.bluetooth_scale_ready else R.string.bluetooth_scale_wake_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        state.notice?.let { notice -> NoticeInSheet(notice, metric, manager) }
    }
}

/** "Logged … Undo", or the question about a reading, inside the weigh-in sheet: the
 *  app-wide card is behind it. */
@Composable
private fun NoticeInSheet(notice: ScaleNotice, metric: Boolean, manager: BluetoothScaleManager) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bluetoothScale.weighIn.notice")
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        ScaleNoticeCard(notice, metric, manager, Modifier.padding(14.dp))
    }
}

// -- The one-time introduction ---------------------------------------------------------------

/** The one-time pop-up for people updating to the version that can read a scale: what it
 *  does, where to turn it on, and a way straight there. Only its own buttons close it. */
@Composable
fun BluetoothScaleIntroDialog(onSetUp: () -> Unit, onNotNow: () -> Unit) {
    // Where the feature is turned on, in the words the app itself shows.
    val path = listOf(
        stringResource(R.string.nav_settings),
        stringResource(R.string.settings_section_health),
        stringResource(R.string.bluetooth_scale_title),
    ).joinToString(" › ")
    FudGlassDialog(onDismissRequest = {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FudIconBubble(icon = Icons.Outlined.MonitorWeight)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.bluetooth_scale_enable),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            stringResource(R.string.bluetooth_scale_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
        Text(
            stringResource(R.string.bluetooth_scale_intro_path, path),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
        FudGlassDialogActions(
            primaryText = stringResource(R.string.bluetooth_scale_set_up),
            onPrimary = onSetUp,
            dismissText = stringResource(R.string.post_update_product_hunt_not_now),
            onDismiss = onNotNow
        )
    }
}

// -- After a weigh-in ------------------------------------------------------------------------

/**
 * The card that slides in at the top of every screen after a weigh-in: "Logged … Undo",
 * or a question when the reading is far from the last known weight. It also marks a
 * logged weigh-in with a haptic, wherever in the app the user is.
 */
@Composable
fun BoxScope.ScaleNoticeHost(container: AppContainer) {
    val manager = container.bluetoothScale
    val state by manager.state.collectAsState()
    val weightUnit by container.prefs.weightUnit.collectAsState(initial = "kg")
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(manager) {
        manager.logged.collect { haptic.performHapticFeedback(HapticFeedbackType.Confirm) }
    }
    // A short tone once the scale has given everything, so the user knows to step off
    // without looking. It follows the phone's notification volume.
    LaunchedEffect(manager) {
        manager.completed.collect {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            runCatching {
                val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 200)
                delay(400)
                tone.release()
            }
        }
    }
    // The weigh-in sheet shows the notice itself, and covers this card.
    val notice = state.notice.takeUnless { state.weighInSheetOpen }
    AnimatedContent(
        targetState = notice,
        transitionSpec = {
            (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
        },
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
            .widthIn(max = 520.dp),
        label = "scaleNotice"
    ) { shown ->
        if (shown != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bluetoothScale.notice")
                    .semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                ScaleNoticeCard(shown, weightUnit == "kg", manager, Modifier.padding(14.dp))
            }
        }
    }
}

/**
 * What a weigh-in leaves to answer: "Logged … Undo", or the question about a reading far
 * from the last known weight. The app-wide card shows it, and so does the weigh-in sheet
 * that covers that card.
 */
@Composable
fun ScaleNoticeCard(notice: ScaleNotice, metric: Boolean, manager: BluetoothScaleManager, modifier: Modifier = Modifier) {
    when (notice) {
        is ScaleNotice.Logged -> Row(
            modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Filled.CheckCircle, null, tint = AppColors.Calorie)
            val bodyFat = manager.state.collectAsState().value.loggedBodyFat
            Text(
                if (bodyFat != null) {
                    stringResource(
                        R.string.bluetooth_scale_logged_with_body_fat,
                        BluetoothScaleText.weight(notice.weightKg, metric), BluetoothScaleText.percent(bodyFat)
                    )
                } else {
                    stringResource(R.string.bluetooth_scale_logged, BluetoothScaleText.weight(notice.weightKg, metric))
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                modifier = Modifier.weight(1f)
            )
            CapsuleButton(stringResource(R.string.voice_card_undo), "bluetoothScale.notice.undo", onClick = manager::undoLoggedReading)
        }
        is ScaleNotice.NeedsConfirmation -> Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.MonitorWeight, null, tint = AppColors.Calorie)
                Text(
                    stringResource(R.string.bluetooth_scale_question, BluetoothScaleText.weight(notice.weightKg, metric)),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                CapsuleButton(stringResource(R.string.bluetooth_scale_ignore), "bluetoothScale.notice.ignore", onClick = manager::dismissNotice)
                CapsuleButton(
                    stringResource(R.string.action_log),
                    "bluetoothScale.notice.log",
                    prominent = true,
                    onClick = manager::confirmPendingReading
                )
            }
        }
    }
}

@Composable
private fun CapsuleButton(text: String, tag: String, prominent: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (prominent) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .defaultMinSize(minHeight = 34.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (prominent) Color.White else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
