package com.apoorvdarshan.calorietracker.ui.home

import android.content.SharedPreferences

/** What the text box shows when it opens. A meal's words stay there until the AI has answered (#884). */
internal class WrittenMealDraft(private val preferences: SharedPreferences) {
    /** Spoken words are kept too, but never over something typed earlier. */
    fun keep(description: String) {
        if (saved.isBlank()) preferences.edit().putString(KEY, description).apply()
    }

    fun answered(description: String) {
        if (saved.trim() == description.trim()) preferences.edit().remove(KEY).apply()
    }

    private val saved get() = preferences.getString(KEY, null).orEmpty()

    private companion object {
        const val KEY = "text"
    }
}
