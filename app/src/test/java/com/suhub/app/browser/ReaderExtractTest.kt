package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderExtractTest {

    private val page = """
        <html>
        <head>
          <title>Sample Article</title>
          <style>.x { color: red; }</style>
          <script>var secret = "should not appear";</script>
        </head>
        <body>
          <nav>Menu link one Menu link two</nav>
          <header>Site header</header>
          <article>
            <h1>Sample Article</h1>
            <p>First paragraph with &amp; entity.</p>
            <p>   Second   paragraph   here.  </p>
            <img src="/img/a.png" alt="a">
            <img src="https://cdn.example.org/b.jpg">
            <img src="data:image/png;base64,AAAA">
            <script>alert('noise')</script>
          </article>
          <footer>Footer</footer>
        </body>
        </html>
    """.trimIndent()

    @Test
    fun extractsTitleParagraphsAndDropsChrome() {
        val result = ReaderExtract.extract("Sample Article", page, "https://example.com/news/story")
        assertEquals("Sample Article", result.title)
        assertEquals(2, result.paragraphs.size)
        assertTrue(result.paragraphs[0].contains("First paragraph with & entity."))
        assertEquals("Second paragraph here.", result.paragraphs[1])
        val joined = result.paragraphs.joinToString(" ")
        assertFalse(joined.contains("Menu link"))
        assertFalse(joined.contains("Site header"))
        assertFalse(joined.contains("Footer"))
        assertFalse(joined.contains("should not appear"))
        assertFalse(joined.contains("alert"))
    }

    @Test
    fun extractsAndResolvesImageUrls() {
        val result = ReaderExtract.extract("Sample Article", page, "https://example.com/news/story")
        assertEquals(listOf("https://example.com/img/a.png", "https://cdn.example.org/b.jpg"), result.images)
    }

    @Test
    fun fallsBackToH1WhenTitleIsBlank() {
        val html = "<html><body><h1>Heading Title</h1><p>Body text.</p></body></html>"
        val result = ReaderExtract.extract("", html, "https://example.com/")
        assertEquals("Heading Title", result.title)
        assertEquals(listOf("Body text."), result.paragraphs)
    }

    @Test
    fun fallsBackToPlainTextWhenNoParagraphTags() {
        val html = "<html><body><div>Just some text in a div block.</div></body></html>"
        val result = ReaderExtract.extract("Title", html, "https://example.com/")
        assertEquals(1, result.paragraphs.size)
        assertTrue(result.paragraphs[0].contains("Just some text"))
    }

    @Test
    fun parsePayloadReadsScriptJson() {
        val json = "{\"title\":\"JSON Title\",\"base\":\"https://example.com/a/b\",\"html\":\"<article><p>Hello reader.</p></article>\"}"
        val result = ReaderExtract.parsePayload(json)
        assertEquals("JSON Title", result.title)
        assertEquals(listOf("Hello reader."), result.paragraphs)
    }

    @Test
    fun parsePayloadHandlesBrokenJson() {
        val result = ReaderExtract.parsePayload("not json")
        assertEquals("", result.title)
        assertTrue(result.paragraphs.isEmpty())
        assertTrue(result.images.isEmpty())
    }

    @Test
    fun resolveUrlHandlesSchemeRelativeAndParentRelative() {
        assertEquals("https://cdn.example.com/x.png", ReaderExtract.resolveUrl("https://example.com/a", "//cdn.example.com/x.png"))
        assertEquals("http://cdn.example.com/x.png", ReaderExtract.resolveUrl("http://example.com/a", "//cdn.example.com/x.png"))
        assertEquals("https://example.com/dir/img.png", ReaderExtract.resolveUrl("https://example.com/dir/page", "img.png"))
        assertEquals("", ReaderExtract.resolveUrl("https://example.com/", "data:image/png;base64,AA"))
    }
}
