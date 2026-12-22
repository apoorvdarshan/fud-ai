package com.apoorvdarshan.calorietracker.ui.components

import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.setOutline
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.app.ActivityManager
import androidx.compose.ui.platform.LocalContext
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

/** The screen behind the glass, kept as a layer that glass drawn over it can blur and bend. */
@Stable
class GlassBackdrop internal constructor(
    internal val layer: GraphicsLayer,
    internal val view: View,
    /** Whether glass bends what is behind it; low-memory phones only blur, to stay smooth. */
    internal val bends: Boolean
) {
    internal var origin by mutableStateOf(Offset.Zero)

    /** Where the backdrop starts on the screen, for glass that lives in another window. */
    internal fun screenOrigin(): Offset = origin + view.screenOffset()
}

/** The whole app window, for menus and alerts: they open in windows of their own above it. */
val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** The app window's backdrop when called from that window; null inside a sheet, whose own
 *  content the backdrop doesn't have. Read it before opening the menu or alert. */
@Composable
fun windowGlassBackdrop(): GlassBackdrop? {
    val view = LocalView.current
    return LocalGlassBackdrop.current?.takeIf { it.view.rootView === view.rootView }
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val view = LocalView.current
    return remember(layer, view, context) {
        val lowEnd = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        GlassBackdrop(layer, view, bends = LiquidGlass.canBend && !lowEnd)
    }
}

/** Marks what [backdrop] shows, over the window's [background]. */
fun Modifier.glassBackdrop(backdrop: GlassBackdrop, background: Color): Modifier =
    if (!LiquidGlass.canBlur) this
    else onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record {
                drawRect(background)
                this@drawWithContent.drawContent()
            }
            drawLayer(backdrop.layer)
        }

/** Things drawn over a backdrop instead of in it, because they move on their own: a change inside
 *  a backdrop redraws the whole window and every glass that shows it. */
@Stable
class OverGlass internal constructor() {
    internal val items = mutableStateListOf<OverGlassItem>()
    internal var origin by mutableStateOf(Offset.Zero)
}

internal class OverGlassItem(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

val LocalOverGlass = staticCompositionLocalOf<OverGlass?> { null }

/** Draws what [overGlass] took out of the content. Goes before [glassBackdrop]. */
fun Modifier.overGlassHost(host: OverGlass): Modifier =
    onGloballyPositioned { host.origin = it.positionInRoot() }
        .drawWithContent {
            drawContent()
            host.items.forEach { item ->
                val at = item.origin - host.origin
                translate(at.x, at.y) { drawLayer(item.layer) }
            }
        }

/** For something that keeps moving and never sits under glass: it stays where it is, but redrawing
 *  it redraws only itself. Pass [covered] while anything else in the window is drawn over it. While its
 *  screen is still coming or going it is drawn in place, to fade and move with that screen. */
@Composable
fun Modifier.overGlass(covered: Boolean = false): Modifier {
    val screen by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val settled = screen.isAtLeast(Lifecycle.State.RESUMED)
    val host = LocalOverGlass.current?.takeIf { settled && !covered } ?: return this
    val layer = rememberGraphicsLayer()
    val item = remember(layer) { OverGlassItem(layer) }
    DisposableEffect(host, item) {
        host.items += item
        onDispose { host.items -= item }
    }
    return onGloballyPositioned { item.origin = it.positionInRoot() }
        .drawWithContent { layer.record { this@drawWithContent.drawContent() } }
        .graphicsLayer { }
}

object LiquidGlass {
    /** Android 12 and later blur what is behind the glass; earlier versions get a plain tint. */
    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    val canBlur: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Android 13 and later also bend it at the rim, like a real lens. */
    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    val canBend: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** Frosted glass: [blur] px, livelier colors, and a rim [edge] px wide that bends the
     *  backdrop inward by up to [bend] px. */
    @RequiresApi(Build.VERSION_CODES.S)
    fun frosted(
        size: Size, blur: Float, edge: Float, bend: Float, bends: Boolean, radius: Float = size.height / 2
    ): RenderEffect {
        val vivid = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.5f) })
        val soft = RenderEffect.createColorFilterEffect(
            vivid, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        )
        return if (canBend && bends) RenderEffect.createChainEffect(lens(size, edge, bend, zoom = 1f, radius), soft) else soft
    }

    /** Clear glass over a rounded shape of [size]: magnifies by [zoom] and bends at the rim. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun lens(size: Size, edge: Float, bend: Float, zoom: Float, radius: Float = size.height / 2): RenderEffect =
        RenderEffect.createRuntimeShaderEffect(
            RuntimeShader(LENS).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("radius", radius)
                setFloatUniform("edge", edge)
                setFloatUniform("bend", bend)
                setFloatUniform("zoom", zoom)
            },
            "content"
        )

    // A rounded shape with a flat middle and a rounded bevel: the closer to the rim, the steeper the
    // glass and the further inward it looks.
    private const val LENS = """
        uniform shader content;
        uniform float2 size;
        uniform float radius;
        uniform float edge;
        uniform float bend;
        uniform float zoom;

        half4 main(float2 at) {
            float2 half_ = size * 0.5;
            float2 p = at - half_;
            float r = min(radius, half_.y);
            float2 q = max(abs(p) - (half_ - r), 0.0) * sign(p);
            float away = length(q);
            float t = clamp(1.0 + (away - r) / edge, 0.0, 1.0);
            float steep = 1.0 - sqrt(max(1.0 - t * t, 0.0));
            float2 out_ = away > 0.001 ? q / away : float2(0.0);
            float2 from = half_ + p / zoom - out_ * steep * bend;
            return content.eval(clamp(from, float2(0.5), size - 0.5));
        }
    """
}

private fun View.screenOffset(): Offset {
    val at = IntArray(2)
    getLocationOnScreen(at)
    return Offset(at[0].toFloat(), at[1].toFloat())
}

/** Where this window sits on the screen. Popups move after their first layout, so it is watched. */
@Composable
private fun rememberWindowOffset(): State<Offset> {
    val view = LocalView.current
    val offset = remember(view) { mutableStateOf(view.screenOffset()) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnPreDrawListener {
            val now = view.screenOffset()
            if (now != offset.value) offset.value = now
            true
        }
        view.viewTreeObserver.addOnPreDrawListener(listener)
        onDispose { view.viewTreeObserver.removeOnPreDrawListener(listener) }
    }
    return offset
}

