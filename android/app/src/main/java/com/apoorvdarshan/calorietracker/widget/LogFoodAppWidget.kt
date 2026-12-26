package com.apoorvdarshan.calorietracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.stringPreferencesKey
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
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.apoorvdarshan.calorietracker.AppLocalization
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.FoodLogMethod
import com.apoorvdarshan.calorietracker.models.QuickAction
import com.apoorvdarshan.calorietracker.services.QuickActionShortcutManager
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * Opens the app straight in one way of logging food, picked in [LogFoodWidgetActivity] for each
 * widget on its own. Mirrors iOS `LogFoodWidget`.
 */
class LogFoodAppWidget : FudGlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val themeColor = PreferencesStore(context).appThemeColor
        val initial = runCatching { themeColor.first() }.getOrDefault(AppThemeColor.DEFAULT_KEY)
        provideContent {
            val key by themeColor.collectAsState(initial)
            LogFoodWidgetContent(method(currentState(METHOD_KEY)), AppThemeColor.fromKey(key).start.toArgb())
        }
    }

    companion object {
        val METHOD_KEY = stringPreferencesKey("logFoodMethod")

        /** What the widget can open: everything a home-screen shortcut can. */
        val METHODS: List<FoodLogMethod> = FoodLogMethod.entries.filter { it.quickAction != null }

        fun method(stored: String?): FoodLogMethod =
            METHODS.firstOrNull { it.storageKey == stored } ?: FoodLogMethod.CAMERA
    }
}

class LogFoodWidgetReceiver : FudGlanceAppWidgetReceiver() {
    override val glanceAppWidget = LogFoodAppWidget()
}

@Composable
private fun LogFoodWidgetContent(method: FoodLogMethod, tint: Int) {
    val context = LocalContext.current
    val localized = AppLocalization.context(context)
    val size = LocalSize.current
    val title = localized.getString(method.titleRes)
    val logFood = localized.getString(R.string.widget_log_food_label)
    // One cell has room for the icon only, one row for the icon and the method.
    val showMethod = size.width >= 90.dp && size.height >= 64.dp
    val showLogFood = showMethod && size.height >= 100.dp
    val iconSide = if (showLogFood) 34 else 28
    val pixels = (iconSide * context.resources.displayMetrics.density).roundToInt()
    val icon = remember(method, tint, pixels) { method.icon.toBitmap(pixels, tint) }
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetTheme.backgroundProvider)
            .cornerRadius(22.dp)
            .clickable(
                actionStartActivity(
                    QuickActionShortcutManager.launchIntent(context, method.quickAction ?: QuickAction.CAMERA)
                )
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = if (showLogFood) null else "$logFood, $title",
                modifier = GlanceModifier.size(iconSide.dp)
            )
            if (showLogFood) {
                Spacer(GlanceModifier.height(8.dp))
                Text(
                    logFood,
                    maxLines = 2,
                    style = TextStyle(
                        color = WidgetTheme.primaryTextProvider, fontWeight = FontWeight.Bold,
                        fontSize = 16.sp, textAlign = TextAlign.Center
                    )
                )
            }
            if (showMethod) {
                Spacer(GlanceModifier.height(3.dp))
                Text(
                    title,
                    maxLines = if (showLogFood) 2 else 1,
                    style = TextStyle(
                        color = WidgetTheme.secondaryTextProvider, fontSize = 12.sp, textAlign = TextAlign.Center
                    )
                )
            }
        }
    }
}

/** A widget can't draw a Compose icon, so its paths go into a bitmap. */
internal fun ImageVector.toBitmap(side: Int, tint: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(side / viewportWidth, side / viewportHeight)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
    root.forEach { node ->
        if (node is VectorPath) {
            val path = PathParser().addPathNodes(node.pathData).toPath().apply { fillType = node.pathFillType }
            canvas.drawPath(path.asAndroidPath(), paint)
        }
    }
    return bitmap
}
