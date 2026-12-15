package com.apoorvdarshan.calorietracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.services.voice.VoiceEntryPoints
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascot
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotPreferences
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotProfile
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * A one-tap button on the home screen that opens a voice conversation with Fud AI. It shows
 * the mascot picked in Settings → Voice Assistant, in its chosen colour.
 */
class VoiceAssistantAppWidget : FudGlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val theme = runCatching { AppThemeColor.fromKey(PreferencesStore(context).appThemeColor.first()) }
            .getOrDefault(AppThemeColor.FUD_PINK)
        val label = context.getString(R.string.voice_talk_to_fud_ai)
        val mascots = PreferencesStore(context).voiceMascotPreferences
        val initial = runCatching { mascots.first() }.getOrDefault(VoiceMascotPreferences())
        provideContent {
            // A session that is still running redraws when the mascot or its colour changes.
            val preferences by mascots.collectAsState(initial)
            VoiceWidgetContent(context, theme.start, label, preferences.profile)
        }
    }
}

class VoiceAssistantWidgetReceiver : FudGlanceAppWidgetReceiver() {
    override val glanceAppWidget = VoiceAssistantAppWidget()
}

private val WidgetDark = Color(0xFF101116)

@Composable
private fun VoiceWidgetContent(context: Context, themeTint: Color, label: String, profile: VoiceMascotProfile) {
    val showLabel = LocalSize.current.width >= 120.dp
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(28.dp)
            .background(ColorProvider(day = WidgetDark, night = WidgetDark))
            .clickable(actionStartActivity(VoiceEntryPoints.launchIntent(context)))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MascotImage(profile, themeTint, contentDescription = if (showLabel) null else label)
            if (showLabel) {
                Spacer(GlanceModifier.width(10.dp))
                Text(
                    text = label,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(day = Color.White, night = Color.White),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun MascotImage(profile: VoiceMascotProfile, themeTint: Color, contentDescription: String?) {
    val mascot = profile.mascot
    val color = profile.options.color
    if (mascot == VoiceMascot.ORB) {
        val tint = color.rgb?.let { Color(0xFF000000L or it.toLong()) } ?: themeTint
        Image(
            provider = ImageProvider(R.drawable.ic_voice_orb),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(ColorProvider(day = tint, night = tint)),
            modifier = GlanceModifier.size(34.dp)
        )
        return
    }
    val context = LocalContext.current
    val side = (40 * context.resources.displayMetrics.density).roundToInt()
    val bitmap = remember(mascot, color, side) { VoiceMascotWidgetImage.render(context, profile, side) }
    Image(
        provider = ImageProvider(bitmap),
        contentDescription = contentDescription,
        modifier = GlanceModifier.size(40.dp)
    )
}

/**
 * The mascot as the app draws it at rest (VoiceMascotView with motion off): its artwork, the
 * colour layer tinted with the chosen colour, and the resting smile, which the app draws on top
 * because no image contains it. A widget cannot draw paths, so this renders one bitmap.
 */
internal object VoiceMascotWidgetImage {
    private val Ink = Color(0xFF3B0426).toArgb()

    fun render(context: Context, profile: VoiceMascotProfile, side: Int): Bitmap {
        val mascot = profile.mascot
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        fun layer(resource: Int, tint: Int?) {
            val drawable = ContextCompat.getDrawable(context, resource)?.mutate() ?: return
            drawable.setBounds(0, 0, side, side)
            if (tint != null) drawable.setTint(tint)
            drawable.draw(canvas)
        }
        layer(mascot.body, null)
        profile.options.color.rgb?.let { layer(mascot.colorLayer, (0xFF000000L or it.toLong()).toInt()) }
        val x = side * mascot.mouthX
        val y = side * mascot.mouthY
        val halfWidth = side * 0.031f
        val smile = Path().apply {
            moveTo(x - halfWidth, y)
            quadTo(x, y + side * 0.022f, x + halfWidth, y)
        }
        canvas.drawPath(smile, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink
            style = Paint.Style.STROKE
            strokeWidth = side * 0.009f
            strokeCap = Paint.Cap.ROUND
        })
        return bitmap
    }
}
