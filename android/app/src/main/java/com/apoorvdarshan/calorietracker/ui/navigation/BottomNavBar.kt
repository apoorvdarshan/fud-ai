package com.apoorvdarshan.calorietracker.ui.navigation

import androidx.compose.ui.graphics.drawscope.scale
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsGymnastics
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.setOutline
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WorkoutTabMode
import com.apoorvdarshan.calorietracker.ui.components.GlassBackdrop
import com.apoorvdarshan.calorietracker.ui.components.LiquidGlass
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class BottomTab(val route: String, val icon: ImageVector, @get:StringRes val labelRes: Int)

val BottomTabs = listOf(
    BottomTab(FudAIRoutes.HOME, Icons.Rounded.Home, R.string.nav_home),
    BottomTab(FudAIRoutes.PROGRESS, TabBarIcons.Bars, R.string.nav_progress),
    BottomTab(FudAIRoutes.COACH, Icons.Rounded.Forum, R.string.nav_coach),
    BottomTab(FudAIRoutes.SETTINGS, Icons.Rounded.Settings, R.string.nav_settings),
    BottomTab(FudAIRoutes.WORKOUTS, TabBarIcons.Dumbbell, R.string.nav_workouts)
)

/** The Workouts tab icon for the current mode; Settings > Tab Bar shows the same one. */
fun workoutsTabIcon(mode: WorkoutTabMode): ImageVector =
    if (mode == WorkoutTabMode.LOG) Icons.Rounded.SportsGymnastics else TabBarIcons.Dumbbell

// The iPhone tab bar's own measurements.
private val BarHeight = 62.dp
private val BarSideMargin = 21.dp
private val BarBottomMargin = 4.dp
private val PillInset = 4.dp
private val MaxTabPitch = 80.dp
/** The pill is wider than the distance between two tabs. */
private const val PillPerPitch = 1.3f

val BottomNavScrollPadding = 132.dp
val BottomNavDockedControlPadding = 72.dp

/** Where the pill is and how far it has risen off the bar. Read only while drawing, so moving it
 *  never recomposes anything. */
private class PillMotion(start: Int, private val scope: CoroutineScope) {
    /** In tabs: 1.5 is halfway between the second and the third. */
    val position = Animatable(start.toFloat())
    /** 0: a tint on the bar. 1: a clear lens above it. */
    val lift = Animatable(0f)
    var held = false
    private var job: Job? = null

    fun press() {
        held = true
        scope.launch { lift.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 500f)) }
    }

    fun follow(target: Float) {
        job?.cancel()
        job = scope.launch { position.animateTo(target, spring(dampingRatio = 0.9f, stiffness = 1100f)) }
    }

    fun release(tab: Int) {
        held = false
        settle(tab)
    }

    /** Glides to [tab] as a lens and sinks back into the bar on arrival. */
    fun settle(tab: Int) {
        job?.cancel()
        job = scope.launch {
            val target = tab.toFloat()
            if (abs(position.value - target) > 0.05f) {
                launch { lift.animateTo(1f, tween(120)) }
                position.animateTo(target, spring(dampingRatio = 0.8f, stiffness = 300f)) {
                    if (abs(value - target) < 0.12f && !held && lift.targetValue != 0f) sink()
                }
            }
            if (!held) sink()
        }
    }

    private fun sink() {
        scope.launch { lift.animateTo(0f, spring(dampingRatio = 1f, stiffness = 260f)) }
    }
}

/** Where the tabs sit, in px. Everything is laid out from the left; [slot] mirrors it for RTL. */
private class BarMetrics(val count: Int, val pitch: Float, val pill: Size, val inset: Float, val rtl: Boolean) {
    val width = inset * 2 + pill.width + pitch * (count - 1)
    fun slot(position: Float) = if (rtl) count - 1 - position else position
    fun center(position: Float) = inset + pill.width / 2 + slot(position) * pitch
    fun positionAt(x: Float) = slot((x - inset - pill.width / 2) / pitch).coerceIn(0f, count - 1f)
}

