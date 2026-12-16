package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.services.wrapped.WrappedPlansRule.Decision
import org.junit.Assert.assertEquals
import org.junit.Test

class WrappedPlansRuleTest {
    private fun decide(
        available: Boolean = true,
        refreshed: Boolean = true,
        entitled: Boolean = false,
        loaded: Boolean = true,
        hasPlans: Boolean = true
    ) = WrappedPlansRule.decide(available, refreshed, entitled, loaded, hasPlans)

    @Test
    fun noPlanAndPlansOnSaleOffers() = assertEquals(Decision.OFFER, decide())

    @Test
    fun aFailedCheckKeepsTheStepForTheNextLaunch() {
        assertEquals(Decision.NOT_NOW, decide(refreshed = false))
        assertEquals(Decision.NOT_NOW, decide(loaded = false, hasPlans = false))
    }

    @Test
    fun knownNotToApplyIsSkippedForGood() {
        assertEquals(Decision.SKIP, decide(entitled = true))
        assertEquals(Decision.SKIP, decide(hasPlans = false))
        assertEquals(Decision.SKIP, decide(available = false, refreshed = false, loaded = false))
    }
}
