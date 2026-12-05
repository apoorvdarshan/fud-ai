package com.apoorvdarshan.calorietracker.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.backup.CloudBackupValue
import com.apoorvdarshan.calorietracker.models.DeletedScaleWeighIn
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.scale.PairedScale
import com.apoorvdarshan.calorietracker.services.scale.ScaleFamily
import com.apoorvdarshan.calorietracker.testing.FudAITestState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** What the Bluetooth scale keeps in the app's real store. */
@RunWith(AndroidJUnit4::class)
class BluetoothScaleStorageTest {
    private val container
        get() = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FudAIApp).container
    private val morning: Instant = Instant.parse("2026-12-05T07:30:00Z")

    private suspend fun deletions(prefs: PreferencesStore): WeightDeletions {
        lateinit var seen: WeightDeletions
        prefs.updateWeightEntriesSkippingDeleted { current, deleted ->
            seen = deleted
            current
        }
        return seen
    }

    @Test
    fun aDeletedScaleWeighInIsRememberedByItsTimeAndWeight() = runBlocking {
        FudAITestState.reset()
        val prefs = container.prefs
        // No Health Connect here: only what the history itself remembers is looked at.
        val history = WeightRepository(prefs, container.profileRepository, health = null)
        val typed = WeightEntry(date = morning.minusSeconds(86_400), weightKg = 73.0)
        val fromScale = WeightEntry(date = morning, weightKg = 72.35, source = WeightEntry.BLUETOOTH_SCALE_SOURCE)
        history.addEntry(typed)
        history.addEntry(fromScale)
        assertEquals("the source is part of what is saved", listOf(typed, fromScale), history.entries.first())
        assertEquals("and the profile follows the latest weigh-in", 72.35, container.profileRepository.current()?.weightKg)

        history.deleteEntry(fromScale.id)
        history.deleteEntry(typed.id)
        assertTrue(history.entries.first().isEmpty())
        val deleted = deletions(prefs)
        assertEquals(setOf(fromScale.id.toString(), typed.id.toString()), deleted.ids)
        // Only the scale's weigh-in has a copy in another app that could come back in its place.
        assertEquals(listOf(DeletedScaleWeighIn(morning, 72.35)), deleted.scaleWeighIns)
    }

    @Test
    fun aRestoreKeepsTheScaleChosenOnThisPhoneAndTakesTheSwitchFromTheBackup() = runBlocking {
        FudAITestState.reset()
        val prefs = container.prefs
        val scale = PairedScale("A0:85:5D:2B:25:33", "AAA044", ScaleFamily.ICOMON_BROADCAST).encode()
        prefs.setBluetoothScalePaired(scale)
        prefs.setBluetoothScaleEnabled(false)
        prefs.addDeletedScaleWeighIn(DeletedScaleWeighIn(morning, 72.35))

        val backup = prefs.snapshotCloudBackupValues()
        assertFalse("a scale's address means nothing on another phone", BLUETOOTH_SCALE_PAIRED_KEY in backup)
        assertEquals(CloudBackupValue.bool(false), backup["bluetoothScaleEnabled"])
        assertTrue("deletions travel with the history", "deletedScaleWeighIns" in backup)

        // A backup made where the feature was on, restored here.
        prefs.restoreCloudBackupValues(backup + ("bluetoothScaleEnabled" to CloudBackupValue.bool(true)))
        assertEquals(scale, prefs.bluetoothScalePaired.first())
        assertTrue(prefs.bluetoothScaleEnabled.first())
        assertEquals(listOf(DeletedScaleWeighIn(morning, 72.35)), deletions(prefs).scaleWeighIns)

        // One that carries a scale all the same (it should not) does not replace this phone's.
        prefs.restoreCloudBackupValues(backup + (BLUETOOTH_SCALE_PAIRED_KEY to CloudBackupValue.string("someone else's")))
        assertEquals(scale, prefs.bluetoothScalePaired.first())

        prefs.setBluetoothScalePaired(null)
        assertNull(prefs.bluetoothScalePaired.first())
        prefs.clearAll()
        assertFalse("Delete All Data turns it off", prefs.bluetoothScaleEnabled.first())
    }

    @Test
    fun onlyPeopleUpdatingAreIntroducedToTheScale() = runBlocking {
        // Someone who was already using the app has not seen the introduction yet.
        FudAITestState.reset(onboarded = false)
        val prefs = container.prefs
        assertFalse(prefs.hasSeenBluetoothScaleIntro.first())
        // Finishing onboarding on a new install marks it as seen: nothing to introduce.
        prefs.setOnboardingCompleted(true)
        assertTrue(prefs.hasSeenBluetoothScaleIntro.first())
        prefs.setHasSeenBluetoothScaleIntro(false)
        assertFalse(prefs.hasSeenBluetoothScaleIntro.first())
    }
}
