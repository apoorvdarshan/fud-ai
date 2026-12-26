package com.apoorvdarshan.calorietracker.ui.components

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.models.PlannedSet
import com.apoorvdarshan.calorietracker.models.UpdateAsk
import com.apoorvdarshan.calorietracker.models.WorkoutDayPlan
import com.apoorvdarshan.calorietracker.models.WorkoutPersistedState
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.components.PostUpdatePromptRules.OutsideWorkouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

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
    fun `working out outside Fud AI is offered to someone with no workouts here`() {
        assertEquals(OutsideWorkouts.SHOW, outsideWorkouts())
        assertEquals(OutsideWorkouts.SHOW, outsideWorkouts(workouts = calculated(daysAgo = 40)))
        assertEquals(OutsideWorkouts.SHOW, outsideWorkouts(workouts = planned(daysAgo = 40, reps = "8")))
        // A plan nobody worked through is not a workout.
        assertEquals(OutsideWorkouts.SHOW, outsideWorkouts(workouts = planned(daysAgo = 5, reps = "")))
    }

    @Test
    fun `working out outside Fud AI is marked done for whoever doesn't need it`() {
        assertEquals(OutsideWorkouts.DONE, outsideWorkouts(trainsOutsideApp = true))
        assertEquals(OutsideWorkouts.DONE, outsideWorkouts(workouts = calculated(daysAgo = 5)))
        assertEquals(OutsideWorkouts.DONE, outsideWorkouts(workouts = planned(daysAgo = 5, reps = "8")))
    }

    @Test
    fun `the last 30 days count today`() {
        assertEquals(OutsideWorkouts.DONE, outsideWorkouts(workouts = calculated(daysAgo = 0)))
        assertEquals(OutsideWorkouts.DONE, outsideWorkouts(workouts = calculated(daysAgo = 29)))
        assertEquals(OutsideWorkouts.SHOW, outsideWorkouts(workouts = calculated(daysAgo = 30)))
    }

    @Test
    fun `working out outside Fud AI is offered once`() {
        // Also how a fresh install never sees it: onboarding marks it seen.
        assertEquals(OutsideWorkouts.SEEN, outsideWorkouts(seen = true))
        assertEquals(OutsideWorkouts.SEEN, outsideWorkouts(seen = true, trainsOutsideApp = true))
        assertEquals(OutsideWorkouts.SEEN, outsideWorkouts(seen = true, workouts = calculated(daysAgo = 5)))
    }

    @Test
    fun `the shortcuts introduction waits for the offer before it`() {
        for (step in 0..1) {
            assertFalse(shouldIntroduceShortcuts(outsideWorkouts(), step))
            // Not needed or already seen: it follows in the same launch.
            assertTrue(shouldIntroduceShortcuts(outsideWorkouts(trainsOutsideApp = true), step))
            assertTrue(shouldIntroduceShortcuts(outsideWorkouts(seen = true), step))
        }
        assertFalse(shouldIntroduceShortcuts(outsideWorkouts(seen = true), step = 2))
    }

    @Test
    fun `the deficit is asked after the offer and before workout calories`() {
        assertFalse(PostUpdatePromptRules.shouldAskHomeDeficit(outsideWorkouts(), seen = false))
        // Not needed, already seen, or a profile that can't be read: it follows in the same launch.
        for (offer in listOf(OutsideWorkouts.DONE, OutsideWorkouts.SEEN, null)) {
            assertTrue(PostUpdatePromptRules.shouldAskHomeDeficit(offer, seen = false))
            // Alone on its launch, also for someone who has seen the ones after it.
            assertFalse(shouldExplainWorkoutCalories(offer, seen = false, homeDeficitSeen = false))
            assertFalse(shouldIntroduceShortcuts(offer, step = 0, homeDeficitSeen = false))
            // Once only; then workout calories get their turn.
            assertFalse(PostUpdatePromptRules.shouldAskHomeDeficit(offer, seen = true))
            assertTrue(shouldExplainWorkoutCalories(offer, seen = false))
        }
    }

    @Test
    fun `workout calories are explained after the offer and before the shortcuts`() {
        assertFalse(shouldExplainWorkoutCalories(outsideWorkouts(), seen = false))
        // Not needed, already seen, or a profile that can't be read: it follows in the same launch.
        for (offer in listOf(OutsideWorkouts.DONE, OutsideWorkouts.SEEN, null)) {
            assertTrue(shouldExplainWorkoutCalories(offer, seen = false))
            assertFalse(shouldIntroduceShortcuts(offer, step = 0, workoutCaloriesSeen = false))
            // Once only; then the shortcuts get their turn.
            assertFalse(shouldExplainWorkoutCalories(offer, seen = true))
            assertTrue(shouldIntroduceShortcuts(offer, step = 0))
        }
    }

    @Test
    fun `a new user never gets the deficit question or the other introductions`() {
        val prefs = mutablePreferencesOf()
        PreferencesStore.markUpdatePromptsSeen(prefs)
        assertEquals(2, prefs[intPreferencesKey("updateIntro.homeShortcuts.step")])
        for (key in listOf(
            "updateIntro.outsideWorkouts.seen", "updateIntro.homeDeficit.seen", "updateIntro.workoutCalories.seen",
            "updateIntro.bluetoothScale.seen", "updateIntro.plus.seen"
        )) {
            assertEquals(key, true, prefs[booleanPreferencesKey(key)])
        }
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

    private fun shouldExplainWorkoutCalories(offer: OutsideWorkouts?, seen: Boolean, homeDeficitSeen: Boolean = true) =
        PostUpdatePromptRules.shouldExplainWorkoutCalories(offer, homeDeficitSeen, seen)

    private fun shouldIntroduceShortcuts(
        offer: OutsideWorkouts?,
        step: Int,
        workoutCaloriesSeen: Boolean = true,
        homeDeficitSeen: Boolean = true
    ) = PostUpdatePromptRules.shouldIntroduceShortcuts(offer, homeDeficitSeen, workoutCaloriesSeen, step)

    private val today = LocalDate.parse("2026-12-22")

    private fun outsideWorkouts(
        seen: Boolean = false,
        trainsOutsideApp: Boolean = false,
        workouts: WorkoutPersistedState = WorkoutPersistedState()
    ) = PostUpdatePromptRules.outsideWorkouts(seen, trainsOutsideApp, workouts, today)

    /** A workout saved with its calculated burn. */
    private fun calculated(daysAgo: Long): WorkoutPersistedState {
        val session = WorkoutSession(
            diaryDateKey = today.minusDays(daysAgo).toString(),
            startedAt = Instant.EPOCH,
            completedAt = Instant.EPOCH,
            exercises = emptyList(),
            caloriesBurned = 200
        )
        return WorkoutPersistedState(completedSessions = listOf(session))
    }

    /** An exercise in the diary with one set, never calculated. */
    private fun planned(daysAgo: Long, reps: String): WorkoutPersistedState {
        val day = today.minusDays(daysAgo).toString()
        val exercise = PlannedExercise(
            itemId = "squat",
            name = "Squat",
            level = "beginner",
            imagePaths = emptyList(),
            force = "",
            mechanic = "",
            category = "strength",
            equipment = "",
            primaryMuscles = emptyList(),
            secondaryMuscles = emptyList(),
            instructions = emptyList(),
            sets = listOf(PlannedSet(reps = reps))
        )
        return WorkoutPersistedState(dayPlans = mapOf(day to WorkoutDayPlan(day, listOf(exercise))))
    }
}
