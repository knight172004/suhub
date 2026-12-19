package com.suhub.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** After a reboot or an app update: re-arm the scheduled start and pick up unfinished downloads. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> onBoot(app)
        }
    }

    private fun onBoot(app: Context) {
        try {
            Queues.initAll(app)
            ScheduleWork.armCleanup(app)
            ScheduleWork.armAdLists(app)
            val statuses = Queues.tasks().map { it.status }
            // Starting a data-sync foreground service from boot is blocked on Android 15+, and on
            // 12+ needs the battery exemption: without both, leave a notice instead.
            val canStart = Build.VERSION.SDK_INT < 35 &&
                Prefs.reliableBackground(app) &&
                BatteryOpt.ignoring(app)
            val plan = BootDecision.atBoot(statuses, Prefs.scheduleEnabled(app), canStart)
            if (plan.rearmSchedule) ScheduleWork.arm(app)
            if (plan.startNow) {
                if (Queue.isPaused()) Queue.setPaused(false)
                if (BrowserQueue.isPaused()) BrowserQueue.setPaused(false)
                try {
                    DownloadService.start(app)
                } catch (t: Throwable) {
                    ErrorLog.record(app, "boot", t)
                    BootNotices.waiting(app, BootDecision.unfinished(statuses))
                }
            } else if (plan.notifyWaiting) {
                BootNotices.waiting(app, BootDecision.unfinished(statuses))
            }
        } catch (t: Throwable) {
            ErrorLog.record(app, "boot", t)
        }
    }
}

object BootNotices {
    const val CHANNEL = "suhub_schedule"
    const val NOTIF_ID = 4312

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Download notices", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun notification(context: Context, title: String, text: String): Notification {
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
    }

    fun waiting(context: Context, count: Int) {
        try {
            val text = if (count == 1) {
                "1 download is waiting. Open Suhub to resume it."
            } else {
                "$count downloads are waiting. Open Suhub to resume them."
            }
            NotificationManagerCompat.from(context).notify(NOTIF_ID, notification(context, "Unfinished downloads", text))
        } catch (_: Throwable) {
        }
    }
}
