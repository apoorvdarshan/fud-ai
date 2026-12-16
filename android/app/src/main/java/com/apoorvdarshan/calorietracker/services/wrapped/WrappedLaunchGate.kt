package com.apoorvdarshan.calorietracker.services.wrapped

/**
 * Whether a launch of the app looks for Wrapped (shared/wrapped/README.md: it opens by itself
 * on app launch, before every other launch pop-up, and not over a voice or shortcut launch).
 *
 * A launch is every time the app comes to the screen from the background, or starts again after
 * Android ended it; rotating or changing the theme is not a new launch. A launch that cannot look
 * now (a voice or shortcut launch, onboarding still on screen, a conversation, paywall or food
 * analysis in front) leaves it to the next launch instead of deciding "no" for as long as the
 * screen stays alive. The year itself is read from storage by WrappedLoader, which waits for the
 * saved diary however long it takes to load, so a slow start never looks like an empty year.
 */
object WrappedLaunchGate {
    enum class Decision {
        /** Read the year now and open Wrapped (or its pop-ups) when it is due. */
        CHECK,
        /** Wrapped or its pop-ups are already on screen (opened, or restored after a restart). */
        ALREADY_SHOWING,
        /** Not on this launch; the next launch looks again. */
        NEXT_LAUNCH,
        /** This launch has already looked. */
        DONE
    }

    fun decide(
        launchId: Long,
        checkedLaunchId: Long,
        taskLaunch: Boolean,
        onboarded: Boolean,
        interruptible: Boolean,
        onScreen: Boolean
    ): Decision = when {
        launchId == checkedLaunchId -> Decision.DONE
        onScreen -> Decision.ALREADY_SHOWING
        taskLaunch || !onboarded || !interruptible -> Decision.NEXT_LAUNCH
        else -> Decision.CHECK
    }
}