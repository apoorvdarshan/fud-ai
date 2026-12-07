package com.apoorvdarshan.calorietracker.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostUpdatePromptRulesTest {
    @Test
    fun `the Plus introduction waits its turn`() {
        assertTrue(PostUpdatePromptRules.shouldIntroducePlus(seen = false, bluetoothScaleIntroSeen = true, shortcutIntroStep = 2))
        // The Bluetooth scale introduction comes first, on a launch of its own.
        assertFalse(PostUpdatePromptRules.shouldIntroducePlus(seen = false, bluetoothScaleIntroSeen = false, shortcutIntroStep = 2))
        // So does each step of the Home shortcuts one.
        assertFalse(PostUpdatePromptRules.shouldIntroducePlus(seen = false, bluetoothScaleIntroSeen = true, shortcutIntroStep = 0))
        assertFalse(PostUpdatePromptRules.shouldIntroducePlus(seen = false, bluetoothScaleIntroSeen = true, shortcutIntroStep = 1))
    }

    @Test
    fun `the Plus introduction is shown once`() {
        // Also how a fresh install never sees it: onboarding marks it seen.
        assertFalse(PostUpdatePromptRules.shouldIntroducePlus(seen = true, bluetoothScaleIntroSeen = true, shortcutIntroStep = 2))
        assertFalse(PostUpdatePromptRules.shouldIntroducePlus(seen = true, bluetoothScaleIntroSeen = false, shortcutIntroStep = 0))
    }

    @Test
    fun `yearly is offered once per plan period`() {
        val expiry = 1_800_000_000_000L
        val nextPeriod = expiry + 30L * 86_400_000
        assertTrue(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = expiry, shownForMillis = null))
        assertFalse(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = expiry, shownForMillis = expiry))
        // The plan was kept, and its renewal turned off again a month later.
        assertTrue(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = nextPeriod, shownForMillis = expiry))
        assertFalse(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = nextPeriod, shownForMillis = nextPeriod))
    }

    @Test
    fun `yearly is not offered while no monthly plan is ending`() {
        assertFalse(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = null, shownForMillis = null))
        assertFalse(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = null, shownForMillis = 1_800_000_000_000L))
    }

    @Test
    fun `the same expiry reported a moment apart is the same plan period`() {
        val expiry = 1_800_000_000_000L
        assertFalse(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = expiry + 999, shownForMillis = expiry))
        assertFalse(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = expiry - 1_000, shownForMillis = expiry))
        assertTrue(PostUpdatePromptRules.shouldOfferYearly(endingExpiryMillis = expiry + 1_001, shownForMillis = expiry))
    }
}
