package com.suhub.app

import com.suhub.app.browser.MediaDetect
import com.suhub.app.browser.MediaVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsEngineTest {

    private val masterWithPreview = """
        #EXTM3U
        #EXT-X-VERSION:6
        #EXT-X-IMAGE-STREAM-INF:BANDWIDTH=60000,RESOLUTION=320x180,CODECS="image/webp",URI="preview/storyboard.m3u8"
        #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=120000,CODECS="avc1.4d401e",URI="preview/iframe.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="aud"
        360p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="aud"
        720p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=90000,RESOLUTION=320x180,CODECS="image/webp"
        preview/thumb.m3u8
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio/en.m3u8"
    """.trimIndent()

    @Test
    fun masterManifestRefusesWebpStoryboardAndListsRealVariants() {
        val info = MediaDetect.parseHls(masterWithPreview, "https://cdn.test/movie/master.m3u8")
        val videos = info.variants.filter { !it.audioOnly }
        val audios = info.variants.filter { it.audioOnly }
        assertEquals(2, videos.size)
        assertEquals(1, audios.size)
        assertEquals(3, info.variants.size)
        assertEquals(720, videos[0].height)
        assertEquals(2400, videos[0].bandwidthKbps)
        assertEquals("https://cdn.test/movie/720p/index.m3u8", videos[0].url)
        assertEquals("HLS", videos[0].format)
        assertEquals("bv*[height<=720]+ba/b[height<=720]", videos[0].selector)
        assertEquals("aud", videos[0].group)
        assertEquals(360, videos[1].height)
        assertTrue(audios[0].audioOnly)
        assertEquals("https://cdn.test/movie/audio/en.m3u8", audios[0].url)
        assertTrue(info.variants.none { it.url.contains("preview") || it.url.contains("webp") || it.url.contains("iframe") })
        assertTrue(info.skipped.any { it.contains("image/webp") })
        assertTrue(info.skipped.any { it.contains("storyboard") })
        assertEquals("", info.refusal)
    }

    @Test
    fun imageOnlyManifestReportsNoVideoVariant() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=50000,RESOLUTION=320x180,CODECS="image/webp"
            preview/storyboard.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=40000,RESOLUTION=160x90,CODECS="image/jpeg"
            preview/thumb.jpg
        """.trimIndent()
        val info = MediaDetect.parseHls(text, "https://cdn.test/movie/master.m3u8")
        assertTrue(info.variants.isEmpty())
        assertTrue(info.refusal.startsWith(FormatSelect.NO_VARIANT))
        assertTrue(info.skipped.size >= 2)
        assertTrue(info.skipped.any { it.contains("webp") })
    }

    @Test
    fun imageRenditionDetection() {
        assertTrue(HlsEngine.isImageRendition("https://cdn.test/preview.webp", ""))
        assertTrue(HlsEngine.isImageRendition("https://cdn.test/x.m3u8", "image/webp"))
        assertTrue(HlsEngine.isImageRendition("https://cdn.test/x.m3u8", "vp9", "Storyboard"))
        assertFalse(HlsEngine.isImageRendition("https://cdn.test/720p/index.m3u8", "avc1.4d401f,mp4a.40.2"))
        assertEquals("image/webp", HlsEngine.imageName("image/webp", "https://cdn.test/x.m3u8"))
        assertEquals("image/jpg", HlsEngine.imageName("", "https://cdn.test/thumb.jpg"))
    }

    @Test
    fun parsesMediaPlaylistWithMapAndRelativeSegments() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-TARGETDURATION:6
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-MEDIA-SEQUENCE:5
            #EXTINF:4.0,
            seg0.m4s
            #EXTINF:6.0,
            seg1.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val list = HlsEngine.parseMediaPlaylist(text, "https://cdn.test/v/720/index.m3u8")
        assertEquals("", list.refusal)
        assertEquals(2, list.segments.size)
        assertEquals("https://cdn.test/v/720/seg0.m4s", list.segments[0].uri)
        assertEquals("https://cdn.test/v/720/seg1.m4s", list.segments[1].uri)
        assertEquals(5L, list.segments[0].sequence)
        assertEquals(6L, list.segments[1].sequence)
        assertEquals(10L, list.durationSec)
        assertEquals("https://cdn.test/v/720/init.mp4", list.initUri)
        assertFalse(list.live)
    }

    @Test
    fun detectsLiveAndByteRangeSegments() {
        val live = """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            #EXT-X-BYTERANGE:1000@0
            #EXTINF:4,
            all.ts
            #EXT-X-BYTERANGE:1000
            #EXTINF:4,
            all.ts
        """.trimIndent()
        val list = HlsEngine.parseMediaPlaylist(live, "https://cdn.test/live/index.m3u8")
        assertEquals("", list.refusal)
        assertEquals(2, list.segments.size)
        assertEquals("bytes=0-999", list.segments[0].byteRange)
        assertEquals("bytes=1000-1999", list.segments[1].byteRange)
        assertEquals(1000L, list.segments[1].byteRangeOffset)
        assertTrue(list.live)
    }

    @Test
    fun refusesEncryptedDrmMasterAndJunk() {
        val aes = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
            #EXTINF:4,
            seg.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val aesList = HlsEngine.parseMediaPlaylist(aes, "https://cdn.test/v/index.m3u8")
        assertEquals("", aesList.refusal)
        assertTrue(aesList.encrypted)
        assertTrue(aesList.segments.isNotEmpty())
        assertEquals("https://cdn.test/v/key.bin", aesList.segments[0].keyUri)

        val drm = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://key",KEYFORMAT="com.apple.streamingkeydelivery"
            #EXTINF:4,
            seg.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        assertEquals(HlsEngine.REFUSE_DRM, HlsEngine.parseMediaPlaylist(drm, "https://cdn.test/v/index.m3u8").refusal)

        val ivText = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x00000000000000000000000000000001
            #EXTINF:4,
            seg.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val ivList = HlsEngine.parseMediaPlaylist(ivText, "https://cdn.test/v/index.m3u8")
        assertEquals("", ivList.refusal)
        assertEquals("0x00000000000000000000000000000001", ivList.segments[0].keyIv)
        val master = HlsEngine.parseMediaPlaylist(masterWithPreview, "https://cdn.test/master.m3u8")
        assertTrue(master.refusal.contains("Master playlist"))

        val html = HlsEngine.parseMediaPlaylist("<html>sign in</html>", "https://cdn.test/index.m3u8")
        assertEquals(MediaDetect.REFUSE_NOT_STREAM, html.refusal)

        val empty = HlsEngine.parseMediaPlaylist("#EXTM3U\n#EXT-X-ENDLIST\n", "https://cdn.test/index.m3u8")
        assertEquals(HlsEngine.REFUSE_EMPTY, empty.refusal)
    }

    @Test
    fun bestVideoPicksRealVariantAndSkipsRefused() {
        val info = MediaDetect.parseHls(masterWithPreview, "https://cdn.test/movie/master.m3u8")
        val best = HlsEngine.bestVideo(info.variants)
        assertNotNull(best)
        assertEquals(720, best!!.height)
        val refused = info.variants.map {
            if (it.height == 720) it.copy(refusal = MediaDetect.REFUSE_AUTH) else it
        }
        val next = HlsEngine.bestVideo(refused)
        assertNotNull(next)
        assertEquals(360, next!!.height)
        assertNull(HlsEngine.bestVideo(listOf(MediaVariant(id = "x", label = "pv", url = "https://cdn.test/p.webp", codecs = "image/webp"))))
    }
}
