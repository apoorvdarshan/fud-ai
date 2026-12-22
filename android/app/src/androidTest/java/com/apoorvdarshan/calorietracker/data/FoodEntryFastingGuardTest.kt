package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.services.ReviewPrompter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * A manual log must read the fast in the same DataStore transaction that appends it, so a
 * fast started between a caller's check and the write still refuses the entry, reports the
 * refusal, and skips the first-log review prompt.
 */
@RunWith(AndroidJUnit4::class)
class FoodEntryFastingGuardTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = context.fudaiDataStore
    private val foodKey = stringPreferencesKey("foodEntries")
    private val fastKey = stringPreferencesKey("fastingSessions")
    private val reviewKey = booleanPreferencesKey("reviewPromptedAfterFirstLog")

    private fun entry(name: String) = FoodEntry(
        name = name, calories = 120, protein = 5.0, carbs = 10.0, fat = 4.0, source = FoodSource.MANUAL
    )

    private fun withIsolatedState(block: suspend (PreferencesStore, FoodRepository) -> Unit) = runBlocking {
        val prior = store.data.first()
        val priorReview = ReviewPrompter.requestReview.value
        try {
            store.edit {
                it[foodKey] = "[]"
                it.remove(fastKey)
                it[reviewKey] = false
            }
            ReviewPrompter.requestReview.value = false
            val prefs = PreferencesStore(context)
            block(prefs, FoodRepository(prefs))
        } finally {
            store.edit {
                if (prior[foodKey] == null) it.remove(foodKey) else it[foodKey] = prior[foodKey]!!
                if (prior[fastKey] == null) it.remove(fastKey) else it[fastKey] = prior[fastKey]!!
                if (prior[reviewKey] == null) it.remove(reviewKey) else it[reviewKey] = prior[reviewKey]!!
            }
            ReviewPrompter.requestReview.value = priorReview
        }
    }

    @Test
    fun addEntryDuringActiveFastIsRefusedWithoutReviewPrompt() = withIsolatedState { prefs, foods ->
        prefs.setFastingSessions(listOf(FastingSession(startedAt = Instant.now().minusSeconds(60))))

        assertFalse(prefs.appendFoodEntry(entry("Direct write")))
        assertFalse(foods.addEntry(entry("Refused")))
        assertTrue(prefs.foodEntries.first().isEmpty())
        assertFalse(prefs.reviewPromptedAfterFirstLog.first())
        assertFalse(ReviewPrompter.requestReview.value)
    }

    /** A fast stops food eaten now, not a meal planned for a later day (#840). */
    @Test
    fun aMealForALaterDayCanBePlannedDuringAFast() = withIsolatedState { prefs, foods ->
        prefs.setFastingSessions(listOf(FastingSession(startedAt = Instant.now().minusSeconds(60))))
        val planned = entry("Planned").copy(timestamp = Instant.now().plusSeconds(2 * 86_400))

        assertTrue(foods.addEntry(planned))
        assertFalse(foods.addEntry(entry("Eaten now")))
        assertEquals(listOf(planned.id), prefs.foodEntries.first().map { it.id })
        assertTrue(foods.loggedEntries.first().isEmpty())
    }

    @Test
    fun activeFastLeavesBothFoodsInPlaceWhenCombining() = withIsolatedState { prefs, foods ->
        val entries = listOf(entry("Oats"), entry("Milk"))
        prefs.setFoodEntries(entries)
        prefs.setFastingSessions(listOf(FastingSession(startedAt = Instant.now().minusSeconds(60))))
        val ids = entries.map { it.id }
        assertNull(foods.combineIntoMeal(ids))
        assertEquals(ids, prefs.foodEntries.first().map { it.id })
    }

    @Test
    fun fastStartedAfterAnEarlierLogRefusesTheNextOne() = withIsolatedState { prefs, foods ->
        val first = entry("Before fast")
        assertTrue(foods.addEntry(first))
        assertEquals(listOf(first.id), prefs.foodEntries.first().map { it.id })
        assertTrue(prefs.reviewPromptedAfterFirstLog.first())

        // addEntry has no read of its own before the append, so this refusal comes from the
        // check inside the diary transaction.
        assertTrue(FastingRepository(prefs).start(goalMinutes = 16 * 60) != null)
        assertFalse(foods.addEntry(entry("During fast")))
        assertEquals(listOf(first.id), prefs.foodEntries.first().map { it.id })

        val ended = FastingRepository(prefs).endActive()
        assertTrue(ended != null)
        val after = entry("After fast")
        assertTrue(foods.addEntry(after))
        assertEquals(listOf(first.id, after.id), prefs.foodEntries.first().map { it.id })
    }
}
