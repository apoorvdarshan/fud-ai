package com.apoorvdarshan.calorietracker.ui.progress

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** Save stores the number the Log Weight wheels show (issue #808). */
class LogWeightShownValueTest {
    @Test
    fun aWholeKilogramWeightIsSavedAsItself() {
        assertEquals(80.0, logWeightShownKg(80.0, metric = true), 0.0)
        assertEquals("80.0", String.format(Locale.US, "%.1f", logWeightShownKg(80.0, metric = true)))
    }

    @Test
    fun aLastWeighInWithHiddenDecimalsIsSavedAsTheWheelsShowIt() {
        // A scale or Health Connect reading the wheels open on, saved without moving them.
        assertEquals(80.1, logWeightShownKg(80.14, metric = true), 0.0)
        assertEquals(80.4, logWeightShownKg(80.35000000000001, metric = true), 0.0)
    }

    @Test
    fun inPoundsTheSavedWeightIsThePoundsTheWheelsShow() {
        // 80.0 kg opens the pound wheels on 176.4.
        val savedKg = logWeightShownKg(80.0, metric = false)
        assertEquals(176.4 / 2.20462, savedKg, 1e-12)
        assertEquals("176.4", String.format(Locale.US, "%.1f", savedKg * 2.20462))
    }

    @Test
    fun everyPoundRowIsSavedAndShownAgainAsItself() {
        for (whole in 60..500) {
            for (tenth in 0..9) {
                val pickedKg = (whole + tenth / 10.0) / 2.20462
                val savedKg = logWeightShownKg(pickedKg, metric = false)
                assertEquals("$whole.$tenth", "$whole.$tenth", String.format(Locale.US, "%.1f", savedKg * 2.20462))
            }
        }
    }
}
