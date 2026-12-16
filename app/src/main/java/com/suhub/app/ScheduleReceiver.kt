package com.suhub.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Fires at the set time: starts the queue when it has waiting tasks, then arms the next day. */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ScheduleAlarm.arm(app)
            ScheduleAlarm.ACTION_START -> onScheduledStart(app)
        }
    }

    private fun onScheduledStart(app: Context) {
        Queue.init(app)
        if (!Prefs.scheduleEnabled(app)) return
        val waiting = Queue.snapshot().tasks.any { it.status == TaskStatus.QUEUED }
        if (waiting) {
            if (Queue.isPaused()) Queue.setPaused(false)
            try {
                DownloadService.start(app)
            } catch (_: Throwable) {
                nudge(app)
            }
        }
        ScheduleAlarm.arm(app)
    }

    /** When the system refuses a background start, leave a notice instead of failing silently. */
    private fun nudge(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(CHANNEL, "Scheduled downloads", NotificationManager.IMPORTANCE_DEFAULT)
                    )
                }
            }
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle("Scheduled downloads are waiting")
                .setContentText("Open Suhub to start them")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIF_ID, notification)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val CHANNEL = "suhub_schedule"
        private const val NOTIF_ID = 4312
    }
}
