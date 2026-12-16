package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileDuplicatesTest {

    private fun entry(uri: String, name: String, size: Long, location: String = "") =
        FileEntry(uri = uri, name = name, sizeBytes = size, location = location)

    @Test
    fun sameNameAndSizeIsDuplicate() {
        val existing = listOf(entry("content://one", "clip.mp4", 2048L))
        assertNotNull(FileDuplicates.findDuplicate(entry("content://two", "clip.mp4", 2048L), existing))
        assertTrue(FileDuplicates.matches("clip.mp4", 2048L, "clip.mp4", 2048L))
    }

    @Test
    fun differentSizeOrNameIsNotDuplicate() {
        val existing = listOf(entry("content://one", "clip.mp4", 2048L))
        assertNull(FileDuplicates.findDuplicate(entry("content://two", "clip.mp4", 2049L), existing))
        assertNull(FileDuplicates.findDuplicate(entry("content://two", "other.mp4", 2048L), existing))
        assertFalse(FileDuplicates.matches("a.mp4", 10L, "a.mp4", 11L))
    }

    @Test
    fun namesIgnoreCaseAndOuterSpaces() {
        val existing = listOf(entry("content://one", "Clip.MP4", 100L))
        assertNotNull(FileDuplicates.findDuplicate(entry("content://two", "  clip.mp4 ", 100L), existing))
        assertTrue(FileDuplicates.matches("SONG.MP3", 50L, "song.mp3", 50L))
    }

    @Test
    fun theSameFileIsNeverItsOwnDuplicate() {
        val same = entry("content://one", "clip.mp4", 2048L)
        assertNull(FileDuplicates.findDuplicate(same, listOf(same)))
        assertEquals("", FileDuplicates.duplicateName("clip.mp4", 2048L, "content://one", listOf(same)))
    }

    @Test
    fun duplicateNameReturnsTheExistingFileName() {
        val existing = listOf(
            entry("content://one", "holiday.mp4", 500L),
            entry("content://two", "song.mp3", 900L)
        )
        assertEquals(
            "song.mp3",
            FileDuplicates.duplicateName("song.mp3", 900L, "content://three", existing)
        )
        assertEquals(
            "",
            FileDuplicates.duplicateName("new.mp4", 900L, "content://three", existing)
        )
    }

    @Test
    fun groupsOnlySetsOfTwoOrMoreSortedByName() {
        val entries = listOf(
            entry("u1", "b.mp4", 100L, "Movies/Suhub"),
            entry("u2", "a.mp4", 200L, "Movies/Suhub"),
            entry("u3", "a.mp4", 200L, "Download/Suhub"),
            entry("u4", "a.mp4", 300L, "Download/Suhub"),
            entry("u5", "b.mp4", 100L, "Music/Suhub")
        )
        val groups = FileDuplicates.groups(entries)
        assertEquals(2, groups.size)
        assertEquals("a.mp4", groups[0].name)
        assertEquals(200L, groups[0].sizeBytes)
        assertEquals(listOf("u2", "u3"), groups[0].entries.map { it.uri })
        assertEquals("b.mp4", groups[1].name)
        assertEquals(listOf("u1", "u5"), groups[1].entries.map { it.uri })
        assertEquals(listOf("Movies/Suhub", "Music/Suhub"), groups[1].entries.map { it.location })
    }

    @Test
    fun groupsIgnoreEntriesWithoutUriOrName() {
        val entries = listOf(
            entry("", "a.mp4", 10L),
            entry("u1", "", 10L),
            entry("u2", "a.mp4", 10L)
        )
        assertTrue(FileDuplicates.groups(entries).isEmpty())
    }
}
