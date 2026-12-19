package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteEnginesTest {

    @Test
    fun selectsEngineByDomain() {
        assertEquals("youtube", SiteEngines.engineForUrl("https://www.youtube.com/watch?v=abc")?.id)
        assertEquals("youtube", SiteEngines.engineForUrl("https://youtu.be/abc")?.id)
        assertEquals("tiktok", SiteEngines.engineForUrl("https://www.tiktok.com/@u/video/1")?.id)
        assertEquals("instagram", SiteEngines.engineForUrl("https://www.instagram.com/reel/abc/")?.id)
        assertEquals("x", SiteEngines.engineForUrl("https://x.com/u/status/1")?.id)
        assertEquals("x", SiteEngines.engineForUrl("https://twitter.com/u/status/1")?.id)
        assertEquals("facebook", SiteEngines.engineForUrl("https://www.facebook.com/watch/?v=1")?.id)
        assertEquals("topcineema", SiteEngines.engineForUrl("https://topcineema.com/movie/1")?.id)
        assertEquals("topcineema", SiteEngines.engineForUrl("https://cdn.stream-cdn.topcineema.com/x/master.m3u8")?.id)
        assertEquals("shahid4u", SiteEngines.engineForUrl("https://shahid4u.cam/series/1")?.id)
        assertEquals("vidtube", SiteEngines.engineForUrl("https://www.vidtube.app/watch/1")?.id)
        assertEquals("vidtube", SiteEngines.engineForUrl("https://down.vidt.example/abc")?.id)
    }

    @Test
    fun defaultEnginesAndGenericFallback() {
        assertEquals("hls", SiteEngines.engineForUrl("https://cdn.random.test/movie/master.m3u8")?.id)
        assertEquals("dash", SiteEngines.engineForUrl("https://cdn.random.test/movie/manifest.mpd")?.id)
        assertEquals("direct", SiteEngines.engineForUrl("https://cdn.random.test/clip.mp4")?.id)
        assertNull(SiteEngines.engineForUrl("https://random.test/page"))
        assertNull(SiteEngines.engineForPage("https://random.test/page"))
        assertEquals("youtube", SiteEngines.engineForPage("https://www.youtube.com/watch?v=abc")?.id)
        assertEquals("topcineema", SiteEngines.engineForPage("https://topcineema.com/watch")?.id)
    }

    @Test
    fun enginesDeclareConfigStreamsAndHeaders() {
        val youtube = SiteEngines.byId("youtube")
        assertNotNull(youtube)
        assertTrue(youtube!!.streamTypes.contains("MP4"))
        assertTrue(youtube.playerConfig.contains("playerResponse"))
        assertTrue(youtube.headers.contains(SiteEngines.HEADER_REFERER))
        assertTrue(youtube.headers.contains(SiteEngines.HEADER_UA))
        assertTrue(youtube.headers.contains(SiteEngines.HEADER_COOKIE))
        for (id in listOf("tiktok", "instagram", "x", "facebook", "topcineema", "shahid4u", "vidtube", "hls")) {
            val engine = SiteEngines.byId(id)
            assertNotNull(id, engine)
            assertTrue(id + " has stream types", engine!!.streamTypes.isNotEmpty())
            assertTrue(id + " has headers", engine.headers.contains(SiteEngines.HEADER_REFERER))
            assertTrue(id + " has config", engine.playerConfig.isNotBlank())
        }
    }

    @Test
    fun parsesYouTubeAdaptiveAndProgressiveFormats() {
        val formats = """
            "adaptiveFormats":[
              {"itag":137,"mimeType":"video/mp4; codecs=\"avc1.640028\"","width":1920,"height":1080,"fps":30,
               "bitrate":2500000,"contentLength":12345678,"qualityLabel":"1080p",
               "url":"https://rr1---sn.googlevideo.com/videoplayback?itag=137"},
              {"itag":251,"mimeType":"audio/webm; codecs=\"opus\"","bitrate":160000,
               "url":"https://rr1---sn.googlevideo.com/videoplayback?itag=251"},
              {"itag":140,"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":128000,
               "url":"https://rr1---sn.googlevideo.com/videoplayback?itag=140"},
              {"itag":999,"mimeType":"application/x-mpegURL","url":"https://i.ytimg.com/storyboard.webp"}
            ],
            "formats":[
              {"itag":18,"mimeType":"video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"","width":640,"height":360,
               "bitrate":600000,"url":"https://rr1---sn.googlevideo.com/videoplayback?itag=18"}
            ]
        """.trimIndent()
        val html = "<html><script>var ytInitialPlayerResponse = {\"streamingData\":{$formats}};</script></html>"
        val variants = SiteEngines.parseYouTube(html, "https://www.youtube.com/watch?v=abc")
        assertEquals(4, variants.size)
        val video = variants.firstOrNull { it.selector == "137" }
        assertNotNull(video)
        assertEquals(1080, video!!.height)
        assertEquals(2500, video.bandwidthKbps)
        assertEquals("avc1.640028", video.codecs)
        assertEquals("MP4", video.format)
        assertEquals(12345678L, video.sizeBytes)
        assertEquals("youtube", video.engineId)
        assertFalse(video.audioOnly)
        val audio = variants.first { it.selector == "140" }
        assertTrue(audio.audioOnly)
        assertEquals("M4A", audio.format)
        val progressive = variants.first { it.selector == "18" }
        assertTrue(progressive.codecs.contains("mp4a"))
        assertTrue(variants.none { it.url.contains("storyboard") || it.format == "HLS" && it.label.contains("storyboard") })
        assertFalse(variants.any { it.codecs.contains("mpegURL") })
    }

    @Test
    fun parsesYouTubeImagePreviewOnlyAsNoVariants() {
        val html = "<html><script>var ytInitialPlayerResponse = {\"streamingData\":{\"adaptiveFormats\":[" +
            "{\"itag\":999,\"mimeType\":\"image/webp\",\"url\":\"https://i.ytimg.com/sb.webp\"}]}};</script></html>"
        val variants = SiteEngines.parseYouTube(html, "https://www.youtube.com/watch?v=abc")
        assertTrue(variants.isEmpty())
    }

    @Test
    fun parsesTikTokBitratesAndPlayAddr() {
        val json = """{"__DEFAULT_SCOPE__":{"webapp.video-detail":{"itemInfo":{"itemStruct":{"video":{
            "width":1080,"height":1920,"playAddr":"https:\/\/v16-webapp.tiktok.com\/play.mp4",
            "bitrateInfo":[
              {"Bitrate":900000,"PlayAddr":{"DataSize":1800000,"UrlList":["https:\/\/v16-webapp.tiktok.com\/480.mp4"]}},
              {"Bitrate":2200000,"PlayAddr":{"DataSize":4500000,"UrlList":["https:\/\/v16-webapp.tiktok.com\/720.mp4"]}}
            ]}}}}}}"""
        val html = "<html><script>window['__UNIVERSAL_DATA_FOR_REHYDRATION__'] = $json;</script></html>"
        val variants = SiteEngines.parseTikTok(html, "https://www.tiktok.com/@u/video/1")
        assertEquals(2, variants.size)
        assertEquals("https://v16-webapp.tiktok.com/720.mp4", variants[0].url)
        assertEquals(2200, variants[0].bandwidthKbps)
        assertEquals(4500000L, variants[0].sizeBytes)
        assertEquals("tiktok", variants[0].engineId)
        assertEquals("MP4", variants[0].format)
        assertEquals("https://v16-webapp.tiktok.com/480.mp4", variants[1].url)
        assertEquals(1920, variants[0].height)
    }

    @Test
    fun parsesTikTokFallbackPlayAddr() {
        val html = "<html><script>{\"playAddr\":\"https:\\/\\/v16.tiktokcdn.com\\/video.mp4\"}</script></html>"
        val variants = SiteEngines.parseTikTok(html, "https://www.tiktok.com/@u/video/1")
        assertEquals(1, variants.size)
        assertEquals("https://v16.tiktokcdn.com/video.mp4", variants[0].url)
        assertTrue(variants[0].label.contains("Original"))
    }

    @Test
    fun parsesInstagramXAndFacebookVariants() {
        val ig = """{"video_versions":[
            {"type":101,"width":720,"height":1280,"url":"https:\/\/scontent.cdninstagram.com\/v\/clip.mp4?x=1"},
            {"type":102,"width":480,"height":854,"url":"https:\/\/scontent.cdninstagram.com\/v\/clip-low.mp4"}
        ]}"""
        val igVariants = SiteEngines.parseInstagram(ig, "https://www.instagram.com/reel/abc/")
        assertEquals(2, igVariants.size)
        assertEquals(1280, igVariants[0].height)
        assertEquals("instagram", igVariants[0].engineId)
        assertEquals("https://scontent.cdninstagram.com/v/clip.mp4?x=1", igVariants[0].url)

        val x = """{"variants":[
            {"bitrate":2176000,"content_type":"video/mp4","url":"https://video.twimg.com/ext_tw_video/1/pu/vid/1280x720/abc.mp4?tag=12"},
            {"bitrate":832000,"content_type":"video/mp4","url":"https://video.twimg.com/ext_tw_video/1/pu/vid/640x360/def.mp4?tag=12"}
        ]}"""
        val xVariants = SiteEngines.parseX(x, "https://x.com/u/status/1")
        assertEquals(2, xVariants.size)
        assertEquals("https://video.twimg.com/ext_tw_video/1/pu/vid/1280x720/abc.mp4?tag=12", xVariants[0].url)
        assertEquals(720, xVariants[0].height)
        assertEquals(2176, xVariants[0].bandwidthKbps)
        assertEquals("x", xVariants[0].engineId)

        val fb = """{"playable_url_hd":"https:\/\/video.xx.fbcdn.net\/v\/hd.mp4?oh=1&oe=2",
            "playable_url":"https:\/\/video.xx.fbcdn.net\/v\/sd.mp4?oh=3"}"""
        val fbVariants = SiteEngines.parseFacebook(fb, "https://www.facebook.com/watch/?v=1")
        assertEquals(2, fbVariants.size)
        assertEquals("https://video.xx.fbcdn.net/v/hd.mp4?oh=1&oe=2", fbVariants[0].url)
        assertTrue(fbVariants[0].label.contains("HD"))
        assertTrue(fbVariants[1].label.contains("SD"))
        assertEquals("facebook", fbVariants[0].engineId)
    }

    @Test
    fun parsesPlayerPageHlsLinksForStreamingSites() {
        val html = """<html><script>var player = {"hls":"https:\/\/cdn.stream-cdn.topcineema.com\/movie\/master.m3u8?token=abc&exp=1",
            "poster":"https:\/\/cdn.topcineema.com\/poster.jpg"};</script></html>"""
        val engine = SiteEngines.engineForPage("https://topcineema.com/watch/1")
        val variants = SiteEngines.discover(engine, "https://topcineema.com/watch/1", html)
        assertEquals(1, variants.size)
        assertEquals("HLS", variants[0].format)
        assertTrue(variants[0].url.startsWith("https://cdn.stream-cdn.topcineema.com/movie/master.m3u8"))
        assertEquals("topcineema", variants[0].engineId)
        assertTrue(variants[0].label.contains("TopCineema"))
    }

    @Test
    fun noSiteEngineMeansNoDiscovery() {
        val html = "<html><script>var hls = 'https://cdn.random.test/x.m3u8';</script></html>"
        assertNull(SiteEngines.engineForPage("https://random.test/watch"))
        assertTrue(SiteEngines.discover(null, "https://random.test/watch", html).isEmpty())
        val player = SiteEngines.discover(SiteEngines.HLS, "https://random.test/watch", html)
        assertEquals(1, player.size)
        assertEquals("hls", player[0].engineId)
    }
}
