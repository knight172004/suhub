package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {

    private fun done(
        id: String,
        name: String,
        size: Long = 100L,
        created: Long = 0L,
        finished: Long = 0L
    ) = Task(
        id = id,
        url = "https://x/$id",
        mode = Mode.VIDEO,
        status = TaskStatus.DONE,
        fileUri = "content://media/$id",
        fileName = name,
        title = name.substringBeforeLast('.'),
        sizeBytes = size,
        createdAt = created,
        finishedAt = finished
    )

    @Test
    fun kindOfClassifiesByExtension() {
        assertEquals(LibraryKind.VIDEO, Library.kindOf("clip.mp4"))
        assertEquals(LibraryKind.VIDEO, Library.kindOf("CLIP.MKV"))
        assertEquals(LibraryKind.AUDIO, Library.kindOf("song.mp3"))
        assertEquals(LibraryKind.AUDIO, Library.kindOf("track.flac"))
        assertNull(Library.kindOf("archive.zip"))
        assertNull(Library.kindOf("readme"))
    }

    @Test
    fun filesKeepsOnlyFinishedMediaWithUri() {
        val tasks = listOf(
            done("1", "a.mp4"),
            done("2", "b.mp3"),
            done("3", "c.zip"),
            Task(
                id = "4",
                url = "https://x/4",
                mode = Mode.VIDEO,
                status = TaskStatus.RUNNING,
                fileUri = "content://media/4",
                fileName = "d.mp4"
            ),
            Task(
                id = "5",
                url = "https://x/5",
                mode = Mode.VIDEO,
                status = TaskStatus.DONE,
                fileName = "e.mp4"
            )
        )
        val files = Library.files(tasks)
        assertEquals(listOf("1", "2"), files.map { it.task.id })
        assertEquals(listOf(LibraryKind.VIDEO, LibraryKind.AUDIO), files.map { it.kind })
    }

    @Test
    fun groupSplitsByKindAndDropsEmptySections() {
        val files = Library.files(listOf(done("1", "a.mp4"), done("2", "b.mp3"), done("3", "c.mp4")))
        val grouped = Library.group(files, "", LibrarySort.NAME)
        assertEquals(setOf(LibraryKind.VIDEO, LibraryKind.AUDIO), grouped.keys)
        assertEquals(listOf("a.mp4", "c.mp4"), grouped[LibraryKind.VIDEO]!!.map { it.task.fileName })
        assertEquals(listOf("b.mp3"), grouped[LibraryKind.AUDIO]!!.map { it.task.fileName })

        val audioOnly = Library.files(listOf(done("2", "b.mp3")))
        val only = Library.group(audioOnly, "", LibrarySort.NEWEST)
        assertEquals(setOf(LibraryKind.AUDIO), only.keys)
    }

    @Test
    fun groupFiltersBySearchText() {
        val files = Library.files(listOf(done("1", "holiday.mp4"), done("2", "song.mp3")))
        val grouped = Library.group(files, "holi", LibrarySort.NAME)
        assertEquals(listOf("holiday.mp4"), grouped[LibraryKind.VIDEO]!!.map { it.task.fileName })
        assertTrue(grouped[LibraryKind.AUDIO] == null)

        val none = Library.group(files, "nothing", LibrarySort.NAME)
        assertTrue(none.isEmpty())
    }

    @Test
    fun sortOrdersNewestOldestLargestAndName() {
        val files = Library.files(
            listOf(
                done("1", "b.mp4", size = 300L, finished = 1000L),
                done("2", "a.mp4", size = 100L, finished = 3000L),
                done("3", "c.mp4", size = 200L, finished = 2000L)
            )
        )
        assertEquals(listOf("2", "3", "1"), Library.sortFiles(files, LibrarySort.NEWEST).map { it.task.id })
        assertEquals(listOf("1", "3", "2"), Library.sortFiles(files, LibrarySort.OLDEST).map { it.task.id })
        assertEquals(listOf("1", "3", "2"), Library.sortFiles(files, LibrarySort.LARGEST).map { it.task.id })
        assertEquals(listOf("2", "1", "3"), Library.sortFiles(files, LibrarySort.NAME).map { it.task.id })
    }

    @Test
    fun sortFallsBackToCreatedAtWhenFinishedAtIsMissing() {
        val files = Library.files(
            listOf(
                done("old", "old.mp4", created = 100L, finished = 0L),
                done("new", "new.mp4", created = 500L, finished = 0L)
            )
        )
        assertEquals(listOf("new", "old"), Library.sortFiles(files, LibrarySort.NEWEST).map { it.task.id })
    }
}
