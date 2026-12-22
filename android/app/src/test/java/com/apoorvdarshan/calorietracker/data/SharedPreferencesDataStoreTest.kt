package com.apoorvdarshan.calorietracker.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class SharedPreferencesDataStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var real: DataStore<Preferences>
    private val activeReads = AtomicInteger(0)
    private val maxActiveReads = AtomicInteger(0)
    private val totalReads = AtomicInteger(0)
    private val big = stringPreferencesKey("foodEntries")
    private val count = intPreferencesKey("count")

    /** Counts collections of the real DataStore's data flow, each of which pins a snapshot. */
    private inner class Counting(private val inner: DataStore<Preferences>) : DataStore<Preferences> {
        override val data: Flow<Preferences> = inner.data
            .onStart {
                totalReads.incrementAndGet()
                maxActiveReads.accumulateAndGet(activeReads.incrementAndGet(), ::maxOf)
            }
            .onCompletion { activeReads.decrementAndGet() }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = inner.updateData(transform)
    }

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        real = PreferenceDataStoreFactory.create(scope = scope, produceFile = { folder.newFile("prefs.preferences_pb").also { it.delete() } })
        runBlocking { real.edit { it[big] = "x".repeat(100_000); it[count] = 0 } }
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun manyLongLivedCollectorsShareOneSnapshotAndKeepNoReadOpen() = runBlocking {
        val store = SharedPreferencesDataStore(Counting(real))
        val seen = List(50) { AtomicInteger(-1) }
        val jobs = seen.map { slot -> scope.launch { store.data.map { it[count] ?: -1 }.collect { slot.set(it) } } }
        withTimeout(5_000) { while (seen.any { it.get() != 0 }) delay(5) }
        // One short read of the real store, finished: nothing holds a snapshot open.
        assertEquals(1, totalReads.get())
        assertEquals(0, activeReads.get())
        val snapshots = List(50) { async { store.data.first() } }.awaitAll()
        snapshots.forEach { assertSame(snapshots.first(), it) }
        store.edit { it[count] = 7 }
        withTimeout(5_000) { while (seen.any { it.get() != 7 }) delay(5) }
        assertEquals(1, totalReads.get())
        jobs.forEach { it.cancel() }
    }

    @Test
    fun aReadRightAfterAWriteSeesIt() = runBlocking {
        val store = SharedPreferencesDataStore(real)
        repeat(200) { n ->
            store.edit { it[count] = n }
            assertEquals(n, store.data.first()[count])
        }
    }

    @Test
    fun concurrentWritesEndOnTheLastOneAndNeverGoBack() = runBlocking {
        val store = SharedPreferencesDataStore(real)
        val values = mutableListOf<Int>()
        val watcher = scope.launch { store.data.map { it[count] ?: 0 }.collect { synchronized(values) { values += it } } }
        (1..200).map { scope.async { store.edit { it[count] = (it[count] ?: 0) + 1 } } }.awaitAll()
        assertEquals(200, store.data.first()[count])
        assertEquals(200, real.data.first()[count])
        withTimeout(5_000) { while (synchronized(values) { values.lastOrNull() } != 200) delay(5) }
        synchronized(values) { assertEquals(values.sorted(), values) }
        watcher.cancel()
    }

    @Test
    fun writesReachTheFile() = runBlocking {
        val store = SharedPreferencesDataStore(real)
        store.edit { it[count] = 42; it.remove(big) }
        assertEquals(42, real.data.first()[count])
        assertEquals(null, real.data.first()[big])
    }

    /** A stored text that counts comparisons of its content; like String, itself is a free match. */
    private inner class Blob(private val content: Int) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            comparisons.incrementAndGet()
            return other is Blob && other.content == content
        }
        override fun hashCode() = content
    }

    private val comparisons = AtomicInteger(0)
    @Suppress("UNCHECKED_CAST")
    private val blob = stringPreferencesKey("diary") as Preferences.Key<Any>

    /** As DataStore does, reads the file again for every write: equal content, new objects. */
    private inner class Rereading : DataStore<Preferences> {
        private val lock = Mutex()
        private var stored = 0
        private fun read(): Preferences = mutablePreferencesOf().also { it[blob] = Blob(1); it[count] = stored }
        override val data: Flow<Preferences> = flow { emit(read()) }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
            lock.withLock { transform(read()).also { stored = it[count] ?: 0 } }
    }

    @Test
    fun aWriteDoesNotCompareTheDiaryOncePerCollector() = runBlocking {
        val store = SharedPreferencesDataStore(Rereading())
        val seen = List(130) { AtomicInteger(-1) }
        val jobs = seen.map { slot -> scope.launch { store.data.map { it[count] ?: -1 }.collect { slot.set(it) } } }
        withTimeout(5_000) { while (seen.any { it.get() != 0 }) delay(5) }
        comparisons.set(0)
        for (n in 1..10) {
            store.edit { it[count] = n }
            withTimeout(5_000) { while (seen.any { it.get() != n }) delay(5) }
        }
        jobs.forEach { it.cancel() }
        assertEquals(0, comparisons.get())
    }

    @Test
    fun aWriteThatChangesNothingIsSilent() = runBlocking {
        val store = SharedPreferencesDataStore(real)
        val emissions = AtomicInteger(0)
        // Saves on every update, which would never end if an unchanged save counted as one.
        val saver = scope.launch { store.data.collect { emissions.incrementAndGet(); store.edit { it[count] = 5 } } }
        withTimeout(5_000) { while (store.data.first()[count] != 5) delay(5) }
        delay(300)
        val settled = emissions.get()
        assertTrue("$settled updates", settled <= 2)
        repeat(20) { store.edit { it[count] = 5; it[big] = "x".repeat(100_000) } }
        delay(100)
        assertEquals(settled, emissions.get())
        store.edit { it[count] = 5; it[big] = "y" }
        withTimeout(5_000) { while (emissions.get() == settled) delay(5) }
        saver.cancel()
    }

    @Test
    fun anUnchangedWriteStillShowsTheOneBeforeIt() = runBlocking {
        val store = SharedPreferencesDataStore(real)
        repeat(300) { n ->
            val first = scope.launch { store.edit { it[count] = n } }
            store.edit { it[count] = n }
            // Whichever ran second changed nothing; both must leave n readable.
            assertEquals(n, store.data.first()[count])
            first.join()
        }
    }

    @Test
    fun aSaveFromTheMainThreadDoesItsWorkElsewhere() = runBlocking {
        val store = SharedPreferencesDataStore(real)
        Executors.newSingleThreadExecutor { Thread(it, "fake-main") }.asCoroutineDispatcher().use { main ->
            var worker = ""
            val after = withContext(main) {
                store.edit { worker = Thread.currentThread().name; it[count] = 3 }
                Thread.currentThread().name
            }
            assertFalse(worker, worker.startsWith("fake-main"))
            assertTrue(after, after.startsWith("fake-main"))
        }
    }
}
