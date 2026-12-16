package com.apoorvdarshan.calorietracker.data

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DecodedListCacheTest {
    @Test
    fun anUnchangedBlobIsDecodedOnceAndShared() {
        val cache = DecodedListCache()
        val raw = "[{\"id\":1}]"
        val items = listOf("one")
        cache.put("food_entries", raw, items)
        assertSame(items, cache.get<String>("food_entries", raw))
        // The same text in another String (an identical rewrite) still matches.
        assertSame(items, cache.get<String>("food_entries", String(raw.toCharArray())))
    }

    @Test
    fun changedTextOrAnotherKeyIsDecodedAgain() {
        val cache = DecodedListCache()
        cache.put("food_entries", "[1]", listOf(1))
        assertNull(cache.get<Int>("food_entries", "[1,2]"))
        assertNull(cache.get<Int>("food_entries", null))
        assertNull(cache.get<Int>("water_entries", "[1]"))
    }

    @Test
    fun aMissingListIsCachedToo() {
        val cache = DecodedListCache()
        val empty = emptyList<Int>()
        cache.put("weights", null, empty)
        assertSame(empty, cache.get<Int>("weights", null))
    }
}
