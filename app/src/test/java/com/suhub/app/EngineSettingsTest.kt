package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineSettingsTest {
    @Test
    fun channelFallsBackToStable() {
        assertEquals(EngineSettings.STABLE, EngineSettings.channel(null))
        assertEquals(EngineSettings.STABLE, EngineSettings.channel("stable"))
        assertEquals(EngineSettings.NIGHTLY, EngineSettings.channel("nightly"))
        assertEquals(EngineSettings.STABLE, EngineSettings.channel("something else"))
    }

    @Test
    fun intervalFallsBackToWeekly() {
        assertEquals(EngineSettings.AUTO_WEEKLY, EngineSettings.interval(null))
        assertEquals(EngineSettings.AUTO_WEEKLY, EngineSettings.interval(""))
        assertEquals(EngineSettings.AUTO_DAILY, EngineSettings.interval("daily"))
        assertEquals(EngineSettings.AUTO_OFF, EngineSettings.interval("off"))
        assertEquals(EngineSettings.AUTO_MONTHLY, EngineSettings.interval("monthly"))
        assertEquals(EngineSettings.AUTO_WEEKLY, EngineSettings.interval("yearly"))
    }

    @Test
    fun intervalLengthsMatchThePicker() {
        val day = 24L * 60L * 60L * 1000L
        assertEquals(0L, EngineSettings.intervalMs("off"))
        assertEquals(day, EngineSettings.intervalMs("daily"))
        assertEquals(7L * day, EngineSettings.intervalMs("weekly"))
        assertEquals(30L * day, EngineSettings.intervalMs("monthly"))
    }

    @Test
    fun automaticUpdateIsNeverDueWhenOff() {
        assertFalse(EngineSettings.due("off", 0L, 10_000L))
        assertFalse(EngineSettings.due("off", 1L, 999_999_999_999L))
    }

    @Test
    fun firstCheckRunsThenWaitsForTheWholeInterval() {
        val day = 24L * 60L * 60L * 1000L
        assertTrue(EngineSettings.due("daily", 0L, 1_000L))
        assertFalse(EngineSettings.due("daily", 1_000L, 1_000L + day - 1))
        assertTrue(EngineSettings.due("daily", 1_000L, 1_000L + day))
        assertFalse(EngineSettings.due("weekly", 1_000L, 1_000L + day))
        assertTrue(EngineSettings.due("weekly", 1_000L, 1_000L + 7L * day))
        assertFalse(EngineSettings.due("monthly", 1_000L, 1_000L + 7L * day))
        assertTrue(EngineSettings.due("monthly", 1_000L, 1_000L + 30L * day))
    }
}
