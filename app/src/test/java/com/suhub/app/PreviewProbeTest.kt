package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewProbeTest {

    @Test
    fun singleVideoIsProbedInFullSoFormatsComeBack() {
        val args = PreviewReader.probeArgs("https://www.youtube.com/watch?v=abc123")
        assertTrue(args.contains("-J"))
        assertFalse(args.contains("--flat-playlist"))
        assertTrue(args.contains("--no-playlist"))
        assertFalse(PreviewReader.isPlaylistUrl("https://www.youtube.com/watch?v=abc123"))
        assertFalse(PreviewReader.isPlaylistUrl("https://youtu.be/abc123"))
        assertFalse(PreviewReader.isPlaylistUrl("https://www.youtube.com/watch?v=abc123&list=PL123"))
    }

    @Test
    fun playlistAndChannelLinksStayFlat() {
        assertTrue(PreviewReader.isPlaylistUrl("https://www.youtube.com/playlist?list=PL123"))
        assertTrue(PreviewReader.isPlaylistUrl("https://www.youtube.com/@channel/videos"))
        assertTrue(PreviewReader.probeArgs("https://www.youtube.com/playlist?list=PL123").contains("--flat-playlist"))
        assertFalse(PreviewReader.formatArgs("https://www.youtube.com/watch?v=abc123").contains("--flat-playlist"))
        assertTrue(PreviewReader.formatArgs("https://www.youtube.com/watch?v=abc123").contains("--no-playlist"))
    }

    @Test
    fun engineErrorLineIsShownWithoutTheErrorPrefix() {
        assertEquals(
            "Unsupported URL: https://example.test/x",
            PreviewReader.errorLine("ERROR: Unsupported URL: https://example.test/x")
        )
        assertEquals(
            "Sign in to confirm you are not a bot",
            PreviewReader.errorLine("WARNING: something\r\nERROR: Sign in to confirm you are not a bot\r\nmore")
        )
        assertEquals(
            PreviewReader.errorLine("warnings only"),
            PreviewReader.errorLine("warnings only")
        )
        assertEquals(
            "Could not read the formats from the engine",
            PreviewReader.errorLine("   ")
        )
    }

    @Test
    fun parsedFormatsPopulateBothSheetsFromARealYtdlpShape() {
        val json = """{"title":"Clip","duration":61,"formats":[
            {"format_id":"140","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2","abr":129.5,"filesize":3200000},
            {"format_id":"22","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":720,"tbr":1500,"filesize":25000000},
            {"format_id":"137","ext":"mp4","vcodec":"avc1","acodec":"none","height":1080,"tbr":2500,"filesize":50000000}
        ]}"""
        val preview = PreviewReader.parse("https://www.youtube.com/watch?v=abc123", json)
        assertTrue(preview != null)
        assertTrue(MediaFormats.video(preview!!.formats).isNotEmpty())
        assertEquals(listOf("137", "22"), MediaFormats.video(preview.formats).map { it.id })
        assertTrue(MediaFormats.audio(preview.formats).isNotEmpty())
        assertEquals("140", MediaFormats.bestAudio(preview.formats)?.id)
    }

    @Test
    fun emptyFormatsAreDetectedAsEmptyNotAsVideo() {
        val preview = PreviewReader.parse("https://www.youtube.com/watch?v=abc123", """{"title":"Clip"}""")
        assertTrue(preview != null)
        assertTrue(preview!!.formats.isEmpty())
        assertTrue(MediaFormats.video(preview.formats).isEmpty())
        assertTrue(MediaFormats.audio(preview.formats).isEmpty())
    }

    @Test
    fun entriesFallbackCarriesFormatsWhenTheRootHasNone() {
        val json = """{"entries":[{"title":"Clip","formats":[{"format_id":"18","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":360}]}]}"""
        val preview = PreviewReader.parse("https://www.youtube.com/watch?v=abc123", json)
        assertTrue(preview != null)
        assertEquals(listOf("18"), MediaFormats.video(preview!!.formats).map { it.id })
    }
}
