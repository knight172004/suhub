package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistTest {

    private val playlistJson = """
        {
          "_type": "playlist",
          "title": "My list",
          "entries": [
            {"id":"abc123","url":"abc123","title":"First","duration":65,"filesize":1000,"uploader":"Chan"},
            {"id":"def456","url":"def456","title":"Second","duration":125,"filesize_approx":2000},
            {"id":"ghi789","webpage_url":"https://www.youtube.com/watch?v=ghi789","title":"","duration":0}
          ]
        }
    """.trimIndent()

    @Test
    fun parsesEntriesInOrderWithIndices() {
        val info = PlaylistParse.parse(playlistJson, "https://www.youtube.com/playlist?list=PL1")
        assertNotNull(info)
        info!!
        assertEquals("My list", info.title)
        assertEquals(3, info.count)
        assertEquals(listOf(1, 2, 3), info.entries.map { it.index })
        assertEquals(
            listOf(
                "https://www.youtube.com/watch?v=abc123",
                "https://www.youtube.com/watch?v=def456",
                "https://www.youtube.com/watch?v=ghi789"
            ),
            info.entries.map { it.url }
        )
        assertEquals("First", info.entries[0].title)
        assertEquals("Item 3", info.entries[2].title)
        assertEquals("Chan", info.entries[0].channel)
    }

    @Test
    fun totalsUseWhatEntriesKnow() {
        val info = PlaylistParse.parse(playlistJson, "https://www.youtube.com/playlist?list=PL1")!!
        assertEquals(190L, info.totalDurationSec)
        assertEquals(3000L, info.totalSizeBytes)
        assertEquals(2, info.knownSizeCount)
    }

    @Test
    fun singleVideoIsNeverAPlaylist() {
        val single = """{"_type":"video","id":"abc","title":"One video","formats":[{"format_id":"18"}]}"""
        assertNull(PlaylistParse.parse(single, "https://www.youtube.com/watch?v=abc"))
    }

    @Test
    fun emptyPlaylistIsNull() {
        assertNull(PlaylistParse.parse("""{"_type":"playlist","title":"Empty","entries":[]}"""))
        assertNull(PlaylistParse.parse("not json"))
    }

    @Test
    fun badEntriesAreSkippedButOriginalNumbersStay() {
        val json = """
            {"_type":"playlist","title":"Mixed","entries":[
              {"webpage_url":"https://example.com/1","title":"One","duration":10},
              {"title":"No link"},
              {"url":"https://example.com/3","title":"Three","duration":30}
            ]}
        """.trimIndent()
        val info = PlaylistParse.parse(json, "https://example.com/list")!!
        assertEquals(2, info.count)
        assertEquals(listOf(1, 3), info.entries.map { it.index })
        assertEquals(40L, info.totalDurationSec)
    }
}
