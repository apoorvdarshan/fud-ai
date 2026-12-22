package com.apoorvdarshan.calorietracker.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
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
 * A StateFlow drops a value equal to the last one, and asks that of every collector. DataStore
 * reads the file again for each write, so all its strings are new objects and "equal" means
 * comparing the whole diary: once per collector, mostly on the main thread, which froze the app.
 * [Snapshot] is therefore only equal to itself, and a write that changed nothing is recognized
 * once, where it is made.
 *
 * All in-process writers must use this instance (it is the only one [fudaiDataStore] hands out);
 * nothing else writes the file (single process).
 */
internal class SharedPreferencesDataStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> {
    /** Deliberately without `equals`: see the class comment. */
    private class Snapshot(val preferences: Preferences)

    private val state = MutableStateFlow<Snapshot?>(null)
    private val loadLock = Mutex()
    /** Order of writes, assigned inside DataStore's serialized transform. */
    private val writeOrder = AtomicLong(0)
    /** The write order of the snapshot in [state]; 0 for the first read from disk. */
    private var publishedOrder = 0L
    private val publishLock = Any()

    override val data: Flow<Preferences> = flow {
        current()
        emitAll(state.filterNotNull().map { it.preferences })
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        current()
        // Saving and publishing finish together even if the caller is cancelled meanwhile (a
        // screen closing): otherwise a saved write could stay invisible to readers. DataStore runs
        // the transform where the caller is, often a screen, and it can rewrite the whole diary.
        return withContext(NonCancellable + Dispatchers.Default) {
            var order = 0L
            var changed = true
            val updated = delegate.updateData { previous ->
                transform(previous).also { next ->
                    order = writeOrder.incrementAndGet()
                    // Cheap: what the transform left alone is still the same object in both.
                    changed = next != previous
                }
            }
            publish(updated, order, changed)
            updated
        }
    }

    /** Makes sure [state] has a snapshot, reading the file the first time (a short read: nothing kept). */
    private suspend fun current() {
        if (state.value != null) return
        loadLock.withLock {
            if (state.value != null) return
            val loaded = delegate.data.first()
            synchronized(publishLock) { if (state.value == null) state.value = Snapshot(loaded) }
        }
    }

    private fun publish(preferences: Preferences, order: Long, changed: Boolean) {
        synchronized(publishLock) {
            if (order <= publishedOrder) return
            // Nothing new to show, as long as the write before this one has been published.
            val alreadyShown = !changed && order == publishedOrder + 1
            publishedOrder = order
            if (!alreadyShown) state.value = Snapshot(preferences)
        }
    }
}