private class BarColors(isDark: Boolean) {
    val glass = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.62f)
    /** Stands in for the blur before Android 12. */
    val solid = if (isDark) Color(0xF03A3A3C) else Color(0xF5FBF7F3)
    val pill = if (isDark) Color.Black.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.08f)
    val rim = if (isDark) 0.26f else 0.9f
    /** The raised pill's body and outline: it has to stand out from the bar it floats over. */
    val raised = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val raisedEdge = Color.Black.copy(alpha = if (isDark) 0.25f else 0.14f)
    val icon = if (isDark) Color.White else Color(0xFF1C1C1E)
    val shadow = if (isDark) 0.30f else 0.12f
}

/**
 * Floating Liquid Glass tab bar, matching the iPhone app's: a frosted capsule that blurs and
 * bends what scrolls behind it, with a pill on the selected tab. Touching the bar lifts the pill
 * into a clear lens that follows the finger, magnifies the tabs under it and tints them; letting
 * go selects the nearest tab.
 */
@Composable
fun FudAIBottomNavBar(
    currentRoute: String?,
    backdrop: GlassBackdrop,
    showAboutBadge: Boolean = false,
    workoutMode: WorkoutTabMode = WorkoutTabMode.Default,
    hiddenRoutes: Set<String> = emptySet(),
    onTap: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember(workoutMode, hiddenRoutes) {
        BottomTabs.filterNot { FudAIRoutes.isHiddenTab(it.route, hiddenRoutes) }.map { tab ->
            if (tab.route != FudAIRoutes.WORKOUTS) tab else tab.copy(icon = workoutsTabIcon(workoutMode))
        }
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = remember(isDark) { BarColors(isDark) }
    val accent = AppColors.Calorie
    val selectedIndex = tabs.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = BarSideMargin, end = BarSideMargin, bottom = BarBottomMargin),
        contentAlignment = Alignment.BottomCenter
    ) {
        val density = LocalDensity.current
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val metrics = remember(tabs.size, maxWidth, density, rtl) {
            with(density) {
                val inset = PillInset.toPx()
                val pitch = ((maxWidth.toPx() - inset * 2) / (tabs.size - 1 + PillPerPitch)).coerceAtMost(MaxTabPitch.toPx())
                BarMetrics(tabs.size, pitch, Size(pitch * PillPerPitch, BarHeight.toPx() - inset * 2), inset, rtl)
            }
        }
        val haptic = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val motion = remember(tabs.size) { PillMotion(selectedIndex, scope) }
        val selected by rememberUpdatedState(selectedIndex)
        val select by rememberUpdatedState { index: Int -> if (tabs[index].route != currentRoute) onTap(tabs[index].route) }
        LaunchedEffect(motion, selectedIndex) { if (!motion.held) motion.settle(selectedIndex) }

        Box(
            Modifier
                .width(with(density) { metrics.width.toDp() })
                .height(BarHeight)
                .graphicsLayer {
                    // The whole bar swells a little under the finger.
                    val grow = 1f + 0.018f * motion.lift.value
                    scaleX = grow
                    scaleY = grow
                }
                .dropShadow(
                    CircleShape,
                    Shadow(radius = 18.dp, color = Color.Black, offset = DpOffset(0.dp, 5.dp), alpha = colors.shadow)
                )
                .pointerInput(metrics, motion) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        motion.press()
                        var landing: Int? = null
                        try {
                            var hovered = selected
                            fun moveTo(x: Float) {
                                val at = metrics.positionAt(x)
                                motion.follow(at)
                                if (at.roundToInt() != hovered) {
                                    hovered = at.roundToInt()
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                }
                            }
                            // A quick slide covers its last stretch, or all of it, between the last
                            // movement reported and the finger going up.
                            fun lifted(id: PointerId) = currentEvent.changes.firstOrNull { it.id == id && it.changedToUpIgnoreConsumed() }
                            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            if (drag != null) {
                                moveTo(drag.position.x)
                                horizontalDrag(drag.id) { change ->
                                    if (change.positionChange() != Offset.Zero) moveTo(change.position.x)
                                    change.consume()
                                }
                                lifted(drag.id)?.let { moveTo(it.position.x) }
                                landing = hovered
                            } else {
                                val up = lifted(down.id)
                                if (up != null && !up.isConsumed && abs(up.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                    up.consume()
                                    moveTo(up.position.x)
                                    landing = hovered
                                }
                            }
                        } finally {
                            motion.release(landing ?: selected)
                        }
                        landing?.let(select)
                    }
                }
                .liquidGlassBar(backdrop, metrics, motion, colors, accent)
        ) {
            Layout(
                content = {
                    tabs.forEachIndexed { index, tab ->
                        TabItem(
                            tab = tab,
                            selected = tab.route == currentRoute,
                            showBadge = showAboutBadge && tab.route == FudAIRoutes.SETTINGS,
                            color = colors.icon
                        ) {
                            // Moves before the new screen is built, so the tap feels instant.
                            motion.settle(index)
                            onTap(tab.route)
                        }
                    }
                }
            ) { measurables, constraints ->
                val height = constraints.maxHeight
                val width = metrics.pitch.roundToInt()
                val placeables = measurables.map { it.measure(Constraints.fixed(width, height)) }
                layout(constraints.maxWidth, height) {
                    placeables.forEachIndexed { i, tab -> tab.place((metrics.center(i.toFloat()) - width / 2f).roundToInt(), 0) }
                }
            }
        }
    }
}

