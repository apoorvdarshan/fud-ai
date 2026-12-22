package com.apoorvdarshan.calorietracker.ui.components

import com.apoorvdarshan.calorietracker.models.UpdateAsk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostUpdatePromptRulesTest {
    private val none = emptySet<UpdateAsk>()
    private val follow = setOf(UpdateAsk.FOLLOW)
    private val support = setOf(UpdateAsk.SUPPORT)
    private val both = follow + support

    @Test
    fun `a new user never gets the Mascot Cafe invite`() {
        // The first launch, which saves the answer, then one that comes back halfway through
        // onboarding, then the first one after it.
        val firstLaunch = PostUpdatePromptRules.mascotCafeSeen(saved = false, startsOnboarding = true)
        assertTrue(firstLaunch)
        val halfway = PostUpdatePromptRules.mascotCafeSeen(saved = firstLaunch, startsOnboarding = true)
        assertTrue(halfway)
        assertTrue(PostUpdatePromptRules.mascotCafeSeen(saved = halfway, startsOnboarding = false))
    }

    @Test
    fun `an existing user gets the Mascot Cafe invite until they have seen it`() {
        assertFalse(PostUpdatePromptRules.mascotCafeSeen(saved = false, startsOnboarding = false))
        assertTrue(PostUpdatePromptRules.mascotCafeSeen(saved = true, startsOnboarding = false))
    }

    @Test
    fun `the Mascot Cafe pages leave out what was asked and end with the rating`() {
        assertEquals(listOf(CafePage.Community, CafePage.Tips, CafePage.Rating), CafePage.afterVideo(none))
        assertEquals(listOf(CafePage.Tips, CafePage.Rating), CafePage.afterVideo(follow))
        assertEquals(listOf(CafePage.Community, CafePage.Rating), CafePage.afterVideo(support))
        assertEquals(listOf(CafePage.Rating), CafePage.afterVideo(both))
    }

    @Test
    fun `the shortcuts introduction is done after its first step once both were asked`() {
        for (asked in listOf(none, follow, support)) {
            assertEquals(1, PostUpdatePromptRules.settledShortcutStep(1, asked))
        }
        assertEquals(2, PostUpdatePromptRules.settledShortcutStep(1, both))
        // The shortcuts themselves are still explained, and done stays done.
        for (asked in listOf(none, follow, support, both)) {
            assertEquals(0, PostUpdatePromptRules.settledShortcutStep(0, asked))
            assertEquals(2, PostUpdatePromptRules.settledShortcutStep(2, asked))
        }
    }

    @Test
    fun `someone stopped at the shortcuts asks goes on to the next introduction once both were asked`() {
        val step = PostUpdatePromptRules.settledShortcutStep(1, both)
        assertTrue(PostUpdatePromptRules.shouldIntroducePlus(seen = false, bluetoothScaleIntroSeen = true, shortcutIntroStep = step))
    }

    @Test
    fun `Meet the developer is left out once its links were shown`() {
        assertTrue(PostUpdatePromptRules.shouldMeetDeveloper(seen = false, askedBefore = none))
        assertTrue(PostUpdatePromptRules.shouldMeetDeveloper(seen = false, askedBefore = support))
        assertFalse(PostUpdatePromptRules.shouldMeetDeveloper(seen = false, askedBefore = follow))
        assertFalse(PostUpdatePromptRules.shouldMeetDeveloper(seen = false, askedBefore = both))
        assertFalse(PostUpdatePromptRules.shouldMeetDeveloper(seen = true, askedBefore = none))
    }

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
