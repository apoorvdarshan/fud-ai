package com.apoorvdarshan.calorietracker.widget

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascot
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotColor
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotOptions
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotProfile
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceMascotWidgetImageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val side = 384

    @Test
    fun everyMascotIsDrawnWithItsRestingSmile() {
        for (mascot in VoiceMascot.entries.filter { it != VoiceMascot.ORB }) {
            val bitmap = VoiceMascotWidgetImage.render(context, VoiceMascotProfile(mascot), side)
            // The lowest point of the smile, where the curve is drawn in the app's ink colour.
            val pixel = bitmap.getPixel(
                (side * mascot.mouthX).roundToInt(),
                (side * mascot.mouthY + side * 0.011f).roundToInt()
            )
            val ink = abs(Color.red(pixel) - 0x3B) < 48 && abs(Color.green(pixel) - 0x04) < 48 &&
                abs(Color.blue(pixel) - 0x26) < 48 && Color.alpha(pixel) > 200
            assertTrue("${mascot.name} has no smile (pixel ${Integer.toHexString(pixel)})", ink)
        }
    }

    @Test
    fun aChosenColourTintsTheMascot() {
        val original = VoiceMascotWidgetImage.render(context, VoiceMascotProfile(VoiceMascot.TEDDY), side)
        val pink = VoiceMascotWidgetImage.render(
            context,
            VoiceMascotProfile(VoiceMascot.TEDDY, VoiceMascotOptions(color = VoiceMascotColor.PINK)),
            side
        )
        assertFalse(original.sameAs(pink))
    }
}
