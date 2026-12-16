package com.apoorvdarshan.calorietracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FudCameraRulesTest {
    @Test
    fun theSwitcherShowsOnlyWithBarcodeAndAutoDetectOff() {
        assertTrue(FudCameraRules.showsModeSwitcher(barcodeAvailable = true, autoDetect = false))
        assertFalse(FudCameraRules.showsModeSwitcher(barcodeAvailable = true, autoDetect = true))
        assertFalse(FudCameraRules.showsModeSwitcher(barcodeAvailable = false, autoDetect = false))
    }

    @Test
    fun photoModeWatchesForBarcodesOnlyWithAutoDetect() {
        assertFalse(FudCameraRules.watchesForBarcodes(FudCameraMode.PHOTO, barcodeAvailable = true, autoDetect = false))
        assertTrue(FudCameraRules.watchesForBarcodes(FudCameraMode.PHOTO, barcodeAvailable = true, autoDetect = true))
        assertTrue(FudCameraRules.watchesForBarcodes(FudCameraMode.BARCODE, barcodeAvailable = true, autoDetect = false))
        assertFalse(FudCameraRules.watchesForBarcodes(FudCameraMode.BARCODE, barcodeAvailable = false, autoDetect = true))
    }

    @Test
    fun withAutoDetectOrWithoutBarcodeTheCameraIsInPhotoMode() {
        assertEquals(FudCameraMode.BARCODE, FudCameraRules.effectiveMode(FudCameraMode.BARCODE, true, false))
        assertEquals(FudCameraMode.PHOTO, FudCameraRules.effectiveMode(FudCameraMode.BARCODE, true, true))
        assertEquals(FudCameraMode.PHOTO, FudCameraRules.effectiveMode(FudCameraMode.BARCODE, false, false))
    }

    @Test
    fun theTipShowsOnceWhereItApplies() {
        assertTrue(FudCameraRules.showsTip(barcodeAvailable = true, autoDetect = false, tipSeen = false))
        assertFalse(FudCameraRules.showsTip(barcodeAvailable = true, autoDetect = false, tipSeen = true))
        assertFalse(FudCameraRules.showsTip(barcodeAvailable = true, autoDetect = true, tipSeen = false))
        assertFalse(FudCameraRules.showsTip(barcodeAvailable = false, autoDetect = false, tipSeen = false))
    }

    @Test
    fun aBarcodeCountsAfterThreeReadsWithinOneAndAHalfSeconds() {
        val sightings = BarcodeSightings()
        assertNull(sightings.see(listOf("4006381333931"), 0))
        assertNull(sightings.see(emptyList(), 200))
        assertNull(sightings.see(listOf("4006381333931"), 400))
        assertEquals("4006381333931", sightings.see(listOf("4006381333931"), 1_400))
    }

    @Test
    fun readsSpreadOverMoreThanTheWindowOrOfOtherCodesStartAgain() {
        val slow = BarcodeSightings()
        assertNull(slow.see(listOf("111"), 0))
        assertNull(slow.see(listOf("111"), 1_000))
        assertNull(slow.see(listOf("111"), 1_600))
        assertNull(slow.see(listOf("111"), 2_000))
        assertEquals("111", slow.see(listOf("111"), 2_100))

        val mixed = BarcodeSightings()
        assertNull(mixed.see(listOf("111"), 0))
        assertNull(mixed.see(listOf("222"), 100))
        assertNull(mixed.see(listOf("111"), 200))
        assertNull(mixed.see(listOf("111"), 300))
        assertEquals("111", mixed.see(listOf("111"), 400))
    }
}
