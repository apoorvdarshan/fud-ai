package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPhotoReviewTest {
    /**
     * A hosted set over the limit (a restored draft, say) waits in the review until photos are
     * removed, rather than being cleared and failing; with the user's own key an over-limit set
     * can still reach an image fallback without a limit (#801, #712).
     */
    @Test
    fun reviewHoldsBackOnlyHostedSetsOverTheLimit() {
        val hosted = HostedAiConstants.MAX_IMAGES
        assertTrue(canAnalyzeMealPhotos(1, hosted, hostedLimit = true))
        assertTrue(canAnalyzeMealPhotos(hosted, hosted, hostedLimit = true))
        assertFalse(canAnalyzeMealPhotos(hosted + 1, hosted, hostedLimit = true))
        assertFalse(canAnalyzeMealPhotos(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, hosted, hostedLimit = true))

        assertTrue(canAnalyzeMealPhotos(5, AIProvider.GROQ_REQUEST_IMAGE_LIMIT, hostedLimit = false))
        assertTrue(
            canAnalyzeMealPhotos(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, hostedLimit = false)
        )

        // An empty review has nothing to send either way.
        assertFalse(canAnalyzeMealPhotos(0, hosted, hostedLimit = true))
        assertFalse(canAnalyzeMealPhotos(0, AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, hostedLimit = false))
    }
}
