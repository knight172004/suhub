package com.suhub.app

import com.suhub.app.browser.MediaDetect
import com.suhub.app.browser.MediaVariant
import com.suhub.app.browser.ResourceKind
import com.suhub.app.browser.SiteEngines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPlanTest {

    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio/en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="aud"
        360p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="aud"
        720p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=90000,RESOLUTION=320x180,CODECS="image/webp"
        preview/thumb.m3u8
    """.trimIndent()

    private fun youtubeVariants(): List<MediaVariant> {
        val formats = "\"adaptiveFormats\":[" +
            "{\"itag\":137,\"mimeType\":\"video/mp4; codecs=\\\"avc1.640028\\\"\",\"width\":1920,\"height\":1080,\"bitrate\":2500000,\"contentLength\":12345678,\"qualityLabel\":\"1080p\",\"url\":\"https://rr1---sn.googlevideo.com/videoplayback?itag=137\"}," +
            "{\"itag\":251,\"mimeType\":\"audio/webm; codecs=\\\"opus\\\"\",\"bitrate\":160000,\"url\":\"https://rr1---sn.googlevideo.com/videoplayback?itag=251\"}," +
            "{\"itag\":140,\"mimeType\":\"audio/mp4; codecs=\\\"mp4a.40.2\\\"\",\"bitrate\":128000,\"url\":\"https://rr1---sn.googlevideo.com/videoplayback?itag=140\"}" +
            "],\"formats\":[" +
            "{\"itag\":18,\"mimeType\":\"video/mp4; codecs=\\\"avc1.42001E, mp4a.40.2\\\"\",\"width\":640,\"height\":360,\"bitrate\":600000,\"url\":\"https://rr1---sn.googlevideo.com/videoplayback?itag=18\"}" +
            "]"
        val html = "<html><script>var ytInitialPlayerResponse = {\"streamingData\":{$formats}};</script></html>"
        return SiteEngines.parseYouTube(html, "https://www.youtube.com/watch?v=abc")
    }

    @Test
    fun routeCodecRoundTrip() {
        assertTrue(RouteCodec.isHls(RouteCodec.hls()))
        assertTrue(RouteCodec.isHls(RouteCodec.hls("https://cdn.test/a.m3u8")))
        assertEquals("https://cdn.test/a.m3u8", RouteCodec.audioUrl(RouteCodec.hls("https://cdn.test/a.m3u8")))
        assertTrue(RouteCodec.isPair(RouteCodec.pair("https://cdn.test/a.m4a")))
        assertEquals("https://cdn.test/a.m4a", RouteCodec.audioUrl(RouteCodec.pair("https://cdn.test/a.m4a")))
        assertTrue(RouteCodec.isDash(RouteCodec.dash(1080)))
        assertEquals(1080, RouteCodec.dashHeight(RouteCodec.dash(1080)))
        assertTrue(RouteCodec.isDirect(RouteCodec.DIRECT))
        assertTrue(RouteCodec.isYtdlp(RouteCodec.ytdlp("137+140")))
        assertEquals("137+140", RouteCodec.ytdlpFormat(RouteCodec.ytdlp("137+140")))
        assertFalse(RouteCodec.isHls("137+140"))
        assertEquals("suhub", RouteCodec.engineOf(RouteCodec.hls()))
        assertEquals("ytdlp", RouteCodec.engineOf(null))
        assertEquals(RouteCodec.Route.HLS, RouteCodec.route(RouteCodec.hls()))
        assertEquals(RouteCodec.Route.PAIR, RouteCodec.route(RouteCodec.pair("https://cdn.test/a.m4a")))
        assertEquals(RouteCodec.Route.DASH, RouteCodec.route(RouteCodec.dash(720)))
        assertEquals(RouteCodec.Route.DIRECT, RouteCodec.route(RouteCodec.DIRECT))
        assertEquals(RouteCodec.Route.YTDLP, RouteCodec.route("137+140"))
        assertEquals(RouteCodec.Route.YTDLP, RouteCodec.route(null))
    }

    @Test
    fun legacyAutoNeverRoutesToYtdlp() {
        val legacyHls = "suhub-auto|" + RouteCodec.hls("https://cdn.test/a.m3u8")
        assertEquals(RouteCodec.Route.HLS, RouteCodec.route(legacyHls))
        assertEquals("https://cdn.test/a.m3u8", RouteCodec.audioUrl(RouteCodec.normalized(legacyHls)))
        assertNull(RouteCodec.ytdlpFormat(legacyHls))
        val legacyDash = "suhub-auto|" + RouteCodec.dash(720)
        assertEquals(RouteCodec.Route.DASH, RouteCodec.route(legacyDash))
        val legacyYtdlp = "suhub-auto|" + RouteCodec.ytdlp("137+140")
        assertEquals(RouteCodec.Route.UNSUPPORTED, RouteCodec.route(legacyYtdlp))
        assertNull(RouteCodec.ytdlpFormat(legacyYtdlp))
        assertEquals(RouteCodec.Route.UNSUPPORTED, RouteCodec.route("suhub-auto"))
        assertEquals("suhub", RouteCodec.engineOf(legacyYtdlp))
    }

    @Test
    fun chosenHlsVideoVariantUsesSuhubEngineWithSeparateAudio() {
        val info = MediaDetect.parseHls(master, "https://cdn.stream-cdn.topcineema.com/movie/master.m3u8")
        val video = info.variants.first { !it.audioOnly && it.height == 720 }
        val audio = info.variants.first { it.audioOnly }
        val plan = DownloadPlanner.plan(
            pageUrl = "https://topcineema.com/watch/1",
            mediaUrl = "https://cdn.stream-cdn.topcineema.com/movie/master.m3u8",
            chosen = video,
            variants = info.variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "HLS",
            engineId = "topcineema"
        )
        assertEquals(PlanKind.HLS, plan.kind)
        assertTrue(plan.refusal.isBlank())
        assertEquals("https://cdn.stream-cdn.topcineema.com/movie/720p/index.m3u8", plan.url)
        assertEquals("https://cdn.stream-cdn.topcineema.com/movie/audio/en.m3u8", plan.audioUrl)
        assertEquals(RouteCodec.hls(audio.url), plan.formatId)
        assertEquals(RouteCodec.Route.HLS, RouteCodec.route(plan.formatId))
        assertEquals("TopCineema", plan.engineName)
        assertEquals("720p", plan.quality)
        assertTrue(plan.headers.contains(SiteEngines.HEADER_REFERER))
    }

    @Test
    fun browserPlansNeverUseYtdlp() {
        val info = MediaDetect.parseHls(master, "https://cdn.random.test/movie/master.m3u8")
        val video = info.variants.first { !it.audioOnly && it.height == 720 }
        val hls = DownloadPlanner.plan(
            pageUrl = "https://random.test/watch",
            mediaUrl = "https://cdn.random.test/movie/master.m3u8",
            chosen = video,
            variants = info.variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "HLS"
        )
        assertEquals(PlanKind.HLS, hls.kind)
        assertEquals(RouteCodec.Route.HLS, RouteCodec.route(hls.formatId))
        val direct = DownloadPlanner.plan(
            pageUrl = "https://random.test/watch",
            mediaUrl = "https://cdn.random.test/clip.mp4",
            chosen = null,
            variants = emptyList(),
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "MP4"
        )
        assertEquals(PlanKind.DIRECT, direct.kind)
        assertEquals(RouteCodec.Route.DIRECT, RouteCodec.route(direct.formatId))
        val variants = youtubeVariants()
        val audioThread = variants.first { it.selector == "140" }
        val audio = DownloadPlanner.plan(
            pageUrl = "https://www.youtube.com/watch?v=abc",
            mediaUrl = audioThread.url,
            chosen = audioThread,
            variants = variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "M4A",
            engineId = "youtube"
        )
        assertEquals(PlanKind.DIRECT, audio.kind)
        assertEquals(RouteCodec.Route.DIRECT, RouteCodec.route(audio.formatId))
        assertTrue(RouteCodec.route(hls.formatId) != RouteCodec.Route.YTDLP)
        assertTrue(RouteCodec.route(direct.formatId) != RouteCodec.Route.YTDLP)
    }

    @Test
    fun chosenHlsAudioVariantAndGenericHlsEngine() {
        val info = MediaDetect.parseHls(master, "https://cdn.random.test/movie/master.m3u8")
        val audio = info.variants.first { it.audioOnly }
        val plan = DownloadPlanner.plan(
            pageUrl = "https://random.test/watch",
            mediaUrl = "https://cdn.random.test/movie/master.m3u8",
            chosen = audio,
            variants = info.variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "HLS"
        )
        assertEquals(PlanKind.HLS, plan.kind)
        assertEquals("https://cdn.random.test/movie/audio/en.m3u8", plan.url)
        assertEquals(RouteCodec.hls(), plan.formatId)
        assertEquals("", plan.audioUrl)
        assertEquals("HLS engine", plan.engineName)
        val plain = DownloadPlanner.plan(
            pageUrl = "https://random.test/watch",
            mediaUrl = "https://cdn.random.test/live/index.m3u8",
            chosen = null,
            variants = emptyList(),
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "HLS"
        )
        assertEquals(PlanKind.HLS, plain.kind)
        assertEquals(RouteCodec.hls(), plain.formatId)
        assertEquals("HLS engine", plain.engineName)
    }

    @Test
    fun refusedVariantIsNotDownloadableAndKeepsItsReason() {
        val preview = MediaVariant(
            id = "p",
            label = "Preview",
            url = "https://cdn.test/preview.webp",
            codecs = "image/webp"
        )
        assertFalse(DownloadPlanner.variantAvailable(preview))
        assertEquals("Downloadable", DownloadPlanner.variantStatus(preview.copy(url = "https://cdn.test/720.m3u8", codecs = "avc1")))
        val blocked = preview.copy(refusal = "DRM protected: Suhub identifies it and never bypasses it.")
        assertEquals(blocked.refusal, DownloadPlanner.variantStatus(blocked))
        val plan = DownloadPlanner.plan(
            pageUrl = "https://site.test/watch",
            mediaUrl = "https://cdn.test/master.m3u8",
            chosen = blocked,
            variants = listOf(blocked),
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "HLS"
        )
        assertTrue(plan.refusal.isNotBlank())
        assertEquals(PlanKind.UNSUPPORTED, plan.kind)
        val listing = DownloadPlanner.downloadableVariants(
            listOf(blocked, preview, preview.copy(id = "ok", url = "https://cdn.test/720.m3u8", codecs = "avc1"))
        )
        assertEquals(1, listing.size)
        assertEquals("ok", listing[0].id)
    }

    @Test
    fun youtubeVariantsUseSuhubEngineWithPairOrDirect() {
        val variants = youtubeVariants()
        val video = variants.first { it.selector == "137" }
        val audio = variants.first { it.selector == "140" }
        val progressive = variants.first { it.selector == "18" }
        val pair = DownloadPlanner.plan(
            pageUrl = "https://www.youtube.com/watch?v=abc",
            mediaUrl = video.url,
            chosen = video,
            variants = variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "MP4",
            engineId = "youtube"
        )
        assertEquals(PlanKind.PAIR, pair.kind)
        assertEquals(video.url, pair.url)
        assertEquals("https://rr1---sn.googlevideo.com/videoplayback?itag=251", pair.audioUrl)
        assertEquals(RouteCodec.pair(pair.audioUrl), pair.formatId)
        assertEquals("YouTube", pair.engineName)
        val single = DownloadPlanner.plan(
            pageUrl = "https://www.youtube.com/watch?v=abc",
            mediaUrl = progressive.url,
            chosen = progressive,
            variants = variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "MP4",
            engineId = "youtube"
        )
        assertEquals(PlanKind.DIRECT, single.kind)
        assertEquals(RouteCodec.DIRECT, single.formatId)
        val audioOnly = DownloadPlanner.plan(
            pageUrl = "https://www.youtube.com/watch?v=abc",
            mediaUrl = audio.url,
            chosen = audio,
            variants = variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "M4A",
            engineId = "youtube"
        )
        assertEquals(PlanKind.DIRECT, audioOnly.kind)
        val facts = DownloadPlanner.variantFacts(video)
        assertTrue(facts.contains("YouTube"))
        assertTrue(facts.contains("Video"))
        assertTrue(facts.contains("1080p"))
        assertTrue(facts.contains("2500 kbps"))
        assertTrue(facts.contains("MP4"))
        assertTrue(facts.contains("avc1.640028"))
        assertTrue(facts.contains("MB"))
        assertTrue(DownloadPlanner.variantFacts(audio).contains("Audio"))
    }

    @Test
    fun browserYoutubeWithoutDirectUrlIsRefusedByTheSuhubEngine() {
        val cipher = "{\"itag\":137,\"mimeType\":\"video/mp4; codecs=\\\"avc1.640028\\\"\",\"width\":1920,\"height\":1080,\"bitrate\":2500000,\"qualityLabel\":\"1080p\",\"signatureCipher\":\"s=xyz&url=https%3A%2F%2Frr1.test%2Fvideoplayback\"}"
        val formats = "\"adaptiveFormats\":[$cipher]"
        val html = "<html><script>var ytInitialPlayerResponse = {\"streamingData\":{$formats}};</script></html>"
        val variants = SiteEngines.parseYouTube(html, "https://www.youtube.com/watch?v=abc")
        val only = variants.first()
        assertEquals("https://www.youtube.com/watch?v=abc", only.url)
        val plan = DownloadPlanner.plan(
            pageUrl = "https://www.youtube.com/watch?v=abc",
            mediaUrl = only.url,
            chosen = only,
            variants = variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "MP4",
            engineId = "youtube"
        )
        assertTrue(plan.refusal.isNotBlank())
        assertEquals(PlanKind.UNSUPPORTED, plan.kind)
        assertTrue(plan.refusal.contains("Suhub engine"))
        assertNull(RouteCodec.ytdlpFormat(plan.formatId))
    }

    @Test
    fun tiktokVariantDownloadsDirectlyThroughTheSuhubEngine() {
        val html = "<html><script>window['__UNIVERSAL_DATA_FOR_REHYDRATION__'] = {\"__DEFAULT_SCOPE__\":{\"webapp.video-detail\":{\"itemInfo\":{\"itemStruct\":{\"video\":{\"width\":1080,\"height\":1920,\"bitrateInfo\":[" +
            "{\"Bitrate\":900000,\"PlayAddr\":{\"DataSize\":1800000,\"UrlList\":[\"https:\\/\\/v16-webapp.tiktok.com\\/480.mp4\"]}}," +
            "{\"Bitrate\":2200000,\"PlayAddr\":{\"DataSize\":4500000,\"UrlList\":[\"https:\\/\\/v16-webapp.tiktok.com\\/720.mp4\"]}}" +
            "]}}}}}}</script></html>"
        val variants = SiteEngines.parseTikTok(html, "https://www.tiktok.com/@u/video/1")
        val chosen = variants[0]
        val plan = DownloadPlanner.plan(
            pageUrl = "https://www.tiktok.com/@u/video/1",
            mediaUrl = chosen.url,
            chosen = chosen,
            variants = variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "MP4",
            engineId = "tiktok"
        )
        assertEquals(PlanKind.DIRECT, plan.kind)
        assertEquals("https://v16-webapp.tiktok.com/720.mp4", plan.url)
        assertEquals(RouteCodec.DIRECT, plan.formatId)
        assertEquals("TikTok", plan.engineName)
        assertEquals("MP4", plan.format)
        assertTrue(plan.refusal.isBlank())
        assertTrue(DownloadPlanner.variantFacts(chosen).contains("2200 kbps"))
        assertTrue(DownloadPlanner.variantFacts(chosen).contains("4.3 MB"))
    }

    @Test
    fun dashUsesOwnDashEngineAndDirectLinksStayDirect() {
        val dash = """
            <MPD mediaPresentationDuration="PT45S">
             <Period><AdaptationSet contentType="video" mimeType="video/mp4">
              <Representation id="1" bandwidth="4200000" width="1920" height="1080" codecs="hev1.1.6" mimeType="video/mp4"/>
             </AdaptationSet></Period>
            </MPD>
        """.trimIndent()
        val dashInfo = MediaDetect.parseDash(dash, "https://cdn.random.test/v/manifest.mpd")
        val top = dashInfo.variants[0]
        val dashPlan = DownloadPlanner.plan(
            pageUrl = "https://random.test/watch",
            mediaUrl = "https://cdn.random.test/v/manifest.mpd",
            chosen = top,
            variants = dashInfo.variants,
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "DASH"
        )
        assertEquals(PlanKind.DASH, dashPlan.kind)
        assertEquals(RouteCodec.dash(1080), dashPlan.formatId)
        assertEquals("DASH", dashPlan.format)
        val direct = DownloadPlanner.plan(
            pageUrl = "https://random.test/page",
            mediaUrl = "https://cdn.random.test/clip.mp4",
            chosen = null,
            variants = emptyList(),
            resourceKind = ResourceKind.VIDEO,
            resourceFormat = "MP4"
        )
        assertEquals(PlanKind.DIRECT, direct.kind)
        assertEquals("https://cdn.random.test/clip.mp4", direct.url)
        assertEquals(RouteCodec.DIRECT, direct.formatId)
        assertEquals("Direct link", direct.engineName)
    }

    @Test
    fun everyRealVariantIsItsOwnSelectableRow() {
        val info = MediaDetect.parseHls(master, "https://cdn.stream-cdn.topcineema.com/movie/master.m3u8")
        val available = DownloadPlanner.downloadableVariants(info.variants)
        assertEquals(3, available.size)
        assertEquals(2, available.count { !it.audioOnly })
        assertEquals(1, available.count { it.audioOnly })
        val rows = available.map { DownloadPlanner.variantFacts(it) }
        assertTrue(rows[0].contains("720p"))
        assertTrue(rows[1].contains("360p"))
        assertTrue(rows[2].contains("Audio"))
        assertTrue(available.all { DownloadPlanner.variantStatus(it) == "Downloadable" })
        assertEquals(720, DownloadPlanner.bestVariant(info.variants)!!.height)
    }
}
