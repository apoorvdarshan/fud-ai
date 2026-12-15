package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.EnumSet
import java.util.UUID

/**
 * A food that logs itself on a schedule (#805): a copy of a logged food, the days of the
 * week and the time of day it repeats at, and how far the schedule has been logged.
 *
 * Kept in its own list, apart from the food log. A field added later needs a default so
 * lists saved by this release keep loading. [id], [food], [minuteOfDay] and
 * [lastLoggedDay] have none on purpose: a row without them is unreadable rather than
 * repaired, because a generated id would change on every read and log the food again.
 */
@Serializable
data class RepeatingFood(
    val id: String,
    /** The food as it was logged, without photos. Its own id and timestamp are not used. */
    val food: FoodEntry,
    /** ISO weekday numbers, Monday = 1 through Sunday = 7. All seven is every day. */
    val weekdays: List<Int> = RepeatingFoodRules.EVERY_DAY,
    /** Time of day in minutes after midnight, local time. */
    val minuteOfDay: Int,
    val paused: Boolean = false,
    /** Local days (yyyy-MM-dd) the schedule leaves out. */
    val skippedDays: List<String> = emptyList(),
    /** Local day (yyyy-MM-dd) the schedule last logged; later days are still to log. */
    val lastLoggedDay: String
) {
    /** The weekdays this food repeats on. Never empty: no valid day reads as every day. */
    val scheduledDays: Set<DayOfWeek> get() = RepeatingFoodRules.daysOfWeek(weekdays)
    val isEveryDay: Boolean get() = scheduledDays.size == RepeatingFoodRules.EVERY_DAY.size
    val timeOfDay: LocalTime get() = RepeatingFoodRules.timeOfDay(minuteOfDay)
    val mealType: MealType get() = food.mealType
}

/** What one run of [RepeatingFoodRules.logDue] decided: the foods to save and the entries to add. */
data class RepeatingFoodsDue(val foods: List<RepeatingFood>, val entries: List<FoodEntry>)

/**
 * The schedule arithmetic for repeating foods. Pure: the clock and the time zone are
 * arguments, so iOS and Android can be checked against the same cases.
 *
 * The app cannot run in the background for this, so entries are created when it becomes
 * active and right after a repeating food is created, edited or resumed (see
 * RepeatingFoodRepository). For each food that is not paused, and each local day D from
 * the day after its last-logged day through today:
 *  - D must be one of its weekdays and not a skipped day;
 *  - if D is today, the time must be at or after its time of day;
 *  - then one entry dated D at its time of day is added and D becomes the last-logged day.
 * Days more than [BACKFILL_DAYS] before today are never filled in.
 */
object RepeatingFoodRules {
    val EVERY_DAY: List<Int> = (1..7).toList()
    const val BACKFILL_DAYS = 30L
    private const val LAST_MINUTE_OF_DAY = 24 * 60 - 1

    /** How far ahead the next scheduled day is looked for; two weeks would do without skips. */
    private const val NEXT_DAY_SEARCH = 366

    /** [weekdays] as days of the week. Numbers outside 1...7 are dropped; none left is every day. */
    fun daysOfWeek(weekdays: Collection<Int>): Set<DayOfWeek> {
        val days = EnumSet.noneOf(DayOfWeek::class.java)
        weekdays.forEach { if (it in 1..7) days += DayOfWeek.of(it) }
        return if (days.isEmpty()) EnumSet.allOf(DayOfWeek::class.java) else days
    }

    /** [days] as stored: sorted ISO weekday numbers, every day when [days] is empty. */
    fun weekdays(days: Collection<DayOfWeek>): List<Int> = daysOfWeek(days.map { it.value }).map { it.value }

    fun timeOfDay(minuteOfDay: Int): LocalTime {
        val minute = minuteOfDay.coerceIn(0, LAST_MINUTE_OF_DAY)
        return LocalTime.of(minute / 60, minute % 60)
    }

    fun minuteOfDay(time: LocalTime): Int = time.hour * 60 + time.minute

    /**
     * The moment a schedule logs on [day]. On a daylight-saving change day a time the
     * clock skips moves later by the length of the gap, and a time the clock repeats
     * takes its first occurrence, so every local day still has exactly one moment.
     */
    fun scheduledAt(day: LocalDate, minuteOfDay: Int, zone: ZoneId): Instant =
        day.atTime(timeOfDay(minuteOfDay)).atZone(zone).toInstant()

