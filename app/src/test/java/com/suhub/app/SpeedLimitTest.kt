package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedLimitTest {

    @Test
    fun unlimitedHasNoYtdlpArgumentAndNoThrottle() {
        assertNull(SpeedLimit.ytdlpArg(0))
        assertEquals(0L, SpeedLimit.bytesPerSec(0))
        assertEquals(0L, SpeedLimit.pauseMs(10_000_000L, 10L, 0L))
        assertEquals("Unlimited", SpeedLimit.label(0))
    }

    @Test
    fun ytdlpArgumentCarriesTheKilobyteSuffix() {
        assertEquals("512K", SpeedLimit.ytdlpArg(512))
        assertEquals("2048K", SpeedLimit.ytdlpArg(2048))
        assertEquals(1024L * 1024L, SpeedLimit.bytesPerSec(1024))
    }

    @Test
    fun labelsReadAsMegabytesWhenTheyAreWhole() {
        assertEquals("512 KB/s", SpeedLimit.label(512))
        assertEquals("1 MB/s", SpeedLimit.label(1024))
        assertEquals("2 MB/s", SpeedLimit.label(2048))
        assertEquals("5 MB/s", SpeedLimit.label(5120))
    }

    @Test
    fun pauseIsZeroWhenUnderTheLimit() {
        val limit = 1024L * 1024L
        assertEquals(0L, SpeedLimit.pauseMs(100_000L, 500L, limit))
    }

    @Test
    fun pauseWaitsForTheRestOfTheChunkBudget() {
        val limit = 1024L * 1024L
        // 1 MiB at 1 MiB/s should take 1000 ms; after 200 ms elapsed we wait 800 ms.
        assertEquals(800L, SpeedLimit.pauseMs(1024L * 1024L, 200L, limit))
    }

    @Test
    fun choicesStartAtUnlimited() {
        assertTrue(SpeedLimit.choices.first() == 0)
        assertTrue(SpeedLimit.choices.size >= 4)
    }
}
