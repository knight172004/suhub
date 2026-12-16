package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkImportTest {

    @Test
    fun parseReadsOneLinkPerLine() {
        val raw = "https://a.com/1\nhttps://b.com/2\n"
        assertEquals(listOf("https://a.com/1", "https://b.com/2"), LinkImport.parse(raw))
    }

    @Test
    fun parseSkipsBlankLinesAndComments() {
        val raw = """
            # my links

            https://a.com/1
            # https://ignored.com/x
            https://b.com/2
        """.trimIndent()
        assertEquals(listOf("https://a.com/1", "https://b.com/2"), LinkImport.parse(raw))
    }

    @Test
    fun parseDropsDuplicatesAndKeepsOrder() {
        val raw = "https://a.com/1\nhttps://b.com/2\nhttps://a.com/1"
        assertEquals(listOf("https://a.com/1", "https://b.com/2"), LinkImport.parse(raw))
    }

    @Test
    fun parseFindsLinksInsideASentence() {
        val raw = "watch this https://a.com/watch?v=1 then send it on"
        assertEquals(listOf("https://a.com/watch?v=1"), LinkImport.parse(raw))
    }

    @Test
    fun parseIgnoresLinesWithoutLinks() {
        assertEquals(emptyList<String>(), LinkImport.parse("just some words\nnot a link"))
        assertEquals(emptyList<String>(), LinkImport.parse(""))
        assertEquals(emptyList<String>(), LinkImport.parse(null))
    }

    @Test
    fun exportWritesOnlyActiveQueueLinks() {
        val state = QueueState(
            tasks = listOf(
                Task(id = "a", url = "https://a.com/1", mode = Mode.VIDEO, status = TaskStatus.QUEUED),
                Task(id = "b", url = "https://b.com/2", mode = Mode.VIDEO, status = TaskStatus.DONE),
                Task(id = "c", url = "https://c.com/3", mode = Mode.AUDIO, status = TaskStatus.RUNNING),
                Task(id = "d", url = "https://a.com/1", mode = Mode.VIDEO, status = TaskStatus.QUEUED)
            )
        )
        assertEquals("https://a.com/1\nhttps://c.com/3", LinkImport.export(state))
    }

    @Test
    fun exportAndParseRoundTrip() {
        val state = QueueState(
            tasks = listOf(
                Task(id = "a", url = "https://a.com/1", mode = Mode.VIDEO),
                Task(id = "b", url = "https://b.com/2", mode = Mode.VIDEO)
            )
        )
        val text = LinkImport.export(state)
        assertTrue(text.contains("https://b.com/2"))
        assertEquals(listOf("https://a.com/1", "https://b.com/2"), LinkImport.parse(text))
    }
}
