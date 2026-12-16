package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ScheduleTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val c = Calendar.getInstance(utc)
        c.set(year, month - 1, day, hour, minute, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    @Test
    fun labelFormatsHoursAndMinutes() {
        assertEquals("00:00", ScheduleTime.label(0))
        assertEquals("02:00", ScheduleTime.label(120))
        assertEquals("23:59", ScheduleTime.label(1439))
        assertEquals("Off", ScheduleTime.label(ScheduleTime.OFF))
    }

    @Test
    fun lineIsEmptyWhenOff() {
        assertEquals("", ScheduleTime.line(-1))
        assertEquals("Scheduled for 02:00", ScheduleTime.line(120))
    }

    @Test
    fun minutesUntilWrapsToTheNextDay() {
        assertEquals(90, ScheduleTime.minutesUntil(30, 120))
        assertEquals(1440, ScheduleTime.minutesUntil(120, 120))
        assertEquals(20, ScheduleTime.minutesUntil(1430, 10))
    }

    @Test
    fun nextTriggerIsTodayWhenStillAhead() {
        val now = at(2026, 12, 16, 1, 0)
        assertEquals(at(2026, 12, 16, 2, 0), ScheduleTime.nextTrigger(now, 120, utc))
    }

    @Test
    fun nextTriggerIsTomorrowWhenPassed() {
        val now = at(2026, 12, 16, 10, 0)
        assertEquals(at(2026, 12, 17, 2, 0), ScheduleTime.nextTrigger(now, 120, utc))
    }

    @Test
    fun nextTriggerIsStrictlyAfterNow() {
        val now = at(2026, 12, 16, 2, 0)
        assertEquals(at(2026, 12, 17, 2, 0), ScheduleTime.nextTrigger(now, 120, utc))
    }
}
