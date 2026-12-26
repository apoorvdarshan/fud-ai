package com.apoorvdarshan.calorietracker.models

import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R

/** What Home counts the day's deficit or surplus from. Mirrors iOS `HomeDeficitSource`. */
enum class HomeDeficitSource(
    val storageValue: String,
    @get:StringRes val titleRes: Int,
    @get:StringRes val textRes: Int
) {
    /** Estimated maintenance. */
    ESTIMATED("estimated", R.string.home_deficit_estimated, R.string.home_deficit_estimated_text),

    /** The day's burned calories from Health Connect. */
    BURNED("burned", R.string.home_deficit_burned, R.string.home_deficit_burned_text),

    /** No maintenance and no deficit. */
    HIDDEN("hidden", R.string.home_deficit_hidden, R.string.home_deficit_hidden_text);

    companion object {
        val Default = ESTIMATED
        fun fromStorage(value: String?): HomeDeficitSource = entries.firstOrNull { it.storageValue == value } ?: Default
    }
}
