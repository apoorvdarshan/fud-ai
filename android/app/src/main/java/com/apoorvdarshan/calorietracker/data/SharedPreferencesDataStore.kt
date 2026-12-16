package com.apoorvdarshan.calorietracker.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * The app's preferences DataStore, read through one shared in-memory copy.
 *
 * Every collector of a plain DataStore `data` flow keeps the whole snapshot it started from (all
 * the big strings: the diary, the workout state) for as long as it collects, and collectors that
 * start before the file is first read each read it from disk into their own copy. With ~130
 * preference flows collected by screens, the widget and workers, a long diary meant dozens of
 * multi-megabyte copies and an out-of-memory crash on a 128 MB heap.
 *
 * Here the file is read once, into [state]; every collector reads that, so only the current
 * snapshot is held. Writes still go through [delegate] (serialized, atomic, corruption handling
 * unchanged) and publish their result before returning, so a read right after a write sees it,
 * as with DataStore itself. The order of writes is taken from inside DataStore's serialized
 * transform, so a slow caller can never publish an older snapshot over a newer one.
 *
 * All in-process writers must use this instance (it is the only one [fudaiDataStore] hands out);
 * nothing else writes the file (single process).
 */
internal class SharedPreferencesDataStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> {
    private val state = MutableStateFlow<Preferences?>(null)
    private val loadLock = Mutex()
    /** Order of writes, assigned inside DataStore's serialized transform. */
    private val writeOrder = AtomicLong(0)
    /** The write order of the snapshot in [state]; 0 for the first read from disk. */
    private var publishedOrder = 0L
    private val publishLock = Any()

    override val data: Flow<Preferences> = flow {
        current()
        emitAll(state.filterNotNull())
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        current()
        // Saving and publishing finish together even if the caller is cancelled meanwhile (a
        // screen closing): otherwise a saved write could stay invisible to readers.
        return withContext(NonCancellable) {
            var order = 0L
            val updated = delegate.updateData { previous ->
                transform(previous).also { order = writeOrder.incrementAndGet() }
            }
            publish(updated, order)
            updated
        }
    }

    /** The current snapshot, reading the file the first time (a short read: nothing kept). */
    private suspend fun current(): Preferences {
        state.value?.let { return it }
        return loadLock.withLock {
            state.value ?: delegate.data.first().also { loaded ->
                synchronized(publishLock) { if (state.value == null) state.value = loaded }
            }
        }.let { state.value ?: it }
    }

    private fun publish(snapshot: Preferences, order: Long) {
        synchronized(publishLock) {
            if (order <= publishedOrder) return
            publishedOrder = order
            state.value = snapshot
        }
    }
}