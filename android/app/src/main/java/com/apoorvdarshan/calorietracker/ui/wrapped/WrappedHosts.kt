package com.apoorvdarshan.calorietracker.ui.wrapped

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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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

/** The Progress banner's data: present only during the season, for someone who qualifies. */
@Composable
fun rememberWrappedBannerData(container: AppContainer): WrappedData? {
    val data by produceState<WrappedData?>(null, container) { value = WrappedLoader.bannerData(container) }
    return data
}

/**
 * "Your 2026 Wrapped" at the top of Progress › Progress: opens the stories again any time in
 * the season, without the pop-ups after them and without touching the launch showing.
 */
@Composable
fun WrappedProgressBanner(data: WrappedData) {
    var open by rememberSaveable { mutableStateOf(false) }
    val animate = !rememberAnimationsDisabled()
    val shift = if (animate) {
        val transition = rememberInfiniteTransition(label = "wrappedBanner")
        val value by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(6_000, easing = LinearEasing)), label = "shift")
        value
    } else 0.3f
    Row(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(24.dp))
            .drawBehind {
                val width = size.width
                drawRect(
                    Brush.linearGradient(
                        listOf(Color(0xFFFF375F), Color(0xFFAF52DE), Color(0xFFFF9500), Color(0xFFFF375F)),
                        start = Offset(-width + shift * width * 2, 0f),
                        end = Offset(shift * width * 2, size.height),
                        tileMode = TileMode.Mirror
                    )
                )
                drawCircle(Color.White.copy(alpha = 0.12f), size.height * 0.9f, Offset(width * 0.85f, size.height * 0.1f))
            }
            .clickable(role = Role.Button) { open = true }
            .testTag("progress.wrappedBanner")
            .padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                stringResource(R.string.wrapped_banner_title),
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
    if (open) WrappedStory(data, onClose = { open = false })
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