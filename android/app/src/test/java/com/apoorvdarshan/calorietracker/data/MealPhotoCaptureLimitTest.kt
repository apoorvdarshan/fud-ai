package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import org.junit.Assert.assertEquals
import org.junit.Test

class MealPhotoCaptureLimitTest {
    /** Hosted AI takes three photos per request and the Worker rejects more (#801). */
    @Test
    fun hostedCaptureStopsAtTheHostedPhotoLimit() {
        assertEquals(3, HostedAiConstants.MAX_IMAGES)
        assertEquals(HostedAiConstants.MAX_IMAGES, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, null, null))
        // A BYOK setup's own limits don't apply to hosted requests, in either direction.
        assertEquals(HostedAiConstants.MAX_IMAGES, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, 10, 10))
        assertEquals(HostedAiConstants.MAX_IMAGES, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, 2, null))
    }

    @Test
    fun ownKeyCaptureKeepsTheProviderLimits() {
        assertEquals(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, mealPhotoCaptureLimitFor(AiAccessMode.BYOK, null, null))
        assertEquals(3, mealPhotoCaptureLimitFor(AiAccessMode.BYOK, AIProvider.GROQ_REQUEST_IMAGE_LIMIT, null))
        assertEquals(3, mealPhotoCaptureLimitFor(AiAccessMode.BYOK, null, AIProvider.GROQ_REQUEST_IMAGE_LIMIT))
    }
}
