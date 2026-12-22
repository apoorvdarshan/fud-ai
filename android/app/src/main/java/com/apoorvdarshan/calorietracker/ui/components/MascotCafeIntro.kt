package com.apoorvdarshan.calorietracker.ui.components

import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.FudAILinks
import com.apoorvdarshan.calorietracker.models.UpdateAsk
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateChecker
import com.apoorvdarshan.calorietracker.ui.about.TipJarRows
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material3.Button
import android.net.Uri
import android.widget.VideoView
import android.widget.MediaController
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.apoorvdarshan.calorietracker.R

internal enum class CafePage(val ask: UpdateAsk? = null) {
    Preview, Video, Community(UpdateAsk.FOLLOW), Tips(UpdateAsk.SUPPORT), Rating;

    companion object {
        /** The pages after the video, without what other pop-ups already asked. Rating always ends them. */
        fun afterVideo(askedBefore: Set<UpdateAsk>): List<CafePage> =
            listOf(Community, Tips, Rating).filter { it.ask !in askedBefore }
    }
}

/**
 * Step 0 explains the Home shortcuts, step 1 asks to follow and tip, 2 is done. Step 1 shows only
 * what no other pop-up had asked before this one opened, and step 0 is the last when that is nothing.
 */
@Composable
internal fun ShortcutUpdateDialog(container: AppContainer, step: Int, askedBefore: Set<UpdateAsk>, advance: (Int) -> Unit) {
    val asks = UpdateAsk.entries.toSet() - askedBefore
    val continues = step == 0 && PostUpdatePromptRules.settledShortcutStep(1, askedBefore) == 1
    if (step == 1) MarkAsked(container.prefs, asks)
    var tips by rememberSaveable { mutableStateOf(false) }
    val links = LocalUriHandler.current
    Dialog(onDismissRequest = { advance(2) }) {
        Surface(shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(when {
                    step == 0 -> R.string.settings_home_food_shortcuts
                    UpdateAsk.FOLLOW in asks -> R.string.about_category_community
                    else -> R.string.about_category_support
                }), style = MaterialTheme.typography.titleLarge)
                if (step == 0) {
                    Text(stringResource(R.string.shortcut_update_body))
                    if (continues) TextButton(onClick = { advance(1) }) { Text(stringResource(R.string.action_continue)) }
                } else {
                    if (UpdateAsk.FOLLOW in asks) {
                        TextButton(onClick = { links.openUri(FudAILinks.X) }) { Text(stringResource(R.string.about_follow_x)) }
                        TextButton(onClick = { links.openUri(FudAILinks.INSTAGRAM) }) { Text(stringResource(R.string.about_follow_instagram)) }
                        TextButton(onClick = { links.openUri(FudAILinks.DISCORD) }) { Text(stringResource(R.string.about_join_discord)) }
                    }
                    if (UpdateAsk.SUPPORT in asks) {
                        if (tips) TipJarRows(container.billing) else TextButton(onClick = { tips = true }) { Text(stringResource(R.string.tip_jar_title)) }
                    }
                }
                Button(onClick = { advance(2) }) {
                    Text(stringResource(if (continues) R.string.post_update_product_hunt_not_now else R.string.action_done))
                }
            }
        }
    }
}

@Composable
internal fun MascotCafeIntro(container: AppContainer, onWatched: () -> Unit, onFinish: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(CafePage.Preview) }
    val askedBefore = rememberAskedBefore(container.prefs)
    val links = LocalUriHandler.current
    val context = LocalContext.current
    // The preview stays until what was asked before is known (a moment).
    val pages = if (page == CafePage.Preview) null else askedBefore?.let(CafePage::afterVideo)
    if (pages != null && page == CafePage.Video) {
        Dialog(onDismissRequest = onFinish) {
            MascotCafePlayer {
                onWatched()
                page = pages.first()
            }
        }
    } else if (pages != null) {
        val next = pages.getOrNull(pages.indexOf(page) + 1)
        MarkAsked(container.prefs, setOfNotNull(page.ask))
        Dialog(onDismissRequest = onFinish) {
            Surface(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (page) {
                        CafePage.Community -> {
                            Text(stringResource(R.string.about_category_community), style = MaterialTheme.typography.titleLarge)
                            TextButton(onClick = { links.openUri(FudAILinks.X) }) { Text(stringResource(R.string.about_follow_x)) }
                            TextButton(onClick = { links.openUri(FudAILinks.INSTAGRAM) }) { Text(stringResource(R.string.about_follow_instagram)) }
                            TextButton(onClick = { links.openUri(FudAILinks.DISCORD) }) { Text(stringResource(R.string.about_join_discord)) }
                        }
                        CafePage.Tips -> TipJarRows(container.billing)
                        CafePage.Rating -> Button(onClick = { AndroidUpdateChecker.openPlayStore(context) }) {
                            Text(stringResource(R.string.about_rate))
                        }
                        else -> Unit
                    }
                    if (next != null) {
                        Button(onClick = { page = next }) {
                            Text(stringResource(R.string.action_continue))
                        }
                    }
                    TextButton(onClick = onFinish) { Text(stringResource(R.string.action_done)) }
                }
            }
        }
    } else {
        Dialog(onDismissRequest = onFinish) {
            Surface(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().clickable(role = Role.Button) { page = CafePage.Video }) {
                        Image(painterResource(R.drawable.mascot_cafe_preview), null,
                            Modifier.fillMaxWidth().aspectRatio(720f / 468f))
                        Row(
                            Modifier.align(Alignment.BottomStart).padding(12.dp)
                                .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.8f))
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                            Text(stringResource(R.string.mascot_cafe_play), color = Color.White)
                        }
                    }
                    Text(stringResource(R.string.mascot_cafe_invite),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onFinish) { Text(stringResource(R.string.post_update_product_hunt_not_now)) }
                }
            }
        }
    }
}

@Composable
private fun MascotCafePlayer(onFinish: () -> Unit) {
    val finish by rememberUpdatedState(onFinish)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val video = remember(context) { VideoView(context) }
    var position by rememberSaveable { mutableIntStateOf(0) }
    DisposableEffect(video, lifecycle) {
        val controls = MediaController(context)
        video.setMediaController(controls)
        video.setOnPreparedListener {
            it.setVolume(1f, 1f)
            video.seekTo(position)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) video.start()
        }
        video.setOnCompletionListener { finish() }
        video.setOnErrorListener { _, _, _ -> finish(); true }
        video.setVideoURI(Uri.parse("android.resource://${context.packageName}/${R.raw.mascot_cafe}"))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    position = video.currentPosition
                    video.pause()
                }
                Lifecycle.Event.ON_RESUME -> video.start()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controls.hide()
            video.stopPlayback()
        }
    }
    Column(Modifier.fillMaxWidth().background(Color.Black)) {
        TextButton(onClick = { finish() }, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.workout_rest_skip), color = Color.White)
        }
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f), contentAlignment = Alignment.Center) {
            AndroidView(factory = { video }, modifier = Modifier.aspectRatio(2f / 3f))
        }
    }
}
