package com.apoorvdarshan.calorietracker.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterReminderScheduleTest {
    private fun hm(text: String): Int = text.split(":").let { it[0].toInt() * 60 + it[1].toInt() }
    private fun times(slots: List<Int>) = slots.map { "%02d:%02d".format(it / 60, it % 60) }

    @Test
    fun everyHourNineToNineGivesThirteenSlots() {
        val slots = WaterReminderSchedule(1, hm("09:00"), hm("21:00")).slots()
        assertEquals(13, slots.size)
        assertEquals("09:00", times(slots).first())
        assertEquals("21:00", times(slots).last())
    }

    @Test
    fun everyTwoHoursNineToNineGivesSeven() {
        assertEquals(
            listOf("09:00", "11:00", "13:00", "15:00", "17:00", "19:00", "21:00"),
            times(WaterReminderSchedule(2, hm("09:00"), hm("21:00")).slots())
        )
    }

    @Test
    fun everyThreeHoursStopsBeforeUntil() {
        assertEquals(
            listOf("08:30", "11:30", "14:30", "17:30"),
            times(WaterReminderSchedule(3, hm("08:30"), hm("20:00")).slots())
        )
    }

    @Test
    fun everyFourHoursIncludesUntilWhenItLandsOnIt() {
        assertEquals(
            listOf("09:00", "13:00", "17:00", "21:00"),
            times(WaterReminderSchedule(4, hm("09:00"), hm("21:00")).slots())
        )
    }

    @Test
    fun untilEqualToFromGivesOneSlot() {
        assertEquals(listOf("10:00"), times(WaterReminderSchedule(1, hm("10:00"), hm("10:00")).slots()))
    }

    @Test
    fun untilBeforeFromGivesOneSlotAtFrom() {
        assertEquals(listOf("22:00"), times(WaterReminderSchedule(2, hm("22:00"), hm("06:00")).slots()))
    }

    @Test
    fun neverMoreThanTwentyFourSlots() {
        val slots = WaterReminderSchedule(1, 0, 1439).slots()
        assertEquals(24, slots.size)
        assertTrue(slots.size <= WaterReminderSchedule.MAX_SLOTS)
        for (hours in 1..4) {
            assertTrue(WaterReminderSchedule(hours, 0, 1439).slots().size <= WaterReminderSchedule.MAX_SLOTS)
        }
    }

    @Test
    fun onceADayHasNoSlotsAndDoesNotRepeat() {
        val schedule = WaterReminderSchedule()
        assertEquals(emptyList<Int>(), schedule.slots())
        assertFalse(schedule.repeats)
        assertTrue(schedule.withInterval(1).repeats)
    }

    @Test
    fun defaultsMatchTheBrief() {
        val schedule = WaterReminderSchedule.fromStorage(null, null, null)
        assertEquals(0, schedule.intervalHours)
        assertEquals(540, schedule.startMinute)
        assertEquals(1260, schedule.endMinute)
        assertEquals(listOf(0, 1, 2, 3, 4), WaterReminderSchedule.INTERVAL_OPTIONS)
    }

    @Test
    fun unknownOrOutOfRangeStoredValuesFallBackEachOnItsOwn() {
        assertEquals(WaterReminderSchedule(0, 600, 1260), WaterReminderSchedule.fromStorage(5, 600, null))
        assertEquals(WaterReminderSchedule(0, 540, 1260), WaterReminderSchedule.fromStorage(-1, -5, 1440))
        assertEquals(WaterReminderSchedule(3, 540, 1000), WaterReminderSchedule.fromStorage(3, 99_999, 1000))
        assertEquals(WaterReminderSchedule(4, 0, 1439), WaterReminderSchedule.fromStorage(4, 0, 1439))
        // An invalid schedule built in memory behaves like its normalized form.
        assertEquals(emptyList<Int>(), WaterReminderSchedule(7, 540, 1260).slots())
        assertEquals(WaterReminderSchedule(2, 540, 1260).slots(), WaterReminderSchedule(2, -3, 5000).slots())
    }

    @Test
    fun editsKeepOnlyValidValues() {
        val schedule = WaterReminderSchedule()
        assertEquals(0, schedule.withInterval(9).intervalHours)
        assertEquals(540, schedule.withStart(2000).startMinute)
        assertEquals(1260, schedule.withEnd(-1).endMinute)
        assertEquals(615, schedule.withStart(615).startMinute)
    }

    @Test
    fun coversTheChosenHoursWithGraceAndWrapsPastMidnight() {
        val day = WaterReminderSchedule(1, hm("09:00"), hm("21:00"))
        assertTrue(day.covers(hm("09:00"), 60))
        assertTrue(day.covers(hm("21:59"), 60))
        assertFalse(day.covers(hm("22:01"), 60))
        assertFalse(day.covers(hm("03:00"), 60))
        assertFalse(day.covers(hm("08:59"), 60))
        val single = WaterReminderSchedule(2, hm("23:30"), hm("06:00"))
        assertTrue(single.covers(hm("00:10"), 60))
        assertFalse(single.covers(hm("01:00"), 60))
        assertFalse(WaterReminderSchedule().covers(hm("12:00"), 60))
        assertFalse(day.covers(-1, 60))
        assertFalse(day.covers(1440, 60))
    }

    @Test
    fun pickerOffersQuartersAndKeepsAnOddSavedTime() {
        val quarters = WaterReminderSchedule.pickerMinutes(540)
        assertEquals(96, quarters.size)
        assertEquals(0, quarters.first())
        assertEquals(1425, quarters.last())
        val odd = WaterReminderSchedule.pickerMinutes(547)
        assertEquals(97, odd.size)
        assertTrue(547 in odd)
        assertEquals(odd.sorted(), odd)
    }
}