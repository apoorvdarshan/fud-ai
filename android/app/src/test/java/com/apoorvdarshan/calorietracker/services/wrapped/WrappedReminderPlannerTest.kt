package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.services.wrapped.WrappedReminderPlanner.Plan
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedReminderPlanner.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class WrappedReminderPlannerTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Instant = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()
    private val fresh = State(eligible = true, completed = false, delivered = 0, lastDeliveredAt = null)
    private fun plan(now: Instant, state: State = fresh) = WrappedReminderPlanner.plan(now, zone, state)

    @Test
    fun todayAtSevenWhenAtLeastAnHourAway() {
        assertEquals(Plan.ScheduleAt(at(2026, 12, 5, 19)), plan(at(2026, 12, 5, 9)))
        assertEquals(Plan.ScheduleAt(at(2026, 12, 5, 19)), plan(at(2026, 12, 5, 18, 0)))
    }

    @Test
    fun tomorrowWhenSevenIsLessThanAnHourAwayOrPast() {
        assertEquals(Plan.ScheduleAt(at(2026, 12, 6, 19)), plan(at(2026, 12, 5, 18, 1)))
        assertEquals(Plan.ScheduleAt(at(2026, 12, 6, 19)), plan(at(2026, 12, 5, 21)))
    }

    @Test
    fun onlyInsideTheSeason() {
        assertEquals(Plan.Cancel, plan(at(2026, 11, 30, 9)))
        assertEquals(Plan.ScheduleAt(at(2026, 12, 1, 19)), plan(at(2026, 12, 1, 0, 5)))
        assertEquals(Plan.ScheduleAt(at(2027, 1, 31, 19)), plan(at(2027, 1, 31, 12)))
        // The last evening has passed: the next 19:00 is outside the season.
        assertEquals(Plan.Cancel, plan(at(2027, 1, 31, 18, 30)))
        assertEquals(Plan.Cancel, plan(at(2027, 2, 1, 9)))
    }

    @Test
    fun noneForIneligibleOrCompleted() {
        assertEquals(Plan.Cancel, plan(at(2026, 12, 5, 9), fresh.copy(eligible = false)))
        assertEquals(Plan.Cancel, plan(at(2026, 12, 5, 9), fresh.copy(completed = true)))
    }

    @Test
    fun atMostTwoDelivered() {
        val first = at(2026, 12, 1, 19)
        assertEquals(Plan.Cancel, plan(at(2026, 12, 20, 9), fresh.copy(delivered = 2, lastDeliveredAt = first)))
    }

    @Test
    fun secondWaitsThreeDaysAfterTheFirst() {
        val first = at(2026, 12, 1, 19)
        val state = fresh.copy(delivered = 1, lastDeliveredAt = first)
        // The day after: the gap ends on 4 Dec 19:00, which is itself a 19:00 slot.
        assertEquals(Plan.ScheduleAt(at(2026, 12, 4, 19)), plan(at(2026, 12, 2, 10), state))
        // Delivered late at 19:20: three days later is past 19:00, so the next evening.
        val late = fresh.copy(delivered = 1, lastDeliveredAt = at(2026, 12, 1, 19, 20))
        assertEquals(Plan.ScheduleAt(at(2026, 12, 5, 19)), plan(at(2026, 12, 2, 10), late))
        // Long after the gap, the usual next 19:00.
        assertEquals(Plan.ScheduleAt(at(2026, 12, 20, 19)), plan(at(2026, 12, 20, 9), state))
    }

    @Test
    fun secondIsDroppedWhenTheGapRunsPastTheSeason() {
        val state = fresh.copy(delivered = 1, lastDeliveredAt = at(2027, 1, 29, 19))
        assertEquals(Plan.Cancel, plan(at(2027, 1, 30, 9), state))
    }

    @Test
    fun followsTheLocalClockAcrossTimeZones() {
        val ny = ZoneId.of("America/New_York")
        val now = LocalDateTime.of(2026, 12, 10, 8, 0).atZone(ny).toInstant()
        val expected = LocalDateTime.of(2026, 12, 10, 19, 0).atZone(ny).toInstant()
        assertEquals(Plan.ScheduleAt(expected), WrappedReminderPlanner.plan(now, ny, fresh))
    }

    @Test
    fun deliveryIsCheckedAgainWhenTheAlarmFires() {
        val now = at(2026, 12, 5, 19)
        assertTrue(WrappedReminderPlanner.shouldDeliver(now, zone, fresh))
        assertFalse(WrappedReminderPlanner.shouldDeliver(now, zone, fresh.copy(completed = true)))
        assertFalse(WrappedReminderPlanner.shouldDeliver(now, zone, fresh.copy(eligible = false)))
        assertFalse(WrappedReminderPlanner.shouldDeliver(at(2027, 2, 1, 19), zone, fresh))
        val first = at(2026, 12, 3, 19)
        assertFalse(WrappedReminderPlanner.shouldDeliver(now, zone, fresh.copy(delivered = 1, lastDeliveredAt = first)))
        assertTrue(WrappedReminderPlanner.shouldDeliver(at(2026, 12, 6, 19), zone, fresh.copy(delivered = 1, lastDeliveredAt = first)))
        assertFalse(WrappedReminderPlanner.shouldDeliver(at(2026, 12, 20, 19), zone, fresh.copy(delivered = 2, lastDeliveredAt = first)))
    }

    @Test
    fun noneOnceHidden() {
        assertEquals(Plan.Cancel, plan(at(2026, 12, 5, 9), fresh.copy(hidden = true)))
        assertFalse(WrappedReminderPlanner.shouldDeliver(at(2026, 12, 5, 19), zone, fresh.copy(hidden = true)))
        // Shown again: planned as before.
        assertEquals(Plan.ScheduleAt(at(2026, 12, 5, 19)), plan(at(2026, 12, 5, 9), fresh.copy(hidden = false)))
    }

    @Test
    fun anAlarmAlreadyArmedForTonightStaysThroughTheEvening() {
        // Armed at 9:00 for 19:00; the widget worker refreshes every 30 minutes all evening.
        val armed = plan(at(2026, 12, 5, 9)) as Plan.ScheduleAt
        val withArmed = fresh.copy(scheduledAt = armed.at)
        for (minute in listOf(18 * 60, 18 * 60 + 1, 18 * 60 + 30, 18 * 60 + 59, 19 * 60 + 2)) {
            assertEquals(armed, plan(at(2026, 12, 5, minute / 60, minute % 60), withArmed))
        }
        // Long past (the phone was off): a new time, picked with the lead rule.
        assertEquals(Plan.ScheduleAt(at(2026, 12, 6, 19)), plan(at(2026, 12, 5, 21), withArmed))
    }

    @Test
    fun anArmedTimeThatNoLongerFitsIsReplacedOrCancelled() {
        val tonight = at(2026, 12, 5, 19)
        // Delivered since it was armed: the next one respects the three-day gap.
        val sent = fresh.copy(delivered = 1, lastDeliveredAt = tonight, scheduledAt = tonight)
        assertEquals(Plan.ScheduleAt(at(2026, 12, 8, 19)), plan(at(2026, 12, 5, 20), sent))
        // An armed second one too soon after the first is moved after the gap.
        val tooSoon = fresh.copy(delivered = 1, lastDeliveredAt = at(2026, 12, 4, 19), scheduledAt = at(2026, 12, 6, 19))
        assertEquals(Plan.ScheduleAt(at(2026, 12, 7, 19)), plan(at(2026, 12, 5, 9), tooSoon))
        // Completed, hidden or at the limit: nothing stays armed.
        assertEquals(Plan.Cancel, plan(at(2026, 12, 5, 18, 30), fresh.copy(completed = true, scheduledAt = tonight)))
        assertEquals(Plan.Cancel, plan(at(2026, 12, 5, 18, 30), fresh.copy(hidden = true, scheduledAt = tonight)))
        assertEquals(Plan.Cancel, plan(at(2026, 12, 5, 18, 30), fresh.copy(delivered = 2, scheduledAt = tonight)))
        // Armed for a day outside the season.
        assertEquals(Plan.Cancel, plan(at(2027, 1, 31, 18, 30), fresh.copy(scheduledAt = at(2027, 2, 1, 19))))
    }

    @Test
    fun anArmedTimeIsReplacedAfterATimeZoneChange() {
        // Armed for 19:00 in Berlin, then the person flies to New York (13:00 there).
        val berlin = ZoneId.of("Europe/Berlin")
        val ny = ZoneId.of("America/New_York")
        val armed = LocalDateTime.of(2026, 12, 5, 19, 0).atZone(berlin).toInstant()
        val now = LocalDateTime.of(2026, 12, 5, 9, 0).atZone(ny).toInstant()
        val expected = LocalDateTime.of(2026, 12, 5, 19, 0).atZone(ny).toInstant()
        assertEquals(Plan.ScheduleAt(expected), WrappedReminderPlanner.plan(now, ny, fresh.copy(scheduledAt = armed)))
    }
}
