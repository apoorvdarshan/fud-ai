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
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.TextUnit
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
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.settings.SectionCard
import com.apoorvdarshan.calorietracker.ui.settings.SettingRow
import com.apoorvdarshan.calorietracker.ui.settings.SettingsDetailHeader
import com.apoorvdarshan.calorietracker.ui.settings.SettingsDivider
import com.apoorvdarshan.calorietracker.ui.settings.SettingsFootnote
import com.apoorvdarshan.calorietracker.ui.settings.ToggleRow
import com.apoorvdarshan.calorietracker.ui.settings.settingsGrey
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.delay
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
                .padding(horizontal = AppLayout.SideMargin),
            contentPadding = PaddingValues(top = 14.dp, bottom = BottomNavScrollPadding),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
        ) {
            item {
                SettingsDetailHeader(stringResource(R.string.nav_settings), stringResource(R.string.bluetooth_scale_title), onBack)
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

    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
        WithFooter(stringResource(R.string.bluetooth_scale_enable_footer)) {
            SectionCard {
                ToggleRow(
                    label = stringResource(R.string.bluetooth_scale_enable),
                    checked = state.isEnabled,
                    icon = Icons.Outlined.MonitorWeight,
                    color = AppMeaning.Body,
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
        }
        WithFooter(
            stringResource(R.string.bluetooth_scale_supported_footer) + " " + stringResource(R.string.bluetooth_scale_body_fat_note)
        ) {
            SectionCard(title = stringResource(R.string.bluetooth_scale_supported)) {
                val columns = if (stacksForLargeText) 1 else 2
                Column(
                    Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BluetoothScaleText.supportedNames(stringResource(R.string.bluetooth_scale_standard)).chunked(columns).forEach { names ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            names.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)) }
                            if (names.size < columns) Spacer(Modifier.weight(1f))
                        }
                    }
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
        if (footer != null) SettingsFootnote(footer)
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
                    SettingsDivider(AppLayout.CardPadding)
                    ActionRow(
                        stringResource(R.string.bluetooth_scale_forget),
                        color = MaterialTheme.colorScheme.error,
                        tag = "bluetoothScale.forget",
                        onClick = manager::forgetScale
                    )
                }
                state.isSearching -> {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = AppLayout.CardPadding, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AppColors.Calorie)
                        Text(
                            stringResource(R.string.bluetooth_scale_searching),
                            style = MaterialTheme.typography.bodyLarge,
                            color = settingsGrey
                        )
                    }
                    Problem(state.availability, Modifier.padding(horizontal = AppLayout.CardPadding).padding(bottom = 12.dp))
                    state.candidates.sortedByDescending { it.signal }.forEach { candidate ->
                        SettingsDivider(AppLayout.CardPadding)
                        CandidateRow(candidate, metric) {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            manager.pair(candidate)
                        }
                    }
                    SettingsDivider(AppLayout.CardPadding)
                    ActionRow(stringResource(R.string.bluetooth_scale_stop), color = AppColors.Calorie, onClick = manager::endSearch)
                }
                else -> Column(
                    Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppPrimaryButton(
                        stringResource(R.string.bluetooth_scale_find),
                        onClick = onFind,
                        modifier = Modifier.testTag("bluetoothScale.find")
                    )
                    Problem(state.availability)
                }
            }
        }
    }
}

@Composable
private fun ActionRow(
    text: String,
    color: Color,
    tag: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) = SettingRow(
    text, "",
    modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
    labelColor = color,
    showArrow = false,
    trailing = trailing,
    onClick = onClick
)

@Composable
private fun PairedRow(scale: PairedScale, state: BluetoothScaleState, metric: Boolean) {
    Column(
        Modifier
            .padding(horizontal = AppLayout.CardPadding)
            .padding(top = 4.dp, bottom = 12.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ScaleRow(scale.family, scale.name, state.liveWeightKg, metric)
        if (problemText(state.availability).isNotEmpty()) {
            Problem(state.availability)
        } else {
            AppStatusTag(stringResource(R.string.bluetooth_scale_ready), icon = Icons.Filled.CheckCircle)
        }
    }
}

@Composable
private fun CandidateRow(candidate: ScaleCandidate, metric: Boolean, onClick: () -> Unit) {
    val hint = if (candidate.weightKg == null) stringResource(R.string.bluetooth_scale_tap_to_use) else ""
    ScaleRow(
        candidate.family,
        listOf(candidate.name, hint).filter { it.isNotEmpty() }.joinToString("\n"),
        candidate.weightKg,
        metric,
        Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("bluetoothScale.candidate")
            .padding(horizontal = AppLayout.CardPadding)
    )
}

/** A scale by its brand, with the weight it shows right now. */
@Composable
private fun ScaleRow(family: ScaleFamily, detail: String, weightKg: Double?, metric: Boolean, modifier: Modifier = Modifier) {
    val stacked = stacksForLargeText
    Column(modifier) {
        AppRow(
            familyName(family),
            icon = Icons.Outlined.MonitorWeight,
            color = AppMeaning.Body,
            subtitle = detail.ifEmpty { null },
            trailing = if (weightKg != null && !stacked) ({ ScaleWeight(weightKg, metric) }) else null
        )
        if (weightKg != null && stacked) ScaleWeight(weightKg, metric)
    }
}

/** A weight as a big number with its unit small and grey beside it. */
@Composable
private fun ScaleWeight(weightKg: Double?, metric: Boolean, modifier: Modifier = Modifier, size: TextUnit = 22.sp) {
    val parts = weightKg?.let { BluetoothScaleText.weight(it, metric).split(" ") } ?: listOf("–")
    Row(modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            parts[0],
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            fontSize = size,
            lineHeight = size * 1.15f,
            fontWeight = FontWeight.Bold,
            color = if (weightKg == null) settingsGrey else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.alignByBaseline()
        )
        if (parts.size > 1) {
            Text(
                parts[1],
                fontSize = maxOf(size.value / 2, 13f).sp,
                fontWeight = FontWeight.SemiBold,
                color = settingsGrey,
                modifier = Modifier.alignByBaseline()
            )
        }
    }
}

