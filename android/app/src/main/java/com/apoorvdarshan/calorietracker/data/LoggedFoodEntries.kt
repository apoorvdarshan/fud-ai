package com.apoorvdarshan.calorietracker.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** When the diary next moves to a new day: at midnight, or at the time its days start. */
internal fun endOfDiaryDay(now: Instant = Instant.now()): Instant = DiaryDay.nextStart(now)

/**
 * [endOfDiaryDay] now, and again whenever it moves: when a new day starts, the clock or time zone
 * is set, or [dayStart] is changed.
 */
internal fun diaryDayEnds(context: Context, dayStart: Flow<Int>): Flow<Instant> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(endOfDiaryDay())
        }
    }
    val filter = IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
    }
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    launch {
        dayStart.collectLatest { minutes ->
            DiaryDay.startMinutes = minutes
            trySend(endOfDiaryDay())
            // Android announces midnight, but nothing at another time. A delay stands still while
            // the phone sleeps, so it is never long.
            while (minutes > 0) {
                delay(Duration.between(Instant.now(), endOfDiaryDay()).toMillis().coerceIn(1, 60_000))
                trySend(endOfDiaryDay())
            }
        }
    }
    awaitClose { context.unregisterReceiver(receiver) }
}.conflate().distinctUntilChanged()

/**
 * [entries] without planned food, sent again when the diary changes and when [dayChanges] says the
 * diary's day did. The day itself is always read from the clock, so a missed signal can't leave a
 * reader on an old day. Every collector shares the last result, so a long diary is gone through
 * once per change and day, and a day change with nothing planned sends nothing.
 */
internal fun loggedFoodEntries(
    entries: Flow<List<FoodEntry>>,
    dayChanges: Flow<Any?>,
    plannedStart: () -> Instant = { FoodPlanning.plannedStart() }
): Flow<List<FoodEntry>> {
    val last = LastLoggedEntries()
    return combine(entries, dayChanges) { stored, _ -> last.of(stored, plannedStart()) }
        .distinctUntilChanged { old, new -> old === new }
        .flowOn(Dispatchers.Default)
}

private class LastLoggedEntries {
    private class Result(val stored: List<FoodEntry>, val end: Instant, val logged: List<FoodEntry>) {
        /** The result holds until food planned for later is due. */
        val firstPlanned: Instant? =
            if (logged === stored) null else stored.map { it.timestamp }.filter { !it.isBefore(end) }.minOrNull()

        fun holds(at: Instant) = !at.isBefore(end) && firstPlanned?.isBefore(at) != true
    }

    @Volatile
    private var last: Result? = null

    fun of(stored: List<FoodEntry>, end: Instant): List<FoodEntry> {
        last?.takeIf { it.stored === stored && it.holds(end) }?.let { return it.logged }
        return FoodPlanning.loggedBefore(stored, end).also { last = Result(stored, end, it) }
    }
}
