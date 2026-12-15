package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import com.apoorvdarshan.calorietracker.models.WaterReminderSchedule

/**
 * Where the water reminder's repeat schedule (#815) lives in DataStore: three whole numbers,
 * so a Drive backup carries them and "Delete All Data" removes them with everything else.
 */
internal object WaterReminderPreferences {
    val INTERVAL_HOURS = intPreferencesKey(WaterReminderSchedule.INTERVAL_HOURS_KEY)
    val START_MINUTE = intPreferencesKey(WaterReminderSchedule.START_MINUTE_KEY)
    val END_MINUTE = intPreferencesKey(WaterReminderSchedule.END_MINUTE_KEY)

    /** Nothing saved, or a value that could not have been chosen, reads as the default. */
    fun read(prefs: Preferences): WaterReminderSchedule = WaterReminderSchedule.fromStorage(
        intervalHours = prefs.wholeNumber(INTERVAL_HOURS),
        startMinute = prefs.wholeNumber(START_MINUTE),
        endMinute = prefs.wholeNumber(END_MINUTE)
    )

    fun write(prefs: MutablePreferences, schedule: WaterReminderSchedule) {
        val valid = schedule.normalized()
        prefs[INTERVAL_HOURS] = valid.intervalHours
        prefs[START_MINUTE] = valid.startMinute
        prefs[END_MINUTE] = valid.endMinute
    }

    // A restored backup can hold another type under the same name; that reads as not saved
    // instead of failing the whole settings read.
    private fun Preferences.wholeNumber(key: Preferences.Key<Int>): Int? = asMap()[key] as? Int
}