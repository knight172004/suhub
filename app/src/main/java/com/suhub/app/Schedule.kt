package com.suhub.app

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