    /**
     * The last-logged day of a schedule that starts, resumes or changes at [now]: today
     * when today's time of day has already passed, otherwise yesterday. Repeating a food
     * logged this morning therefore does not log a second copy today, and days spent
     * paused are not filled in afterwards.
     */
    fun startingLastLoggedDay(minuteOfDay: Int, now: Instant, zone: ZoneId): LocalDate {
        val today = now.atZone(zone).toLocalDate()
        return if (now.isBefore(scheduledAt(today, minuteOfDay, zone))) today.minusDays(1) else today
    }

    /**
     * The id of the entry [repeatingFoodId] logs on [day]. The same food and day always
     * give the same id, which is how a day is never logged twice.
     */
    fun entryId(repeatingFoodId: String, day: LocalDate): UUID =
        UUID.nameUUIDFromBytes("fudai.repeatingFood|$repeatingFoodId|$day".toByteArray(Charsets.UTF_8))

    /** [entry] as a repeating food keeps it: every nutrition field, no photos, no Health Connect origin. */
    fun template(entry: FoodEntry, mealType: MealType): FoodEntry =
        entry.withoutImages(entry.allImageFilenames.toSet())
            .duplicatedForLogging(logDate = entry.timestamp, mealType = mealType)

    fun create(
        entry: FoodEntry,
        days: Collection<DayOfWeek>,
        minuteOfDay: Int,
        mealType: MealType,
        now: Instant,
        zone: ZoneId,
        id: String = UUID.randomUUID().toString()
    ): RepeatingFood {
        val minute = minuteOfDay.coerceIn(0, LAST_MINUTE_OF_DAY)
        return RepeatingFood(
            id = id,
            food = template(entry, mealType),
            weekdays = weekdays(days),
            minuteOfDay = minute,
            lastLoggedDay = startingLastLoggedDay(minute, now, zone).toString()
        )
    }

    /**
     * [food] with a new schedule. New days or a new time start counting again, as for a
     * new food; a new meal alone keeps the days that are already due.
     */
    fun rescheduled(
        food: RepeatingFood,
        days: Collection<DayOfWeek>,
        minuteOfDay: Int,
        mealType: MealType,
        now: Instant,
        zone: ZoneId
    ): RepeatingFood {
        val minute = minuteOfDay.coerceIn(0, LAST_MINUTE_OF_DAY)
        val scheduled = daysOfWeek(days.map { it.value })
        val restarts = scheduled != food.scheduledDays || minute != food.minuteOfDay.coerceIn(0, LAST_MINUTE_OF_DAY)
        return food.copy(
            food = food.food.copy(mealType = mealType),
            weekdays = scheduled.map { it.value },
            minuteOfDay = minute,
            // A skipped day the new schedule no longer has is not a skip any more.
            skippedDays = skippedDays(food).filter { it.dayOfWeek in scheduled }.map { it.toString() },
            lastLoggedDay = if (restarts) restartedLastLoggedDay(food, minute, now, zone).toString() else food.lastLoggedDay
        )
    }

    fun paused(food: RepeatingFood): RepeatingFood = food.copy(paused = true)

    /** [food] repeating again from [now]; the days it was paused are not filled in. */
    fun resumed(food: RepeatingFood, now: Instant, zone: ZoneId): RepeatingFood = food.copy(
        paused = false,
        lastLoggedDay = restartedLastLoggedDay(food, food.minuteOfDay, now, zone).toString()
    )

    /**
     * Where a resumed or rescheduled food counts from: as for a new food, but never back
     * over a day it already logged, so an entry deleted from that day stays deleted.
     */
    private fun restartedLastLoggedDay(food: RepeatingFood, minuteOfDay: Int, now: Instant, zone: ZoneId): LocalDate {
        val start = startingLastLoggedDay(minuteOfDay, now, zone)
        val logged = parseDay(food.lastLoggedDay) ?: return start
        return maxOf(logged, start)
    }

    /**
     * The next day [food] logs whose time is still ahead: today only before its time of day.
     * A day whose time has passed unlogged, as during a fast, is already due: [logDue] adds
     * it later, so it is never the day skipped.
     */
    fun nextDay(food: RepeatingFood, now: Instant, zone: ZoneId): LocalDate? {
        val today = now.atZone(zone).toLocalDate()
        val scheduled = food.scheduledDays
        val skipped = skippedDays(food).toSet()
        var day = maxOf(today, lastLoggedDay(food, now, zone).plusDays(1))
        if (day == today && !now.isBefore(scheduledAt(today, food.minuteOfDay, zone))) day = today.plusDays(1)
        repeat(NEXT_DAY_SEARCH) {
            if (day.dayOfWeek in scheduled && day !in skipped) return day
            day = day.plusDays(1)
        }
        return null
    }

