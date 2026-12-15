package com.apoorvdarshan.calorietracker.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WaterReminderSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** The alarm clock as the water reminder uses it. The app passes [WaterReminderAlarms]; tests pass a fake. */
internal interface WaterReminderAlarmClock {
    fun cancelDaily()
    fun setDaily(hour: Int, minute: Int)
    fun cancelSlot(index: Int)
    fun setSlot(index: Int, minuteOfDay: Int, triggerAtMillis: Long)
}

/** What the saved settings say about the water reminder at the moment one of its slots fires. */
internal data class WaterReminderState(
    /** Notifications, water tracking and the water reminder are all on. */
    val wanted: Boolean,
    val schedule: WaterReminderSchedule
)

/** What to do with a slot alarm that just fired; a null [rearmAtMillis] lets the alarm end. */
internal data class WaterSlotDelivery(val post: Boolean, val rearmAtMillis: Long?)

/** Which water alarms exist and what a fired one does (#815). Pure, so JVM tests cover it. */
internal object WaterReminderPlan {
    /**
     * How long after "Until" a slot is still posted. The alarms are inexact (see
     * [NotificationService]), so the system may deliver the last one of the day a little late.
     */
    const val SLOT_GRACE_MINUTES = 60

    /**
     * Removes every earlier water alarm, the daily one and all [WaterReminderSchedule.MAX_SLOTS]
     * slots, then arms what the settings ask for: nothing when the reminder is not [wanted],
     * the daily alarm for once a day, otherwise one alarm per slot of [schedule].
     */
    fun replaceAll(
        clock: WaterReminderAlarmClock,
        wanted: Boolean,
        dailyHour: Int,
        dailyMinute: Int,
        schedule: WaterReminderSchedule,
        nowMillis: Long,
        zone: ZoneId
    ) {
        clock.cancelDaily()
        for (index in 0 until WaterReminderSchedule.MAX_SLOTS) clock.cancelSlot(index)
        if (!wanted) return
        val slots = schedule.slots()
        if (slots.isEmpty()) {
            clock.setDaily(dailyHour, dailyMinute)
            return
        }
        slots.forEachIndexed { index, minuteOfDay ->
            clock.setSlot(index, minuteOfDay, nextTriggerMillis(minuteOfDay, nowMillis, zone))
        }
    }

    /**
     * The next moment after [nowMillis] the clock in [zone] shows [minuteOfDay]. Worked out
     * from the time of day each time, never "24 hours later", so a slot keeps its time across
     * a late delivery, a daylight-saving change or a new time zone.
     */
    fun nextTriggerMillis(minuteOfDay: Int, nowMillis: Long, zone: ZoneId): Long {
        val minute = minuteOfDay.coerceIn(WaterReminderSchedule.MINUTES_OF_DAY)
        val time = LocalTime.of(minute / 60, minute % 60)
        val now = Instant.ofEpochMilli(nowMillis)
        val today = now.atZone(zone).toLocalDate()
        val first = today.atTime(time).atZone(zone).toInstant()
        val next = if (first.isAfter(now)) first else today.plusDays(1).atTime(time).atZone(zone).toInstant()
        return next.toEpochMilli()
    }

    /**
     * The slot alarm at [slotIndex], armed for [slotMinute], fired. A slot the saved settings no
     * longer ask for is left to end without a notification, so nothing stale survives a path
     * that never cancelled it (Delete All Data, for one). A wanted slot is posted unless the
     * clock now shows a time outside the chosen hours, as it can after a time zone or clock
     * change, and is armed again for its own time of day while its index still holds that time:
     * a change that moved the time to another index armed it there, and gave this index another.
     * A null [state] means the settings could not be read: the reminder is posted and kept rather
     * than silently lost. While Android won't show notifications ([canPost] false) the slot ends
     * too, rather than wake the phone for nothing; the saved schedule stays.
     */
    fun onSlotFired(
        state: WaterReminderState?,
        slotIndex: Int,
        slotMinute: Int,
        canPost: Boolean,
        nowMillis: Long,
        zone: ZoneId
    ): WaterSlotDelivery {
        val end = WaterSlotDelivery(post = false, rearmAtMillis = null)
        if (!canPost || slotMinute !in WaterReminderSchedule.MINUTES_OF_DAY) return end
        if (slotIndex !in 0 until WaterReminderSchedule.MAX_SLOTS) return end
        val next = nextTriggerMillis(slotMinute, nowMillis, zone)
        if (state == null) return WaterSlotDelivery(post = true, rearmAtMillis = next)
        val slots = state.schedule.slots()
        if (!state.wanted || slotMinute !in slots) return end
        val clockTime = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalTime()
        val inChosenHours = state.schedule.covers(clockTime.hour * 60 + clockTime.minute, SLOT_GRACE_MINUTES)
        return WaterSlotDelivery(post = inChosenHours, rearmAtMillis = next.takeIf { slots.getOrNull(slotIndex) == slotMinute })
    }
}

