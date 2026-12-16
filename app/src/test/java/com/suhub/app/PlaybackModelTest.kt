package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackModelTest {
    @Test
    fun speedLabelsCoverTheWholeRange() {
        assertEquals("0.25x", PlayerSpeeds.label(0.25f))
        assertEquals("0.5x", PlayerSpeeds.label(0.5f))
        assertEquals("0.75x", PlayerSpeeds.label(0.75f))
        assertEquals("1x", PlayerSpeeds.label(1f))
        assertEquals("1.25x", PlayerSpeeds.label(1.25f))
        assertEquals("1.75x", PlayerSpeeds.label(1.75f))
        assertEquals("2x", PlayerSpeeds.label(2f))
        assertEquals("2.5x", PlayerSpeeds.label(2.5f))
        assertEquals("3x", PlayerSpeeds.label(3f))
        assertEquals("4x", PlayerSpeeds.label(4f))
        assertEquals("0.25x", PlayerSpeeds.label(PlayerSpeeds.values.first()))
        assertEquals("4x", PlayerSpeeds.label(PlayerSpeeds.values.last()))
        assertTrue(PlayerSpeeds.values.contains(1f))
    }

    @Test
    fun abRepeatLoopsOnReachingB() {
        val ab = AbRepeat().withA(5_000L).withB(12_000L)
        assertTrue(ab.active)
        assertNull(ab.loopTarget(6_000L))
        assertNull(ab.loopTarget(11_999L))
        assertEquals(5_000L, ab.loopTarget(12_000L))
        assertEquals(5_000L, ab.loopTarget(20_000L))
    }

    @Test
    fun abRepeatRejectsBadPoints() {
        val onlyA = AbRepeat().withA(4_000L)
        assertFalse(onlyA.active)
        assertNull(onlyA.loopTarget(100_000L))
        val same = AbRepeat().withA(4_000L).withB(4_000L)
        assertFalse(same.active)
        assertNull(same.bMs)
        val tooClose = AbRepeat().withA(4_000L).withB(4_200L)
        assertFalse(tooClose.active)
        val movedA = AbRepeat().withA(2_000L).withB(8_000L).withA(9_000L)
        assertNull(movedA.bMs)
        assertFalse(movedA.active)
    }

    @Test
    fun abRepeatClearRemovesPoints() {
        val cleared = AbRepeat().withA(1_000L).withB(5_000L).clear()
        assertNull(cleared.aMs)
        assertNull(cleared.bMs)
        assertFalse(cleared.active)
    }

    @Test
    fun seekDeltaMapsSwipeWidthToVideoSpan() {
        assertEquals(45_000L, PlayerGesture.seekDelta(500f, 1000f, 600_000L))
        assertEquals(-45_000L, PlayerGesture.seekDelta(-500f, 1000f, 600_000L))
        assertEquals(15_000L, PlayerGesture.seekDelta(500f, 1000f, 30_000L))
        assertEquals(0L, PlayerGesture.seekDelta(0f, 1000f, 30_000L))
        assertEquals(0L, PlayerGesture.seekDelta(100f, 0f, 30_000L))
    }

    @Test
    fun subtitleOffsetLabels() {
        assertEquals("0s", PlayerGesture.offsetLabel(0L))
        assertEquals("+0.5s", PlayerGesture.offsetLabel(500L))
        assertEquals("-1.5s", PlayerGesture.offsetLabel(-1_500L))
        assertEquals("+5s", PlayerGesture.offsetLabel(5_000L))
        assertEquals("-5s", PlayerGesture.offsetLabel(-5_000L))
        assertEquals("-0.1s", PlayerGesture.offsetLabel(-100L))
    }

    @Test
    fun subtitleMimeByExtension() {
        assertEquals("text/vtt", SubtitleFile.mimeFor("movie.EN.vtt"))
        assertEquals("text/vtt", SubtitleFile.mimeFor("captions.webvtt"))
        assertEquals("application/x-subrip", SubtitleFile.mimeFor("movie.srt"))
        assertEquals("application/x-subrip", SubtitleFile.mimeFor("noext"))
    }

    @Test
    fun sleepOptionsMatchTheMenu() {
        assertEquals("Off", SleepOption.OFF.label)
        assertEquals(0, SleepOption.OFF.minutes)
        assertNotNull(SleepOption.values().firstOrNull { it.minutes == 15 })
        assertNotNull(SleepOption.values().firstOrNull { it.minutes == 30 })
        assertNotNull(SleepOption.values().firstOrNull { it.minutes == 60 })
        assertEquals(-1, SleepOption.END.minutes)
    }
}
