package com.apoorvdarshan.calorietracker.models

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToLong

/**
 * Which calendar day the food and water diary is on (#860).
 *
 * A day can start later than midnight, for people who are still up then. Before that time the
 * diary stays on the day before, and what is logged is saved in the last minute of that day, in
 * the order it was logged. At midnight, the default, every function here gives the calendar's
 * own answer. Only the food and water diary asks here: weight, workouts, fasting, steps and
 * Progress keep calendar days.
 *
 * iOS has the same rules in `DiaryDay.swift`; `shared/day-start` holds the examples both are
 * tested against.
 */
object DiaryDay {
    /** Midnight to noon in half hours, as minutes after midnight. */
    val choices: List<Int> = (0..12 * 60 step 30).toList()

    /** The setting, kept here by the app for code that can't wait for the store. */
    @Volatile
    var startMinutes: Int = 0

    /** Anything but one of the [choices] means midnight. */
    fun checked(minutes: Int): Int = if (minutes in choices) minutes else 0

    /** The day the diary is on. */
    fun today(
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), startMinutes: Int = this.startMinutes
    ): LocalDate = moment(now, zone, startMinutes).atZone(zone).toLocalDate()

    /**
     * When something eaten or drunk now is dated: now, or, before the day starts, a time in the
     * last minute of the day before. The whole wait is squeezed into that minute, so what is
     * logged later always comes later.
     */
    fun moment(
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), startMinutes: Int = this.startMinutes
    ): Instant {
        val wait = Wait.at(now, zone, startMinutes) ?: return now
        val passed = Duration.between(wait.midnight, now).toNanos().toDouble() / wait.nanos
        return wait.midnight.plusNanos(minOf((MINUTE * (passed - 1)).roundToLong(), -1_000_000L))
    }

    /**
     * The time on the clock when food dated by [moment] was eaten: an automatic meal goes by it.
     * Any other date gives itself.
     */
    fun clock(
        date: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(),
        startMinutes: Int = this.startMinutes
    ): Instant {
        val wait = Wait.at(now, zone, startMinutes) ?: return date
        if (!date.isBefore(wait.midnight) || date.isBefore(wait.midnight.minusNanos(MINUTE))) return date
        val passed = Duration.between(wait.midnight, date).toNanos().toDouble() / MINUTE + 1
        return wait.midnight.plusNanos((passed * wait.nanos).roundToLong())
    }

    /**
     * The time food keeps when a date picker that stood on [date] moves it to [picked]. Off the
     * day [moment] put it on it gets back the time it really was, not one at the end of that day.
     */
    fun pickedTime(
        picked: LocalDate, date: LocalDate, time: LocalTime, now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(), startMinutes: Int = this.startMinutes
    ): LocalTime {
        val logged = date.atTime(time).atZone(zone).toInstant()
        val clock = clock(logged, now, zone, startMinutes)
        return if (clock == logged || picked == date) time else clock.atZone(zone).toLocalTime()
    }

    /**
     * [moment] for food given a [date] and [time]: on the diary's today a time that passed this
     * night, before the day starts, goes with the rest at the end of that day. Null for any other
     * date or time, which is kept as given. No [time] means now.
     */
    fun tonight(
        date: LocalDate, time: LocalTime?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(),
        startMinutes: Int = this.startMinutes
    ): Instant? {
        val today = now.atZone(zone).toLocalDate()
        if (date == today || date != today(now, zone, startMinutes)) return null
        val eaten = time?.let { today.atTime(it).atZone(zone).toInstant() } ?: now
        return if (eaten.isAfter(now)) null else moment(eaten, zone, startMinutes)
    }

    /** When the diary next moves to a new day. */
    fun nextStart(
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), startMinutes: Int = this.startMinutes
    ): Instant = start(today(now, zone, startMinutes).plusDays(1), zone, startMinutes)

    /**
     * The first moment of [day] whose clock shows the start time or later. The clocks can skip
     * that time or show it twice.
     */
    private fun start(day: LocalDate, zone: ZoneId, startMinutes: Int): Instant {
        val local = day.atStartOfDay().plusMinutes(startMinutes.toLong())
        val skipped = zone.rules.getTransition(local)?.takeIf { it.isGap }
        return skipped?.instant ?: local.atZone(zone).toInstant()
    }

    /** The time between midnight and the start of the day, while the diary is in it. */
    private class Wait(val midnight: Instant, val nanos: Long) {
        companion object {
            fun at(now: Instant, zone: ZoneId, startMinutes: Int): Wait? {
                if (startMinutes <= 0) return null
                val day = now.atZone(zone).toLocalDate()
                val start = start(day, zone, startMinutes)
                if (!now.isBefore(start)) return null
                val midnight = day.atStartOfDay(zone).toInstant()
                return Wait(midnight, Duration.between(midnight, start).toNanos())
            }
        }
    }

    private const val MINUTE = 60_000_000_000L
}
