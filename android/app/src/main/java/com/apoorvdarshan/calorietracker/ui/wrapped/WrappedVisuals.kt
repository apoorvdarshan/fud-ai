package com.apoorvdarshan.calorietracker.ui.wrapped

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedCard
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/** Two vivid colours from the app palette over a deep base: one pair per card. */
data class WrappedPalette(val first: Color, val second: Color, val base: Color = Color(0xFF0D0A14))

internal object WrappedPalettes {
    private val pink = Color(0xFFFF375F)
    private val purple = Color(0xFFAF52DE)
    private val orange = Color(0xFFFF9500)
    private val yellow = Color(0xFFFFCC00)
    private val red = Color(0xFFFF3B30)
    private val mint = Color(0xFF00C7BE)
    private val green = Color(0xFF34C759)
    private val indigo = Color(0xFF5856D6)
    private val sky = Color(0xFF32ADE6)
    private val blue = Color(0xFF0A84FF)
    private val teal = Color(0xFF30B0C7)
    private val babyPink = Color(0xFFFF8FAB)

    fun forCard(card: WrappedCard): WrappedPalette = when (card) {
        WrappedCard.INTRO -> WrappedPalette(pink, purple, Color(0xFF14081A))
        WrappedCard.LOGS -> WrappedPalette(orange, pink, Color(0xFF1A0A08))
        WrappedCard.FOOD -> WrappedPalette(yellow, red, Color(0xFF1A0C04))
        WrappedCard.TOP_FOODS -> WrappedPalette(mint, green, Color(0xFF041612))
        WrappedCard.RHYTHM -> WrappedPalette(indigo, sky, Color(0xFF080A1E))
        WrappedCard.BEYOND -> WrappedPalette(teal, blue, Color(0xFF03121A))
        WrappedCard.PERSONALITY -> WrappedPalette(babyPink, purple, Color(0xFF180818))
        WrappedCard.SUMMARY -> WrappedPalette(pink, orange, Color(0xFF16060E))
    }

    val followUp = WrappedPalette(purple, pink, Color(0xFF110818))
    val support = WrappedPalette(orange, pink, Color(0xFF1A0A08))
    val plans = WrappedPalette(indigo, pink, Color(0xFF0A0A1E))
    val rate = WrappedPalette(yellow, orange, Color(0xFF1A0E04))
}

/** System "Remove animations" (animator duration scale 0): nothing moves, values show at once. */
internal fun animationsDisabled(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

@Composable
internal fun rememberAnimationsDisabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { animationsDisabled(context) }
}

private val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** A number counting up from zero to [target] once the card appears. */
@Composable
internal fun rememberCountUp(target: Double, animate: Boolean, delayMillis: Long = 250, durationMillis: Int = 1_500): Double {
    val progress = remember(target, animate) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(progress) {
        if (!animate) return@LaunchedEffect
        delay(delayMillis)
        progress.animateTo(1f, tween(durationMillis, easing = EaseOutExpo))
    }
    return target * progress.value
}

@Composable
internal fun rememberCountUp(target: Long, animate: Boolean, delayMillis: Long = 250, durationMillis: Int = 1_500): Long =
    rememberCountUp(target.toDouble(), animate, delayMillis, durationMillis).roundToLong()

/** Fades and lifts its content in, [index] steps after the card appears. */
@Composable
internal fun Reveal(index: Int, animate: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!animate) return@LaunchedEffect
        delay(120L + index * 110L)
        progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow))
    }
    Box(
        modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 36.dp.toPx()
            val scale = 0.94f + 0.06f * p
            scaleX = scale
            scaleY = scale
        },
        contentAlignment = Alignment.Center,
        content = content
    )
}

/** Deep base with two slowly drifting glows and soft rings: each card's own moving gradient. */
@Composable
internal fun WrappedBackdrop(palette: WrappedPalette, animate: Boolean, modifier: Modifier = Modifier) {
    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "wrappedBackdrop")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart),
            label = "phase"
        )
        value
    } else 0.8f
    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(palette.base, Color.Black)))
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * 0.62f
        val c1 = Offset(w * (0.25f + 0.18f * cos(phase)), h * (0.22f + 0.10f * sin(phase * 2)))
        val c2 = Offset(w * (0.80f + 0.14f * sin(phase)), h * (0.78f + 0.08f * cos(phase * 2)))
        drawCircle(Brush.radialGradient(listOf(palette.first.copy(alpha = 0.85f), palette.first.copy(alpha = 0f)), c1, r), r, c1)
        drawCircle(Brush.radialGradient(listOf(palette.second.copy(alpha = 0.75f), palette.second.copy(alpha = 0f)), c2, r), r, c2)
        // Rings drifting across, like confetti seen from far away.
        val ringRadius = w * 0.34f
        val ringCenter = Offset(w * (0.88f + 0.05f * sin(phase)), h * (0.12f + 0.03f * cos(phase)))
        drawCircle(Color.White.copy(alpha = 0.10f), ringRadius, ringCenter, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.06f), ringRadius * 0.7f, ringCenter, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
        val dotCenter = Offset(w * (0.12f + 0.04f * cos(phase * 1.5f)), h * (0.86f + 0.02f * sin(phase)))
        drawCircle(Color.White.copy(alpha = 0.08f), w * 0.16f, dotCenter, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))
        // Keeps white text readable however bright the glows get.
        drawRect(Color.Black.copy(alpha = 0.22f))
        drawRect(Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)))
    }
}

