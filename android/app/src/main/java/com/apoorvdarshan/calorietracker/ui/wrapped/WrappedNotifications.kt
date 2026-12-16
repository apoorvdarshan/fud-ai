package com.apoorvdarshan.calorietracker.ui.wrapped

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.NotificationService
import com.apoorvdarshan.calorietracker.services.wrapped.Wrapped2026
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedReminderPlanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * "Your 2026 Wrapped is ready" (shared/wrapped/README.md, "Notification"): a local notification
 * on the Announcements channel, armed whenever the app runs (launch, going to the background),
 * from the periodic widget worker and after a reboot. It never asks for notification permission:
 * without it, with the channel or the app's Notifications switch off, nothing is armed or shown.
 * [WrappedReminderPlanner] decides when; tapping opens the app straight into Wrapped.
 */
object WrappedNotifications {
    private const val TAG = "FudWrapped"
    private const val REQUEST = 1010
    /** Its own request code, so a refresh (going to the background) can't cancel it. */
    private const val DEBUG_REQUEST = 1011
    private const val NOTIFICATION_ID = 2026
    const val EXTRA_OPEN_WRAPPED = "open_wrapped"
    private const val EXTRA_FORCE = "wrapped_force"
    private const val EXTRA_DEBUG_SAMPLE = "wrapped_debug_sample"

    /** Set by a tap on the notification; PostUpdatePromptsHost opens Wrapped and clears it. */
    val openRequest = MutableStateFlow(false)

    /** Arms the one pending notification, or cancels it when it is no longer due. */
    suspend fun refresh(context: Context, container: AppContainer, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()) {
        runCatching {
            val state = state(container, now, zone)
            val plan = if (state == null || !allowed(context, container)) WrappedReminderPlanner.Plan.Cancel
            else WrappedReminderPlanner.plan(now, zone, state)
            val prefs = container.prefs
            when (plan) {
                is WrappedReminderPlanner.Plan.ScheduleAt -> {
                    arm(context, plan.at.toEpochMilli(), force = false)
                    prefs.setWrapped2026ScheduledAt(plan.at.toEpochMilli())
                    // Close or Hide while the year was read: they cancel after saving, so either
                    // their cancel comes after this alarm or the saved state already says so here.
                    if (prefs.wrapped2026Completed.first() || prefs.wrapped2026Hidden.first()) {
                        cancelPending(context)
                        prefs.setWrapped2026ScheduledAt(null)
                    }
                }
                WrappedReminderPlanner.Plan.Cancel -> {
                    cancelPending(context)
                    prefs.setWrapped2026ScheduledAt(null)
                }
            }
        }.onFailure { Log.w(TAG, "Wrapped notification refresh failed", it) }
    }

