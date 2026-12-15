package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.WaterReminderSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WaterReminderPlanTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(text: String, z: ZoneId = zone): Long =
        LocalDateTime.parse(text).atZone(z).toInstant().toEpochMilli()

    private class FakeClock : WaterReminderAlarmClock {
        val events = mutableListOf<String>()
        val slots = sortedMapOf<Int, Pair<Int, Long>>()
        var daily: Pair<Int, Int>? = null
        override fun cancelDaily() { events += "cancelDaily"; daily = null }
        override fun setDaily(hour: Int, minute: Int) { events += "setDaily"; daily = hour to minute }
        override fun cancelSlot(index: Int) { events += "cancelSlot$index"; slots.remove(index) }
        override fun setSlot(index: Int, minuteOfDay: Int, triggerAtMillis: Long) {
            events += "setSlot$index"; slots[index] = minuteOfDay to triggerAtMillis
        }
    }

    private fun replace(clock: FakeClock, wanted: Boolean, schedule: WaterReminderSchedule, now: Long = at("2026-12-15T12:30")) =
        WaterReminderPlan.replaceAll(clock, wanted, 14, 0, schedule, now, zone)

    @Test
    fun everyChangeRemovesTheDailyAlarmAndAllTwentyFourSlotsFirst() {
        val clock = FakeClock()
        replace(clock, wanted = true, schedule = WaterReminderSchedule(2, 540, 1260))
        val cancels = listOf("cancelDaily") + (0 until 24).map { "cancelSlot$it" }
        assertEquals(cancels, clock.events.take(25))
        assertTrue(clock.events.drop(25).all { it.startsWith("setSlot") })
    }

    @Test
    fun onceADayArmsOnlyTheDailyAlarm() {
        val clock = FakeClock()
        replace(clock, wanted = true, schedule = WaterReminderSchedule(1, 540, 1260))
        replace(clock, wanted = true, schedule = WaterReminderSchedule())
        assertEquals(14 to 0, clock.daily)
        assertTrue(clock.slots.isEmpty())
    }

    @Test
    fun repeatingArmsOneAlarmPerSlotAtItsNextTime() {
        val clock = FakeClock()
        replace(clock, wanted = true, schedule = WaterReminderSchedule(4, 540, 1260))
        assertNull(clock.daily)
        assertEquals(listOf(540, 780, 1020, 1260), clock.slots.values.map { it.first })
        // 09:00 already passed at 12:30, so it is armed for tomorrow; 13:00 is today.
        assertEquals(at("2026-12-16T09:00"), clock.slots.getValue(0).second)
        assertEquals(at("2026-12-15T13:00"), clock.slots.getValue(1).second)
    }

    @Test
    fun goingFromHourlyToEveryFourHoursLeavesNoStaleSlot() {
        val clock = FakeClock()
        replace(clock, wanted = true, schedule = WaterReminderSchedule(1, 540, 1260))
        assertEquals(13, clock.slots.size)
        replace(clock, wanted = true, schedule = WaterReminderSchedule(4, 540, 1260))
        assertEquals(4, clock.slots.size)
    }

    @Test
    fun turnedOffRemovesEverything() {
        val clock = FakeClock()
        replace(clock, wanted = true, schedule = WaterReminderSchedule(1, 540, 1260))
        replace(clock, wanted = false, schedule = WaterReminderSchedule(1, 540, 1260))
        assertTrue(clock.slots.isEmpty())
        assertNull(clock.daily)
    }

    @Test
    fun nextTriggerKeepsTheClockTimeAcrossDaylightSaving() {
        // Berlin moves to summer time on 2027-03-28 at 02:00.
        val next = WaterReminderPlan.nextTriggerMillis(540, at("2027-03-27T09:00"), zone)
        assertEquals(at("2027-03-28T09:00"), next)
        assertEquals(23L * 60 * 60 * 1000, next - at("2027-03-27T09:00"))
        // Strictly after now, never the same instant.
        assertEquals(at("2026-12-16T09:00"), WaterReminderPlan.nextTriggerMillis(540, at("2026-12-15T09:00"), zone))
        assertEquals(at("2026-12-15T09:00"), WaterReminderPlan.nextTriggerMillis(540, at("2026-12-15T08:59"), zone))
    }

    @Test
    fun aFiredWantedSlotPostsAndRearmsForTheSameTimeTomorrow() {
        val state = WaterReminderState(wanted = true, schedule = WaterReminderSchedule(1, 540, 1260))
        val delivery = WaterReminderPlan.onSlotFired(state, 600, at("2026-12-15T10:03"), zone)
        assertTrue(delivery.post)
        assertEquals(at("2026-12-16T10:00"), delivery.rearmAtMillis)
    }

    @Test
    fun aSlotTheSettingsNoLongerAskForEndsSilently() {
        val off = WaterReminderState(wanted = false, schedule = WaterReminderSchedule(1, 540, 1260))
        assertEquals(WaterSlotDelivery(false, null), WaterReminderPlan.onSlotFired(off, 600, at("2026-12-15T10:00"), zone))
        val onceADay = WaterReminderState(wanted = true, schedule = WaterReminderSchedule())
        assertEquals(WaterSlotDelivery(false, null), WaterReminderPlan.onSlotFired(onceADay, 600, at("2026-12-15T10:00"), zone))
        val moved = WaterReminderState(wanted = true, schedule = WaterReminderSchedule(4, 540, 1260))
        assertEquals(WaterSlotDelivery(false, null), WaterReminderPlan.onSlotFired(moved, 600, at("2026-12-15T10:00"), zone))
    }

    @Test
    fun aSlotFiringOutsideTheChosenHoursAfterATimeZoneChangeIsKeptButNotPosted() {
        val state = WaterReminderState(wanted = true, schedule = WaterReminderSchedule(1, 540, 1260))
        // The 21:00 alarm was armed in Berlin; the phone is now in New York, where it is 15:00... a
        // covered hour, so it posts. One armed for 09:00 Berlin arrives at 03:00 New York: not posted.
        val newYork = ZoneId.of("America/New_York")
        val early = WaterReminderPlan.onSlotFired(state, 540, at("2026-12-15T03:00", newYork), newYork)
        assertFalse(early.post)
        assertEquals(at("2026-12-15T09:00", newYork), early.rearmAtMillis)
        val late = WaterReminderPlan.onSlotFired(state, 1260, at("2026-12-15T21:40", zone), zone)
        assertTrue("a late delivery within the grace period still posts", late.post)
    }

    @Test
    fun unreadableSettingsFailOpenAndInvalidSlotsEnd() {
        val delivery = WaterReminderPlan.onSlotFired(null, 600, at("2026-12-15T10:00"), zone)
        assertTrue(delivery.post)
        assertEquals(at("2026-12-16T10:00"), delivery.rearmAtMillis)
        assertEquals(WaterSlotDelivery(false, null), WaterReminderPlan.onSlotFired(null, -1, at("2026-12-15T10:00"), zone))
        assertEquals(WaterSlotDelivery(false, null), WaterReminderPlan.onSlotFired(null, 1440, at("2026-12-15T10:00"), zone))
    }
}