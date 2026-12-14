package com.apoorvdarshan.calorietracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** The whole + tenths wheels must show the number they were given (issue #808). */
class SplitDecimalWheelTest {
    @Test
    fun aWeightEndingInPointOneIsNotShownAsPointZero() {
        // 80.1 is stored as 80.0999..., so cutting the tenths off showed 80.0.
        assertEquals(801, splitDecimalTenths(80.1, 30, 250))
        assertEquals(800, splitDecimalTenths(80.0, 30, 250))
    }

    @Test
    fun everyRowTheWheelsCanBuildIsShownAsItself() {
        for (whole in 30..250) {
            for (tenth in 0..9) {
                // The same sum the picker hands back when a wheel lands on a row.
                val picked = whole + tenth / 10.0
                assertEquals("$whole.$tenth", whole * 10 + tenth, splitDecimalTenths(picked, 30, 250))
            }
        }
    }

    @Test
    fun everyPoundRowSurvivesTheTripThroughKilograms() {
        // In pounds the dialog keeps kilograms and converts back for the wheels.
        for (whole in 60..500) {
            for (tenth in 0..9) {
                val keptKg = (whole + tenth / 10.0) / 2.20462
                assertEquals("$whole.$tenth", whole * 10 + tenth, splitDecimalTenths(keptKg * 2.20462, 60, 500))
            }
        }
    }

    @Test
    fun aValueBetweenRowsIsShownAsTheNearestTenth() {
        assertEquals(801, splitDecimalTenths(80.14, 30, 250))
        assertEquals(802, splitDecimalTenths(80.16, 30, 250))
        assertEquals(800, splitDecimalTenths(79.96, 30, 250))
    }

    @Test
    fun valuesOutsideTheWheelsLandOnTheirFirstOrLastRow() {
        assertEquals(300, splitDecimalTenths(12.0, 30, 250))
        assertEquals(2509, splitDecimalTenths(250.9, 30, 250))
        assertEquals(2509, splitDecimalTenths(400.0, 30, 250))
        assertEquals(300, splitDecimalTenths(Double.NaN, 30, 250))
    }

    @Test
    fun theShownNumberIsTheTenthsAsADecimal() {
        assertEquals(80.1, splitDecimalShown(80.14, 30, 250), 0.0)
        assertEquals(30.0, splitDecimalShown(5.0, 30, 250), 0.0)
    }
}
