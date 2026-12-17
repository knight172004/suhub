package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDetectTest {

    @Test
    fun classifiesKindsAndManifests() {
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/a.mp4"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/live.m3u8"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/live.mpd"))
        assertEquals(ResourceKind.AUDIO, MediaDetect.kindFor("https://cdn.test/song.mp3"))
        assertEquals(ResourceKind.IMAGE, MediaDetect.kindFor("https://cdn.test/pic.webp"))
        assertEquals(ResourceKind.OTHER, MediaDetect.kindFor("https://cdn.test/pack.zip"))
        assertEquals(ResourceKind.AUDIO, MediaDetect.kindFor("https://cdn.test/blob", "audio/mpeg"))
        assertEquals(ResourceKind.VIDEO, MediaDetect.kindFor("https://cdn.test/stream", "application/vnd.apple.mpegurl"))
        assertNull(MediaDetect.kindFor("https://cdn.test/page.html"))
        assertTrue(MediaDetect.isManifest("https://cdn.test/x.m3u8?t=1"))
        assertTrue(MediaDetect.isManifest("https://cdn.test/x.mpd"))
        assertFalse(MediaDetect.isManifest("https://cdn.test/x.mp4"))
    }

    @Test
    fun filtersAdsAndTrackers() {
        assertTrue(MediaDetect.isAdOrTracker("https://doubleclick.net/x.png"))
        assertTrue(MediaDetect.isAdOrTracker("https://stats.example.com/analytics?id=1"))
        assertTrue(MediaDetect.isAdOrTracker("https://x.test/pixel.gif"))
        assertTrue(MediaDetect.isAdOrTracker("https://ads.example.com/a", blockedHosts = setOf("ads.example.com")))
        assertFalse(MediaDetect.isAdOrTracker("https://cdn.test/movie.mp4"))
        assertFalse(MediaDetect.isAdOrTracker("https://cdn.test/live.m3u8"))
        assertFalse(MediaDetect.isAdOrTracker("https://cdn.test/image.jpg"))
        assertFalse(MediaDetect.isAdOrTracker("https://cdn.test/ads/movie.mp4"))
    }

    @Test
    fun parsesHlsMasterWithSeparateAudioTracks() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio/en.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Arabic",LANGUAGE="ar",URI="audio/ar.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="aud"
            720/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2",AUDIO="aud"
            https://cdn.other/1080.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.42c01e,mp4a.40.2"
            low.m3u8
        """.trimIndent()
        val info = MediaDetect.parseHls(text, "https://cdn.test/video/master.m3u8")
        assertEquals(5, info.variants.size)
        assertEquals("", info.drm)
        assertEquals(0L, info.durationSec)
        val top = info.variants[0]
        assertEquals(1080, top.height)
        assertEquals(6000, top.bandwidthKbps)
        assertEquals("https://cdn.other/1080.m3u8", top.url)
        assertTrue(top.codecs.contains("avc1"))
        assertFalse(top.audioOnly)
        assertEquals("bv*[height<=1080]+ba/b[height<=1080]", top.selector)
        val second = info.variants[1]
        assertEquals(720, second.height)
        assertEquals(2500, second.bandwidthKbps)
        assertEquals("https://cdn.test/video/720/index.m3u8", second.url)
        assertEquals("bv*[height<=720]+ba/b[height<=720]", second.selector)
        val low = info.variants[2]
        assertEquals(0, low.height)
        assertEquals("https://cdn.test/video/low.m3u8", low.url)
        assertEquals("", low.selector)
        val audioEn = info.variants[3]
        assertTrue(audioEn.audioOnly)
        assertEquals("https://cdn.test/video/audio/en.m3u8", audioEn.url)
        assertTrue(audioEn.label.contains("English"))
        assertTrue(audioEn.label.contains("default"))
        val audioAr = info.variants[4]
        assertTrue(audioAr.audioOnly)
        assertEquals("https://cdn.test/video/audio/ar.m3u8", audioAr.url)
        assertTrue(audioAr.label.contains("Arabic"))
    }

    @Test
    fun parsesHlsMediaPlaylistDuration() {
        val text = """
            #EXTM3U
            #EXT-X-TARGETDURATION:10
            #EXTINF:10,
            seg1.ts
            #EXTINF:10,
            seg2.ts
            #EXTINF:4,
            seg3.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val info = MediaDetect.parseHls(text, "https://cdn.test/live/index.m3u8")
        assertEquals(24L, info.durationSec)
        assertTrue(info.variants.isEmpty())
        assertEquals("", info.refusal)
        assertEquals(30L, MediaDetect.hlsDuration("#EXTINF:10.0,\n#EXTINF:20.0,\n"))
    }

    @Test
    fun parsesDashVideoAndAudioWithDuration() {
        val text = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" mediaPresentationDuration="PT1H2M3.5S" type="static">
             <Period>
              <AdaptationSet id="1" contentType="video" mimeType="video/mp4">
               <Representation id="v1" bandwidth="1500000" width="1280" height="720" codecs="avc1.4d401f" mimeType="video/mp4"/>
               <Representation id="v2" bandwidth="4000000" width="1920" height="1080" codecs="hev1.1.6" mimeType="video/mp4"/>
              </AdaptationSet>
              <AdaptationSet id="2" contentType="audio" mimeType="audio/mp4">
               <Representation id="a1" bandwidth="128000" codecs="mp4a.40.2" mimeType="audio/mp4"/>
              </AdaptationSet>
             </Period>
            </MPD>
        """.trimIndent()
        val info = MediaDetect.parseDash(text, "https://cdn.test/v/manifest.mpd")
        assertEquals(3723L, info.durationSec)
        assertEquals(3, info.variants.size)
        val top = info.variants[0]
        assertEquals(1080, top.height)
        assertEquals(4000, top.bandwidthKbps)
        assertEquals("hev1.1.6", top.codecs)
        assertFalse(top.audioOnly)
        assertEquals("https://cdn.test/v/manifest.mpd", top.url)
        assertEquals("bv*[height<=1080]+ba/b[height<=1080]", top.selector)
        assertEquals(720, info.variants[1].height)
        val audio = info.variants[2]
        assertTrue(audio.audioOnly)
        assertEquals(128, audio.bandwidthKbps)
        assertEquals("ba/b", audio.selector)
        assertTrue(audio.label.contains("Audio"))
        assertEquals("", info.drm)
    }

    @Test
    fun classifiesRefusals() {
        val drm = MediaDetect.refusalFor("https://cdn.test/x.m3u8", "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://k\"")
        assertEquals(MediaDetect.REFUSE_DRM, drm)
        val fairplay = MediaDetect.refusalFor("https://cdn.test/x.m3u8", "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,KEYFORMAT=\"com.apple.streamingkeydelivery\"")
        assertEquals(MediaDetect.REFUSE_DRM, fairplay)
        val widevine = MediaDetect.refusalFor("https://cdn.test/x.mpd", "<ContentProtection value=\"Widevine\"/>")
        assertEquals(MediaDetect.REFUSE_DRM, widevine)
        val aes = MediaDetect.refusalFor("https://cdn.test/x.m3u8", "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"")
        assertEquals("", aes)
        assertEquals("", MediaDetect.refusalFor("https://cdn.test/x.mp4", "", 401))
        assertEquals("", MediaDetect.refusalFor("https://cdn.test/x.mp4", "", 403))
        assertEquals("", MediaDetect.refusalFor("https://cdn.test/x.mp4", "", 404))
        assertEquals("", MediaDetect.refusalFor("https://cdn.test/x.mp4", "", 410))
        assertEquals("", MediaDetect.refusalFor("https://cdn.test/master.m3u8", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nv.m3u8", 403))
        assertEquals(MediaDetect.REFUSE_UNSUPPORTED, MediaDetect.refusalFor("blob:https://site.test/123"))
        assertEquals(MediaDetect.REFUSE_UNSUPPORTED, MediaDetect.refusalFor("rtsp://host/live"))
        assertEquals(MediaDetect.REFUSE_UNSUPPORTED, MediaDetect.refusalFor("https://cdn.test/live.isml"))
        assertEquals("", MediaDetect.refusalFor("https://cdn.test/x.mp4"))
    }

    @Test
    fun statusLabelsAreSpecific() {
        assertEquals("Downloadable", MediaDetect.statusLabel("", ""))
        assertEquals("Login required", MediaDetect.statusLabel(MediaDetect.REFUSE_AUTH, ""))
        assertEquals("Session expired", MediaDetect.statusLabel(MediaDetect.REFUSE_EXPIRED, ""))
        assertEquals("Unavailable manifest", MediaDetect.statusLabel(MediaDetect.REFUSE_MANIFEST, ""))
        assertEquals("Unavailable manifest", MediaDetect.statusLabel(MediaDetect.REFUSE_NOT_STREAM, ""))
        assertEquals("Unsupported stream", MediaDetect.statusLabel(MediaDetect.REFUSE_UNSUPPORTED, ""))
        assertEquals("DRM protected", MediaDetect.statusLabel(MediaDetect.REFUSE_DRM, ""))
        assertEquals("DRM protected", MediaDetect.statusLabel("", MediaDetect.REFUSE_DRM))
    }

    @Test
    fun refusesPageInsteadOfStream() {
        val hls = MediaDetect.parseHls("<html><body>Sign in</body></html>", "https://cdn.test/x.m3u8")
        assertEquals(MediaDetect.REFUSE_NOT_STREAM, hls.refusal)
        val dash = MediaDetect.parseDash("<!DOCTYPE html><html></html>", "https://cdn.test/x.mpd")
        assertEquals(MediaDetect.REFUSE_NOT_STREAM, dash.refusal)
        val junk = MediaDetect.parseHls("not a playlist", "https://cdn.test/x.m3u8")
        assertEquals(MediaDetect.REFUSE_UNSUPPORTED, junk.refusal)
    }

    @Test
    fun extractsResourcesFromHtmlAndScripts() {
        val html = """
            <video src="/media/clip.mp4" poster="/img/p.jpg"><source src="https://cdn.test/hi.webm"></video>
            <audio src="song.mp3"></audio>
            <img src="/img/logo.png">
            <script>var u = "https://cdn.test/stream/master.m3u8?token=abc"; var p = '/dash/out.mpd';</script>
        """.trimIndent()
        val found = MediaDetect.resourcesFromPage("https://site.test/page/1", html)
        val urls = found.map { it.url }.toSet()
        assertTrue(urls.contains("https://site.test/media/clip.mp4"))
        assertTrue(urls.contains("https://site.test/img/p.jpg"))
        assertTrue(urls.contains("https://cdn.test/hi.webm"))
        assertTrue(urls.contains("https://site.test/page/song.mp3"))
        assertTrue(urls.contains("https://site.test/img/logo.png"))
        assertTrue(urls.contains("https://cdn.test/stream/master.m3u8?token=abc"))
        assertTrue(urls.contains("https://site.test/dash/out.mpd"))
        val hls = found.first { it.url.contains("master.m3u8") }
        assertEquals(ResourceOrigin.HLS, hls.origin)
        assertEquals(ResourceKind.VIDEO, hls.kind)
        val dash = found.first { it.url.endsWith("out.mpd") }
        assertEquals(ResourceOrigin.DASH, dash.origin)
        val img = found.first { it.url.endsWith("logo.png") }
        assertEquals(ResourceKind.IMAGE, img.kind)
    }

    @Test
    fun groupsRelatedVideoAudioAndSubtitleNames() {
        val a = MediaDetect.groupKey("https://cdn.test/video/My_Clip_1080p.mp4?x=1")
        val b = MediaDetect.groupKey("https://cdn.test/video/My_Clip_720p.mp4")
        val c = MediaDetect.groupKey("https://cdn.test/audio/My_Clip_audio.m4a")
        val d = MediaDetect.groupKey("https://cdn.test/subs/My_Clip_en.vtt")
        assertEquals("my clip", a)
        assertEquals(a, b)
        assertEquals(a, c)
        assertEquals(a, d)
        assertEquals("https://site.test/c.mp4", MediaDetect.resolveUrl("https://site.test/a/b.html", "../c.mp4"))
        assertEquals("https://cdn.test/x.mp4", MediaDetect.resolveUrl("https://cdn.test/a/b.html", "//cdn.test/x.mp4"))
        assertNull(MediaDetect.resolveUrl("https://cdn.test/a.html", "blob:https://cdn.test/1"))
    }

    @Test
    fun buildsSelectorsAndDurations() {
        assertEquals("bv*+ba/b", MediaDetect.selectorForHeight(0))
        assertEquals("bv*[height<=720]+ba/b[height<=720]", MediaDetect.selectorForHeight(720))
        assertEquals(3723L, MediaDetect.isoDuration("PT1H2M3.5S"))
        assertEquals(30L, MediaDetect.isoDuration("PT30S"))
        assertEquals(90000L, MediaDetect.isoDuration("P1DT1H"))
        assertEquals(0L, MediaDetect.isoDuration(""))
    }
}
