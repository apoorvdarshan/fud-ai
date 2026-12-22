package com.apoorvdarshan.calorietracker.ui.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Tab icons drawn for the app, where Material's shape is far from the iPhone app's. */
internal object TabBarIcons {
    /** Three rising bars. */
    val Bars: ImageVector by lazy {
        icon("Bars", bar(3f, 12.5f, 5f, 7.5f, 1.5f), bar(9.5f, 8.5f, 5f, 11.5f, 1.5f), bar(16f, 4.5f, 5f, 15.5f, 1.5f))
    }

    /** A level dumbbell. */
    val Dumbbell: ImageVector by lazy {
        icon(
            "Dumbbell",
            bar(1f, 8.5f, 2.6f, 7f, 1.1f), bar(4.3f, 5.5f, 4f, 13f, 1.5f), bar(9.2f, 10.8f, 5.6f, 2.4f, 0.8f),
            bar(15.7f, 5.5f, 4f, 13f, 1.5f), bar(20.4f, 8.5f, 2.6f, 7f, 1.1f)
        )
    }

    private class Bar(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float)

    private fun bar(x: Float, y: Float, w: Float, h: Float, r: Float) = Bar(x, y, w, h, r)

    private fun icon(name: String, vararg bars: Bar) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                for (b in bars) {
                    moveTo(b.x + b.r, b.y)
                    horizontalLineToRelative(b.w - 2 * b.r)
                    arcToRelative(b.r, b.r, 0f, false, true, b.r, b.r)
                    verticalLineToRelative(b.h - 2 * b.r)
                    arcToRelative(b.r, b.r, 0f, false, true, -b.r, b.r)
                    horizontalLineToRelative(-(b.w - 2 * b.r))
                    arcToRelative(b.r, b.r, 0f, false, true, -b.r, -b.r)
                    verticalLineToRelative(-(b.h - 2 * b.r))
                    arcToRelative(b.r, b.r, 0f, false, true, b.r, -b.r)
                    close()
                }
            }
        }.build()
}
