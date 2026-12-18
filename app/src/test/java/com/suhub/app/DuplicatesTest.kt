package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicatesTest {

    private fun task(id: String, url: String = "https://x/v", status: TaskStatus = TaskStatus.QUEUED,
                     mode: Mode = Mode.VIDEO, formatId: String? = "22", direct: Boolean = false) =
        Task(id = id, url = url, mode = mode, formatId = formatId, status = status, direct = direct)

    @Test
    fun findsQueuedRunningAndDoneMatches() {
        listOf(TaskStatus.QUEUED, TaskStatus.RUNNING, TaskStatus.DONE).forEach { status ->
            val existing = listOf(task("a", status = status))
            assertNotNull(Duplicates.find(existing, task("b")))
        }
    }

    @Test
    fun ignoresFailedAndCancelledAndOtherFormats() {
        val failed = listOf(task("a", status = TaskStatus.FAILED))
        assertNull(Duplicates.find(failed, task("b")))
        val cancelled = listOf(task("a", status = TaskStatus.CANCELLED))
        assertNull(Duplicates.find(cancelled, task("b")))
        val otherFormat = listOf(task("a", formatId = "137"))
        assertNull(Duplicates.find(otherFormat, task("b", formatId = "22")))
    }

    @Test
    fun findAnySeesFailedAndCancelledRowsToo() {
        val failed = listOf(task("a", status = TaskStatus.FAILED))
        assertNotNull(Duplicates.findAny(failed, task("b")))
        val cancelled = listOf(task("a", status = TaskStatus.CANCELLED))
        assertNotNull(Duplicates.findAny(cancelled, task("b")))
        assertNull(Duplicates.findAny(listOf(task("a", formatId = "137")), task("b", formatId = "22")))
    }

    @Test
    fun modeAndDirectFlagArePartOfTheKey() {
        val existing = listOf(task("a", mode = Mode.AUDIO))
        assertNull(Duplicates.find(existing, task("b", mode = Mode.VIDEO)))
        val direct = listOf(task("a", direct = true))
        assertNull(Duplicates.find(direct, task("b", direct = false)))
    }

    @Test
    fun filterNewDropsExistingAndRepeatedCandidates() {
        val existing = listOf(task("a", url = "https://x/one", status = TaskStatus.DONE))
        val incoming = listOf(
            task("b", url = "https://x/one"),
            task("c", url = "https://x/two"),
            task("d", url = "https://x/two")
        )
        val fresh = Duplicates.filterNew(existing, incoming)
        assertEquals(listOf("c"), fresh.map { it.id })
    }

    @Test
    fun messagesMatchTheStateOfTheExistingTask() {
        assertEquals("Already downloaded", Duplicates.message(task("a", status = TaskStatus.DONE)))
        assertEquals("Already downloading", Duplicates.message(task("a", status = TaskStatus.RUNNING)))
        assertEquals("Already in downloads", Duplicates.message(task("a", status = TaskStatus.QUEUED)))
        assertTrue(Duplicates.isBlocked(TaskStatus.DONE))
    }
}
