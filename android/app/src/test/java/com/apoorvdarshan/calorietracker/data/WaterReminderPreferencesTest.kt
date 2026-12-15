package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.backup.CloudBackupValue
import com.apoorvdarshan.calorietracker.models.WaterReminderSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WaterReminderPreferencesTest {
    @Test
    fun nothingSavedIsOnceADayWithTheDefaultHours() {
        assertEquals(WaterReminderSchedule(0, 540, 1260), WaterReminderPreferences.read(emptyPreferences()))
    }

    @Test
    fun writeThenReadKeepsTheSchedule() {
        val prefs = mutablePreferencesOf()
        WaterReminderPreferences.write(prefs, WaterReminderSchedule(3, 510, 1200))
        assertEquals(WaterReminderSchedule(3, 510, 1200), WaterReminderPreferences.read(prefs))
        assertEquals(3, prefs[intPreferencesKey("waterReminderIntervalHours")])
        assertEquals(510, prefs[intPreferencesKey("waterReminderStartMinute")])
        assertEquals(1200, prefs[intPreferencesKey("waterReminderEndMinute")])
    }

    @Test
    fun invalidValuesAreNeverWrittenAndReadAsDefaults() {
        val prefs = mutablePreferencesOf()
        WaterReminderPreferences.write(prefs, WaterReminderSchedule(6, -10, 2000))
        assertEquals(WaterReminderSchedule(), WaterReminderPreferences.read(prefs))
        val stored = preferencesOf(
            intPreferencesKey("waterReminderIntervalHours") to 12,
            intPreferencesKey("waterReminderStartMinute") to 1500,
            intPreferencesKey("waterReminderEndMinute") to 600
        )
        assertEquals(WaterReminderSchedule(0, 540, 600), WaterReminderPreferences.read(stored))
    }

    @Test
    fun aValueOfTheWrongTypeReadsAsNotSaved() {
        val stored = preferencesOf(stringPreferencesKey("waterReminderIntervalHours") to "2")
        assertEquals(WaterReminderSchedule(), WaterReminderPreferences.read(stored))
    }

    /** A Drive backup carries every int key not excluded by name; a restore writes it back as an int key. */
    @Test
    fun aDriveBackupKeepsTheSchedule() {
        val names = listOf(
            WaterReminderSchedule.INTERVAL_HOURS_KEY,
            WaterReminderSchedule.START_MINUTE_KEY,
            WaterReminderSchedule.END_MINUTE_KEY
        )
        for (name in names) assertFalse("$name is left out of backups", name in CloudBackupPolicy.excludedKeys)

        val original = mutablePreferencesOf()
        WaterReminderPreferences.write(original, WaterReminderSchedule(2, 480, 1320))
        // What snapshotCloudBackupValues and restoreCloudBackupValues do with an Int value.
        val backup = original.asMap().mapKeys { it.key.name }.mapValues { CloudBackupValue.int(it.value as Int) }
        val restored = mutablePreferencesOf()
        for ((name, value) in backup) value.i?.let { restored[intPreferencesKey(name)] = it }
        assertEquals(WaterReminderSchedule(2, 480, 1320), WaterReminderPreferences.read(restored))
    }
}