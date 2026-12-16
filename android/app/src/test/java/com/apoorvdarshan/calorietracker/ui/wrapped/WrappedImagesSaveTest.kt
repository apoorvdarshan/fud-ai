package com.apoorvdarshan.calorietracker.ui.wrapped

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WrappedImagesSaveTest {
    @Test
    fun publishedRowIsSavedAndKept() {
        var discarded = false
        assertEquals(WrappedImages.SaveResult.Saved, WrappedImages.publishOrDiscard({ 1 }, { discarded = true }))
        assertFalse(discarded)
    }

    @Test
    fun noRowPublishedFailsAndRemovesThePendingRow() {
        var discarded = false
        assertEquals(WrappedImages.SaveResult.Failed, WrappedImages.publishOrDiscard({ 0 }, { discarded = true }))
        assertTrue(discarded)
    }

    @Test
    fun aThrowingPublishFailsToo() {
        var discarded = false
        assertEquals(WrappedImages.SaveResult.Failed, WrappedImages.publishOrDiscard({ error("gone") }, { discarded = true }))
        assertTrue(discarded)
    }
}
