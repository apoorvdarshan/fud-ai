package com.apoorvdarshan.calorietracker.models

import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Shown to people as "Sex". The type and its saved key keep the old name so existing profiles
 * and backups still open.
 */
@Serializable
enum class Gender {
    @SerialName("male") MALE,
    @SerialName("female") FEMALE,

    /**
     * No longer offered. Profiles saved with the old "Other" option keep it, and their numbers,
     * until they choose; Settings shows them "Not set".
     */
    @SerialName("other") OTHER;

    @get:StringRes
    val displayNameRes: Int get() = when (this) {
        MALE -> R.string.gender_male
        FEMALE -> R.string.gender_female
        OTHER -> R.string.settings_not_set
    }

    companion object {
        /** What people can choose. */
        val choices = listOf(MALE, FEMALE)
    }
}
