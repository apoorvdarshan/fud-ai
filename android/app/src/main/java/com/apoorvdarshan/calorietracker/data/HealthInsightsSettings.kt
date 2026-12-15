package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey

/**
 * Settings › App Settings switches for the Progress health insights (diet quality score and
 * health age). Both on by default; stored like the other display switches, so the Drive backup
 * (which copies every DataStore key) and Delete All Data (which clears them) cover them.
 */
object HealthInsightsSettings {
    const val SHOW_HEALTH_AGE = "showHealthAge"
    const val SHOW_DIET_QUALITY_SCORE = "showDietQualityScore"

    val showHealthAgeKey = booleanPreferencesKey(SHOW_HEALTH_AGE)
    val showDietQualityScoreKey = booleanPreferencesKey(SHOW_DIET_QUALITY_SCORE)

    fun showHealthAge(prefs: Preferences): Boolean = prefs[showHealthAgeKey] ?: true
    fun showDietQualityScore(prefs: Preferences): Boolean = prefs[showDietQualityScoreKey] ?: true
}