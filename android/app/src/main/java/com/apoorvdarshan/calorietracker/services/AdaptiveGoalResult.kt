package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.UserProfile

/** What an Adaptive Goals run changed. */
data class AdaptiveGoalResult(
    val profile: UserProfile,
    val changed: Boolean,
    val updatedCalories: Int?,
    val message: String
)
