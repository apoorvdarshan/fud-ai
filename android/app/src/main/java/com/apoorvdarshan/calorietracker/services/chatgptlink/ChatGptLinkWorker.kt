package com.apoorvdarshan.calorietracker.services.chatgptlink

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.apoorvdarshan.calorietracker.FudAIApp
import java.util.concurrent.TimeUnit

/** Syncs while the app isn't on screen. Nothing is scheduled while Connect to ChatGPT is off. */
internal interface ChatGptLinkSchedule {
    /** A few times a day, until [stop]. */
    fun start()
    fun stop()

    /** Once, after [delaySeconds] and as soon as there is a connection, until it worked. */
    fun soon(delaySeconds: Long)
}

class ChatGptLinkWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val link = (applicationContext as? FudAIApp)?.container?.chatGptLink ?: return Result.failure()
        return if (link.catchUp()) Result.success() else Result.retry()
    }
}

internal class AndroidChatGptLinkSchedule(private val context: Context) : ChatGptLinkSchedule {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    override fun start() {
        val request = PeriodicWorkRequestBuilder<ChatGptLinkWorker>(6, TimeUnit.HOURS)
            .setInitialDelay(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    override fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    override fun soon(delaySeconds: Long) {
        val request = OneTimeWorkRequestBuilder<ChatGptLinkWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        // A sync that is replaced half way is safe: what it sent and applied is already saved.
        WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val PERIODIC = "chatgpt_link_periodic"
        const val SOON = "chatgpt_link_soon"
    }
}
