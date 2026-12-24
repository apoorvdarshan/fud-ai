package com.apoorvdarshan.calorietracker.services.computerlink

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.AppLocalization
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.R

/**
 * Settings → Connect to Computer → Work in the Background: keeps the app running, with the
 * notification Android asks for. [ComputerLink] does the work and decides when this runs.
 */
class ComputerLinkService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val link = (application as FudAIApp).container.computerLink
        if (intent?.action == ACTION_TURN_OFF) {
            link.setRunsInBackground(false)
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        try {
            ServiceCompat.startForeground(this, RUNNING_ID, runningNotification(), type)
        } catch (refused: RuntimeException) {
            // Android doesn't let an app start this from the background; opening the app does.
            Log.w(TAG, "Work in the Background could not start", refused)
            stopSelf()
            return START_NOT_STICKY
        }
        isRunning = true
        // Android may have ended the app and started only this again.
        link.resume()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    private fun runningNotification() = AppLocalization.context(this).let { texts ->
        channel(this, RUNNING_CHANNEL, texts.getString(R.string.computer_link_title), NotificationManager.IMPORTANCE_LOW)
        val turnOff = PendingIntent.getService(
            this, 0, Intent(this, ComputerLinkService::class.java).setAction(ACTION_TURN_OFF), PendingIntent.FLAG_IMMUTABLE
        )
        NotificationCompat.Builder(this, RUNNING_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(texts.getString(R.string.computer_link_running))
            .setContentIntent(openApp(this))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, texts.getString(R.string.computer_link_turn_off), turnOff)
            .build()
    }

    companion object {
        private const val TAG = "ComputerLinkService"
        private const val ACTION_TURN_OFF = "com.apoorvdarshan.calorietracker.COMPUTER_LINK_TURN_OFF"
        private const val RUNNING_CHANNEL = "computer_link"
        private const val QUESTION_CHANNEL = "computer_link_questions"
        private const val RUNNING_ID = 1010
        private const val QUESTION_ID = 1011

        private var isRunning = false

        /** Only from the background does Android ask for a promise that it shows its notification. */
        internal fun start(context: Context, isOnScreen: Boolean, showAgain: Boolean = false) {
            if (isRunning && !showAgain) return
            val intent = Intent(context, ComputerLinkService::class.java)
            try {
                if (isOnScreen) context.startService(intent) else ContextCompat.startForegroundService(context, intent)
            } catch (refused: IllegalStateException) {
                Log.w(TAG, "Work in the Background could not start", refused)
            }
        }

        internal fun stop(context: Context) {
            if (isRunning) context.stopService(Intent(context, ComputerLinkService::class.java))
        }

        /** A question waits in the app, where only the person who can unlock the phone answers it. */
        internal fun showQuestion(context: Context, computer: String) {
            val texts = AppLocalization.context(context)
            channel(context, QUESTION_CHANNEL, texts.getString(R.string.computer_link_asks_first), NotificationManager.IMPORTANCE_HIGH)
            val notification = NotificationCompat.Builder(context, QUESTION_CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(texts.getString(R.string.computer_link_ask_change, computer))
                .setContentText(texts.getString(R.string.computer_link_open_to_answer))
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            // Without the permission Android drops it, and the question runs out by itself.
            manager(context).notify(QUESTION_ID, notification)
        }

        internal fun hideQuestion(context: Context) = manager(context).cancel(QUESTION_ID)

        private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

        private fun channel(context: Context, id: String, name: String, importance: Int) =
            manager(context).createNotificationChannel(NotificationChannel(id, name, importance))

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context, RUNNING_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
    }
}