/** The mascot (existing app art) bouncing in, then floating gently. */
@Composable
internal fun BouncingMascot(animate: Boolean, size: Dp, modifier: Modifier = Modifier, drawable: Int = R.drawable.voice_mascot) {
    val entrance = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!animate) return@LaunchedEffect
        delay(150)
        entrance.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 260f))
    }
    val bob = if (animate) {
        val transition = rememberInfiniteTransition(label = "mascot")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart),
            label = "bob"
        )
        value
    } else 0f
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val e = entrance.value
                scaleX = 0.2f + 0.8f * e
                scaleY = 0.2f + 0.8f * e
                alpha = e.coerceIn(0f, 1f)
                translationY = sin(bob * 2 * PI.toFloat()) * 6.dp.toPx() - (1f - e) * 80.dp.toPx()
                rotationZ = sin(bob * 2 * PI.toFloat()) * 3f
            }
    )
}

private data class Piece(val x: Float, val speed: Float, val offset: Float, val sway: Float, val spin: Float, val color: Color, val w: Float, val h: Float)

/** Falling confetti for the summary; scattered and still when animations are off. */
@Composable
internal fun Confetti(animate: Boolean, modifier: Modifier = Modifier, count: Int = 90) {
    val colors = listOf(Color(0xFFFF375F), Color(0xFFFFCC00), Color(0xFF34C759), Color(0xFF32ADE6), Color(0xFFAF52DE), Color(0xFFFF9500), Color.White)
    val pieces = remember {
        val random = java.util.Random(2026)
        List(count) {
            Piece(
                x = random.nextFloat(), speed = 0.55f + random.nextFloat() * 0.7f, offset = random.nextFloat(),
                sway = 0.01f + random.nextFloat() * 0.03f, spin = 90f + random.nextFloat() * 360f,
                color = colors[random.nextInt(colors.size)], w = 5f + random.nextFloat() * 6f, h = 9f + random.nextFloat() * 9f
            )
        }
    }
    val time = if (animate) {
        val transition = rememberInfiniteTransition(label = "confetti")
        val value by transition.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(7_000, easing = LinearEasing), RepeatMode.Restart),
            label = "time"
        )
        value
    } else 0.37f
    Canvas(modifier.fillMaxSize()) {
        for (piece in pieces) {
            val progress = ((time * piece.speed + piece.offset) % 1f)
            val y = (progress * 1.15f - 0.08f) * size.height
            val x = (piece.x + sin((progress * 6 + piece.offset * 10).toDouble()).toFloat() * piece.sway) * size.width
            val pw = piece.w.dp.toPx() * 0.6f
            val ph = piece.h.dp.toPx() * 0.6f
            rotate(degrees = progress * piece.spin * 4, pivot = Offset(x, y)) {
                drawRect(piece.color, topLeft = Offset(x - pw / 2, y - ph / 2), size = Size(pw, ph), alpha = 0.9f)
            }
        }
    }
}

/** Huge rounded headline that shrinks to fit one line. */
@Composable
internal fun BigNumber(
    text: String,
    modifier: Modifier = Modifier,
    maxSize: TextUnit = 112.sp,
    minSize: TextUnit = 36.sp,
    color: Color = Color.White,
    brush: Brush? = null,
    textAlign: TextAlign = TextAlign.Center
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontWeight = FontWeight.Black,
            fontSize = maxSize,
            lineHeight = maxSize,
            letterSpacing = (-2).sp,
            textAlign = textAlign
        ).let { base -> if (brush != null) base.merge(TextStyle(brush = brush)) else base },
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = maxSize, stepSize = 2.sp)
    )
}

/** Text that shrinks to fit [maxLines] (long words in German, Russian...). */
@Composable
internal fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
    minSize: TextUnit = 14.sp,
    color: Color = Color.White,
    textAlign: TextAlign = TextAlign.Center
) {
    val maxSize = style.fontSize
    BasicText(
        text = text,
        modifier = modifier,
        style = style.merge(TextStyle(color = color, textAlign = textAlign)),
        maxLines = maxLines,
        autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = maxSize, stepSize = 1.sp)
    )
}

/** Small spaced-out label above each card's headline. */
@Composable
internal fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = Color.White.copy(alpha = 0.85f)) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    BasicText(
        text = text.uppercase(locale),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        style = TextStyle(color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp, textAlign = TextAlign.Center),
        maxLines = 2
    )
}

/** Frosted tile used for secondary facts. */
internal fun Modifier.glassTile(radius: Dp = 22.dp): Modifier = this
    .clip(RoundedCornerShape(radius))
    .background(Color.White.copy(alpha = 0.12f))
    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(radius))
