package com.apoorvdarshan.calorietracker.services.wrapped

import java.time.LocalDate

/**
 * What a launch does about Wrapped before the year has been read (shared/wrapped/README.md).
 *
 * Reading the year means decoding the whole diary, which takes seconds on a long one. Whether
 * someone qualifies (7 logged days) is remembered whenever the year is read; logged days only
 * grow, so once it is known yes the stories can open the moment the app is on screen, over a
 * loading screen in their own colours, while the year loads behind them. When it is not known
 * yet (or was no last time, since a day may have been logged since), the year is read first and
 * nothing shows to someone who does not qualify.
 */
object WrappedLaunchPlan {
    sealed interface Plan {
        /** Nothing about Wrapped on this launch. */
        data object Nothing : Plan
        /** Wrapped is done; the pop-ups after it from [step] on. */
        data class FollowUps(val step: Int) : Plan
        /** Known to qualify: open the stories now and read the year behind the loading screen. */
        data object OpenWhileLoading : Plan
        /** Read the year, then open the stories only if the person qualifies. */
        data object LoadThenDecide : Plan
    }

    fun plan(
        today: LocalDate,
        onboarded: Boolean,
        hidden: Boolean,
        completed: Boolean,
        /** The next pop-up after Wrapped, or null when none is left. */
        nextFollowUpStep: Int?,
        knownEligible: Boolean?
    ): Plan = when {
        !Wrapped2026.isInSeason(today) || !onboarded -> Plan.Nothing
        // Hidden: nothing opens by itself, including the pop-ups still owed after it.
        hidden -> Plan.Nothing
        completed -> if (nextFollowUpStep != null) Plan.FollowUps(nextFollowUpStep) else Plan.Nothing
        knownEligible == true -> Plan.OpenWhileLoading
        else -> Plan.LoadThenDecide
    }
}