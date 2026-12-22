package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPhotoReviewTest {
    private val groqPhotoLimit = checkNotNull(AIProvider.requestImageLimit(AIProvider.GROQ, null))

    /**
     * A hosted set over the limit (a restored draft, say) waits in the review until photos are
     * removed, rather than being cleared and failing; with the user's own key an over-limit set
     * can still reach an image fallback without a limit (#801, #712).
     */
    @Test
    fun reviewHoldsBackOnlyHostedSetsOverTheLimit() {
        val free = HostedAiConstants.FREE_SCAN_MAX_IMAGES
        assertTrue(canAnalyzeMealPhotos(1, free, hostedLimit = true))
        assertTrue(canAnalyzeMealPhotos(free, free, hostedLimit = true))
        assertFalse(canAnalyzeMealPhotos(free + 1, free, hostedLimit = true))
        assertFalse(canAnalyzeMealPhotos(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, free, hostedLimit = true))

        // With a plan hosted AI takes the usual ten.
        val plan = HostedAiConstants.PLAN_MAX_IMAGES
        assertTrue(canAnalyzeMealPhotos(plan, plan, hostedLimit = true))
        assertFalse(canAnalyzeMealPhotos(plan + 1, plan, hostedLimit = true))

        assertTrue(canAnalyzeMealPhotos(5, groqPhotoLimit, hostedLimit = false))
        assertTrue(
            canAnalyzeMealPhotos(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, hostedLimit = false)
        )

        // An empty review has nothing to send either way.
        assertFalse(canAnalyzeMealPhotos(0, free, hostedLimit = true))
        assertFalse(canAnalyzeMealPhotos(0, AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, hostedLimit = false))
    }

    /**
     * "Hosted AI accepts up to 3 photos per request." says 3, so it is used only for the free
     * scans' limit. A plan's ten and the user's own setup get the general note with its number.
     */
    @Test
    fun onlyTheFreeScanLimitIsNamedAsHostedAis() {
        assertTrue(namesHostedFreeScanLimit(hostedLimit = true, limit = HostedAiConstants.FREE_SCAN_MAX_IMAGES))
        assertFalse(namesHostedFreeScanLimit(hostedLimit = true, limit = HostedAiConstants.PLAN_MAX_IMAGES))
        // Groq's three on the user's own key is their setup's limit, not hosted AI's.
        assertFalse(namesHostedFreeScanLimit(hostedLimit = false, limit = groqPhotoLimit))
    }
}
