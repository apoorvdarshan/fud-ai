package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.models.UpdateAsk
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedLaunchPlan.Plan
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedFollowUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WrappedLaunchPlanTest {
    private val inSeason = LocalDate.of(2026, 12, 16)
    private val none = emptySet<UpdateAsk>()
    private val follow = setOf(UpdateAsk.FOLLOW)
    private val support = setOf(UpdateAsk.SUPPORT)
    private val both = follow + support

    private fun plan(
        today: LocalDate = inSeason,
        onboarded: Boolean = true,
        hidden: Boolean = false,
        completed: Boolean = false,
        followUpStep: Int = 0,
        askedBefore: Set<UpdateAsk> = none,
        knownEligible: Boolean? = null
    ) = WrappedLaunchPlan.plan(
        today, onboarded, hidden, completed,
        nextFollowUpStep = WrappedFollowUp.nextStep(followUpStep, askedBefore), knownEligible = knownEligible
    )

    @Test
    fun knownToQualifyOpensAtOnceWhileTheYearLoads() =
        assertEquals(Plan.OpenWhileLoading, plan(knownEligible = true))

    @Test
    fun notKnownYetReadsTheYearFirstSoNobodyWhoDoesNotQualifySeesIt() {
        assertEquals(Plan.LoadThenDecide, plan(knownEligible = null))
        // "No" last time is checked again: a seventh day may have been logged since.
        assertEquals(Plan.LoadThenDecide, plan(knownEligible = false))
    }

    @Test
    fun outOfSeasonOrBeforeOnboardingNothing() {
        assertEquals(Plan.Nothing, plan(today = LocalDate.of(2026, 11, 30), knownEligible = true))
        assertEquals(Plan.Nothing, plan(today = LocalDate.of(2027, 2, 1), knownEligible = true))
        assertEquals(Plan.Nothing, plan(onboarded = false, knownEligible = true))
    }

    @Test
    fun hiddenStopsTheStoriesAndThePopUps() {
        assertEquals(Plan.Nothing, plan(hidden = true, knownEligible = true))
        assertEquals(Plan.Nothing, plan(hidden = true, completed = true, followUpStep = 1))
    }

    @Test
    fun completedGoesOnWithThePopUpsNotTheStories() {
        assertEquals(Plan.FollowUps(2), plan(completed = true, followUpStep = 2, knownEligible = true))
        assertEquals(Plan.Nothing, plan(completed = true, followUpStep = 4, knownEligible = true))
    }

    @Test
    fun followAndSupportAreSkippedOnceAskedElsewhere() {
        // Every saved step (how many were moved past), then the pop-up a launch goes on with.
        fun steps(askedBefore: Set<UpdateAsk>) = (0..4).map { WrappedFollowUp.nextStep(it, askedBefore) }
        assertEquals(listOf(0, 1, 2, 3, null), steps(none))
        assertEquals(listOf(1, 1, 2, 3, null), steps(follow))
        assertEquals(listOf(0, 2, 2, 3, null), steps(support))
        assertEquals(listOf(2, 2, 2, 3, null), steps(both))
        // Past the end (a step saved by a version with more of them) is over, not a crash.
        assertNull(WrappedFollowUp.nextStep(9, none))
    }

    @Test
    fun completedIsDueOnlyWhileSomethingIsLeftToShow() {
        assertEquals(Plan.FollowUps(0), plan(completed = true, followUpStep = 0))
        // Killed on the follow pop-up: it was on screen, so the next launch goes on after it.
        assertEquals(Plan.FollowUps(1), plan(completed = true, followUpStep = 0, askedBefore = follow))
        // Asked elsewhere already: straight to the plans, then the rating, as before.
        assertEquals(Plan.FollowUps(2), plan(completed = true, followUpStep = 0, askedBefore = both))
        assertEquals(Plan.FollowUps(3), plan(completed = true, followUpStep = 3, askedBefore = both))
        // Nothing left: not due, so the other introductions get their turn.
        assertEquals(Plan.Nothing, plan(completed = true, followUpStep = 4, askedBefore = none))
        assertEquals(Plan.Nothing, plan(completed = true, followUpStep = 4, askedBefore = both))
    }

    @Test
    fun whatWasAskedElsewhereNeverHoldsBackTheStories() =
        assertEquals(Plan.OpenWhileLoading, plan(askedBefore = both, knownEligible = true))

    @Test
    fun seasonEdgesAreIncluded() {
        assertEquals(Plan.OpenWhileLoading, plan(today = LocalDate.of(2026, 12, 1), knownEligible = true))
        assertEquals(Plan.OpenWhileLoading, plan(today = LocalDate.of(2027, 1, 31), knownEligible = true))
    }
}