package com.suhub.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Time math for the daily scheduled queue start, free of Android types so it can be tested. */
object ScheduleTime {
    const val OFF = -1

    fun label(minutes: Int): String {
        if (minutes < 0) return "Off"
        val clean = ((minutes % 1440) + 1440) % 1440
        return String.format(Locale.US, "%02d:%02d", clean / 60, clean % 60)
    }

    /** The small line on the Downloads screen, empty when the schedule is off. */
    fun line(minutes: Int): String = if (minutes < 0) "" else "Scheduled for " + label(minutes)

    fun minutesUntil(nowMinutes: Int, targetMinutes: Int): Int {
        val now = ((nowMinutes % 1440) + 1440) % 1440
        val target = ((targetMinutes % 1440) + 1440) % 1440
        val diff = target - now
        return if (diff > 0) diff else diff + 1440
    }

    /** The next moment the clock reads [targetMinutes], strictly after [nowMillis]. */
    fun nextTrigger(nowMillis: Long, targetMinutes: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val target = ((targetMinutes % 1440) + 1440) % 1440
        val next = Calendar.getInstance(zone)
        next.timeInMillis = nowMillis
        next.set(Calendar.HOUR_OF_DAY, target / 60)
        next.set(Calendar.MINUTE, target % 60)
        next.set(Calendar.SECOND, 0)
        next.set(Calendar.MILLISECOND, 0)
        if (next.timeInMillis <= nowMillis) {
            next.add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis
    }
}

/** Arms one daily alarm for the set time and cancels it when the schedule is off. */
object ScheduleAlarm {
    const val ACTION_START = "com.suhub.app.action.SCHEDULED_START"
    private const val REQUEST = 4311

    fun arm(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pending = pendingIntent(app)
        if (!Prefs.scheduleEnabled(app)) {
            try {
                manager.cancel(pending)
            } catch (_: Throwable) {
            }
            return
        }
        val at = ScheduleTime.nextTrigger(System.currentTimeMillis(), Prefs.scheduleMinutes(app))
        try {
            if (canExact(app)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        } catch (_: Throwable) {
            try {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } catch (_: Throwable) {
            }
        }
    }

    /** Exact alarms need no special allowance before Android 12, and are granted by default on 12 and 13. */
    fun canExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return false
        return try {
            manager.canScheduleExactAlarms()
        } catch (_: Throwable) {
            false
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ScheduleReceiver::class.java).setAction(ACTION_START)
        return PendingIntent.getBroadcast(
            context,
            REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
