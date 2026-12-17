package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FudCameraPreferencesTest {
    @Test
    fun autoDetectIsOffAndTheTipUnseenUntilSaved() {
        assertEquals(CameraFlashMode.AUTO, PreferencesStore.readFoodCameraFlashMode(emptyPreferences()))
        assertFalse(PreferencesStore.readAutoDetectBarcodes(emptyPreferences()))
        assertFalse(PreferencesStore.readFudCameraBarcodeTipSeen(emptyPreferences()))
    }

    @Test
    fun savedValuesAreReadBackUnderTheirStoredNames() {
        val key = stringPreferencesKey("foodCameraFlashMode")
        for (mode in CameraFlashMode.entries) {
            assertEquals(mode, PreferencesStore.readFoodCameraFlashMode(preferencesOf(key to mode.name)))
        }
        assertEquals(CameraFlashMode.AUTO, PreferencesStore.readFoodCameraFlashMode(preferencesOf(key to "unknown")))
        val saved = preferencesOf(
            booleanPreferencesKey("autoDetectBarcodes") to true,
            booleanPreferencesKey("fudCameraBarcodeTipSeen") to true
        )
        assertTrue(PreferencesStore.readAutoDetectBarcodes(saved))
        assertTrue(PreferencesStore.readFudCameraBarcodeTipSeen(saved))
    }
}
