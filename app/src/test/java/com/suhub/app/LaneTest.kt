package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LaneTest {

    @Test
    fun aTaskBelongsToTheAppLaneUnlessItSaysOtherwise() {
        assertEquals(Lane.APP, Task(id = "a", url = "https://x/1", mode = Mode.VIDEO).lane)
        assertEquals(Lane.BROWSER, Task(id = "b", url = "https://x/1", mode = Mode.VIDEO, lane = Lane.BROWSER).lane)
    }

    @Test
    fun laneIdsRoundTripAndUnknownValuesFallBackToTheAppLane() {
        assertEquals(Lane.BROWSER, Lane.of("browser"))
        assertEquals(Lane.APP, Lane.of("app"))
        assertEquals(Lane.APP, Lane.of(null))
        assertEquals(Lane.APP, Lane.of(""))
        assertEquals(Lane.APP, Lane.of("junk"))
        assertNotEquals(Lane.APP.id, Lane.BROWSER.id)
    }

    @Test
    fun theTwoDownloadSystemsKeepSeparateRowsAndFlags() {
        val browser = QueueState(
            tasks = listOf(Task(id = "b", url = "https://cdn.test/a.m3u8", mode = Mode.VIDEO, lane = Lane.BROWSER)),
            paused = true
        )
        val app = QueueState(tasks = listOf(Task(id = "a", url = "https://site.test/v", mode = Mode.VIDEO)))
        assertEquals(1, browser.tasks.size)
        assertEquals(1, app.tasks.size)
        assertEquals(listOf("b"), browser.tasks.map { it.id })
        assertEquals(listOf("a"), app.tasks.map { it.id })
        // Pausing one system leaves the other running.
        assertEquals(true, browser.paused)
        assertEquals(false, app.paused)
    }

    @Test
    fun laneSurvivesTheQueueCodec() {
        val state = QueueState(
            tasks = listOf(
                Task(id = "a", url = "https://site.test/v", mode = Mode.VIDEO),
                Task(id = "b", url = "https://cdn.test/a.m3u8", mode = Mode.VIDEO, lane = Lane.BROWSER)
            )
        )
        val restored = QueueCodec.decode(QueueCodec.encode(state))
        assertEquals(Lane.APP, restored.tasks.first { it.id == "a" }.lane)
        assertEquals(Lane.BROWSER, restored.tasks.first { it.id == "b" }.lane)
    }

    @Test
    fun aQueueFileWrittenBeforeLanesReadsAsTheAppLane() {
        val old = """{"paused":false,"tasks":[{"id":"a","url":"https://site.test/v","mode":"VIDEO","title":"t","status":"QUEUED"}]}"""
        val restored = QueueCodec.decode(old)
        assertEquals(1, restored.tasks.size)
        assertEquals(Lane.APP, restored.tasks.first().lane)
    }

    @Test
    fun eachLaneHasItsOwnConcurrency() {
        assertEquals(2, Lane.APP.parallel)
        assertEquals(2, Lane.BROWSER.parallel)
    }
}
