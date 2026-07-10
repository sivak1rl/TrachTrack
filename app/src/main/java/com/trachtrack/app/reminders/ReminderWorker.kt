package com.trachtrack.app.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.trachtrack.app.MainActivity
import com.trachtrack.app.data.AppDatabase
import com.trachtrack.app.data.EventType
import com.trachtrack.app.data.Settings
import java.util.concurrent.TimeUnit

/**
 * Hourly check: posts a notification per overdue care item (trach change,
 * tie change, go-bag check) based on the intervals configured in Settings.
 * Stable notification IDs so repeats update in place instead of stacking.
 */
class ReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val settings = Settings.get(ctx)
        if (!settings.remindersEnabled.value) return Result.success()
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return Result.success()

        val events = AppDatabase.get(ctx).careEventDao()
        val now = System.currentTimeMillis()

        settings.trachChangeIntervalDays.value?.let { days ->
            val last = events.lastOfTypeOnce(EventType.TRACH_CHANGE)
            if (last != null && now - last > days * DAY_MS) {
                notify(ctx, ID_TRACH, "Trach change due",
                    "Last change was ${daysAgo(now - last)} ago (interval: $days days).")
            }
        }
        settings.tieChangeIntervalHours.value?.let { hours ->
            val last = events.lastOfTypeOnce(EventType.TIE_CHANGE)
            if (last != null && now - last > hours * HOUR_MS) {
                notify(ctx, ID_TIE, "Tie change due",
                    "Last change was ${(now - last) / HOUR_MS}h ago (interval: ${hours}h).")
            }
        }
        settings.goBagCheckIntervalDays.value?.let { days ->
            val last = settings.lastGoBagResetAt.value
            if (last != null && now - last > days * DAY_MS) {
                notify(ctx, ID_GOBAG, "Go-bag check due",
                    "Last check was ${daysAgo(now - last)} ago (interval: $days days).")
            }
        }
        return Result.success()
    }

    private fun daysAgo(delta: Long): String = "${delta / DAY_MS} day${if (delta / DAY_MS == 1L) "" else "s"}"

    private fun notify(ctx: Context, id: Int, title: String, text: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Care reminders", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(com.trachtrack.app.R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(id, notification)
        } catch (_: SecurityException) {
            // Notifications permission revoked between the check and posting; skip quietly.
        }
    }

    companion object {
        private const val CHANNEL_ID = "care_reminders"
        private const val WORK_NAME = "care_reminders"
        private const val ID_TRACH = 1
        private const val ID_TIE = 2
        private const val ID_GOBAG = 3
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 24 * HOUR_MS

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.HOURS).build()
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