/** The tint laid over the blur, and what stands in for the blur where there is none. */
@Immutable
class GlassTint(val glass: Color, val solid: Color, val rim: Float) {
    companion object {
        /** Menus and alerts: tinted enough to read text on. */
        @Composable
        fun panel(): GlassTint = if (isDark()) {
            GlassTint(MaterialTheme.colorScheme.surface.lighter(0.05f).copy(alpha = 0.78f), MaterialTheme.colorScheme.surface.lighter(0.05f).copy(alpha = 0.98f), 0.22f)
        } else {
            GlassTint(Color(0xFFFDFAF8).copy(alpha = 0.74f), Color(0xFFFDFAF8).copy(alpha = 0.98f), 0.9f)
        }

        /** Bars and round buttons, clearer than [panel]. */
        @Composable
        fun control(): GlassTint = if (isDark()) {
            GlassTint(Color.White.copy(alpha = 0.12f), Color(0xF02C2C2E), 0.24f)
        } else {
            GlassTint(Color.White.copy(alpha = 0.62f), Color(0xF5FFFFFF), 0.9f)
        }

        @Composable
        private fun isDark() = MaterialTheme.colorScheme.background.luminance() < 0.5f

        private fun Color.lighter(by: Float) = lerp(this, Color.White, by)
    }
}

/**
 * Liquid Glass: blurs [backdrop] behind a rounded shape, bends it at the rim, tints it and catches
 * light along the edge. Without a backdrop, or before Android 12, the tint is nearly solid.
 */
@Composable
fun Modifier.liquidGlass(
    backdrop: GlassBackdrop?,
    cornerRadius: Dp,
    tint: GlassTint = GlassTint.panel(),
    blur: Dp = 14.dp,
    /** For a menu, which fills its window and grows from a corner: its layout position is then
     *  only the animation's. */
    fillsWindow: Boolean = false
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val source = backdrop?.takeIf { LiquidGlass.canBlur }
        ?: return clip(shape).drawBehind {
            drawRoundRect(tint.solid, cornerRadius = CornerRadius(cornerRadius.toPx()))
            glassRim(cornerRadius.toPx(), tint.rim)
        }
    val window by rememberWindowOffset()
    val glass = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val frostedFor = remember(source) { mutableStateOf(Size.Unspecified, neverEqualPolicy()) }
    return onGloballyPositioned { if (!fillsWindow) origin = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2)
            if (LiquidGlass.canBlur && size.minDimension >= 1f) {
                if (Snapshot.withoutReadObservation { frostedFor.value } != size) {
                    glass.renderEffect = LiquidGlass.frosted(
                        size, blur.toPx(), edge = 14.dp.toPx().coerceAtMost(radius), bend = 12.dp.toPx(),
                        bends = source.bends, radius = radius
                    ).asComposeRenderEffect()
                    glass.setOutline(Outline.Rounded(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius))))
                    glass.clip = true
                    Snapshot.withoutReadObservation { frostedFor.value = size }
                }
                val shift = source.screenOrigin() - origin - window
                glass.record { translate(shift.x, shift.y) { drawLayer(source.layer) } }
                drawLayer(glass)
            }
            drawRoundRect(tint.glass, cornerRadius = CornerRadius(radius))
            glassRim(radius, tint.rim)
        }
}

/** Light catching the edge: brightest along the top and the bottom. */
private fun DrawScope.glassRim(radius: Float, strength: Float) {
    val hair = 0.8.dp.toPx()
    val light = Color.White.copy(alpha = strength)
    val faint = light.copy(alpha = strength * 0.35f)
    drawRoundRect(
        Brush.verticalGradient(0f to light, 0.3f to faint, 0.7f to faint, 1f to light),
        Offset(hair / 2, hair / 2), Size(size.width - hair, size.height - hair),
        CornerRadius((radius - hair / 2).coerceAtLeast(0f)), style = Stroke(hair)
    )
}

/** iOS's soft scroll edge: what scrolls up under a floating header blurs and fades into the page. */
@Composable
fun ScrollEdge(backdrop: GlassBackdrop, modifier: Modifier = Modifier) {
    val page = MaterialTheme.colorScheme.background
    val blurred = rememberGraphicsLayer()
    val masked = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawBehind {
                // Low-memory phones only fade.
                if (LiquidGlass.canBlur && backdrop.bends) {
                    val shift = backdrop.origin - origin
                    blurred.renderEffect = BlurEffect(7.dp.toPx(), 7.dp.toPx(), TileMode.Clamp)
                    blurred.record { translate(shift.x, shift.y) { drawLayer(backdrop.layer) } }
                    masked.compositingStrategy = CompositingStrategy.Offscreen
                    masked.record {
                        drawLayer(blurred)
                        drawRect(Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                    }
                    drawLayer(masked)
                }
                drawRect(Brush.verticalGradient(0f to page, 0.6f to page.copy(alpha = 0.88f), 1f to page.copy(alpha = 0f)))
            }
    )
}
