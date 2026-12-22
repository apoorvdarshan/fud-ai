package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeScansEndTest {
    private fun headline(needsPlan: Boolean = true, left: Int = 0, offersOwnKey: Boolean = true, meals: Int = 5) =
        paywallHeadline(needsPlan, left, offersOwnKey, meals)

    @Test
    fun theHeadlineNamesTheMealsOnceThereAreTwo() {
        assertEquals(PaywallHeadline.FreeScansDone(null), headline(meals = 0))
        assertEquals(PaywallHeadline.FreeScansDone(null), headline(meals = 1))
        assertEquals(PaywallHeadline.FreeScansDone(2), headline(meals = 2))
        assertEquals(PaywallHeadline.FreeScansDone(140), headline(meals = 140))
    }

    @Test
    fun everyoneElseSeesThePlansHeadline() {
        assertEquals(PaywallHeadline.Plans, headline(needsPlan = false))
        assertEquals(PaywallHeadline.Plans, headline(left = 1))
        // The text points to the own-key link, so it needs the link to be there.
        assertEquals(PaywallHeadline.Plans, headline(offersOwnKey = false))
    }

    @Test
    fun onlyPhotosAndDescriptionsCountAsLoggedWithAi() {
        val entries = FoodSource.entries.map {
            FoodEntry(name = it.name, calories = 100, protein = 1.0, carbs = 1.0, fat = 1.0, source = it)
        }
        assertEquals(3, aiMealCount(entries))
        assertEquals(0, aiMealCount(emptyList()))
    }

    private fun opens(
        before: Int? = 1,
        now: Int = 0,
        needsPlan: Boolean = true,
        hasPrices: Boolean = true,
        ratingAsked: Boolean = false,
        alreadyDone: Boolean = false
    ) = opensPaywallAfterLastFreeScan(before, now, needsPlan, hasPrices, ratingAsked, alreadyDone)

    @Test
    fun thePaywallOpensOnceTheLastFreeScanIsLogged() {
        assertTrue(opens())
        assertTrue(opens(before = 3))
        assertFalse(opens(before = 2, now = 1))
    }

    @Test
    fun itStaysClosedForEveryoneElse() {
        // Ran out before this version, or logged something that was not scanned.
        assertFalse(opens(before = 0))
        assertFalse(opens(before = null))
        // On an own key, with a plan, or before RevenueCat has answered.
        assertFalse(opens(needsPlan = hostedNeedsPlan(isHosted = false, loaded = true, isEntitled = false)))
        assertFalse(opens(needsPlan = hostedNeedsPlan(isHosted = true, loaded = true, isEntitled = true)))
        assertFalse(opens(needsPlan = hostedNeedsPlan(isHosted = true, loaded = false, isEntitled = false)))
        assertFalse(opens(hasPrices = false))
        assertFalse(opens(ratingAsked = true))
        assertFalse(opens(alreadyDone = true))
    }
}
