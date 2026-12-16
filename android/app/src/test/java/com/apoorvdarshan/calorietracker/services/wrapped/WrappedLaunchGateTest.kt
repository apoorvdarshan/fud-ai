package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.services.wrapped.WrappedLaunchGate.Decision
import org.junit.Assert.assertEquals
import org.junit.Test

class WrappedLaunchGateTest {
    private fun decide(
        launchId: Long = 2,
        checked: Long = 1,
        taskLaunch: Boolean = false,
        onboarded: Boolean = true,
        interruptible: Boolean = true,
        onScreen: Boolean = false
    ) = WrappedLaunchGate.decide(launchId, checked, taskLaunch, onboarded, interruptible, onScreen)

    @Test
    fun aPlainLaunchLooks() = assertEquals(Decision.CHECK, decide())

    @Test
    fun eachLaunchLooksOnce() {
        assertEquals(Decision.DONE, decide(launchId = 5, checked = 5))
        // Coming back from the background is a new launch, so it looks again.
        assertEquals(Decision.CHECK, decide(launchId = 6, checked = 5))
    }

    @Test
    fun aLaunchThatCannotLookLeavesItToTheNextOne() {
        // Before: a launch from a notification, a shortcut or a command decided "no" for as long
        // as the screen lived, and onboarding on screen did the same.
        assertEquals(Decision.NEXT_LAUNCH, decide(taskLaunch = true))
        assertEquals(Decision.NEXT_LAUNCH, decide(onboarded = false))
        assertEquals(Decision.NEXT_LAUNCH, decide(interruptible = false))
        // The next launch, a plain one, looks.
        assertEquals(Decision.CHECK, decide(launchId = 3, checked = 1))
    }

    @Test
    fun aStoryAlreadyOnScreenIsNotOpenedTwice() {
        assertEquals(Decision.ALREADY_SHOWING, decide(onScreen = true))
        assertEquals(Decision.ALREADY_SHOWING, decide(onScreen = true, taskLaunch = true))
    }
}