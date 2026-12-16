package com.apoorvdarshan.calorietracker.ui.wrapped

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExportAction { SAVE, SHARE }

private data class ExportRequest(val card: WrappedCard, val action: ExportAction, val id: Long = System.nanoTime())

/**
 * Fud AI Wrapped 2026 as stories: full screen, one card at a time, and no way out but Close on
 * the summary card. Back, the left third and a swipe go to the previous card; the rest of the
 * card, a swipe the other way and the buttons go on.
 */
@Composable
fun WrappedStory(
    data: WrappedData,
    onClose: () -> Unit,
    startCard: Int = 0,
    onCardChange: (Int) -> Unit = {},
    inOwnWindow: Boolean = true
) {
    val cards = remember(data) { data.stats.cards }
    var index by rememberSaveable { mutableIntStateOf(startCard.coerceIn(0, cards.lastIndex)) }
    var forward by remember { mutableStateOf(true) }
    val animate = !rememberAnimationsDisabled()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var export by remember { mutableStateOf<ExportRequest?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    val isLast = index == cards.lastIndex

    fun go(to: Int) {
        if (to !in cards.indices || to == index) return
        forward = to > index
        index = to
        onCardChange(to)
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    val savedText = stringResource(R.string.wrapped_saved)
    val saveFailedText = stringResource(R.string.wrapped_save_failed)
    val shareFailedText = stringResource(R.string.wrapped_share_failed)
    val shareTitle = stringResource(R.string.wrapped_share)
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) export = ExportRequest(cards[index], ExportAction.SAVE) else toast = saveFailedText
    }

    fun handle(request: ExportRequest, bitmap: Bitmap?) {
        scope.launch {
            if (bitmap == null) {
                toast = if (request.action == ExportAction.SAVE) saveFailedText else shareFailedText
                return@launch
            }
            val name = WrappedImages.fileName(request.card)
            when (request.action) {
                ExportAction.SAVE -> {
                    val result = withContext(Dispatchers.IO) { WrappedImages.saveToGallery(context, bitmap, name) }
                    toast = if (result == WrappedImages.SaveResult.Saved) savedText else saveFailedText
                }
                ExportAction.SHARE -> {
                    val intent = withContext(Dispatchers.IO) { WrappedImages.shareIntent(context, bitmap, name, shareTitle) }
                    if (intent == null || runCatching { context.startActivity(intent) }.isFailure) toast = shareFailedText
                }
            }
        }
    }

    StoryWindow(own = inOwnWindow) {
        BackHandler { go(index - 1) }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            export?.let { request ->
                WrappedExportCapture(request.card, data) { bitmap ->
                    export = null
                    handle(request, bitmap)
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(rtl, cards.size) {
                        detectTapGestures { offset ->
                            val leftThird = offset.x < size.width / 3f
                            val rightThird = offset.x > size.width * 2f / 3f
                            val back = if (rtl) rightThird else leftThird
                            if (back) go(index - 1) else go(index + 1)
                        }
                    }
                    .pointerInput(rtl, cards.size) {
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                val threshold = 56.dp.toPx()
                                val towardsPrevious = if (rtl) total < -threshold else total > threshold
                                val towardsNext = if (rtl) total > threshold else total < -threshold
                                if (towardsPrevious) go(index - 1) else if (towardsNext) go(index + 1)
                            },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                total += amount
                            }
                        )
                    }
            ) {
                AnimatedContent(
                    targetState = index,
                    transitionSpec = {
                        if (!animate) EnterTransition.None togetherWith ExitTransition.None
                        else {
                            val sign = if (forward) 1 else -1
                            (slideInHorizontally(tween(420)) { it * sign / 3 } + fadeIn(tween(420)) + scaleIn(tween(420), initialScale = 0.96f)) togetherWith
                                (slideOutHorizontally(tween(320)) { -it * sign / 4 } + fadeOut(tween(280)))
                        }
                    },
                    label = "wrappedCard"
                ) { shown ->
                    val shownIsLast = shown == cards.lastIndex
                    WrappedCardView(
                        card = cards[shown],
                        data = data,
                        animate = animate,
                        contentPadding = PaddingValues(
                            top = topInset + 34.dp,
                            bottom = bottomInset + if (shownIsLast) 148.dp else 92.dp
                        )
                    )
                }
            }

            StoryProgress(
                count = cards.size,
                current = index,
                animate = animate,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)
            )

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val previous = stringResource(R.string.wrapped_previous)
                val onSave = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && WrappedImages.needsLegacyPermission(context)) {
                        storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else export = ExportRequest(cards[index], ExportAction.SAVE)
                }
                val onShare = { export = ExportRequest(cards[index], ExportAction.SHARE) }
                if (isLast) {
                    // The share poster: Share first, then Save and Close (the only way out).
                    StoryButton(
                        text = stringResource(R.string.wrapped_share),
                        icon = Icons.Rounded.Share,
                        filled = true,
                        enabled = export == null,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onShare
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircleButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, previous, enabled = index > 0) { go(index - 1) }
                        StoryButton(
                            text = stringResource(R.string.wrapped_save),
                            icon = Icons.Rounded.Download,
                            enabled = export == null,
                            modifier = Modifier.weight(1f),
                            onClick = onSave
                        )
                        StoryButton(text = stringResource(R.string.wrapped_close), modifier = Modifier.weight(1f), onClick = onClose)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        CircleButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, previous, enabled = index > 0) { go(index - 1) }
                        Spacer(Modifier.weight(1f))
                        StoryButton(
                            text = stringResource(R.string.wrapped_save),
                            icon = Icons.Rounded.Download,
                            enabled = export == null,
                            onClick = onSave
                        )
                        Spacer(Modifier.width(10.dp))
                        StoryButton(
                            text = stringResource(R.string.wrapped_share),
                            icon = Icons.Rounded.Share,
                            enabled = export == null,
                            onClick = onShare
                        )
                        Spacer(Modifier.weight(1f))
                        CircleButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.wrapped_next), enabled = true) { go(index + 1) }
                    }
                }
            }

            AnimatedVisibility(
                visible = toast != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 34.dp)
            ) {
                BasicText(
                    toast.orEmpty(),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    style = TextStyle(color = Color(0xFF14081A), fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center)
                )
            }
        }
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2_200)
            toast = null
        }
    }
}

