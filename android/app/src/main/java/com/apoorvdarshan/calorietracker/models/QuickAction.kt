package com.apoorvdarshan.calorietracker.models

import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R

enum class QuickAction(@param:StringRes val titleRes: Int) {
    CAMERA(R.string.home_menu_camera),
    PHOTOS(R.string.quick_action_photos),
    VOICE(R.string.home_menu_voice),
    TEXT(R.string.workout_text_menu),
    BARCODE(R.string.home_menu_barcode),
    FAVORITES(R.string.saved_meals_tab_favorites),
    FREQUENT(R.string.saved_meals_tab_frequent),
    RECENT(R.string.quick_action_recent),
    MANUAL(R.string.quick_action_manual),
    FASTING(R.string.fasting);

    companion object {
        val Defaults = listOf(CAMERA, VOICE, BARCODE)

        fun fromStorage(value: String?, fallback: QuickAction = CAMERA): QuickAction =
            entries.firstOrNull { it.name == value } ?: fallback
    }
}

data class QuickActionRequest(
    val action: QuickAction,
    val id: Long = System.nanoTime()
)
