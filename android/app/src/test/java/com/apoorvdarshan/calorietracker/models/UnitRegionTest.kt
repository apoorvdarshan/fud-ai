package com.apoorvdarshan.calorietracker.models

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitRegionTest {
    @Test fun onlyTheUsAndItsUnitsStartInPoundsAndFeet() {
        assertFalse(UnitRegion.usesMetric("US"))
        assertFalse(UnitRegion.usesMetric("us"))
        assertTrue(UnitRegion.usesMetric("IN"))
        assertTrue(UnitRegion.usesMetric("GB"))
        assertTrue(UnitRegion.usesMetric(""))
    }
}
