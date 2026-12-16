package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PositionsTest {

    @Test
    fun savesAPositionInTheMiddle() {
        assertEquals(45_000L, Resume.positionToSave(45_000L, 120_000L))
        assertEquals(45_000L, Resume.startAt(45_000L, 120_000L))
    }

    @Test
    fun resetsWhenNearTheEnd() {
        assertEquals(0L, Resume.positionToSave(116_000L, 120_000L))
        assertEquals(0L, Resume.startAt(120_000L, 120_000L))
    }

    @Test
    fun startsOverWhenJustOpened() {
        assertEquals(0L, Resume.positionToSave(1_000L, 120_000L))
        assertEquals(0L, Resume.positionToSave(0L, 120_000L))
    }
}