/**
 * The water reminder's alarms: the daily one [NotificationService] has always armed, or one
 * per slot when the reminder repeats during the day (#815).
 *
 * A slot is delivered through [ReminderReceiver] with the daily reminder's channel, title and
 * text, so it is dispatched by the same rules, and every water reminder posts under
 * [notificationId], so a new one replaces the last instead of piling up. Slots use the same
 * inexact while-idle alarms as the daily reminder, and are armed again wherever it is: on
 * every cold start (which a reboot or an app update causes) and on every settings change. Slots
 * that ended without notification permission are also armed again when the app next comes to
 * the front with it granted ([takeSlotsEndedWithoutPermission]).
 */
internal class WaterReminderAlarms(
    private val context: Context,
    private val notificationId: Int,
    private val cancelDailyAlarm: () -> Unit,
    private val setDailyAlarm: (hour: Int, minute: Int) -> Unit
) : WaterReminderAlarmClock {

    /** Arms the reminder [schedule] asks for, after removing every earlier water alarm. */
    fun replace(dailyHour: Int, dailyMinute: Int, schedule: WaterReminderSchedule) = newGeneration {
        WaterReminderPlan.replaceAll(
            clock = this,
            wanted = true,
            dailyHour = dailyHour,
            dailyMinute = dailyMinute,
            schedule = schedule,
            nowMillis = System.currentTimeMillis(),
            zone = ZoneId.systemDefault()
        )
    }

    /** Removes every water alarm: the daily one and all slots. */
    fun cancelAll() = newGeneration {
        WaterReminderPlan.replaceAll(
            clock = this,
            wanted = false,
            dailyHour = 0,
            dailyMinute = 0,
            schedule = WaterReminderSchedule(),
            nowMillis = System.currentTimeMillis(),
            zone = ZoneId.systemDefault()
        )
    }

    override fun cancelDaily() = cancelDailyAlarm()

    override fun setDaily(hour: Int, minute: Int) = setDailyAlarm(hour, minute)

    override fun cancelSlot(index: Int) {
        val pending: PendingIntent? = PendingIntent.getBroadcast(
            context,
            slotRequestCode(index),
            slotIntent(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        if (pending != null) {
            alarmManager(context).cancel(pending)
            pending.cancel()
        }
    }

    override fun setSlot(index: Int, minuteOfDay: Int, triggerAtMillis: Long) {
        val request = slotRequestCode(index)
        val intent = slotIntent(context).apply {
            putExtra(NotificationService.EXTRA_CHANNEL, NotificationService.CHANNEL_WATER)
            putExtra(NotificationService.EXTRA_TITLE, context.getString(R.string.notif_water_title))
            putExtra(NotificationService.EXTRA_TEXT, context.getString(R.string.notif_water_text))
            // The slot's own request code: [ReminderReceiver] re-arms with this value.
            putExtra(NotificationService.EXTRA_REQUEST, request)
            putExtra(EXTRA_SLOT_MINUTE, minuteOfDay)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        arm(context, request, intent, triggerAtMillis)
    }

    companion object {
        private const val TAG = "WaterReminderAlarms"

        /** Minute of the day a slot alarm stands for; only slot alarms carry it. */
        const val EXTRA_SLOT_MINUTE = "water_slot_minute"
        const val EXTRA_NOTIFICATION_ID = "water_notification_id"

        /** Request codes [SLOT_REQUEST_BASE] to +23, clear of the codes [NotificationService] uses. */
        const val SLOT_REQUEST_BASE = 8150

        private val lock = Any()

        /** Goes up, under [lock], each time the water alarms are replaced or removed. */
        private var generation = 0L

        /** A slot ended because Android wouldn't show notifications. Guarded by [lock]. */
        private var slotsEndedWithoutPermission = false

        /** Runs [change] to the water alarms under [lock], as a new generation of them. */
        internal fun <T> newGeneration(change: () -> T): T = synchronized(lock) {
            generation++
            change()
        }

        internal fun currentGeneration(): Long = synchronized(lock) { generation }

        /**
         * True once after a slot ended for want of notification permission, so the app can arm
         * the reminders again when it finds the permission granted.
         */
        fun takeSlotsEndedWithoutPermission(): Boolean = synchronized(lock) {
            slotsEndedWithoutPermission.also { slotsEndedWithoutPermission = false }
        }

        fun slotRequestCode(index: Int): Int = SLOT_REQUEST_BASE + index

        fun isSlot(intent: Intent): Boolean = intent.hasExtra(EXTRA_SLOT_MINUTE)

        /**
         * Handles a fired slot alarm for [ReminderReceiver]: reads the saved settings off the
         * main thread, arms the slot again or lets it end, and calls [post] with the
         * notification id when the reminder should show ([deliver]).
         */
        fun deliverSlot(
            context: Context,
            intent: Intent,
            pending: BroadcastReceiver.PendingResult?,
            post: (notificationId: Int) -> Unit
        ) {
            val appContext = context.applicationContext
            val request = intent.getIntExtra(NotificationService.EXTRA_REQUEST, -1)
            // Taken before the settings are read, so a change saved after the read is noticed.
            val takenGeneration = currentGeneration()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val shouldPost = deliver(
                        takenGeneration = takenGeneration,
                        slotIndex = request - SLOT_REQUEST_BASE,
                        slotMinute = intent.getIntExtra(EXTRA_SLOT_MINUTE, -1),
                        state = savedState(appContext),
                        canPost = NotificationService(appContext).canPostNotifications(),
                        nowMillis = System.currentTimeMillis(),
                        zone = ZoneId.systemDefault()
                    ) { rearmAtMillis ->
                        arm(appContext, request, slotIntent(appContext).apply { putExtras(intent) }, rearmAtMillis)
                    }
                    if (shouldPost) post(intent.getIntExtra(EXTRA_NOTIFICATION_ID, request))
                } finally {
                    pending?.finish()
                }
            }
        }

        /**
         * Decides a fired slot ([WaterReminderPlan.onSlotFired]) and arms it again through
         * [rearm], unless the alarms were replaced or removed after [takenGeneration]: that change
         * armed every slot from newer settings, and this slot's index may now hold another time.
         * Returns whether to post the reminder.
         */
        internal fun deliver(
            takenGeneration: Long,
            slotIndex: Int,
            slotMinute: Int,
            state: WaterReminderState?,
            canPost: Boolean,
            nowMillis: Long,
            zone: ZoneId,
            rearm: (triggerAtMillis: Long) -> Unit
        ): Boolean {
            val delivery = WaterReminderPlan.onSlotFired(state, slotIndex, slotMinute, canPost, nowMillis, zone)
            synchronized(lock) {
                if (!canPost) slotsEndedWithoutPermission = true
                val rearmAtMillis = delivery.rearmAtMillis
                if (rearmAtMillis != null && generation == takenGeneration) rearm(rearmAtMillis)
            }
            return delivery.post
        }

        private suspend fun savedState(appContext: Context): WaterReminderState? = try {
            (appContext as? FudAIApp)?.container?.prefs?.let { prefs ->
                WaterReminderState(
                    wanted = prefs.notificationsEnabled.first() &&
                        prefs.waterTrackingEnabled.first() &&
                        prefs.waterReminderEnabled.first(),
                    schedule = prefs.waterReminderSchedule.first()
                )
            }
        } catch (error: Exception) {
            // Fail open, like the food-log check in ReminderReceiver: a storage hiccup must not
            // drop a reminder the user turned on.
            Log.w(TAG, "Unable to read the water reminder settings", error)
            null
        }

        private fun slotIntent(context: Context): Intent = Intent(context, ReminderReceiver::class.java).apply {
            component = ComponentName(context, ReminderReceiver::class.java)
            setPackage(context.packageName)
        }

        private fun alarmManager(context: Context): AlarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        private fun arm(context: Context, request: Int, intent: Intent, triggerAtMillis: Long) {
            val pending = PendingIntent.getBroadcast(
                context,
                request,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            alarmManager(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }
}