    /** Wrapped was completed or hidden: nothing more to announce, and a shown one is cleared. */
    fun onCompleted(context: Context) {
        cancelPending(context)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /**
     * Hide or show Wrapped again (Progress banner's (x), Settings switch). Hiding cancels the
     * pending and any shown notification; showing again re-plans it (still none once completed).
     */
    suspend fun setHidden(context: Context, container: AppContainer, hidden: Boolean) {
        container.prefs.setWrapped2026Hidden(hidden)
        if (hidden) onCompleted(context) else refresh(context, container)
    }

    /** Debug builds: the notification in [seconds], whatever the plan says (not counted). */
    fun debugFireIn(context: Context, seconds: Int) = arm(context, System.currentTimeMillis() + seconds * 1_000L, force = true)

    /**
     * The person's state for the planner, or null when nothing can be due (out of season,
     * completed, both sent), so the diary is only read when it matters.
     */
    private suspend fun state(container: AppContainer, now: Instant, zone: ZoneId): WrappedReminderPlanner.State? {
        if (!Wrapped2026.isInSeason(now.atZone(zone).toLocalDate())) return null
        val prefs = container.prefs
        if (prefs.wrapped2026Completed.first() || prefs.wrapped2026Hidden.first()) return null
        val delivered = prefs.wrapped2026NotificationsDelivered.first()
        if (delivered >= WrappedReminderPlanner.MAX_DELIVERED) return null
        if (!prefs.hasCompletedOnboarding.first()) return null
        val days = WrappedLoader.load(container, now, zone).stats.daysLogged
        return WrappedReminderPlanner.State(
            eligible = Wrapped2026.isEligible(onboarded = true, daysLogged = days),
            completed = false,
            delivered = delivered,
            lastDeliveredAt = prefs.wrapped2026LastNotificationAt.first()?.let(Instant::ofEpochMilli),
            scheduledAt = prefs.wrapped2026ScheduledAt.first()?.let(Instant::ofEpochMilli)
        )
    }

    /** [debug] skips only the app's own Notifications switch (off on a fresh install), never the system's. */
    private suspend fun allowed(context: Context, container: AppContainer, debug: Boolean = false): Boolean {
        if (!debug && !container.prefs.notificationsEnabled.first()) return false
        if (!hasPermission(context)) return false
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val channel = manager.getNotificationChannel(NotificationService.CHANNEL_ANNOUNCEMENTS)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun alarmIntent(context: Context, force: Boolean, flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context,
        if (force) DEBUG_REQUEST else REQUEST,
        Intent(context, WrappedReadyReceiver::class.java).apply {
            component = ComponentName(context, WrappedReadyReceiver::class.java)
            setPackage(context.packageName)
            if (force) putExtra(EXTRA_FORCE, true)
        },
        flags
    )

    /** One fixed request code, so arming again replaces the pending one. Inexact, like the app's other reminders. */
    private fun arm(context: Context, atMillis: Long, force: Boolean) {
        val pending = alarmIntent(context, force, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
    }

    private fun cancelPending(context: Context) {
        val pending = alarmIntent(context, false, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE) ?: return
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        pending.cancel()
    }

    /** The alarm fired: check again, show it, count it, and arm the next one if any. */
    internal suspend fun deliver(context: Context, container: AppContainer, force: Boolean) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        if (!allowed(context, container, debug = force && BuildConfig.DEBUG)) return
        if (!force) {
            val state = state(container, now, zone) ?: return
            if (!WrappedReminderPlanner.shouldDeliver(now, zone, state)) {
                // This alarm was not the one to send: pick a fresh time rather than keep it.
                container.prefs.setWrapped2026ScheduledAt(null)
                refresh(context, container, now, zone)
                return
            }
        }
        if (!show(context, debugSample = force)) return
        if (!force) {
            container.prefs.recordWrapped2026NotificationDelivered(now.toEpochMilli())
            refresh(context, container, now, zone)
        }
    }

    private fun show(context: Context, debugSample: Boolean): Boolean {
        if (!hasPermission(context)) return false
        val open = PendingIntent.getActivity(
            context,
            REQUEST,
            Intent(context, MainActivity::class.java).apply {
                component = ComponentName(context, MainActivity::class.java)
                setPackage(context.packageName)
                putExtra(EXTRA_OPEN_WRAPPED, true)
                // The debug-fired one opens the sample year, so it can be checked on a fresh install.
                if (debugSample && BuildConfig.DEBUG) putExtra(EXTRA_DEBUG_SAMPLE, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val body = context.getString(R.string.wrapped_notification_body)
        val notification = NotificationCompat.Builder(context, NotificationService.CHANNEL_ANNOUNCEMENTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.wrapped_notification_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Wrapped notification not allowed", e)
            false
        }
    }

    /** From MainActivity: a tap on the notification asks for Wrapped. */
    fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_WRAPPED, false) != true) return
        intent.removeExtra(EXTRA_OPEN_WRAPPED)
        if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEBUG_SAMPLE, false)) {
            intent.removeExtra(EXTRA_DEBUG_SAMPLE)
            WrappedDebug.request.value = WrappedDebug.Request(startCard = 0, followUp = null, sparse = false, real = false)
            return
        }
        openRequest.value = true
    }
}

/** Fired by the "Your Wrapped is ready" alarm. */
class WrappedReadyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as? FudAIApp)?.container ?: return
        val force = intent.getBooleanExtra("wrapped_force", false)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WrappedNotifications.deliver(context, container, force)
            } finally {
                pendingResult.finish()
            }
        }
    }
}