package com.apoorvdarshan.calorietracker.models

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Meals planned ahead (#840): food can be added on days after today, and counts once its local
 * day has come. Planned food sits in the diary like any other; what adds up or reports what was
 * eaten reads [loggedEntries] instead of the whole diary.
 */
object FoodPlanning {
    /** How many days after today can be opened and planned. The only place this limit is set. */
    const val MAX_DAYS_AHEAD = 14L

    /** The weeks a strip of whole weeks needs after the current one to reach the last day. */
    const val WEEKS_AHEAD = (MAX_DAYS_AHEAD.toInt() + 6) / 7

    /** The last day that can be opened on [today]. */
    fun lastDay(today: LocalDate): LocalDate = today.plusDays(MAX_DAYS_AHEAD)

    /** Whether [day] can be opened: any past day, today, and up to [MAX_DAYS_AHEAD] days after it. */
    fun isOpen(day: LocalDate, today: LocalDate): Boolean = !day.isAfter(lastDay(today))

    /** Whether food on [day] is only planned. */
    fun isPlanned(day: LocalDate, today: LocalDate): Boolean = day.isAfter(today)

    fun isPlanned(entry: FoodEntry, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Boolean =
        !entry.timestamp.isBefore(endOfDay(now.atZone(zone).toLocalDate(), zone))

    /** The first moment after [day]. A day can be 23 or 25 hours long, so it is not start + 24 h. */
    fun endOfDay(day: LocalDate, zone: ZoneId): Instant = day.plusDays(1).atStartOfDay(zone).toInstant()

    /**
     * When a food from [source] is eaten on [target], the day it is copied to: at its own time of
     * day if [target] is a planned day, so that day looks like the one it came from. Null for
     * today and past days, where a copy is logged at the current time. A time the clocks skip on
     * [target] becomes the first moment after the gap, so no food passes a later one.
     */
    fun plannedCopyTime(source: Instant, target: LocalDate, today: LocalDate, zone: ZoneId): Instant? {
        if (!isPlanned(target, today)) return null
        val local = target.atTime(source.atZone(zone).toLocalTime())
        val skipped = zone.rules.getTransition(local)?.takeIf { it.isGap }
        return skipped?.instant ?: local.atZone(zone).toInstant()
    }

    /**
     * Copy from Day: [entry] on [target], with its own time and meal on a planned day, else at
     * [loggedAt] as the current meal.
     */
    fun copyToDay(
        entry: FoodEntry,
        target: LocalDate,
        today: LocalDate,
        loggedAt: Instant,
        zone: ZoneId = ZoneId.systemDefault()
    ): FoodEntry = plannedCopyTime(entry.timestamp, target, today, zone)
        ?.let { entry.duplicatedForLogging(logDate = it, mealType = entry.mealType) }
        ?: entry.duplicatedForLogging(logDate = loggedAt)

    /** The entries whose local day is [today] or earlier. The same list when nothing is planned. */
    fun loggedEntries(
        entries: List<FoodEntry>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<FoodEntry> = loggedBefore(entries, endOfDay(today, zone))

    internal fun loggedBefore(entries: List<FoodEntry>, end: Instant): List<FoodEntry> =
        if (entries.all { it.timestamp.isBefore(end) }) entries else entries.filter { it.timestamp.isBefore(end) }
}
