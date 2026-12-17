package com.apoorvdarshan.calorietracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DecodedListCacheTest {
    @Test
    fun anUnchangedBlobIsDecodedOnceAndShared() {
        val cache = DecodedListCache()
        val raw = "[{\"id\":1}]"
        val items = PersistedListDecode.Decoded(listOf("one"), 0, raw)
        cache.put("food_entries", items)
        assertSame(items, cache.get<String>("food_entries", raw))
        // The same text in another String (an identical rewrite) still matches.
        assertSame(items, cache.get<String>("food_entries", String(raw.toCharArray())))
    }

    @Test
    fun changedTextOrAnotherKeyIsDecodedAgain() {
        val cache = DecodedListCache()
        cache.put("food_entries", PersistedListDecode.Decoded(listOf(1), 0, "[1]"))
        assertNull(cache.get<Int>("food_entries", "[1,2]"))
        assertNull(cache.get<Int>("food_entries", null))
        assertNull(cache.get<Int>("water_entries", "[1]"))
    }

    @Test
    fun aMissingListIsCachedToo() {
        val cache = DecodedListCache()
        val empty = PersistedListDecode.Missing
        cache.put("weights", empty)
        assertSame(empty, cache.get<Int>("weights", null))
    }

    @Test
    fun readersThatMissTogetherDecodeOnceAndShareTheList() {
        val cache = DecodedListCache()
        val decodes = AtomicInteger(0)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(8)
        val results = (1..8).map {
            pool.submit<PersistedListDecode<Int>> {
                start.await()
                cache.getOrDecode("food_entries", "[1,2,3]") {
                    decodes.incrementAndGet()
                    Thread.sleep(50)
                    PersistedListDecode.Decoded(listOf(1, 2, 3), 0, "[1,2,3]")
                }
            }
        }
        start.countDown()
        val lists = results.map { it.get(5, TimeUnit.SECONDS) }
        pool.shutdown()
        assertEquals(1, decodes.get())
        lists.forEach { assertSame(lists.first(), it) }
    }
}