/** Draws the glass, the tabs on it and the pill, all from layers, so a frame of motion or of
 *  scrolling behind the bar only redraws. */
@Composable
private fun Modifier.liquidGlassBar(
    backdrop: GlassBackdrop,
    metrics: BarMetrics,
    motion: PillMotion,
    colors: BarColors,
    accent: Color
): Modifier {
    val glass = rememberGraphicsLayer()
    val tabs = rememberGraphicsLayer()
    val tinted = rememberGraphicsLayer()
    val lens = rememberGraphicsLayer()
    val painter = remember(metrics, colors, accent) { BarPainter(backdrop, metrics, motion, colors, accent, glass, tabs, tinted, lens) }
    return onGloballyPositioned { painter.origin = it.positionInRoot() }
        .drawWithContent { with(painter) { paint() } }
}

private class BarPainter(
    private val backdrop: GlassBackdrop,
    private val metrics: BarMetrics,
    private val motion: PillMotion,
    private val colors: BarColors,
    private val accent: Color,
    private val glass: GraphicsLayer,
    private val tabs: GraphicsLayer,
    private val tinted: GraphicsLayer,
    private val lens: GraphicsLayer
) {
    var origin by mutableStateOf(Offset.Zero)
    private var frostedFor = Size.Unspecified
    private val pillPath = Path()

    fun ContentDrawScope.paint() {
        val lift = motion.lift.value.coerceIn(0f, 1.2f)
        // Fast glides stretch the pill along the way, like a drop.
        val stretch = (abs(motion.position.velocity) * 0.018f).coerceAtMost(0.16f) * lift.coerceAtMost(1f)
        val pillSize = Size(
            metrics.pill.width * (1f + 0.10f * lift + stretch),
            metrics.pill.height * (1f + 0.24f * lift - stretch * 0.6f)
        )
        val center = Offset(metrics.center(motion.position.value), size.height / 2)
        val pill = Rect(center - Offset(pillSize.width / 2, pillSize.height / 2), pillSize)

        drawGlass()

        val round = CornerRadius(pill.height / 2)
        val rest = (1f - lift).coerceIn(0f, 1f)
        if (rest > 0f) drawRoundRect(colors.pill, pill.topLeft, pill.size, round, alpha = rest)

        // One set of tabs, drawn plain outside the pill and in the accent color inside it.
        tabs.record { this@paint.drawContent() }
        tinted.colorFilter = ColorFilter.tint(accent, BlendMode.SrcIn)
        tinted.record { drawLayer(tabs) }
        pillPath.rewind()
        pillPath.addRoundRect(RoundRect(pill, round))
        clipPath(pillPath, ClipOp.Difference) { drawLayer(tabs) }
        if (lift >= 0.02f) {
            if (LiquidGlass.canBend && backdrop.bends) {
                drawLens(pill, lift)
            }
            val shown = lift.coerceAtMost(1f)
            drawRoundRect(colors.raised, pill.topLeft, pill.size, round, alpha = shown)
            drawRoundRect(colors.raisedEdge, pill.topLeft, pill.size, round, style = Stroke(1.dp.toPx()), alpha = shown)
            drawRim(pill, shown)
        }
        // Magnified but never bent, so the labels stay readable.
        clipPath(pillPath) { scale(1f + 0.10f * lift, pivot = center) { drawLayer(tinted) } }
    }

    private fun DrawScope.drawGlass() {
        val bar = Rect(Offset.Zero, size)
        if (LiquidGlass.canBlur) {
            if (frostedFor != size) {
                frostedFor = size
                glass.renderEffect = LiquidGlass.frosted(size, blur = 8.dp.toPx(), edge = 16.dp.toPx(), bend = 14.dp.toPx(), bends = backdrop.bends)
                    .asComposeRenderEffect()
                glass.setOutline(Outline.Rounded(RoundRect(bar, CornerRadius(size.height / 2))))
                glass.clip = true
            }
            val shift = backdrop.origin - origin
            glass.record { translate(shift.x, shift.y) { drawLayer(backdrop.layer) } }
            drawLayer(glass)
            drawRoundRect(colors.glass, cornerRadius = CornerRadius(size.height / 2))
        } else {
            drawRoundRect(colors.solid, cornerRadius = CornerRadius(size.height / 2))
        }
        drawRim(bar, 1f)
    }

    /** A clear drop over the bar: the glass and the screen under it, magnified and bent at the rim. */
    private fun DrawScope.drawLens(pill: Rect, lift: Float) {
        val shown = (lift * 5f).coerceAtMost(1f)
        val whole = this@drawLens.size
        val area = IntSize(pill.width.roundToInt().coerceAtLeast(1), pill.height.roundToInt().coerceAtLeast(1))
        lens.renderEffect = LiquidGlass.lens(
            Size(area.width.toFloat(), area.height.toFloat()),
            edge = 15.dp.toPx(), bend = 13.dp.toPx() * lift, zoom = 1f + 0.14f * lift
        ).asComposeRenderEffect()
        lens.setOutline(Outline.Rounded(RoundRect(Rect(Offset.Zero, Size(area.width.toFloat(), area.height.toFloat())), CornerRadius(area.height / 2f))))
        lens.clip = true
        lens.alpha = shown
        val shift = backdrop.origin - origin
        lens.record(size = area) {
            translate(-pill.left, -pill.top) {
                translate(shift.x, shift.y) { drawLayer(backdrop.layer) }
                drawLayer(glass)
                drawRoundRect(colors.glass, size = whole, cornerRadius = CornerRadius(whole.height / 2))
            }
        }
        translate(pill.left, pill.top) { drawLayer(lens) }
    }

    /** Light catching the edge: brightest along the top and the bottom, faint at the ends. */
    private fun DrawScope.drawRim(at: Rect, strength: Float) {
        val hair = 0.8.dp.toPx()
        val light = Color.White.copy(alpha = colors.rim * strength)
        val edge = Rect(at.left + hair / 2, at.top + hair / 2, at.right - hair / 2, at.bottom - hair / 2)
        drawRoundRect(
            Brush.verticalGradient(
                0f to light, 0.45f to light.copy(alpha = light.alpha * 0.3f), 0.6f to light.copy(alpha = light.alpha * 0.3f), 1f to light,
                startY = at.top, endY = at.bottom
            ),
            edge.topLeft, edge.size, CornerRadius(edge.height / 2), style = Stroke(hair)
        )
    }
}

@Composable
private fun TabItem(
    tab: BottomTab,
    selected: Boolean,
    showBadge: Boolean,
    color: Color,
    onClick: () -> Unit
) {
    val label = stringResource(tab.labelRes)
    Column(
        Modifier
            .testTag("nav.${tab.route}")
            .semantics {
                this.selected = selected
                role = Role.Tab
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box {
            Icon(tab.icon, contentDescription = label, tint = color, modifier = Modifier.size(28.dp))
            if (showBadge) {
                Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(AppColors.Calorie))
            }
        }
        Spacer(Modifier.height(1.dp))
        // Like the iPhone's, the label doesn't grow with the text size: five of them share the bar.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1f))) {
            Text(
                label,
                color = color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                // The smallest size is for "Entrenamientos" on a 320 dp phone.
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.5.sp, stepSize = 0.5.sp),
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