/** Segments across the top, one per card, filled up to the current one; no timer. */
@Composable
private fun StoryProgress(count: Int, current: Int, animate: Boolean, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.wrapped_progress, current + 1, count)
    Row(modifier.fillMaxWidth().semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { segment ->
            val target = if (segment <= current) 1f else 0f
            val fill by animateFloatAsState(target, if (animate) tween(350) else tween(0), label = "segment")
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.28f))
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(Color.White))
            }
        }
    }
}

@Composable
private fun CircleButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.3f }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
    }
}

@Composable
internal fun StoryButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(52.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clip(shape)
            .background(if (filled) Color.White else Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = if (filled) 0f else 0.22f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val content = if (filled) Color(0xFF14081A) else Color.White
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        BasicText(text, style = TextStyle(color = content, fontWeight = FontWeight.Bold, fontSize = 16.sp), maxLines = 1)
    }
}

/**
 * Wrapped as it should be on screen: the stories once the year is read, and until then the same
 * full-screen window with a spinner, so a tap opens it at once and a story restored after a
 * restart never shows the app underneath. Back does nothing while it loads.
 */
@Composable
fun WrappedStoryOrLoading(
    data: WrappedData?,
    onClose: () -> Unit,
    startCard: Int = 0,
    onCardChange: (Int) -> Unit = {}
) {
    // One window for both, so the stories replace the loading screen in place instead of one
    // window closing and another opening.
    StoryWindow(own = true) {
        if (data != null) {
            WrappedStory(data, onClose = onClose, startCard = startCard, onCardChange = onCardChange, inOwnWindow = false)
            return@StoryWindow
        }
        BackHandler {}
        val palette = WrappedPalettes.forCard(WrappedCard.INTRO)
        Box(
            Modifier
                .fillMaxSize()
                // Its own opaque base: the dialog's window background can't be relied on (see
                // FullScreenDialogWindow), and the gradient starts translucent.
                .background(Color.Black)
                .background(Brush.verticalGradient(listOf(palette.first.copy(alpha = 0.55f), palette.base)))
                .testTag("wrapped.loading"),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
        }
    }
}
/**
 * The stories' full-screen window: only their own buttons close it, never Back or a tap outside.
 * With [own] false the content is already inside one (the loading screen's).
 */
@Composable
private fun StoryWindow(own: Boolean, content: @Composable () -> Unit) {
    MarkWrappedOnScreen()
    if (!own) {
        content()
        return
    }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        FullScreenDialogWindow()
        content()
    }
}

/**
 * The dialog window covers the whole screen, behind light system bar icons.
 *
 * The black window background set here is only a first-frame fallback: Compose's Dialog resets
 * it to transparent (DialogWrapper.updateParameters) whenever the composable calling Dialog
 * recomposes. Every full-screen Wrapped screen must paint its own opaque base.
 */
@Composable
internal fun FullScreenDialogWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.setBackgroundDrawable(AndroidColor.BLACK.toDrawable())
            window.setDimAmount(0f)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            // Draw under the status and navigation bars, not between them.
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.attributes = window.attributes.apply { fitInsetsTypes = 0 }
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.statusBarColor = AndroidColor.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor = AndroidColor.TRANSPARENT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
        onDispose { }
    }
}

/**
 * Whether any Wrapped story or pop-up is on screen, wherever it was opened (the launch, the
 * Progress banner, Settings, a notification), so the launch check never opens a second one
 * over it. Counted by the screens themselves while they are shown.
 */
object WrappedPresence {
    private val shown = java.util.concurrent.atomic.AtomicInteger(0)
    val isShowing: Boolean get() = shown.get() > 0
    internal fun enter() { shown.incrementAndGet() }
    internal fun leave() { shown.decrementAndGet() }
}

@Composable
internal fun MarkWrappedOnScreen() {
    DisposableEffect(Unit) {
        WrappedPresence.enter()
        onDispose { WrappedPresence.leave() }
    }
}
