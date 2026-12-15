package com.apoorvdarshan.calorietracker.models

/**
 * How often the water reminder repeats (#815): once a day at its own time, or every one to
 * four hours between "From" and "Until". Saved as three whole numbers that mean the same on
 * iOS; a missing, unknown or out-of-range one reads as its default, so settings saved before
 * this existed keep the single daily reminder.
 */
data class WaterReminderSchedule(
    /** Hours between reminders: [ONCE_A_DAY] (0), or 1, 2, 3 or 4. */
    val intervalHours: Int = ONCE_A_DAY,
    /** "From", as a minute of the day (0 to 1439). */
    val startMinute: Int = DEFAULT_START_MINUTE,
    /** "Until", as a minute of the day (0 to 1439). */
    val endMinute: Int = DEFAULT_END_MINUTE
) {
    /** False for once a day, which keeps the single reminder and its own time. */
    val repeats: Boolean get() = normalized().intervalHours != ONCE_A_DAY

    /**
     * The minutes of the day a repeating reminder fires at: From, then every [intervalHours]
     * hours while the time is not after Until. Exactly one slot, at From, when Until is not
     * after From. Empty for once a day. Never more than [MAX_SLOTS].
     */
    fun slots(): List<Int> {
        val valid = normalized()
        if (valid.intervalHours == ONCE_A_DAY) return emptyList()
        if (valid.endMinute <= valid.startMinute) return listOf(valid.startMinute)
        val slots = ArrayList<Int>()
        var minute = valid.startMinute
        while (minute <= valid.endMinute && slots.size < MAX_SLOTS) {
            slots += minute
            minute += valid.intervalHours * 60
        }
        return slots
    }

    /**
     * Whether [minuteOfDay] is inside the hours a repeating schedule reminds in: From to Until,
     * or From alone when Until is not after it, with [graceMinutes] more for a reminder the
     * system delivers late. Hours that run past midnight wrap. False for once a day.
     */
    fun covers(minuteOfDay: Int, graceMinutes: Int): Boolean {
        val valid = normalized()
        if (valid.intervalHours == ONCE_A_DAY || minuteOfDay !in MINUTES_OF_DAY) return false
        val span = (valid.endMinute - valid.startMinute).coerceAtLeast(0) + graceMinutes.coerceAtLeast(0)
        return Math.floorMod(minuteOfDay - valid.startMinute, MINUTES_PER_DAY) <= span
    }

    fun withInterval(hours: Int): WaterReminderSchedule = copy(intervalHours = hours).normalized()

    fun withStart(minuteOfDay: Int): WaterReminderSchedule = copy(startMinute = minuteOfDay).normalized()

    fun withEnd(minuteOfDay: Int): WaterReminderSchedule = copy(endMinute = minuteOfDay).normalized()

    /** This schedule with every value that could not have been chosen replaced by its default. */
    fun normalized(): WaterReminderSchedule = fromStorage(intervalHours, startMinute, endMinute)

    companion object {
        const val ONCE_A_DAY = 0

        /** The choices of the Repeat menu, in order. */
        val INTERVAL_OPTIONS: List<Int> = listOf(ONCE_A_DAY, 1, 2, 3, 4)

        const val DEFAULT_START_MINUTE = 9 * 60
        const val DEFAULT_END_MINUTE = 21 * 60
        const val MAX_SLOTS = 24

        const val MINUTES_PER_DAY = 24 * 60
        val MINUTES_OF_DAY: IntRange = 0 until MINUTES_PER_DAY

        // Storage names, shared with iOS (UserDefaults there, DataStore here).
        const val INTERVAL_HOURS_KEY = "waterReminderIntervalHours"
        const val START_MINUTE_KEY = "waterReminderStartMinute"
        const val END_MINUTE_KEY = "waterReminderEndMinute"

        /** Minutes between the times the From and Until pickers offer. */
        const val PICKER_STEP_MINUTES = 15

        /**
         * The times a picker offers: every quarter of an hour, plus [selected] when the saved
         * time is not one of them, so opening a picker never changes what was saved.
         */
        fun pickerMinutes(selected: Int): List<Int> =
            ((MINUTES_OF_DAY step PICKER_STEP_MINUTES) + selected).filter { it in MINUTES_OF_DAY }.distinct().sorted()

        /** Reads saved values, each one falling back to its default on its own. */
        fun fromStorage(intervalHours: Int?, startMinute: Int?, endMinute: Int?): WaterReminderSchedule =
            WaterReminderSchedule(
                intervalHours = intervalHours?.takeIf { it in INTERVAL_OPTIONS } ?: ONCE_A_DAY,
                startMinute = startMinute?.takeIf { it in MINUTES_OF_DAY } ?: DEFAULT_START_MINUTE,
                endMinute = endMinute?.takeIf { it in MINUTES_OF_DAY } ?: DEFAULT_END_MINUTE
            )
    }
}