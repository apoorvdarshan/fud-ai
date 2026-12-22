package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import org.junit.Assert.assertEquals
import org.junit.Test

class MealPhotoCaptureLimitTest {
    private val groqPhotoLimit = checkNotNull(AIProvider.requestImageLimit(AIProvider.GROQ, null))

    /** Hosted AI takes 3 photos per request on the free scans and 10 with Plus or Pro (#801). */
    @Test
    fun hostedPhotoLimitFollowsThePlan() {
        assertEquals(3, HostedAiConstants.maxImages(hasPlan = false))
        assertEquals(10, HostedAiConstants.maxImages(hasPlan = true))
        assertEquals(3, HostedAiConstants.FREE_SCAN_MAX_IMAGES)
        assertEquals(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, HostedAiConstants.PLAN_MAX_IMAGES)
    }

    /** The Worker rejects more than the plan's limit, so hosted capture stops there (#801). */
    @Test
    fun hostedCaptureStopsAtThePlansPhotoLimit() {
        assertEquals(3, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, hasHostedPlan = false, null, null))
        assertEquals(10, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, hasHostedPlan = true, null, null))
        // A BYOK setup's own limits don't apply to hosted requests, in either direction.
        assertEquals(3, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, hasHostedPlan = false, 10, 10))
        assertEquals(10, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, hasHostedPlan = true, 2, null))
        assertEquals(10, mealPhotoCaptureLimitFor(AiAccessMode.HOSTED, hasHostedPlan = true, null, groqPhotoLimit))
    }

    @Test
    fun ownKeyCaptureKeepsTheProviderLimits() {
        // A plan doesn't change the user's own providers.
        for (hasHostedPlan in listOf(false, true)) {
            assertEquals(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, mealPhotoCaptureLimitFor(AiAccessMode.BYOK, hasHostedPlan, null, null))
            assertEquals(3, mealPhotoCaptureLimitFor(AiAccessMode.BYOK, hasHostedPlan, groqPhotoLimit, null))
            assertEquals(3, mealPhotoCaptureLimitFor(AiAccessMode.BYOK, hasHostedPlan, null, groqPhotoLimit))
        }
    }
}
