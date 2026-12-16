package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueStateTest {

    private fun task(id: String, mode: Mode = Mode.VIDEO) = Task(id = id, url = "https://x/$id", mode = mode)

    @Test
    fun addAppendsTaskAsQueued() {
        val state = QueueState().add(task("a")).add(task("b"))
        assertEquals(listOf("a", "b"), state.tasks.map { it.id })
        assertTrue(state.tasks.all { it.status == TaskStatus.QUEUED })
        assertEquals(0f, state.tasks[0].progress, 0f)
    }

    @Test
    fun claimNextMarksFirstQueuedRunning() {
        val (next, claimed) = QueueState().add(task("a")).add(task("b")).claimNext()
        assertNotNull(claimed)
        assertEquals("a", claimed!!.id)
        assertEquals(TaskStatus.RUNNING, next.statusOf("a"))
        assertEquals(TaskStatus.QUEUED, next.statusOf("b"))
    }

    @Test
    fun claimNextReturnsNullWhenNothingWaiting() {
        val state = QueueState()
        val (same, claimed) = state.claimNext()
        assertNull(claimed)
        assertEquals(state, same)
    }

    @Test
    fun pausedBlocksNewClaims() {
        val state = QueueState().add(task("a")).setPaused(true)
        val (next, claimed) = state.claimNext()
        assertNull(claimed)
        assertEquals(state, next)
        assertEquals(TaskStatus.QUEUED, next.statusOf("a"))
    }

    @Test
    fun twoLanesCanRunTwoTasks() {
        val started = QueueState().add(task("a")).add(task("b")).add(task("c"))
        val (s1, t1) = started.claimNext()
        val (s2, t2) = s1.claimNext()
        val (s3, t3) = s2.claimNext()
        assertEquals("a", t1?.id)
        assertEquals("b", t2?.id)
        assertEquals("c", t3?.id)
        assertEquals(3, s3.runningCount())
    }

    @Test
    fun cancelMovesQueuedAndRunningButLeavesDone() {
        var state = QueueState().add(task("a")).add(task("b"))
        val (s1, _) = state.claimNext()
        state = s1.cancel("a").update("b") { it.copy(status = TaskStatus.DONE) }.cancel("b")
        assertEquals(TaskStatus.CANCELLED, state.statusOf("a"))
        assertEquals(TaskStatus.DONE, state.statusOf("b"))
    }

    @Test
    fun retryResetsFailedAndCancelledOnly() {
        var state = QueueState().add(task("a")).add(task("b")).add(task("c"))
        state = state.update("a") { it.copy(status = TaskStatus.FAILED, error = "boom", progress = 0.5f) }
            .update("b") { it.copy(status = TaskStatus.CANCELLED, progress = 0.2f) }
            .update("c") { it.copy(status = TaskStatus.DONE, progress = 1f) }
            .retry("a").retry("b").retry("c")
        assertEquals(TaskStatus.QUEUED, state.statusOf("a"))
        assertNull(state.tasks.first { it.id == "a" }.error)
        assertEquals(0f, state.tasks.first { it.id == "a" }.progress, 0f)
        assertEquals(TaskStatus.QUEUED, state.statusOf("b"))
        assertEquals(TaskStatus.DONE, state.statusOf("c"))
    }

    @Test
    fun requeueRunningReturnsCrashedTasksToWaiting() {
        val state = QueueState().add(task("a")).add(task("b"))
        val (running, _) = state.claimNext()
        val fixed = running.requeueRunning()
        assertEquals(TaskStatus.QUEUED, fixed.statusOf("a"))
        assertEquals(TaskStatus.QUEUED, fixed.statusOf("b"))
        assertFalse(fixed.hasActive() && fixed.tasks.any { it.status == TaskStatus.RUNNING })
    }

    @Test
    fun clearFinishedKeepsOnlyActive() {
        val state = QueueState()
            .add(task("a"))
            .add(task("b"))
            .update("a") { it.copy(status = TaskStatus.DONE) }
            .update("b") { it.copy(status = TaskStatus.FAILED) }
            .add(task("c"))
        val cleared = state.clearFinished()
        assertEquals(listOf("c"), cleared.tasks.map { it.id })
    }

    @Test
    fun hasActiveCoversQueuedAndRunning() {
        assertFalse(QueueState().hasActive())
        assertTrue(QueueState().add(task("a")).hasActive())
        val (running, _) = QueueState().add(task("a")).claimNext()
        assertTrue(running.hasActive())
        assertFalse(running.update("a") { it.copy(status = TaskStatus.DONE) }.hasActive())
    }

    @Test
    fun moveUpAndDownReorderWaitingTasks() {
        val state = QueueState().add(task("a")).add(task("b")).add(task("c"))
        val movedUp = state.moveUp("c")
        assertEquals(listOf("a", "c", "b"), movedUp.tasks.map { it.id })
        val movedDown = movedUp.moveDown("a")
        assertEquals(listOf("c", "a", "b"), movedDown.tasks.map { it.id })
    }

    @Test
    fun moveStopsAtTheEdgesAndIgnoresOtherStates() {
        val state = QueueState().add(task("a")).add(task("b"))
        assertEquals(state, state.moveUp("a"))
        assertEquals(state, state.moveDown("b"))
        val done = state.update("a") { it.copy(status = TaskStatus.DONE) }
        assertEquals(done, done.moveUp("a"))
    }

    @Test
    fun moveJumpsOverFinishedRowsBetweenQueuedTasks() {
        val state = QueueState()
            .add(task("a"))
            .add(task("b"))
            .add(task("c"))
            .update("b") { it.copy(status = TaskStatus.DONE) }
        val moved = state.moveUp("c")
        assertEquals(listOf("c", "b", "a"), moved.tasks.map { it.id })
    }
}
