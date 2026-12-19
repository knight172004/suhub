package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaClassifierTest {

    @Test
    fun classifiesMediaExtensionsWithQueries() {
        assertEquals(MediaKind.MP4, MediaClassifier.classifyUrl("https://cdn.example.com/v/clip.mp4?token=1"))
        assertEquals(MediaKind.WEBM, MediaClassifier.classifyUrl("https://cdn.example.com/clip.WEBM"))
        assertEquals(MediaKind.HLS, MediaClassifier.classifyUrl("https://cdn.example.com/live/index.m3u8"))
        assertEquals(MediaKind.DASH, MediaClassifier.classifyUrl("https://cdn.example.com/manifest.mpd"))
        assertEquals(MediaKind.MP3, MediaClassifier.classifyUrl("https://cdn.example.com/song.mp3"))
        assertEquals(MediaKind.M4A, MediaClassifier.classifyUrl("https://cdn.example.com/song.m4a#t=10"))
        assertNull(MediaClassifier.classifyUrl("https://example.com/page.html"))
        assertNull(MediaClassifier.classifyUrl("https://example.com/"))
    }

    @Test
    fun dropsHlsAndDashSegments() {
        assertNull(MediaClassifier.classifyUrl("https://cdn.example.com/seg-1.ts"))
        assertNull(MediaClassifier.classifyUrl("https://cdn.example.com/chunk.m4s?x=1"))
        assertNull(MediaClassifier.classifyUrl("https://cdn.example.com/video.mp4?bytestart=100&byteend=200"))
        assertNull(MediaClassifier.classifyUrl("https://cdn.example.com/seg-12.mp4"))
        assertTrue(MediaClassifier.isHlsSegment("https://cdn.example.com/seg/chunk_3.ts"))
        assertTrue(MediaClassifier.isMediaRequest("https://cdn.example.com/seg-1.ts"))
        assertFalse(MediaClassifier.isMediaRequest("https://example.com/app.js"))
    }

    @Test
    fun classifiesContentTypes() {
        assertEquals(MediaKind.MP4, MediaClassifier.classifyContentType("video/mp4; charset=utf-8"))
        assertEquals(MediaKind.HLS, MediaClassifier.classifyContentType("application/vnd.apple.mpegurl"))
        assertEquals(MediaKind.DASH, MediaClassifier.classifyContentType("application/dash+xml"))
        assertEquals(MediaKind.MP3, MediaClassifier.classifyContentType("audio/mpeg"))
        assertEquals(MediaKind.M4A, MediaClassifier.classifyContentType("audio/mp4"))
        assertNull(MediaClassifier.classifyContentType("text/html"))
        assertNull(MediaClassifier.classifyContentType(null))
    }

    @Test
    fun dedupesAndCapsFoundMedia() {
        val page = "https://example.com/watch"
        val first = MediaClassifier.itemFor("https://cdn.example.com/a.mp4", page)!!
        val second = MediaClassifier.itemFor("https://cdn.example.com/b.mp3", page)!!
        var list = MediaClassifier.addMedia(emptyList(), first)
        list = MediaClassifier.addMedia(list, first)
        assertEquals(1, list.size)
        list = MediaClassifier.addMedia(list, second)
        assertEquals(2, list.size)
        var capped = emptyList<MediaItem>()
        for (i in 0 until 60) {
            val item = MediaClassifier.itemFor("https://cdn.example.com/v$i.mp4", page)!!
            capped = MediaClassifier.addMedia(capped, item, cap = 5)
        }
        assertEquals(5, capped.size)
    }

    @Test
    fun recognizesDirectFilesAndDispositions() {
        assertTrue(MediaClassifier.isDirectFile("https://example.com/a.mp4", null))
        assertTrue(MediaClassifier.isDirectFile("https://example.com/a.mp3", null))
        assertTrue(MediaClassifier.isDirectFile("https://example.com/a.zip", null))
        assertTrue(MediaClassifier.isDirectFile("https://example.com/a.pdf", null))
        assertTrue(MediaClassifier.isDirectFile("https://example.com/a.apk", null))
        assertTrue(MediaClassifier.isDirectFile("https://example.com/get?id=4", "attachment; filename=\"file.bin\""))
        assertFalse(MediaClassifier.isDirectFile("https://example.com/page.html", null))
        assertFalse(MediaClassifier.isDirectFile("https://cdn.example.com/seg-1.ts", null))
    }

    @Test
    fun collapsesChildPlaylistWhenItsMasterIsAlsoListed() {
        val page = "https://site.test/watch"
        val master = MediaClassifier.itemFor("https://cdn.test/hls/master.m3u8", page)!!
        val child = MediaClassifier.itemFor("https://cdn.test/hls/index-v1-a1.m3u8", page)!!
        val variants = mapOf(
            "https://cdn.test/hls/master.m3u8" to listOf("https://cdn.test/hls/index-v1-a1.m3u8?token=1")
        )
        val visible = MediaClassifier.withoutVariantChildren(listOf(master, child), variants)
        assertEquals(listOf(master), visible)
        val onlyChild = MediaClassifier.withoutVariantChildren(listOf(child), variants)
        assertEquals(listOf(child), onlyChild)
        val unrelated = MediaClassifier.withoutVariantChildren(
            listOf(master, MediaClassifier.itemFor("https://cdn.test/hls/other.m3u8", page)!!),
            variants
        )
        assertEquals(2, unrelated.size)
    }

    @Test
    fun namesComeFromDispositionThenUrl() {
        assertEquals(
            "clip.mp4",
            MediaClassifier.fileName("attachment; filename=\"clip.mp4\"", "https://example.com/x")
        )
        assertEquals(
            "song.mp3",
            MediaClassifier.fileName(null, "https://cdn.example.com/files/song.mp3?x=1")
        )
        assertEquals(
            "my file.mp4",
            MediaClassifier.fileName("attachment; filename*=UTF-8''my%20file.mp4", "https://example.com/x")
        )
    }
}