/** Why the scale cannot be heard right now, with the way out where there is one. */
@Composable
private fun Problem(availability: ScaleAvailability, modifier: Modifier = Modifier, centered: Boolean = false) {
    val text = problemText(availability)
    if (text.isEmpty()) return
    val context = LocalContext.current
    Column(
        modifier,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    ) {
        ProblemText(text)
        problemSettings(context, availability)?.let { settings ->
            Text(
                stringResource(R.string.voice_action_open_settings),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.Calorie,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) {
                        // A phone without that settings screen simply keeps the message.
                        runCatching { context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight()
            )
        }
    }
}

/** What keeps the scale from being heard: an amber mark and readable text. */
@Composable
private fun ProblemText(text: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Warning, null, tint = AppMeaning.Warning, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
    }
}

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
            ActionRow(
                stringResource(R.string.bluetooth_scale_copy_details), AppColors.Calorie, "bluetoothScale.copyDetails",
                trailing = if (copiedAt == null) null else {
                    { AppStatusTag(stringResource(R.string.bluetooth_scale_copied), icon = Icons.Filled.Check) }
                }
            ) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(
                    ClipData.newPlainText("Bluetooth scale details", manager.searchDetails(BluetoothScaleText.detailsHeader()))
                )
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                copiedAt = System.nanoTime()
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin).padding(bottom = 16.dp)) {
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
                    Spacer(Modifier.height(AppLayout.CardSpacing))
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
    Column(verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
        AppCard(padding = PaddingValues(horizontal = AppLayout.CardPadding, vertical = 24.dp)) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AppIconTile(Icons.Filled.MonitorWeight, color = AppMeaning.Body, size = 56.dp)
                WeighInContent(state, metric, onSetUp)
            }
        }
        state.notice?.let { notice -> NoticeInSheet(notice, metric, manager) }
    }
}

@Composable
private fun WeighInContent(state: BluetoothScaleState, metric: Boolean, onSetUp: () -> Unit) {
    when {
        // Nothing to listen to yet: the way to choose a scale.
        !state.isEnabled || state.pairedScale == null -> {
            WeighInHint(R.string.bluetooth_scale_summary)
            AppPrimaryButton(
                stringResource(if (state.isEnabled) R.string.bluetooth_scale_find else R.string.bluetooth_scale_set_up),
                onClick = onSetUp,
                modifier = Modifier.testTag("bluetoothScale.weighIn.setUp")
            )
        }
        problemText(state.availability).isNotEmpty() -> Problem(state.availability, centered = true)
        else -> {
            ScaleWeight(state.liveWeightKg, metric, Modifier.testTag("bluetoothScale.weighIn.weight"), size = 56.sp)
            state.loggedBodyFat?.let { bodyFat ->
                Text(
                    stringResource(R.string.progress_metric_body_fat) + " " + BluetoothScaleText.percent(bodyFat),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("bluetoothScale.weighIn.bodyFat")
                )
            }
            if (state.bodyFatUnreadable) {
                ProblemText(stringResource(R.string.bluetooth_scale_barefoot), Modifier.testTag("bluetoothScale.weighIn.barefoot"))
            }
            if (state.weighInComplete) {
                AppStatusTag(stringResource(R.string.bluetooth_scale_step_off), icon = Icons.Filled.CheckCircle)
            } else if (state.liveWeightKg == null) {
                // With a weight on the display there is nothing left to ask for.
                WeighInHint(if (state.hearsScale) R.string.bluetooth_scale_ready else R.string.bluetooth_scale_wake_hint)
            }
        }
    }
}

@Composable
private fun WeighInHint(@StringRes text: Int) = Text(
    stringResource(text),
    style = MaterialTheme.typography.bodyMedium,
    color = settingsGrey,
    textAlign = TextAlign.Center
)

/** "Logged … Undo", or the question about a reading, inside the weigh-in sheet: the
 *  app-wide card is behind it. */
@Composable
private fun NoticeInSheet(notice: ScaleNotice, metric: Boolean, manager: BluetoothScaleManager) {
    AppCard(
        Modifier
            .testTag("bluetoothScale.weighIn.notice")
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        ScaleNoticeCard(notice, metric, manager)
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
            AppIconTile(Icons.Outlined.MonitorWeight, color = AppMeaning.Body)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.bluetooth_scale_enable),
                fontSize = 20.sp,
                lineHeight = 26.sp,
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
            Icon(Icons.Filled.CheckCircle, null, tint = AppMeaning.Food)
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
                AppIconTile(Icons.Filled.MonitorWeight, color = AppMeaning.Body)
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
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (prominent) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (prominent) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            maxLines = 1
        )
    }
}
