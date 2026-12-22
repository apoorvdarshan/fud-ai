package com.apoorvdarshan.calorietracker.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** When the local day of [now] ends, which is where planned food begins. */
internal fun endOfLocalDay(now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): Instant =
    FoodPlanning.endOfDay(now.toLocalDate(), now.zone)

/** [endOfLocalDay] now, and again whenever it moves: at midnight, or when the clock or time zone is set. */
internal fun localDayEnds(context: Context): Flow<Instant> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(endOfLocalDay())
        }
    }
    val filter = IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
    }
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    trySend(endOfLocalDay())
    awaitClose { context.unregisterReceiver(receiver) }
}.conflate().distinctUntilChanged()

/**
 * [entries] without planned food, sent again when the diary changes and when [dayChanges] says the
 * local day did. The day itself is always read from the clock, so a missed signal can't leave a
 * reader on an old day. Every collector shares the last result, so a long diary is gone through
 * once per change and day, and a day change with nothing planned sends nothing.
 */
internal fun loggedFoodEntries(
    entries: Flow<List<FoodEntry>>,
    dayChanges: Flow<Any?>,
    dayEnd: () -> Instant = ::endOfLocalDay
): Flow<List<FoodEntry>> {
    val last = LastLoggedEntries()
    return combine(entries, dayChanges) { stored, _ -> last.of(stored, dayEnd()) }
        .distinctUntilChanged { old, new -> old === new }
        .flowOn(Dispatchers.Default)
}

private class LastLoggedEntries {
    private class Result(val stored: List<FoodEntry>, val end: Instant, val logged: List<FoodEntry>)

    @Volatile
    private var last: Result? = null

    fun of(stored: List<FoodEntry>, end: Instant): List<FoodEntry> {
        last?.takeIf { it.stored === stored && it.end == end }?.let { return it.logged }
        return FoodPlanning.loggedBefore(stored, end).also { last = Result(stored, end, it) }
    }
}
