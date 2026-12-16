package com.apoorvdarshan.calorietracker.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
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
        withTimeout(5_000) { while (seen.any { it.get() != 0 }) kotlinx.coroutines.delay(5) }
        // One short read of the real store, finished: nothing holds a snapshot open.
        assertEquals(1, totalReads.get())
        assertEquals(0, activeReads.get())
        val snapshots = List(50) { async { store.data.first() } }.awaitAll()
        snapshots.forEach { assertSame(snapshots.first(), it) }
        store.edit { it[count] = 7 }
        withTimeout(5_000) { while (seen.any { it.get() != 7 }) kotlinx.coroutines.delay(5) }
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
        withTimeout(5_000) { while (synchronized(values) { values.lastOrNull() } != 200) kotlinx.coroutines.delay(5) }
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
}
