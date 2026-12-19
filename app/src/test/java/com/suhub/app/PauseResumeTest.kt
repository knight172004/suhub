package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PauseResumeTest {

    private fun task(id: String, status: TaskStatus = TaskStatus.QUEUED) =
        Task(id = id, url = "https://x/$id", mode = Mode.VIDEO, status = status)

    @Test
    fun pauseKeepsProgressAndClearsSpeed() {
        val running = QueueState(tasks = listOf(
            task("a", TaskStatus.RUNNING).copy(progress = 0.4f, speed = "1 MB/s", eta = 30, speedSamples = listOf(10L, 20L))
        ))
        val paused = running.pause("a")
        val task = paused.tasks.first()
        assertEquals(TaskStatus.PAUSED, task.status)
        assertEquals(0.4f, task.progress, 0f)
        assertEquals("", task.speed)
        assertEquals(-1L, task.eta)
        assertEquals(listOf(10L, 20L), task.speedSamples)
    }

    @Test
    fun pauseWorksOnQueuedAndIgnoresFinishedRows() {
        val state = QueueState(tasks = listOf(
            task("q"),
            task("d", TaskStatus.DONE),
            task("f", TaskStatus.FAILED)
        ))
        val after = state.pause("q").pause("d").pause("f")
        assertEquals(TaskStatus.PAUSED, after.statusOf("q"))
        assertEquals(TaskStatus.DONE, after.statusOf("d"))
        assertEquals(TaskStatus.FAILED, after.statusOf("f"))
    }

    @Test
    fun resumeReturnsPausedTaskToTheWaitingLane() {
        val paused = QueueState(tasks = listOf(
            task("a", TaskStatus.PAUSED).copy(progress = 0.6f, error = "old")
        ))
        val resumed = paused.resume("a")
        assertEquals(TaskStatus.QUEUED, resumed.statusOf("a"))
        assertEquals(0.6f, resumed.tasks.first().progress, 0f)
        assertNull(resumed.tasks.first().error)
        // Claiming picks it up again.
        val (next, claimed) = resumed.claimNext()
        assertEquals("a", claimed?.id)
        assertEquals(TaskStatus.RUNNING, next.statusOf("a"))
    }

    @Test
    fun resumeLeavesOtherStatesAlone() {
        val state = QueueState(tasks = listOf(task("r", TaskStatus.RUNNING), task("d", TaskStatus.DONE)))
        val after = state.resume("r").resume("d")
        assertEquals(TaskStatus.RUNNING, after.statusOf("r"))
        assertEquals(TaskStatus.DONE, after.statusOf("d"))
    }

    @Test
    fun pausedTaskIsNeverClaimedNorRequeuedOnRestart() {
        val paused = QueueState(tasks = listOf(task("a", TaskStatus.PAUSED), task("b", TaskStatus.RUNNING)))
        val (next, claimed) = paused.claimNext()
        assertNull(claimed)
        assertTrue(next.tasks.first { it.id == "a" }.status == TaskStatus.PAUSED)
        val restarted = paused.requeueRunning()
        assertEquals(TaskStatus.PAUSED, restarted.statusOf("a"))
        assertEquals(TaskStatus.QUEUED, restarted.statusOf("b"))
    }

    @Test
    fun pausedSurvivesCodecRoundTrip() {
        val state = QueueState(tasks = listOf(task("a", TaskStatus.PAUSED).copy(progress = 0.55f)))
        val restored = QueueCodec.decode(QueueCodec.encode(state))
        assertEquals(TaskStatus.PAUSED, restored.statusOf("a"))
        assertEquals(0.55f, restored.tasks.first().progress, 0f)
    }

    @Test
    fun cancelWorksOnPausedTask() {
        val paused = QueueState(tasks = listOf(task("a", TaskStatus.PAUSED)))
        assertEquals(TaskStatus.CANCELLED, paused.cancel("a").statusOf("a"))
    }

    @Test
    fun clearFinishedAndHasActiveKeepPaused() {
        val state = QueueState(tasks = listOf(
            task("a", TaskStatus.PAUSED),
            task("b", TaskStatus.DONE),
            task("c", TaskStatus.CANCELLED)
        ))
        assertTrue(state.hasActive())
        val cleared = state.clearFinished()
        assertEquals(listOf("a"), cleared.tasks.map { it.id })
    }

    @Test
    fun pausedTaskCountsAsDuplicateAndLinkExportKeepsIt() {
        assertTrue(Duplicates.isBlocked(TaskStatus.PAUSED))
        val state = QueueState(tasks = listOf(task("a", TaskStatus.PAUSED)))
        assertTrue(LinkImport.export(state).contains("https://x/a"))
        val found = Duplicates.find(state.tasks, Task(id = "b", url = "https://x/a", mode = Mode.VIDEO))
        assertEquals("a", found?.id)
    }

    @Test
    fun hlsCheckpointReadsClampsAndWrites() {
        val dir = java.nio.file.Files.createTempDirectory("hls-checkpoint").toFile()
        try {
            val file = File(dir, "suhub-video.ts.done")
            assertEquals(0, HlsCheckpoint.read(file, 10))
            HlsCheckpoint.write(file, 4)
            assertEquals(4, HlsCheckpoint.read(file, 10))
            assertEquals(3, HlsCheckpoint.read(file, 3))
            file.writeText("garbage")
            assertEquals(0, HlsCheckpoint.read(file, 10))
            file.writeText("-5")
            assertEquals(0, HlsCheckpoint.read(file, 10))
            assertEquals(0, HlsCheckpoint.read(file, 0))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun pausedQueueDoesNotBreakBootDecisions() {
        assertFalse(BootDecision.resumeOnStart(listOf(TaskStatus.PAUSED), paused = false))
        assertEquals(0, BootDecision.unfinished(listOf(TaskStatus.PAUSED)))
    }
}
