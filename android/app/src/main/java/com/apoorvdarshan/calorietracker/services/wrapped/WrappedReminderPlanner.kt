package com.apoorvdarshan.calorietracker.services.wrapped

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * When to send "Your 2026 Wrapped is ready" (shared/wrapped/README.md, "Notification"): the next
 * 19:00 local time at least an hour away and inside the season, at most two in total, the second
 * no sooner than three days after the first, and none once Wrapped is completed or hidden. Pure, so every
 * rule is unit tested; the alarm, permission and channel checks live in WrappedReminders.
 */
object WrappedReminderPlanner {
    val DELIVERY_TIME: LocalTime = LocalTime.of(19, 0)
    val MIN_LEAD: Duration = Duration.ofHours(1)
    val GAP_AFTER_FIRST: Duration = Duration.ofDays(3)
    const val MAX_DELIVERED = 2

    sealed interface Plan {
        /** Nothing should be pending: not due, done, or out of season. */
        data object Cancel : Plan
        data class ScheduleAt(val at: Instant) : Plan
    }

    data class State(
        val eligible: Boolean,
        val completed: Boolean,
        val delivered: Int,
        val lastDeliveredAt: Instant?,
        /** Hidden from the Progress banner or Settings: no notification at all. */
        val hidden: Boolean = false,
        /** The time already armed by an earlier plan, if any. */
        val scheduledAt: Instant? = null
    )

    /**
     * How late an armed time may be and still be kept: alarms are inexact, so a refresh just
     * after 19:00 keeps tonight's (it fires at once) instead of moving it to tomorrow.
     */
    val KEEP_GRACE: Duration = Duration.ofHours(1)

    fun plan(now: Instant, zone: ZoneId, state: State): Plan {
        if (!Wrapped2026.isInSeason(now.atZone(zone).toLocalDate())) return Plan.Cancel
        if (state.hidden || !state.eligible || state.completed || state.delivered >= MAX_DELIVERED) return Plan.Cancel
        val last = state.lastDeliveredAt
        // An armed time that is still valid stays: the lead rule only applies when picking a new
        // one. Re-planning every refresh moved tonight's 19:00 to tomorrow after 18:00, every
        // evening, so it never came.
        state.scheduledAt?.let { armed ->
            val gapKept = state.delivered == 0 || last == null || !armed.isBefore(last.plus(GAP_AFTER_FIRST))
            val notDelivered = last == null || armed.isAfter(last)
            // Still 19:00 here: after a time zone change the old time would come at another hour.
            val stillDeliveryTime = armed.atZone(zone).toLocalTime() == DELIVERY_TIME
            if (!armed.isBefore(now.minus(KEEP_GRACE)) && notDelivered && gapKept && stillDeliveryTime &&
                Wrapped2026.isInSeason(armed.atZone(zone).toLocalDate())
            ) return Plan.ScheduleAt(armed)
        }
        var earliest = now.plus(MIN_LEAD)
        if (state.delivered > 0 && last != null) {
            val afterGap = last.plus(GAP_AFTER_FIRST)
            if (afterGap.isAfter(earliest)) earliest = afterGap
        }
        val earliestLocal = earliest.atZone(zone)
        var slot = earliestLocal.toLocalDate().atTime(DELIVERY_TIME).atZone(zone)
        if (slot.toInstant().isBefore(earliest)) slot = slot.toLocalDate().plusDays(1).atTime(DELIVERY_TIME).atZone(zone)
        if (!Wrapped2026.isInSeason(slot.toLocalDate())) return Plan.Cancel
        return Plan.ScheduleAt(slot.toInstant())
    }

    /**
     * Checked again when the alarm fires: the person may have opened Wrapped since, or a stale
     * alarm (from before a reschedule) may come early.
     */
    fun shouldDeliver(now: Instant, zone: ZoneId, state: State): Boolean {
        if (!Wrapped2026.isInSeason(now.atZone(zone).toLocalDate())) return false
        if (state.hidden || !state.eligible || state.completed || state.delivered >= MAX_DELIVERED) return false
        val last = state.lastDeliveredAt
        // A small allowance for inexact alarms that come a little early.
        return state.delivered == 0 || last == null || !now.isBefore(last.plus(GAP_AFTER_FIRST).minus(Duration.ofMinutes(30)))
    }
}