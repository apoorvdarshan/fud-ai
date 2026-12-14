package com.apoorvdarshan.calorietracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** Save stores the number the kg or lb weight wheels show (issue #808). */
class WeightWheelsSavedValueTest {
    private val logKg = 30..250
    private val logLb = 60..500
    private val sheetKg = 30..250
    private val sheetLb = 66..551

    @Test
    fun aWholeKilogramWeightIsSavedAsItself() {
        val saved = weightWheelsKg(80.0, metric = true, kgRows = logKg, lbRows = logLb)
        assertEquals(80.0, saved, 0.0)
        assertEquals("80.0", String.format(Locale.US, "%.1f", saved))
    }

    @Test
    fun aLastWeighInWithHiddenDecimalsIsSavedAsTheWheelsShowIt() {
        // A scale or Health Connect reading the wheels open on, saved without moving them.
        assertEquals(80.1, weightWheelsKg(80.14, true, logKg, logLb), 0.0)
        assertEquals(80.2, weightWheelsKg(80.16, true, logKg, logLb), 0.0)
        assertEquals(81.0, weightWheelsKg(80.96, true, logKg, logLb), 0.0)
    }

    @Test
    fun inPoundsTheSavedWeightIsThePoundsTheWheelsShow() {
        // 80.0 kg opens the pound wheels on 176.4.
        val savedKg = weightWheelsKg(80.0, metric = false, kgRows = logKg, lbRows = logLb)
        assertEquals(176.4 / 2.20462, savedKg, 1e-12)
        assertEquals("176.4", String.format(Locale.US, "%.1f", savedKg * 2.20462))
    }

    @Test
    fun everyPoundRowIsSavedAndShownAgainAsItself() {
        for (whole in logLb) {
            for (tenth in 0..9) {
                val pickedKg = (whole + tenth / 10.0) / WEIGHT_WHEEL_LBS_PER_KG
                val savedKg = weightWheelsKg(pickedKg, false, logKg, logLb)
                assertEquals("$whole.$tenth", "$whole.$tenth", String.format(Locale.US, "%.1f", savedKg * 2.20462))
                assertEquals("$whole.$tenth", whole * 10 + tenth, splitDecimalTenths(savedKg * WEIGHT_WHEEL_LBS_PER_KG, 60, 500))
            }
        }
    }

    @Test
    fun aWeightTheWheelsCannotShowIsKeptUntilAWheelMoves() {
        // 240 kg is 529.1 lb, past the pound wheels' last row (500.9 lb). The wheels open on
        // that row, and saving without touching them must not log 227.2 kg.
        assertEquals(240.0, weightWheelsKg(240.0, metric = false, kgRows = logKg, lbRows = logLb), 0.0)
        // The same weight fits the kilogram wheels and is saved as they show it.
        assertEquals(240.0, weightWheelsKg(240.0, metric = true, kgRows = logKg, lbRows = logLb), 0.0)
        // Below and above the kilogram wheels.
        assertEquals(24.3, weightWheelsKg(24.3, true, logKg, logLb), 0.0)
        assertEquals(262.47, weightWheelsKg(262.47, true, logKg, logLb), 0.0)
        // The last row itself is on the wheels.
        assertEquals(250.9, weightWheelsKg(250.9, true, logKg, logLb), 0.0)
        assertEquals(500.9 / 2.20462, weightWheelsKg(500.9 / 2.20462, false, logKg, logLb), 1e-12)
    }

    @Test
    fun aValueThatIsNotANumberIsLeftAlone() {
        assertEquals(true, weightWheelsKg(Double.NaN, true, logKg, logLb).isNaN())
    }

    @Test
    fun theSettingsSheetSavesTheTargetItShows() {
        // A new gain target opens on the current weight, 80.16 kg, shown as 80.2. Saving it
        // untouched used to hand back 80.16, which is not above the current weight.
        val target = weightWheelsKg(80.16, metric = true, kgRows = sheetKg, lbRows = sheetLb)
        assertEquals(80.2, target, 0.0)
        assertEquals(true, target > 80.16)
        // In pounds the sheet's wheels reach 551.9 lb, so 240 kg (529.1 lb) is on them.
        assertEquals(529.1 / 2.20462, weightWheelsKg(240.0, metric = false, kgRows = sheetKg, lbRows = sheetLb), 1e-12)
    }
}
