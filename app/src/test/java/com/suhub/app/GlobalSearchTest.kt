package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalSearchTest {
    private val files = listOf(
        SearchFile("1", "lecture-03.mp4", "Physics lecture 3"),
        SearchFile("2", "notes.txt", "Lecture notes"),
        SearchFile("3", "song.mp3", "Blue Birds")
    )
    private val bookmarks = listOf(
        SearchLink("https://docs.example.com/guide", "Kotlin guide"),
        SearchLink("https://news.example.org/world", "World news")
    )
    private val history = listOf(
        SearchLink("https://search.example.com/?q=blue+whale", "blue whale facts")
    )
    private val tools = listOf(
        SearchTool("hash", "File hash generator", "MD5 and SHA-256 with progress"),
        SearchTool("qr", "QR code scanner", "Scan a QR link into the queue or browser")
    )

    private fun search(query: String, limit: Int = GlobalSearch.LIMIT) =
        GlobalSearch.search(query, files, bookmarks, history, tools, limit)

    @Test
    fun findsDownloadedFileNameAndTitle() {
        val byName = search("lecture-03")
        assertEquals(SearchKind.FILE, byName.first().kind)
        assertEquals("1", byName.first().id)
        val byTitle = search("physics lecture")
        assertTrue(byTitle.any { it.kind == SearchKind.FILE && it.id == "1" })
    }

    @Test
    fun findsBookmarkAndHistory() {
        val marks = search("kotlin guide")
        assertTrue(marks.any { it.kind == SearchKind.BOOKMARK && it.url == "https://docs.example.com/guide" })
        val visits = search("whale")
        assertTrue(visits.any { it.kind == SearchKind.HISTORY && it.url == "https://search.example.com/?q=blue+whale" })
    }

    @Test
    fun findsToolByTitleOrSubtitle() {
        val byTitle = search("hash")
        assertTrue(byTitle.any { it.kind == SearchKind.TOOL && it.id == "hash" })
        val bySubtitle = search("sha-256")
        assertTrue(bySubtitle.any { it.kind == SearchKind.TOOL && it.id == "hash" })
    }

    @Test
    fun multiTermQueryNeedsEveryTerm() {
        val both = search("blue birds")
        assertTrue(both.any { it.id == "3" })
        val missing = search("blue zebra")
        assertTrue(missing.isEmpty())
    }

    @Test
    fun matchingIsCaseInsensitive() {
        assertTrue(search("LECTURE").isNotEmpty())
        assertTrue(search("KOTLIN").isNotEmpty())
    }

    @Test
    fun exactAndWordStartMatchesRankAboveSubstringMatches() {
        // "notes.txt" starts with notes; "notes.txt" exact name + title word match outranks song title substring
        val hits = search("notes")
        assertEquals("2", hits.first().id)
        assertTrue(GlobalSearch.scoreText("notes", "notes") > GlobalSearch.scoreText("notes", "mynotesfile"))
        assertTrue(GlobalSearch.scoreText("lect", "lecture-03.mp4") > GlobalSearch.scoreText("lect", "dialect"))
    }

    @Test
    fun blankQueryReturnsNothing() {
        assertTrue(search("").isEmpty())
        assertTrue(search("   ").isEmpty())
    }

    @Test
    fun limitCapsResults() {
        val capped = GlobalSearch.search(
            query = "file",
            tools = (1..10).map { SearchTool("t$it", "File tool $it", "file helper") },
            limit = 3
        )
        assertEquals(3, capped.size)
    }
}
