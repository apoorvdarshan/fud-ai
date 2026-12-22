package com.apoorvdarshan.calorietracker.ui.components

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

/** The screen behind the glass, kept as a layer that glass drawn over it can blur and bend. */
@Stable
class GlassBackdrop internal constructor(
    internal val layer: GraphicsLayer,
    /** Whether glass bends what is behind it; low-memory phones only blur, to stay smooth. */
    internal val bends: Boolean
) {
    internal var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    return remember(layer, context) {
        val lowEnd = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        GlassBackdrop(layer, bends = LiquidGlass.canBend && !lowEnd)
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
    fun frosted(size: Size, blur: Float, edge: Float, bend: Float, bends: Boolean): RenderEffect {
        val vivid = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.5f) })
        val soft = RenderEffect.createColorFilterEffect(
            vivid, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        )
        return if (canBend && bends) RenderEffect.createChainEffect(lens(size, edge, bend, zoom = 1f), soft) else soft
    }

    /** Clear glass over a capsule of [size]: magnifies by [zoom] and bends at the rim. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun lens(size: Size, edge: Float, bend: Float, zoom: Float): RenderEffect =
        RenderEffect.createRuntimeShaderEffect(
            RuntimeShader(LENS).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("edge", edge)
                setFloatUniform("bend", bend)
                setFloatUniform("zoom", zoom)
            },
            "content"
        )

    // A capsule with a flat middle and a rounded bevel: the closer to the rim, the steeper the
    // glass and the further inward it looks.
    private const val LENS = """
        uniform shader content;
        uniform float2 size;
        uniform float edge;
        uniform float bend;
        uniform float zoom;

        half4 main(float2 at) {
            float2 half_ = size * 0.5;
            float2 p = at - half_;
            float r = half_.y;
            float2 q = float2(max(abs(p.x) - (half_.x - r), 0.0) * sign(p.x), p.y);
            float away = length(q);
            float t = clamp(1.0 + (away - r) / edge, 0.0, 1.0);
            float steep = 1.0 - sqrt(max(1.0 - t * t, 0.0));
            float2 out_ = away > 0.001 ? q / away : float2(0.0);
            float2 from = half_ + p / zoom - out_ * steep * bend;
            return content.eval(clamp(from, float2(0.5), size - 0.5));
        }
    """
}
