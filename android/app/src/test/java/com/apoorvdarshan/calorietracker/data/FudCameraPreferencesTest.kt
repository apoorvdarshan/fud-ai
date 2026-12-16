package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FudCameraPreferencesTest {
    @Test
    fun autoDetectIsOffAndTheTipUnseenUntilSaved() {
        assertFalse(PreferencesStore.readAutoDetectBarcodes(emptyPreferences()))
        assertFalse(PreferencesStore.readFudCameraBarcodeTipSeen(emptyPreferences()))
    }

    @Test
    fun savedValuesAreReadBackUnderTheirStoredNames() {
        val saved = preferencesOf(
            booleanPreferencesKey("autoDetectBarcodes") to true,
            booleanPreferencesKey("fudCameraBarcodeTipSeen") to true
        )
        assertTrue(PreferencesStore.readAutoDetectBarcodes(saved))
        assertTrue(PreferencesStore.readFudCameraBarcodeTipSeen(saved))
    }
}
