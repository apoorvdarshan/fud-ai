package com.apoorvdarshan.calorietracker.ui.wrapped

import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.wrapped.Wrapped2026

/**
 * The Progress banner's data: present only during the season, for someone who qualifies and
 * has not hidden Wrapped. Follows the hidden switch, so Hide removes the banner at once.
 */
@Composable
fun rememberWrappedBannerData(container: AppContainer): WrappedData? {
    val hidden by container.prefs.wrapped2026Hidden.collectAsState(initial = true)
    val data by produceState<WrappedData?>(null, container, hidden) {
        value = if (hidden) null else WrappedLoader.bannerData(container)
    }
    return data
}

/**
 * "Your 2026 Wrapped" at the top of Progress › Progress: opens the stories again any time in
 * the season, without the pop-ups after them and without touching the launch showing.
 */
@Composable
fun WrappedProgressBanner(data: WrappedData, container: AppContainer) {
    var open by rememberSaveable { mutableStateOf(false) }
    var card by rememberSaveable { mutableIntStateOf(0) }
    var confirmHide by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val animate = !rememberAnimationsDisabled()
    // Read only while drawing, so the moving gradient never recomposes the banner (and its tap
    // handling) on every frame.
    val shift: State<Float> = if (animate) {
        val smooth = rememberInfiniteTransition(label = "wrappedBanner")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(6_000, easing = LinearEasing)), label = "shift")
        // 30 steps a second: each one redraws all of Progress and the glass over it.
        remember(smooth) { derivedStateOf { (smooth.value * 180).toInt() / 180f } }
    } else {
        remember { mutableFloatStateOf(0.3f) }
    }
    val title = stringResource(R.string.wrapped_banner_title)
    // The whole banner, mascot and play button included, is one tap target; the (x) sits on
    // top of it and takes its own taps.
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(24.dp))
            .drawBehind {
                val width = size.width
                val s = shift.value
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFFF375F), Color(0xFFAF52DE), Color(0xFFFF9500), Color(0xFFFF375F)),
                        start = Offset(-width + s * width * 2, 0f),
                        end = Offset(s * width * 2, size.height),
                        tileMode = TileMode.Mirror
                    )
                )
                drawCircle(Color.White.copy(alpha = 0.12f), size.height * 0.9f, Offset(width * 0.85f, size.height * 0.1f))
            }
            .clickable(role = Role.Button, onClickLabel = title) {
                card = 0
                open = true
            }
            .testTag("progress.wrappedBanner")
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = 20.dp, end = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    title,
                    style = TextStyle(color = Color.White, fontWeight = FontWeight.Black, fontSize = 21.sp),
                    maxLines = 1,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(14.sp, 21.sp, 1.sp)
                )
                BasicText(
                    stringResource(R.string.wrapped_banner_body),
                    style = TextStyle(color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp),
                    maxLines = 2
                )
            }
            Box(contentAlignment = Alignment.BottomEnd) {
                Image(painterResource(R.drawable.voice_mascot), contentDescription = null, modifier = Modifier.size(76.dp))
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFFFF375F), modifier = Modifier.size(20.dp))
                }
            }
        }
        // Hide for good, after a confirmation (shared/wrapped/README.md, "Hiding Wrapped").
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 4.dp, end = 4.dp)
                .size(36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.wrapped_hide_action)) { confirmHide = true }
                .testTag("progress.wrappedBanner.hide"),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.wrapped_hide_action),
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
    if (open) {
        WrappedStoryOrLoading(data, onClose = { open = false }, startCard = card, onCardChange = { card = it })
    }
    if (confirmHide) {
        GlassAlertDialog(
            onDismissRequest = { confirmHide = false },
            title = { Text(stringResource(R.string.wrapped_hide_title)) },
            text = { Text(stringResource(R.string.wrapped_hide_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmHide = false
                        scope.launch { WrappedNotifications.setHidden(context.applicationContext, container, hidden = true) }
                    },
                    modifier = Modifier.testTag("progress.wrappedBanner.hideConfirm")
                ) { Text(stringResource(R.string.wrapped_hide_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmHide = false }) { Text(stringResource(R.string.wrapped_hide_cancel)) }
            }
        )
    }
}

/**
 * Settings › Tracking & notifications: "Fud AI Wrapped", on by default and shown only in the
 * season. Off hides it like the banner's (x); on brings the banner back (and the automatic
 * showing and notification, unless Wrapped was already completed).
 */
@Composable
fun WrappedSettingsRow(container: AppContainer) {
    if (!Wrapped2026.isInSeason(java.time.LocalDate.now())) return
    val hidden by container.prefs.wrapped2026Hidden.collectAsState(initial = false)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    com.apoorvdarshan.calorietracker.ui.settings.SectionCard {
        com.apoorvdarshan.calorietracker.ui.settings.ToggleRow(
            stringResource(R.string.wrapped_setting_title),
            checked = !hidden,
            icon = Icons.Outlined.Celebration,
            subtitle = stringResource(R.string.wrapped_setting_subtitle),
            switchModifier = Modifier.testTag("settings.wrapped.enabled"),
            onChange = { on -> scope.launch { WrappedNotifications.setHidden(context.applicationContext, container, hidden = !on) } }
        )
    }
}

/** Debug builds: the stories and pop-ups on demand (see [WrappedDebug]); nothing is saved. */
@Composable
fun WrappedDebugHost(container: AppContainer) {
    val request by WrappedDebug.request.collectAsState()
    val current = request ?: return
    var followUp by remember(current) { mutableStateOf(current.followUp) }
    val data by produceState<WrappedData?>(null, current) {
        value = if (current.real) runCatching { WrappedLoader.load(container) }.getOrNull() else WrappedDebug.sample(current.sparse)
    }
    val step = followUp
    key(current) {
        if (step != null) {
            WrappedFollowUps(container, startStep = step, persist = false, forcePlans = true, onFinished = { WrappedDebug.request.value = null })
        } else {
            data?.let { WrappedStory(it, onClose = { followUp = 0 }, startCard = current.startCard) }
        }
    }
}