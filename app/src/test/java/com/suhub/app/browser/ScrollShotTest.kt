package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollShotTest {

    @Test
    fun offsetsCoverThePageByViewportSteps() {
        assertEquals(listOf(0, 1000, 2000), ScrollShot.offsets(2500, 1000))
        assertEquals(listOf(0), ScrollShot.offsets(800, 1000))
        assertEquals(emptyList<Int>(), ScrollShot.offsets(0, 1000))
    }

    @Test
    fun heightIsCapped() {
        assertEquals(ScrollShot.MAX_HEIGHT, ScrollShot.totalHeight(50000))
        assertEquals(4200, ScrollShot.totalHeight(4200))
        assertEquals(0, ScrollShot.totalHeight(-5))
    }

    @Test
    fun rowsForStopsAtTheEnd() {
        assertEquals(1000, ScrollShot.rowsFor(0, 1000, 2500))
        assertEquals(500, ScrollShot.rowsFor(2000, 1000, 2500))
        assertEquals(0, ScrollShot.rowsFor(3000, 1000, 2500))
    }
}
