package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinksTest {
    @Test
    fun plainTextExtractsFirstLink() {
        val text = "Watch this video https://www.tiktok.com/@user/video/12345 and more"
        assertEquals("https://www.tiktok.com/@user/video/12345", ShareIntake.extractLink(text))
    }

    @Test
    fun htmlExtractsFirstLink() {
        val html = "<p>Look: <a href=\"https://example.com/watch?v=abc\">open</a></p>"
        assertEquals("https://example.com/watch?v=abc", ShareIntake.extractLink(html))
    }

    @Test
    fun sharedCaptionWithTextBeforeAndAfterLink() {
        val text = "This is wild 😂 http://bit.ly/3xYz. no way"
        assertEquals("http://bit.ly/3xYz", ShareIntake.extractLink(text))
    }

    @Test
    fun queryAndFragmentStayWhole() {
        val link = "https://cdn.example.com/file.mp4?token=abc123&exp=99#t=10"
        assertEquals(link, ShareIntake.extractLink("Download: $link"))
    }

    @Test
    fun trailingPunctuationAndQuotesAreTrimmed() {
        assertEquals("https://example.com/a", ShareIntake.extractLink("(https://example.com/a)"))
        assertEquals("https://example.com/b", ShareIntake.extractLink("\"https://example.com/b\"."))
    }

    @Test
    fun textWithoutLinkIsEmpty() {
        assertEquals("", ShareIntake.extractLink("just some words with no link"))
        assertEquals("", ShareIntake.extractLink(""))
        assertEquals("", ShareIntake.extractLink(null))
    }

    @Test
    fun sharedTextFileQueuesEveryLinkInOrderAndDeduped() {
        val file = """
            https://one.example.com/a
            notes between lines
            https://two.example.com/b?x=1
            https://one.example.com/a
        """.trimIndent()
        assertEquals(
            listOf("https://one.example.com/a", "https://two.example.com/b?x=1"),
            ShareIntake.extractLinks(file)
        )
    }

    @Test
    fun sharedTextFileWithOneLinkReturnsThatLink() {
        assertEquals(
            listOf("https://example.com/only"),
            ShareIntake.extractLinks("only https://example.com/only here")
        )
    }

    @Test
    fun textFileDetectionByMimeOrExtension() {
        assertTrue(ShareIntake.isTextFile("text/plain", null))
        assertTrue(ShareIntake.isTextFile("text/html", "page.html"))
        assertTrue(ShareIntake.isTextFile("application/octet-stream", "links.txt"))
        assertTrue(ShareIntake.isTextFile("", "LIST.TXT"))
        assertTrue(ShareIntake.isTextFile("", "playlist.m3u"))
        assertFalse(ShareIntake.isTextFile("video/mp4", "clip.mp4"))
        assertFalse(ShareIntake.isTextFile("application/pdf", "doc.pdf"))
    }
}
