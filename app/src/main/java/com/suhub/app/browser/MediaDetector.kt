package com.suhub.app.browser

import android.content.Context
import android.webkit.CookieManager
import com.suhub.app.BrowserQueue
import com.suhub.app.DownloadPlanner
import com.suhub.app.DownloadService
import com.suhub.app.Duplicates
import com.suhub.app.PlanKind
import com.suhub.app.Files
import com.suhub.app.Lane
import com.suhub.app.Mode
import com.suhub.app.Prefs
import com.suhub.app.PreviewReader
import com.suhub.app.Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class DetectedResource(
    val id: String,
    val url: String,
    val pageUrl: String,
    val siteHost: String,
    val title: String,
    val kind: ResourceKind,
    val format: String,
    val resolution: String = "",
    val durationSec: Long = 0L,
    val codec: String = "",
    val bitrateKbps: Int = 0,
    val sizeBytes: Long = 0L,
    val sourceHost: String = "",
    val origin: ResourceOrigin = ResourceOrigin.REQUEST,
    val variants: List<MediaVariant> = emptyList(),
    val groupKey: String = "",
    val referer: String = "",
    val userAgent: String = "",
    val cookie: String = "",
    val cookieHost: String = "",
    val authHeaders: String = "",
    val drm: String = "",
    val refusal: String = "",
    val addedAt: Long = 0L,
    val engineId: String = "",
    val engineName: String = ""
) {
    val downloadable: Boolean get() = refusal.isBlank() && drm.isBlank()
}

data class RequestRecord(
    val url: String,
    val siteHost: String,
    val host: String,
    val kind: String,
    val adTracker: Boolean,
    val time: Long
)

data class QueueOutcome(
    val added: Int = 0,
    val skipped: Int = 0,
    val refused: Int = 0,
    val refusedReason: String = ""
)

/** Per-site media detection store feeding the media panel, network inspection and the one central queue. */
object MediaDetector {
    private const val MAX_RESOURCES = 250
    private const val MAX_REQUESTS_PER_SITE = 300
    private const val MAX_REQUESTS_TOTAL = 1200
    private const val MANIFEST_LIMIT = 400_000
    private const val PROBE_CONNECT_MS = 6_000
    private const val PROBE_READ_MS = 8_000
    private const val MAX_PROBES = 150

    private val _resources = MutableStateFlow<List<DetectedResource>>(emptyList())
    val resources: StateFlow<List<DetectedResource>> = _resources

    private val _requests = MutableStateFlow<List<RequestRecord>>(emptyList())
    val requests: StateFlow<List<RequestRecord>> = _requests

