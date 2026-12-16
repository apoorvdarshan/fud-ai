package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.services.wrapped.WrappedLaunchPlan.Plan
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WrappedLaunchPlanTest {
    private val inSeason = LocalDate.of(2026, 12, 16)

    private fun plan(
        today: LocalDate = inSeason,
        onboarded: Boolean = true,
        hidden: Boolean = false,
        completed: Boolean = false,
        followUpStep: Int = 0,
        knownEligible: Boolean? = null
    ) = WrappedLaunchPlan.plan(today, onboarded, hidden, completed, followUpStep, followUpCount = 4, knownEligible = knownEligible)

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
    fun seasonEdgesAreIncluded() {
        assertEquals(Plan.OpenWhileLoading, plan(today = LocalDate.of(2026, 12, 1), knownEligible = true))
        assertEquals(Plan.OpenWhileLoading, plan(today = LocalDate.of(2027, 1, 31), knownEligible = true))
    }
}