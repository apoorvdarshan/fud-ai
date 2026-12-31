package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.services.signin.FakePreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WrittenMealDraftTest {
    private val preferences = FakePreferences()
    private val draft = WrittenMealDraft(preferences)
    private val box get() = preferences.getString("text", null)

    @Test
    fun wordsStayUntilTheAiHasAnswered() {
        preferences.edit().putString("text", "2 eggs ").apply()
        draft.keep("2 eggs")
        assertEquals("2 eggs ", box)
        draft.answered("2 eggs")
        assertNull(box)
    }

    @Test
    fun spokenWordsAreKeptButNeverReplaceTypedOnes() {
        draft.keep("rice and beans")
        assertEquals("rice and beans", box)
        draft.keep("a coffee")
        draft.answered("a coffee")
        assertEquals("rice and beans", box)
    }
}