    private val worker = ThreadPoolExecutor(
        2,
        2,
        30L,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(48),
        { r -> Thread(r, "suhub-media-probe").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()
    )
    private val fetched: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val authByUrl = ConcurrentHashMap<String, String>()
    private val probeCount = AtomicInteger(0)

    /** Cookies for a media URL gathered from CookieManager for the exact host, its parents and the page host. */
    private fun cookieJarFor(url: String, pageUrl: String): Pair<String, String> {
        val host = BrowserUrl.hostOf(url)
        if (host.isEmpty()) return "" to ""
        val parts = ArrayList<String>()
        try {
            val cm = CookieManager.getInstance()
            parts.add(cm.getCookie(url).orEmpty())
            for (h in HeaderScope.lookupHosts(host)) {
                if (h == host) continue
                parts.add(cm.getCookie("https://" + h + "/").orEmpty())
            }
            val pageHost = BrowserUrl.hostOf(pageUrl)
            if (pageHost.isNotEmpty() && HeaderScope.hostMatches(pageHost, url)) {
                parts.add(cm.getCookie(pageUrl).orEmpty())
                if (!pageUrl.startsWith("http")) parts.add(cm.getCookie("https://" + pageHost + "/").orEmpty())
            }
        } catch (_: Throwable) {
        }
        val merged = HeaderScope.mergeCookies(parts)
        return if (merged.isBlank()) "" to "" else merged to host
    }

    /** Live cookie header for a download target and its source page, read from CookieManager now. */
    fun liveCookies(url: String, pageUrl: String): Pair<String, String> = cookieJarFor(url, pageUrl)

    private fun enqueue(key: String, block: () -> Unit) {
        if (!fetched.add(key)) return
        try {
            worker.execute(block)
        } catch (_: Throwable) {
            fetched.remove(key)
        }
    }

    fun isEnabled(context: Context, host: String): Boolean =
        Prefs.browserDetect(context) && SitePerms.detect(context, host)

    /** Every request the browser makes: recorded for the network screen, and real media becomes resources. */
    fun authFor(url: String): String = authByUrl[url].orEmpty()

    fun onRequest(
        context: Context,
        url: String,
        accept: String?,
        pageUrl: String,
        pageTitle: String,
        isPrivate: Boolean,
        blockedHosts: Set<String>,
        userAgent: String,
        headers: Map<String, String>? = null
    ) {
        if (!BrowserUrl.isHttp(url)) return
        val app = context.applicationContext
        val site = BrowserUrl.hostOf(pageUrl)
        if (site.isEmpty()) return
        val capturedAuth = if (isPrivate) "" else MediaAuth.capture(headers, url)
        if (capturedAuth.isNotBlank()) {
            if (authByUrl.size > 300) authByUrl.clear()
            authByUrl[url] = capturedAuth
        }
        if (MediaClassifier.isHlsSegment(url)) return
        val host = BrowserUrl.hostOf(url)
        val ad = MediaDetect.isAdOrTracker(url, host, blockedHosts)
        val kind = MediaDetect.kindFor(url)
        recordRequest(site, RequestRecord(url, site, host, kind?.label ?: "Request", ad, System.currentTimeMillis()))
        if (ad) return
        if (!isEnabled(app, site)) return
        if (kind != null && (kind == ResourceKind.VIDEO || kind == ResourceKind.AUDIO)) {
            addResourceStart(app, url, pageUrl, pageTitle, kind, MediaDetect.originFor(url), isPrivate, userAgent, capturedAuth)
        } else if (kind == null && MediaDetect.isLikelyMediaRequest(url, accept)) {
            scheduleVerify(app, url, pageUrl, pageTitle, null, MediaDetect.originFor(url), isPrivate, userAgent, authHeaders = capturedAuth)
        }
    }

    fun onPageUrl(
        context: Context,
        url: String,
        pageUrl: String,
        pageTitle: String,
        userAgent: String,
        isPrivate: Boolean,
        origin: ResourceOrigin = ResourceOrigin.SCRIPT
    ) {
        if (!BrowserUrl.isHttp(url)) return
        val app = context.applicationContext
        val site = BrowserUrl.hostOf(pageUrl)
        if (site.isEmpty() || !isEnabled(app, site)) return
        if (MediaClassifier.isHlsSegment(url)) return
        if (MediaDetect.isAdOrTracker(url)) return
        val kind = MediaDetect.kindFor(url)
        if (kind == null) {
            if (MediaDetect.isLikelyMediaRequest(url, null)) {
                scheduleVerify(app, url, pageUrl, pageTitle, null, origin, isPrivate, userAgent)
            }
            return
        }
        if (kind == ResourceKind.IMAGE) return
        val realOrigin = when {
            MediaDetect.isManifest(url) -> MediaDetect.originFor(url)
            kind == ResourceKind.OTHER -> ResourceOrigin.SCRIPT
            else -> origin
        }
        addResourceStart(app, url, pageUrl, pageTitle, kind, realOrigin, isPrivate, userAgent)
    }

    /**
     * After a page loads on a site with its own engine, read the engine's player config from
     * the page HTML with the page session and list every real variant it exposes. A page no
     * engine matches is left to the browser request detection; the browser never falls back
     * to yt-dlp.
     */
    fun onPageFinished(context: Context, pageUrl: String, pageTitle: String, userAgent: String, isPrivate: Boolean) {
        if (!BrowserUrl.isHttp(pageUrl)) return
        val app = context.applicationContext
        val site = BrowserUrl.hostOf(pageUrl)
        if (site.isEmpty() || !isEnabled(app, site)) return
        val engine = SiteEngines.engineForPage(pageUrl) ?: return
        enqueue("engine:" + pageUrl) {
            try {
                val html = fetchPageHtml(pageUrl, userAgent, isPrivate)
                if (html.isBlank()) return@enqueue
                val variants = SiteEngines.discover(engine, pageUrl, html)
                if (variants.isEmpty()) return@enqueue
                val best = variants.firstOrNull { !it.audioOnly && DownloadPlanner.variantAvailable(it) } ?: variants.first()
                val streamUrl = best.url.takeIf { BrowserUrl.isHttp(it) } ?: pageUrl
                if (MediaDetect.isAdOrTracker(streamUrl)) return@enqueue
                val jar = if (isPrivate) "" to "" else cookieJarFor(streamUrl, pageUrl)
                val hls = best.format.equals("HLS", ignoreCase = true) || MediaDetect.isHls(streamUrl)
                val res = DetectedResource(
                    id = UUID.randomUUID().toString(),
                    url = streamUrl,
                    pageUrl = pageUrl,
                    siteHost = site,
                    title = pageTitle.ifBlank { pageUrl },
                    kind = if (best.audioOnly) ResourceKind.AUDIO else ResourceKind.VIDEO,
                    format = best.format.ifBlank { MediaDetect.formatOf(streamUrl) },
                    sourceHost = BrowserUrl.hostOf(streamUrl),
                    origin = if (hls) ResourceOrigin.HLS else ResourceOrigin.SCRIPT,
                    variants = variants,
                    groupKey = MediaDetect.groupKey(streamUrl),
                    referer = pageUrl,
                    userAgent = userAgent,
                    cookie = jar.first,
                    cookieHost = if (jar.first.isNotBlank()) jar.second else "",
                    engineId = engine.id,
                    engineName = engine.name,
                    addedAt = System.currentTimeMillis()
                )
                addOrUpdate(res)
                if (MediaDetect.isManifest(streamUrl)) scheduleManifest(app, res) else scheduleHead(app, res)
            } catch (_: Throwable) {
            }
        }
    }

    private fun fetchPageHtml(pageUrl: String, userAgent: String, isPrivate: Boolean): String {
        var conn: HttpURLConnection? = null
        return try {
            val c = URL(pageUrl).openConnection() as? HttpURLConnection ?: return ""
            conn = c
            c.connectTimeout = PROBE_CONNECT_MS
            c.readTimeout = PROBE_READ_MS
            c.instanceFollowRedirects = true
            c.requestMethod = "GET"
            c.setRequestProperty("User-Agent", userAgent.ifBlank { PreviewReader.USER_AGENT })
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            if (!isPrivate) {
                val jar = cookieJarFor(pageUrl, pageUrl)
                val scoped = HeaderScope.cookieFor(
                    jar.second.ifBlank { BrowserUrl.hostOf(pageUrl) },
                    pageUrl,
                    jar.first
                )
                if (scoped.isNotBlank()) c.setRequestProperty("Cookie", scoped)
            }
            if (c.responseCode !in 200..299) return ""
            c.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                val out = ByteArrayOutputStream()
                var total = 0
                val cap = 1_500_000
                while (total < cap) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
        } catch (_: Throwable) {
            ""
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    /** Page title, media element duration and video size, and verified content images from the page script. */
    fun onPageMeta(context: Context, pageUrl: String, raw: String, userAgent: String, isPrivate: Boolean) {
        val app = context.applicationContext
        val site = BrowserUrl.hostOf(pageUrl)
        if (site.isEmpty() || !isEnabled(app, site)) return
        val obj = try {
            JSONObject(raw)
        } catch (_: Throwable) {
            return
        }
        val title = obj.optString("t", "").trim()
        val elements = ArrayList<MetaElement>()
        val arr = obj.optJSONArray("m")
        if (arr != null) {
            for (i in 0 until minOf(arr.length(), 12)) {
                val o = arr.optJSONObject(i) ?: continue
                val u = o.optString("u", "").trim()
                if (!BrowserUrl.isHttp(u)) continue
                val d = o.optLong("d", 0L)
                val w = o.optInt("w", 0)
                val h = o.optInt("h", 0)
                val res = if (w > 0 && h > 0) w.toString() + "x" + h else ""
                val declared = o.optString("k", "").lowercase(Locale.US)
                val mime = o.optString("mt", "").trim()
                val hint = when {
                    mime.isNotBlank() && MediaDetect.kindFor(u, mime) != null -> MediaDetect.kindFor(u, mime)
                    MediaDetect.kindFor(u) != null -> MediaDetect.kindFor(u)
                    declared == "video" -> ResourceKind.VIDEO
                    declared == "audio" -> ResourceKind.AUDIO
                    else -> null
                }
                elements.add(MetaElement(u, d, res, hint, mime))
            }
        }
        val images = ArrayList<ImageRef>()
        val imgArr = obj.optJSONArray("i")
        if (imgArr != null) {
            for (i in 0 until minOf(imgArr.length(), 40)) {
                val o = imgArr.optJSONObject(i) ?: continue
                val u = o.optString("u", "").trim()
                val w = o.optInt("w", 0)
                val h = o.optInt("h", 0)
                if (BrowserUrl.isHttp(u)) images.add(ImageRef(u, w, h))
            }
        }
        synchronized(this) {
            val list = ArrayList(_resources.value)
            var changed = false
            if (title.isNotBlank()) {
                for (i in list.indices) {
                    val r = list[i]
                    if (r.pageUrl != pageUrl) continue
                    val suffix = r.title.substringAfter(" · ", "")
                    val wanted = title + " · " + suffix
                    if (r.title != wanted) {
                        list[i] = r.copy(title = wanted)
                        changed = true
                    }
                }
            }
            elements.forEach { el ->
                val idx = list.indexOfFirst { it.url == el.url }
                if (idx >= 0) {
                    val r = list[idx]
                    val newRes = if (el.resolution.isNotBlank()) el.resolution else r.resolution
                    val newDur = if (el.durationSec > 0L) el.durationSec else r.durationSec
                    if (newRes != r.resolution || newDur != r.durationSec) {
                        list[idx] = r.copy(resolution = newRes, durationSec = newDur)
                        changed = true
                    }
                }
            }
            if (changed) _resources.value = list
        }
        elements.forEach { el ->
            if (_resources.value.any { it.url == el.url }) return@forEach
            if (MediaDetect.isAdOrTracker(el.url)) return@forEach
            val strong = MediaDetect.kindFor(el.url, el.mime.takeIf { it.isNotBlank() })
            if (strong != null && (strong == ResourceKind.VIDEO || strong == ResourceKind.AUDIO)) {
                addResourceStart(app, el.url, pageUrl, title, strong, MediaDetect.originFor(el.url), isPrivate, userAgent)
                if (el.durationSec > 0L || el.resolution.isNotBlank()) {
                    updateUrl(el.url) {
                        it.copy(
                            durationSec = if (el.durationSec > 0L) el.durationSec else it.durationSec,
                            resolution = el.resolution.ifBlank { it.resolution }
                        )
                    }
                }
            } else if (el.hint == ResourceKind.VIDEO || el.hint == ResourceKind.AUDIO ||
                MediaDetect.isLikelyMediaRequest(el.url, null)
            ) {
                scheduleVerify(app, el.url, pageUrl, title, el.hint, MediaDetect.originFor(el.url), isPrivate, userAgent, el.durationSec, el.resolution)
            }
        }
        images.forEach { img ->
            if (!MediaDetect.isContentImage(img.url, img.width, img.height)) return@forEach
            if (_resources.value.any { it.url == img.url }) return@forEach
            val res = buildResource(app, img.url, pageUrl, title, ResourceKind.IMAGE, ResourceOrigin.SCRIPT, isPrivate, userAgent)
                .copy(resolution = img.width.toString() + "x" + img.height)
            addOrUpdate(res)
        }
    }

    private data class MetaElement(
        val url: String,
        val durationSec: Long,
        val resolution: String,
        val hint: ResourceKind?,
        val mime: String
    )

    private data class ImageRef(val url: String, val width: Int, val height: Int)

    private fun addResourceStart(
        app: Context,
        url: String,
        pageUrl: String,
        pageTitle: String,
        kind: ResourceKind,
        origin: ResourceOrigin,
        isPrivate: Boolean,
        userAgent: String,
        authHeaders: String = ""
    ) {
        val res = buildResource(app, url, pageUrl, pageTitle, kind, origin, isPrivate, userAgent, authHeaders)
        addOrUpdate(res)
        if (MediaDetect.isManifest(url)) {
            scheduleManifest(app, res)
        } else if (kind == ResourceKind.VIDEO || kind == ResourceKind.AUDIO) {
            scheduleHead(app, res)
        }
    }

    private fun buildResource(
        app: Context,
        url: String,
        pageUrl: String,
        pageTitle: String,
        kind: ResourceKind,
        origin: ResourceOrigin,
        isPrivate: Boolean,
        userAgent: String,
        authHeaders: String = ""
    ): DetectedResource {
        val jar = if (isPrivate) "" to "" else cookieJarFor(url, pageUrl)
        val cookie = jar.first
        val auth = if (isPrivate) "" else authHeaders.ifBlank { authByUrl[url].orEmpty() }
        val fileName = MediaClassifier.nameOf(url)
        val title = if (pageTitle.isBlank()) fileName else pageTitle.trim() + " · " + fileName
        return DetectedResource(
            id = UUID.randomUUID().toString(),
            url = url,
            pageUrl = pageUrl,
            siteHost = BrowserUrl.hostOf(pageUrl),
            title = title,
            kind = kind,
            format = MediaDetect.formatOf(url),
            sourceHost = BrowserUrl.hostOf(url),
            origin = origin,
            groupKey = MediaDetect.groupKey(url),
            referer = pageUrl,
            userAgent = userAgent,
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) jar.second else "",
            authHeaders = auth,
            refusal = MediaDetect.refusalFor(url),
            addedAt = System.currentTimeMillis()
        )
    }

    @Synchronized
    private fun addOrUpdate(res: DetectedResource) {
        val current = _resources.value
        val index = current.indexOfFirst { it.url == res.url }
        if (index >= 0) {
            val old = current[index]
            val merged = res.copy(
                id = old.id,
                variants = if (res.variants.isNotEmpty()) res.variants else old.variants,
                resolution = res.resolution.ifBlank { old.resolution },
                durationSec = if (res.durationSec > 0L) res.durationSec else old.durationSec,
                bitrateKbps = if (res.bitrateKbps > 0) res.bitrateKbps else old.bitrateKbps,
                codec = res.codec.ifBlank { old.codec },
                sizeBytes = if (res.sizeBytes > 0L) res.sizeBytes else old.sizeBytes,
                drm = res.drm.ifBlank { old.drm },
                refusal = res.refusal.ifBlank { old.refusal },
                cookie = res.cookie.ifBlank { old.cookie },
                cookieHost = res.cookieHost.ifBlank { old.cookieHost },
                authHeaders = res.authHeaders.ifBlank { old.authHeaders },
                engineId = res.engineId.ifBlank { old.engineId },
                engineName = res.engineName.ifBlank { old.engineName },
                addedAt = old.addedAt
            )
            _resources.value = ArrayList(current).also { it[index] = merged }
            return
        }
        if (res.groupKey.isNotBlank() && (res.kind == ResourceKind.VIDEO || res.kind == ResourceKind.AUDIO)) {
            val stale = current.indexOfFirst {
                it.siteHost == res.siteHost && it.groupKey == res.groupKey && it.kind == res.kind &&
                    it.format == res.format &&
                    (it.refusal == MediaDetect.REFUSE_AUTH || it.refusal == MediaDetect.REFUSE_EXPIRED)
            }
            if (stale >= 0) {
                val old = current[stale]
                _resources.value = ArrayList(current).also { it[stale] = res.copy(id = old.id, addedAt = old.addedAt) }
                return
            }
        }
        val list = ArrayList(current)
        list.add(0, res)
        while (list.size > MAX_RESOURCES) list.removeAt(list.size - 1)
        _resources.value = list
    }

    @Synchronized
    private fun updateUrl(url: String, block: (DetectedResource) -> DetectedResource) {
        val current = _resources.value
        val index = current.indexOfFirst { it.url == url }
        if (index < 0) return
        _resources.value = ArrayList(current).also { it[index] = block(it[index]) }
    }

    @Synchronized
    private fun updateId(id: String, block: (DetectedResource) -> DetectedResource) {
        val current = _resources.value
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return
        _resources.value = ArrayList(current).also { it[index] = block(it[index]) }
    }

    @Synchronized
    private fun recordRequest(site: String, rec: RequestRecord) {
        val all = ArrayList(_requests.value)
        val sameSite = all.filter { it.siteHost == site }
        if (sameSite.size >= MAX_REQUESTS_PER_SITE) {
            val oldest = sameSite.minByOrNull { it.time }
            if (oldest != null) all.remove(oldest)
        }
        all.add(rec)
        while (all.size > MAX_REQUESTS_TOTAL) all.removeAt(0)
        _requests.value = all
    }

    private val verifyCount = AtomicInteger(0)
    private const val MAX_VERIFY = 120

    private class CandidateProbe(
        val status: Int,
        val contentType: String,
        val sizeBytes: Long,
        val sniffKind: ResourceKind?,
        val manifestHls: Boolean,
        val manifestDash: Boolean,
        val text: String
    )

    private fun scheduleVerify(
        app: Context,
        url: String,
        pageUrl: String,
        pageTitle: String,
        hint: ResourceKind?,
        origin: ResourceOrigin,
        isPrivate: Boolean,
        userAgent: String,
        durationSec: Long = 0L,
        resolution: String = "",
        authHeaders: String = ""
    ) {
        if (verifyCount.incrementAndGet() > MAX_VERIFY) return
        enqueue("verify:" + url) {
            if (probeCount.incrementAndGet() > MAX_PROBES) return@enqueue
            try {
                val base = buildResource(app, url, pageUrl, pageTitle, hint ?: ResourceKind.VIDEO, origin, isPrivate, userAgent, authHeaders)
                val probe = probeCandidate(base) ?: return@enqueue
                val declared = hint ?: probe.sniffKind
                val kind = MediaDetect.verifiedKind(declared, probe.contentType) ?: probe.sniffKind ?: return@enqueue
                if (kind != ResourceKind.VIDEO && kind != ResourceKind.AUDIO) return@enqueue
                if (MediaDetect.isAdOrTracker(url)) return@enqueue
                val format = when {
                    probe.manifestHls -> "HLS"
                    probe.manifestDash -> "DASH"
                    MediaDetect.formatOf(url).isNotBlank() -> MediaDetect.formatOf(url)
                    else -> MediaDetect.formatFromMime(probe.contentType)
                }
                val res = buildResource(app, url, pageUrl, pageTitle, kind, origin, isPrivate, userAgent, authHeaders).copy(
                    format = format,
                    sizeBytes = probe.sizeBytes,
                    durationSec = durationSec,
                    resolution = resolution,
                    origin = when {
                        probe.manifestHls -> ResourceOrigin.HLS
                        probe.manifestDash -> ResourceOrigin.DASH
                        else -> origin
                    }
                )
                addOrUpdate(res)
                if (probe.manifestHls || probe.manifestDash) {
                    val info = if (probe.manifestHls) {
                        MediaDetect.parseHls(probe.text, url)
                    } else {
                        MediaDetect.parseDash(probe.text, url)
                    }
                    val refusal = when {
                        info.refusal.isNotBlank() -> info.refusal
                        info.drm.isNotBlank() -> info.drm
                        else -> MediaDetect.refusalFor(url, probe.text, probe.status)
                    }
                    updateUrl(url) { old -> mergeManifest(old, ManifestProbe(info.copy(refusal = refusal), probe.sizeBytes)) }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun probeCandidate(res: DetectedResource): CandidateProbe? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(res.url).openConnection() as? HttpURLConnection ?: return null
            conn.connectTimeout = PROBE_CONNECT_MS
            conn.readTimeout = PROBE_READ_MS
            conn.instanceFollowRedirects = true
            conn.requestMethod = "GET"
            conn.setRequestProperty("Range", "bytes=0-65535")
            applyHeaders(conn, res)
            val status = conn.responseCode
            if (status !in 200..299) return null
            val contentType = conn.contentType.orEmpty()
            val lower = contentType.lowercase(Locale.US)
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (total < 2048) {
                    val n = input.read(buf, 0, minOf(buf.size, 2048 - total))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                val peek = String(out.toByteArray(), Charsets.UTF_8).trimStart()
                val looksManifest = peek.startsWith("#EXTM3U") || peek.contains("<MPD", ignoreCase = true) ||
                    lower.contains("mpegurl") || lower.contains("dash+xml")
                if (looksManifest) {
                    var read = total
                    while (read < MANIFEST_LIMIT) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        read += n
                    }
                }
            }
            val bytes = out.toByteArray()
            val text = String(bytes, Charsets.UTF_8)
            val head = text.trimStart().take(64).lowercase(Locale.US)
            if (head.startsWith("<!doctype html") || head.startsWith("<html")) return null
            val hls = text.trimStart().startsWith("#EXTM3U") || lower.contains("mpegurl")
            val dash = text.contains("<MPD", ignoreCase = true) || lower.contains("dash+xml")
            val size = if (status == 206) {
                contentRangeTotal(conn.getHeaderField("Content-Range"))
            } else {
                conn.contentLengthLong.coerceAtLeast(bytes.size.toLong())
            }
            CandidateProbe(
                status = status,
                contentType = contentType,
                sizeBytes = size,
                sniffKind = if (hls || dash) ResourceKind.VIDEO else null,
                manifestHls = hls,
                manifestDash = dash,
                text = text
            )
        } catch (_: Throwable) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun contentRangeTotal(header: String?): Long {
        if (header.isNullOrBlank()) return 0L
        val slash = header.lastIndexOf('/')
        if (slash < 0) return 0L
        return header.substring(slash + 1).trim().toLongOrNull() ?: 0L
    }

    private fun scheduleManifest(app: Context, res: DetectedResource) {
        enqueue("manifest:" + res.url) {
            if (probeCount.incrementAndGet() > MAX_PROBES) return@enqueue
            try {
                val probe = probeManifest(res) ?: return@enqueue
                updateUrl(res.url) { old -> mergeManifest(old, probe) }
            } catch (_: Throwable) {
            }
        }
    }

    private class ManifestProbe(val info: ManifestInfo, val sizeBytes: Long)

    private fun probeManifest(res: DetectedResource): ManifestProbe? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(res.url).openConnection() as? HttpURLConnection ?: return null
            conn.connectTimeout = PROBE_CONNECT_MS
            conn.readTimeout = PROBE_READ_MS
            conn.instanceFollowRedirects = true
            conn.requestMethod = "GET"
            applyHeaders(conn, res)
            val status = conn.responseCode
            // Inconclusive probe: the engine will try with the page's captured session headers.
            if (status !in 200..299) return null
            val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
            val text = conn.inputStream.use { readLimited(it) }
            val head = text.trimStart().take(64).lowercase(Locale.US)
            if (contentType.contains("text/html") || head.startsWith("<!doctype html") || head.startsWith("<html")) {
                return ManifestProbe(ManifestInfo(refusal = MediaDetect.REFUSE_NOT_STREAM), 0L)
            }
            val trimmed = text.trimStart()
            if (trimmed.isEmpty()) {
                return ManifestProbe(ManifestInfo(refusal = MediaDetect.REFUSE_MANIFEST), 0L)
            }
            var info = when {
                MediaDetect.isHls(res.url) || contentType.contains("mpegurl") || trimmed.startsWith("#EXTM3U") ->
                    MediaDetect.parseHls(text, res.url)
                MediaDetect.isDash(res.url) || contentType.contains("dash+xml") || text.contains("<MPD", ignoreCase = true) ->
                    MediaDetect.parseDash(text, res.url)
                else -> MediaDetect.parseHls(text, res.url)
            }
            if (info.refusal == MediaDetect.REFUSE_UNSUPPORTED) {
                info = info.copy(refusal = MediaDetect.REFUSE_MANIFEST)
            }
            if (info.refusal.isBlank() && info.drm.isBlank() && info.variants.isEmpty() && info.durationSec == 0L) {
                info = info.copy(refusal = MediaDetect.REFUSE_MANIFEST)
            }
            val refusal = when {
                info.refusal.isNotBlank() -> info.refusal
                info.drm.isNotBlank() -> info.drm
                else -> MediaDetect.refusalFor(res.url, text, status)
            }
            ManifestProbe(info.copy(refusal = refusal), conn.contentLengthLong.coerceAtLeast(0L))
        } catch (_: Throwable) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun readLimited(input: InputStream): String {
        val buf = ByteArray(16 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0
        while (total < MANIFEST_LIMIT) {
            val n = input.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun mergeManifest(old: DetectedResource, probe: ManifestProbe): DetectedResource {
        val info = probe.info
        val videos = info.variants.filter { !it.audioOnly }
        val top = videos.maxByOrNull { it.bandwidthKbps }
        val height = top?.height ?: 0
        val width = top?.width ?: 0
        val resolution = when {
            width > 0 && height > 0 -> width.toString() + "x" + height
            height > 0 -> height.toString() + "p"
            else -> old.resolution
        }
        val refused = info.refusal.ifBlank { info.drm }
        return old.copy(
            variants = if (info.variants.isNotEmpty()) info.variants else old.variants,
            durationSec = if (info.durationSec > 0L) info.durationSec else old.durationSec,
            resolution = resolution,
            bitrateKbps = if (top != null && top.bandwidthKbps > 0) top.bandwidthKbps else old.bitrateKbps,
            codec = top?.codecs.orEmpty().ifBlank { old.codec },
            sizeBytes = if (old.sizeBytes > 0L) old.sizeBytes else probe.sizeBytes,
            drm = info.drm.ifBlank { old.drm },
            refusal = refused
        )
    }

    private class HeadProbe(val sizeBytes: Long, val contentType: String)

    private fun scheduleHead(app: Context, res: DetectedResource) {
        enqueue("head:" + res.url) {
            if (probeCount.incrementAndGet() > MAX_PROBES) return@enqueue
            try {
                val probe = probeHead(res) ?: return@enqueue
                val ct = probe.contentType
                val verified = if (ct.isNotBlank()) MediaDetect.verifiedKind(res.kind, ct) else res.kind
                if (ct.isNotBlank() && verified == null) {
                    remove(res.id)
                    return@enqueue
                }
                val kind = verified ?: res.kind
                updateUrl(res.url) { old ->
                    old.copy(
                        kind = kind,
                        sizeBytes = if (old.sizeBytes > 0L) old.sizeBytes else probe.sizeBytes,
                        format = if (old.format.isNotBlank()) old.format else MediaDetect.formatFromMime(ct)
                    )
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun probeHead(res: DetectedResource): HeadProbe? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(res.url).openConnection() as? HttpURLConnection ?: return null
            conn.connectTimeout = PROBE_CONNECT_MS
            conn.readTimeout = PROBE_READ_MS
            conn.instanceFollowRedirects = true
            conn.requestMethod = "HEAD"
            applyHeaders(conn, res)
            val status = conn.responseCode
            if (status == 405 || status == 501) {
                return probeCandidate(res)?.let { HeadProbe(it.sizeBytes, it.contentType) }
            }
            if (status !in 200..299) return null
            HeadProbe(conn.contentLengthLong.coerceAtLeast(0L), conn.contentType.orEmpty())
        } catch (_: Throwable) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun applyHeaders(conn: HttpURLConnection, res: DetectedResource) {
        conn.setRequestProperty("User-Agent", res.userAgent.ifBlank { PreviewReader.USER_AGENT })
        if (res.referer.isNotBlank()) conn.setRequestProperty("Referer", res.referer)
        val jar = cookieJarFor(res.url, res.pageUrl)
        val cookie = jar.first.ifBlank { res.cookie }
        val host = jar.second.ifBlank { res.cookieHost }
        val scoped = HeaderScope.cookieFor(host, res.url, cookie)
        if (scoped.isNotBlank()) conn.setRequestProperty("Cookie", scoped)
        val auth = res.authHeaders.ifBlank { authByUrl[res.url].orEmpty() }
        MediaAuth.headersFor(auth, res.url).forEach { (name, value) -> conn.setRequestProperty(name, value) }
    }

    /** Re-reads a refused link with the page's current cookies after the page was reloaded. */
    fun refreshResource(context: Context, id: String) {
        val res = _resources.value.firstOrNull { it.id == id } ?: return
        val jar = cookieJarFor(res.url, res.pageUrl)
        val freshAuth = authByUrl[res.url].orEmpty()
        val keepDrm = res.drm.isNotBlank()
        val fresh = res.copy(
            cookie = jar.first.ifBlank { res.cookie },
            cookieHost = jar.second.ifBlank { res.cookieHost },
            authHeaders = freshAuth.ifBlank { res.authHeaders },
            refusal = if (keepDrm) res.drm else "",
            drm = res.drm
        )
        updateId(id) { fresh }
        fetched.remove("verify:" + res.url)
        fetched.remove("manifest:" + res.url)
        fetched.remove("head:" + res.url)
        val app = context.applicationContext
        if (MediaDetect.isManifest(res.url)) {
            scheduleManifest(app, fresh)
        } else {
            scheduleHead(app, fresh)
        }
    }

    /** Fresh URL, cookies and auth headers from the live page session, used on retry and before download. */
    data class FreshSession(
        val url: String,
        val cookie: String,
        val cookieHost: String,
        val authHeaders: String,
        val referer: String,
        val userAgent: String
    )

    fun refreshSessionFor(
        url: String,
        pageUrl: String,
        cookie: String,
        cookieHost: String,
        authHeaders: String,
        userAgent: String
    ): FreshSession {
        val exact = _resources.value.firstOrNull { it.url == url }
        val res = exact ?: _resources.value.firstOrNull {
            it.referer == pageUrl && it.groupKey.isNotBlank() &&
                it.groupKey == MediaDetect.groupKey(url) && it.downloadable
        }
        // Only an exact resource keeps its own URL; a group sibling supplies the session, never
        // replaces the chosen variant link with the master playlist.
        val target = exact?.url?.takeIf { BrowserUrl.isHttp(it) } ?: url
        val page = res?.pageUrl?.ifBlank { pageUrl } ?: pageUrl
        val jar = cookieJarFor(target, page)
        val oldCookieOk = HeaderScope.cookieFor(cookieHost, target, cookie).isNotBlank()
        val finalCookie = when {
            jar.first.isNotBlank() -> jar.first
            oldCookieOk -> cookie
            else -> ""
        }
        val finalHost = when {
            jar.first.isNotBlank() -> jar.second
            finalCookie.isNotBlank() -> cookieHost
            else -> ""
        }
        val liveAuth = authByUrl[target].orEmpty()
        val oldAuthOk = MediaAuth.headersFor(authHeaders, target).isNotEmpty()
        val finalAuth = when {
            liveAuth.isNotBlank() -> liveAuth
            oldAuthOk -> authHeaders
            else -> ""
        }
        return FreshSession(
            url = target,
            cookie = finalCookie,
            cookieHost = finalHost,
            authHeaders = finalAuth,
            referer = page.ifBlank { pageUrl },
            userAgent = res?.userAgent?.takeIf { it.isNotBlank() } ?: userAgent
        )
    }

    @Synchronized
    fun clearAll() {
        _resources.value = emptyList()
        _requests.value = emptyList()
        fetched.clear()
        authByUrl.clear()
        verifyCount.set(0)
        probeCount.set(0)
    }

    @Synchronized
    fun clearSite(host: String) {
        _resources.value = _resources.value.filterNot { it.siteHost == host }
        _requests.value = _requests.value.filterNot { it.siteHost == host }
    }

    fun remove(id: String) {
        _resources.value = _resources.value.filterNot { it.id == id }
    }

    fun defaultVariant(r: DetectedResource): MediaVariant? = DownloadPlanner.bestVariant(r.variants)

    /** What the browser engine is doing, shown under the engine picker in the media panel. */
    fun engineStatus(count: Int, siteHost: String): String {
        val site = SiteEngines.engineForPage(if (siteHost.startsWith("http")) siteHost else "https://" + siteHost)
        val name = site?.name ?: SiteEngines.HLS.name
        return if (count > 0) name + " · " + count + " ready" else name + " · nothing detected yet"
    }

    /** True when a download can really start: a plain link or at least one downloadable variant. */
    fun isDownloadable(r: DetectedResource): Boolean =
        r.refusal.isBlank() && r.drm.isBlank() &&
            (r.variants.isEmpty() || r.variants.any { DownloadPlanner.variantAvailable(it) })

    fun queueSelected(
        context: Context,
        selected: List<DetectedResource>,
        chosenVariants: Map<String, String>,
        customFileName: String = ""
    ): QueueOutcome {
        val now = System.currentTimeMillis()
        val tasks = ArrayList<Task>()
        val usedNames = HashSet<String>()
        var refused = 0
        var refusedReason = ""
        val total = selected.size
        selected.forEachIndexed { index, r ->
            val refusal = r.refusal.ifBlank { r.drm }.ifBlank { MediaDetect.refusalFor(r.url) }
            if (refusal.isNotBlank() || r.drm.isNotBlank()) {
                refused++
                if (refusedReason.isBlank()) refusedReason = refusal
                return@forEachIndexed
            }
            val chosen = r.variants.firstOrNull { it.id == chosenVariants[r.id] } ?: defaultVariant(r)
            val page = r.referer.ifBlank { r.pageUrl }
            val plan = DownloadPlanner.plan(
                pageUrl = page,
                mediaUrl = r.url,
                chosen = chosen,
                variants = r.variants,
                resourceKind = r.kind,
                resourceFormat = r.format,
                engineId = r.engineId
            )
            if (plan.refusal.isNotBlank()) {
                refused++
                if (refusedReason.isBlank()) refusedReason = plan.refusal
                return@forEachIndexed
            }
            val url = plan.url
            val formatId = plan.formatId
            var mode = if (chosen?.audioOnly == true || r.kind == ResourceKind.AUDIO) Mode.AUDIO else Mode.VIDEO
            var quality = plan.quality.ifBlank { r.resolution }
            if (quality.isBlank() && chosen != null) {
                quality = if (chosen.audioOnly) "audio" else if (chosen.height > 0) chosen.height.toString() + "p" else ""
            }
            val jar = cookieJarFor(url, page)
            val taskCookie = jar.first.ifBlank { r.cookie }
            val taskCookieHost = if (jar.first.isNotBlank()) jar.second else r.cookieHost
            val taskAuth = authByUrl[url].orEmpty().ifBlank { r.authHeaders }
            val stream = plan.kind != PlanKind.DIRECT
            val ext = when {
                plan.kind == PlanKind.HLS || plan.kind == PlanKind.DASH || plan.kind == PlanKind.PAIR ->
                    if (mode == Mode.AUDIO) "m4a" else "mp4"
                else -> MediaDetect.extensionOf(url)
            }
            val rawName = when {
                customFileName.isNotBlank() && total == 1 -> customFileName.trim()
                customFileName.isNotBlank() -> {
                    val trimmed = customFileName.trim()
                    val stem = trimmed.substringBeforeLast('.', trimmed)
                    stem + " " + String.format(Locale.US, "%02d", index + 1)
                }
                else -> r.title.substringAfter(" · ", r.title).ifBlank {
                    MediaClassifier.nameOf(url).substringBeforeLast('.', "")
                }
            }
            var name = ensureExtension(Files.safeName(rawName.ifBlank { "media" }), ext, stream, mode, r.kind)
            if (!usedNames.add(name.lowercase(Locale.US))) {
                val dot = name.lastIndexOf('.')
                val stem = if (dot > 0) name.substring(0, dot) else name
                val suffix = if (dot > 0) name.substring(dot) else ""
                var n = 2
                var candidate = stem + " (" + n + ")" + suffix
                while (!usedNames.add(candidate.lowercase(Locale.US))) {
                    n++
                    candidate = stem + " (" + n + ")" + suffix
                }
                name = candidate
            }
            tasks.add(
                Task(
                    id = UUID.randomUUID().toString(),
                    url = url,
                    mode = mode,
                    lane = Lane.BROWSER,
                    formatId = formatId,
                    title = r.title,
                    fileName = name,
                    sizeBytes = r.sizeBytes,
                    referer = page,
                    userAgent = r.userAgent,
                    cookie = taskCookie,
                    cookieHost = taskCookieHost,
                    authHeaders = taskAuth,
                    direct = plan.kind == PlanKind.DIRECT,
                    quality = quality,
                    createdAt = now
                )
            )
        }
        val fresh = Duplicates.filterNew(BrowserQueue.snapshot().tasks, tasks)
        if (fresh.isNotEmpty()) {
            BrowserQueue.addAll(fresh)
            DownloadService.start(context)
            DownloadFeed.started(fresh.first())
        }
        return QueueOutcome(fresh.size, tasks.size - fresh.size, refused, refusedReason)
    }

    /** The strongest downloadable video resource for a page, used by Download video from page. */
    fun pageVideoResource(pageUrl: String): DetectedResource? {
        val page = _resources.value.filter { it.pageUrl == pageUrl && isDownloadable(it) }
        val withVariants = page.filter { r ->
            r.variants.any { DownloadPlanner.variantAvailable(it) && !it.audioOnly }
        }
        withVariants.maxByOrNull { r ->
            r.variants.filter { !it.audioOnly && DownloadPlanner.variantAvailable(it) }
                .maxOfOrNull { it.height } ?: 0
        }?.let { return it }
        return page
            .filter { it.kind == ResourceKind.VIDEO }
            .maxByOrNull { it.sizeBytes }
            ?: page.firstOrNull { r -> r.variants.isEmpty() || r.variants.any { v -> DownloadPlanner.variantAvailable(v) } }
    }

    private fun ensureExtension(name: String, ext: String, stream: Boolean, mode: Mode, kind: ResourceKind): String {
        if (name.contains('.')) return name
        val fallback = when {
            stream -> if (mode == Mode.AUDIO) "mp3" else "mp4"
            ext.isNotBlank() -> ext
            kind == ResourceKind.AUDIO -> "mp3"
            kind == ResourceKind.IMAGE -> "jpg"
            else -> "mp4"
        }
        return name + "." + fallback
    }
}
