package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaEngineTest {

    @Test
    fun directVideoAndAudioFiles() {
        val mp4 = MediaDetect.kindFor("https://cdn.test/videos/movie.mp4")
        assertEquals(ResourceKind.VIDEO, mp4)
        assertEquals("MP4", MediaDetect.formatOf("https://cdn.test/videos/movie.mp4"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/videos/clip.webm"))
        assertEquals("WEBM", MediaDetect.formatOf("https://cdn.test/videos/clip.webm"))
        val mp3 = MediaDetect.kindFor("https://cdn.test/audio/song.mp3")
        assertEquals(ResourceKind.AUDIO, mp3)
        assertEquals("MP3", MediaDetect.formatOf("https://cdn.test/audio/song.mp3"))
        assertEquals(ResourceKind.AUDIO, MediaDetect.kindFor("https://cdn.test/audio/voice.m4a"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/live/master.m3u8"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/v/manifest.mpd"))
    }

    @Test
    fun html5VideoAndAudioPages() {
        val html = """
            <video controls src="/media/clip.mp4" poster="/pics/poster.jpg"></video>
            <audio src="/sound/voice.mp3"></audio>
            <video><source src="https://cdn.test/get?id=7" type="video/mp4"></video>
        """.trimIndent()
        val found = MediaDetect.resourcesFromPage("https://site.test/watch", html)
        val clip = found.firstOrNull { it.url == "https://site.test/media/clip.mp4" }
        assertNotNull(clip)
        assertEquals(ResourceKind.VIDEO, clip?.kind)
        val voice = found.firstOrNull { it.url == "https://site.test/sound/voice.mp3" }
        assertNotNull(voice)
        assertEquals(ResourceKind.AUDIO, voice?.kind)
        val typed = found.firstOrNull { it.url == "https://cdn.test/get?id=7" }
        assertNotNull(typed)
        assertEquals(ResourceKind.VIDEO, typed?.kind)
    }

    @Test
    fun hlsAndDashManifestsParse() {
        val hls = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1800000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
            720/index.m3u8
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",URI="audio/en.m3u8"
        """.trimIndent()
        val hlsInfo = MediaDetect.parseHls(hls, "https://cdn.test/master.m3u8")
        assertEquals(1, hlsInfo.variants.count { !it.audioOnly })
        assertEquals(720, hlsInfo.variants.first { !it.audioOnly }.height)
        assertTrue(hlsInfo.variants.any { it.audioOnly })
        val dash = """
            <MPD mediaPresentationDuration="PT45S">
             <Period><AdaptationSet contentType="video" mimeType="video/mp4">
              <Representation id="1" bandwidth="2200000" width="1280" height="720" codecs="avc1.4d401f"/>
             </AdaptationSet></Period>
            </MPD>
        """.trimIndent()
        val dashInfo = MediaDetect.parseDash(dash, "https://cdn.test/manifest.mpd")
        assertEquals(45L, dashInfo.durationSec)
        assertEquals(720, dashInfo.variants[0].height)
    }

    @Test
    fun youtubeMobilePatternFindsAdaptiveStreamsNotThumbnails() {
        val html = """
            <html><head><title>Clip</title></head><body>
            <video src="blob:https://m.youtube.com/abc"></video>
            <img src="https://i.ytimg.com/vi/abc123/hqdefault.jpg" width="480" height="360">
            <script>
            var player = {"adaptiveFormats":[
              {"itag":137,"mimeType":"video/mp4","url":"https://rr1---sn.googlevideo.com/videoplayback?expire=1&itag=137&mime=video%2Fmp4%3B%20codecs%3D%22avc1%22&source=yt&id=abc"},
              {"itag":140,"mimeType":"audio/mp4","url":"https://rr1---sn.googlevideo.com/videoplayback?expire=1&itag=140&mime=audio%2Fmp4%3B%20codecs%3D%22mp4a%22&source=yt&id=abc"}
            ]};
            </script></body></html>
        """.trimIndent()
        val found = MediaDetect.resourcesFromPage("https://m.youtube.com/watch?v=abc123", html)
        val video = found.filter { it.kind == ResourceKind.VIDEO }
        val audio = found.filter { it.kind == ResourceKind.AUDIO }
        assertTrue(video.any { it.url.contains("itag=137") })
        assertTrue(audio.any { it.url.contains("itag=140") })
        assertFalse(video.any { it.url.contains("hqdefault") })
        assertFalse(audio.any { it.url.contains("hqdefault") })
        assertFalse(found.any { it.kind == ResourceKind.VIDEO && it.url.contains("blob:") })
    }

    @Test
    fun imagesAndSvgOnlyPageHasNoVideoOrAudio() {
        val html = """
            <html><body>
            <img src="/pics/photo.jpg" width="1200" height="800">
            <img src="/icons/logo.svg">
            <img src="/favicon.ico">
            <link rel="icon" href="/favicon.ico">
            </body></html>
        """.trimIndent()
        val found = MediaDetect.resourcesFromPage("https://site.test/gallery", html)
        assertTrue(found.none { it.kind == ResourceKind.VIDEO })
        assertTrue(found.none { it.kind == ResourceKind.AUDIO })
        assertNull(MediaDetect.kindFor("https://site.test/icons/logo.svg"))
        assertNull(MediaDetect.kindFor("https://site.test/favicon.ico"))
        assertFalse(MediaDetect.isContentImage("https://site.test/icons/icon.png", 512, 512))
        assertFalse(MediaDetect.isContentImage("https://site.test/favicon.ico", 512, 512))
        assertFalse(MediaDetect.isContentImage("https://site.test/pics/photo.jpg", 64, 64))
        assertTrue(MediaDetect.isContentImage("https://site.test/pics/photo.jpg", 1200, 800))
    }

    @Test
    fun extensionlessMediaVerifiedByMimeAndManifests() {
        assertEquals(ResourceKind.AUDIO, MediaDetect.kindFor("https://cdn.test/play", "audio/mpeg"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/play", "video/webm"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/stream", "application/vnd.apple.mpegurl"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFromQuery("https://cdn.test/videoplayback?itag=137&mime=video%2Fmp4"))
        assertEquals(ResourceKind.AUDIO, MediaDetect.kindFromQuery("https://cdn.test/videoplayback?itag=140&mime=audio%2Fmp4"))
        assertEquals(ResourceKind.AUDIO, MediaDetect.verifiedKind(ResourceKind.VIDEO, "audio/mp4"))
        assertNull(MediaDetect.verifiedKind(ResourceKind.VIDEO, "text/html"))
        assertNull(MediaDetect.verifiedKind(ResourceKind.AUDIO, "application/json"))
        assertNull(MediaDetect.kindFor("https://cdn.test/page.html"))
        assertNull(MediaDetect.kindFor("https://cdn.test/api/list.json"))
    }
}