    /** The skipped day still ahead of [food] (today counts all day), which "Undo" brings back. */
    fun pendingSkip(food: RepeatingFood, now: Instant, zone: ZoneId): LocalDate? {
        val today = now.atZone(zone).toLocalDate()
        val lastLogged = lastLoggedDay(food, now, zone)
        val scheduled = food.scheduledDays
        return skippedDays(food)
            .filter { !it.isBefore(today) && it.isAfter(lastLogged) && it.dayOfWeek in scheduled }
            .minOrNull()
    }

    /** [food] leaving out its next day. One skip waits at a time, so a second call changes nothing. */
    fun skippingNext(food: RepeatingFood, now: Instant, zone: ZoneId): RepeatingFood {
        if (pendingSkip(food, now, zone) != null) return food
        val day = nextDay(food, now, zone) ?: return food
        return food.copy(skippedDays = (skippedDays(food) + day).distinct().sorted().map { it.toString() })
    }

    /** [food] with its waiting skip taken back. */
    fun undoingSkip(food: RepeatingFood, now: Instant, zone: ZoneId): RepeatingFood {
        val day = pendingSkip(food, now, zone) ?: return food
        return food.copy(skippedDays = skippedDays(food).filter { it != day }.map { it.toString() })
    }

    /**
     * The entries [foods] are due at [now], and the foods with their last-logged days moved
     * on. [loggedIds] are the ids already in the diary: a day whose id is there is not
     * logged again. Calling this again with what it returned adds nothing, and so does
     * calling it after one of its entries was deleted, because the last-logged day has
     * passed that day. That is how deleting an entry skips a day that was already logged.
     */
    fun logDue(foods: List<RepeatingFood>, loggedIds: Set<UUID>, now: Instant, zone: ZoneId): RepeatingFoodsDue {
        val today = now.atZone(zone).toLocalDate()
        val earliest = today.minusDays(BACKFILL_DAYS)
        val entries = mutableListOf<FoodEntry>()
        val added = mutableSetOf<UUID>()
        val updated = foods.map { food ->
            if (food.paused) return@map food
            val scheduled = food.scheduledDays
            val skipped = skippedDays(food)
            var lastLogged = lastLoggedDay(food, now, zone)
            // Older days are never filled in: the last-logged day moves forward without logging.
            if (lastLogged.isBefore(earliest.minusDays(1))) lastLogged = earliest.minusDays(1)
            var day = lastLogged.plusDays(1)
            while (!day.isAfter(today)) {
                if (day.dayOfWeek in scheduled && day !in skipped) {
                    val at = scheduledAt(day, food.minuteOfDay, zone)
                    // Today's entry waits for its time of day; no later day can be due before it.
                    if (day == today && now.isBefore(at)) break
                    val id = entryId(food.id, day)
                    if (id !in loggedIds && added.add(id)) entries += entry(food, id, at)
                    lastLogged = day
                }
                day = day.plusDays(1)
            }
            // A skipped day is kept only while it can still be reached.
            val waiting = skipped.filter { it.isAfter(lastLogged) && !it.isBefore(earliest) }
            food.copy(lastLoggedDay = lastLogged.toString(), skippedDays = waiting.map { it.toString() })
        }
        return RepeatingFoodsDue(updated, entries)
    }

    /** The diary entry [food] logs at [at], marked as coming from it. */
    private fun entry(food: RepeatingFood, id: UUID, at: Instant): FoodEntry {
        val template = food.food
        return template.withoutImages(template.allImageFilenames.toSet())
            .duplicatedForLogging(logDate = at, mealType = template.mealType)
            .copy(id = id, repeatingFoodId = food.id)
    }

    /**
     * [food]'s last-logged day. One that cannot be read starts over as for a new food,
     * which never fills in days that are already past.
     */
    fun lastLoggedDay(food: RepeatingFood, now: Instant, zone: ZoneId): LocalDate =
        parseDay(food.lastLoggedDay) ?: startingLastLoggedDay(food.minuteOfDay, now, zone)

    /** [food]'s skipped days in order, without the ones that cannot be read. */
    fun skippedDays(food: RepeatingFood): List<LocalDate> =
        food.skippedDays.mapNotNull(::parseDay).distinct().sorted()

    private fun parseDay(raw: String): LocalDate? = runCatching { LocalDate.parse(raw) }.getOrNull()
}