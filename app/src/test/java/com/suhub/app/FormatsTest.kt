package com.suhub.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatsTest {

    private val json = """
        {"formats":[
          {"format_id":"140","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2","abr":129.5,"filesize":3200000},
          {"format_id":"251","ext":"webm","vcodec":"none","acodec":"opus","abr":160,"filesize_approx":4000000},
          {"format_id":"18","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":360,"tbr":500,"filesize":9000000},
          {"format_id":"137","ext":"mp4","vcodec":"avc1","acodec":"none","height":1080,"tbr":2500,"filesize":50000000},
          {"format_id":"22","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":720,"tbr":1500,"filesize":25000000},
          {"format_id":"sb0","ext":"mhtml","vcodec":"none","acodec":"none"},
          {"format_id":"s0","ext":"storyboard","vcodec":"none","acodec":"none"},
          {"format_id":"233","ext":"mp4","vcodec":"none","acodec":"none"}
        ]}
    """.trimIndent()

    @Test
    fun parsesRealFormatsAndSkipsNonMedia() {
        val options = MediaFormats.parse(JSONObject(json))
        assertEquals(5, options.size)
        assertEquals(
            listOf("140", "251", "18", "137", "22"),
            options.map { it.id }
        )
    }

    @Test
    fun videoGroupSortedByResolutionThenAudioThenBitrate() {
        val options = MediaFormats.parse(JSONObject(json))
        val videos = MediaFormats.video(options)
        assertEquals(listOf("137", "22", "18"), videos.map { it.id })
        assertEquals("1080p", videos[0].resolution)
        assertEquals("137+ba/b", videos[0].selector)
        assertEquals("22", videos[1].selector)
        assertEquals("1080p", videos[0].qualityLabel)
        assertEquals(50000000L, videos[0].sizeBytes)
    }

    @Test
    fun audioGroupHoldsOnlyAudioOnlyFormatsSortedByBitrate() {
        val options = MediaFormats.parse(JSONObject(json))
        val audios = MediaFormats.audio(options)
        assertEquals(listOf("251", "140"), audios.map { it.id })
        assertEquals(160, audios[0].bitrateKbps)
        assertEquals("160kbps", audios[0].qualityLabel)
        assertEquals("160kbps · webm", audios[0].label)
        assertEquals(4000000L, audios[0].sizeBytes)
    }

    @Test
    fun bestDefaultsForEachMode() {
        val options = MediaFormats.parse(JSONObject(json))
        assertEquals("137+ba/b", MediaFormats.bestVideo(options)?.selector)
        assertEquals("251", MediaFormats.bestAudio(options)?.id)
        assertEquals("251", MediaFormats.defaultFor(Mode.AUDIO, options)?.id)
        assertEquals("137", MediaFormats.defaultFor(Mode.VIDEO, options)?.id)
    }

    @Test
    fun audioModeFallsBackToVideoWhenNoAudioOnlyExists() {
        val root = JSONObject("""{"formats":[{"format_id":"18","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":360}]}""")
        val options = MediaFormats.parse(root)
        assertEquals("18", MediaFormats.defaultFor(Mode.AUDIO, options)?.id)
        assertNull(MediaFormats.bestAudio(options))
    }

    @Test
    fun readsHeightFromResolutionText() {
        assertEquals(720, MediaFormats.parseHeight("1280x720"))
        assertEquals(480, MediaFormats.parseHeight("480p"))
        assertEquals(0, MediaFormats.parseHeight("audio only"))
    }

    @Test
    fun emptyOrMissingFormatsGiveEmptyList() {
        assertEquals(0, MediaFormats.parse(JSONObject("{}")).size)
        assertNull(MediaFormats.bestVideo(emptyList()))
    }
}
