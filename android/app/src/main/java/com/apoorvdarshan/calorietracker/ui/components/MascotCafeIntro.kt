package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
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
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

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
    PopupPage(onDismissRequest = { advance(2) }) {
        if (step == 0) {
            AppIconTile(Icons.Filled.CameraAlt, size = 56.dp)
        } else {
            AppIconTile(if (UpdateAsk.FOLLOW in asks) Icons.Filled.Groups else Icons.Filled.Favorite, size = 56.dp)
        }
        PopupTitle(stringResource(when {
            step == 0 -> R.string.settings_home_food_shortcuts
            UpdateAsk.FOLLOW in asks -> R.string.about_category_community
            else -> R.string.about_category_support
        }))
        if (step == 0) {
            Text(
                stringResource(R.string.shortcut_update_body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
            )
        } else {
            if (UpdateAsk.FOLLOW in asks) FollowLinksCard()
            if (UpdateAsk.SUPPORT in asks) {
                if (tips) {
                    TipsCard(container)
                } else {
                    AppSecondaryButton(stringResource(R.string.tip_jar_title), { tips = true }, icon = Icons.Filled.Favorite)
                }
            }
        }
        if (continues) {
            PopupButtons(
                stringResource(R.string.action_continue), { advance(1) },
                stringResource(R.string.post_update_product_hunt_not_now), { advance(2) }
            )
        } else {
            AppPrimaryButton(stringResource(R.string.action_done), { advance(2) })
        }
    }
}

/** A thin edge in dark mode, where a pop-up is as black as the dimmed page behind it. */
@Composable
internal fun popupEdge(): BorderStroke? =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f))
    } else {
        null
    }

/** An update pop-up: the app's page colour, everything centred, and scrolling when it doesn't fit. */
@Composable
private fun PopupPage(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismissRequest) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.background, border = popupEdge()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
        }
    }
}

@Composable
private fun PopupTitle(text: String) = Text(
    text,
    modifier = Modifier.semantics { heading() },
    fontSize = 22.sp,
    lineHeight = 28.sp,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center
)

/** The main button with the plain one close under it. */
@Composable
private fun PopupButtons(main: String, onMain: () -> Unit, quiet: String, onQuiet: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AppPrimaryButton(main, onMain)
        PopupQuietButton(quiet, onQuiet)
    }
}

/** The plain button under a pop-up's main ones. */
@Composable
internal fun PopupQuietButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(text, color = AppColors.Calorie, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The tip jar's rows, which bring their own padding. */
@Composable
private fun TipsCard(container: AppContainer) = AppCard(padding = PaddingValues(bottom = 4.dp)) {
    TipJarRows(container.billing)
}

/** Where to follow Fud AI. */
@Composable
private fun FollowLinksCard() {
    val links = LocalUriHandler.current
    AppCard(padding = LINK_CARD_PADDING) {
        LinkRow(Icons.Filled.AlternateEmail, stringResource(R.string.about_follow_x)) { links.openUri(FudAILinks.X) }
        LinkDivider()
        LinkRow(Icons.Filled.CameraAlt, stringResource(R.string.about_follow_instagram)) { links.openUri(FudAILinks.INSTAGRAM) }
        LinkDivider()
        LinkRow(Icons.Filled.Forum, stringResource(R.string.about_join_discord)) { links.openUri(FudAILinks.DISCORD) }
    }
}

@Composable
internal fun MascotCafeIntro(container: AppContainer, onWatched: () -> Unit, onFinish: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(CafePage.Preview) }
    val askedBefore = rememberAskedBefore(container.prefs)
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
        val done = stringResource(R.string.action_done)
        PopupPage(onDismissRequest = onFinish) {
            when (page) {
                CafePage.Community -> {
                    AppIconTile(Icons.Filled.Groups, size = 56.dp)
                    PopupTitle(stringResource(R.string.about_category_community))
                    FollowLinksCard()
                }
                CafePage.Tips -> TipsCard(container)
                CafePage.Rating -> AppIconTile(Icons.Filled.Star, size = 56.dp)
                else -> Unit
            }
            if (page == CafePage.Rating) {
                PopupButtons(stringResource(R.string.about_rate), { AndroidUpdateChecker.openPlayStore(context) }, done, onFinish)
            } else if (next != null) {
                PopupButtons(stringResource(R.string.action_continue), { page = next }, done, onFinish)
            } else {
                PopupQuietButton(done, onFinish)
            }
        }
    } else {
        Dialog(onDismissRequest = onFinish) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.background, border = popupEdge()) {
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
                            Text(stringResource(R.string.mascot_cafe_play), color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.padding(horizontal = 16.dp)) { PopupTitle(stringResource(R.string.mascot_cafe_invite)) }
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        PopupQuietButton(stringResource(R.string.post_update_product_hunt_not_now), onFinish)
                    }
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
