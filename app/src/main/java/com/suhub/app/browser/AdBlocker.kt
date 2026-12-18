package com.suhub.app.browser

import android.content.Context
import com.suhub.app.AppInfo
import com.suhub.app.Prefs
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Suhub Ad Blocker manager: bundled base list, EasyList and EasyPrivacy (primary and mirror),
 * custom list URLs, custom rules, per-site controls, local statistics and the compiled engine.
 * Lists are downloaded from the filter list hosts only; no browsing data leaves the phone.
 */
object AdBlocker {

    const val BASE_ID = "base"
    const val EASYLIST_ID = "easylist"
    const val EASYPRIVACY_ID = "easyprivacy"
    const val CUSTOM_ID = "custom"

    const val EASYLIST_URL = "https://easylist.to/easylist/easylist.txt"
    const val EASYLIST_MIRROR = "https://easylist-downloads.adblockplus.org/easylist.txt"
    const val EASYPRIVACY_URL = "https://easylist.to/easylist/easyprivacy.txt"
    const val EASYPRIVACY_MIRROR = "https://easylist-downloads.adblockplus.org/easyprivacy.txt"

    const val UPDATE_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000

    private const val PREF = "suhub_adblock"
    private const val KEY_META = "lists"
    private const val KEY_RULES = "custom_rules"
    private const val KEY_STATS = "stats"
    private const val KEY_VERSION = "version"
    private const val MAX_LIST_BYTES = 24 * 1024 * 1024

    // Path and query rules that shipped in the bundled base list of earlier versions.
    private const val BASE_PATH_RULES = """/ads/*
/adserver/*
/adservice/*
/advert/*
/advertisement/*
/advertising/*
/banner/*
/banners/*
/prebid/*
/gampad/*
/pagead/*
/adx/*
/adunit/*
/adframe/*
/adslot/*
/adsbygoogle
/gpt.js
/pubads_impl
/prebid.js
/analytics.js
/[?&](ad|ad_id|adid|adunit|adslot|adserver)=/
"""

    data class AdList(
        val id: String,
        val name: String,
        val url: String,
        val mirror: String,
        val builtin: Boolean,
        val enabled: Boolean,
        val ruleCount: Int,
        val lastUpdate: Long,
        val lastModified: String,
        val error: String
    )

    data class AdBlockHit(
        val rule: String,
        val list: String,
        val type: String,
        val redirect: RedirectResource? = null
    )

    data class ListUpdateResult(
        val id: String,
        val name: String,
        val ok: Boolean,
        val rules: Int,
        val notModified: Boolean,
        val error: String?
    )

    data class CustomSave(val saved: Int, val errors: List<String>)

    data class EngineCounts(
        val network: Int,
        val cosmetic: Int,
        val skipped: Int,
        val perList: Map<String, Int>,
        val breakdown: RuleBreakdown = RuleBreakdown()
    )

    data class Snapshot(
        val lists: List<AdList>,
        val counts: EngineCounts,
        val stats: AdStats,
        val customRules: String,
        val protectionOn: Boolean
    )

    private data class FetchOut(
        val code: Int,
        val body: String?,
        val lastModified: String?,
        val error: String?,
        val notModified: Boolean
    )

    @Volatile
    private var baseCache: ParsedList? = null

    @Volatile
    private var cachedEngine: FilterEngine? = null

    @Volatile
    private var cachedVersion: Int = -1

    @Volatile
    private var statsCache: AdStats? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun defaults(): List<AdList> = listOf(
        AdList(BASE_ID, "Suhub base list", "", "", true, true, 0, 0L, "", ""),
        AdList(EASYLIST_ID, "EasyList", EASYLIST_URL, EASYLIST_MIRROR, false, true, 0, 0L, "", ""),
        AdList(EASYPRIVACY_ID, "EasyPrivacy", EASYPRIVACY_URL, EASYPRIVACY_MIRROR, false, true, 0, 0L, "", "")
    )

    private fun parseMeta(raw: String?): List<AdList> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<AdList>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                out.add(
                    AdList(
                        id = id,
                        name = o.optString("name", id),
                        url = o.optString("url", ""),
                        mirror = o.optString("mirror", ""),
                        builtin = o.optBoolean("builtin", false),
                        enabled = o.optBoolean("enabled", true),
                        ruleCount = o.optInt("ruleCount", 0),
                        lastUpdate = o.optLong("lastUpdate", 0L),
                        lastModified = o.optString("lastModified", ""),
                        error = o.optString("error", "")
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveMeta(context: Context, lists: List<AdList>) {
        val arr = JSONArray()
        for (l in lists) {
            val o = JSONObject()
            o.put("id", l.id)
            o.put("name", l.name)
            o.put("url", l.url)
            o.put("mirror", l.mirror)
            o.put("builtin", l.builtin)
            o.put("enabled", l.enabled)
            o.put("ruleCount", l.ruleCount)
            o.put("lastUpdate", l.lastUpdate)
            o.put("lastModified", l.lastModified)
            o.put("error", l.error)
            arr.put(o)
        }
        try {
            prefs(context).edit().putString(KEY_META, arr.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun lists(context: Context): List<AdList> {
        val app = context.applicationContext
        val saved = parseMeta(prefs(app).getString(KEY_META, null)).associateBy { it.id }
        val out = ArrayList<AdList>()
        val baseCount = baseParsed(app).ruleCount
        for (d in defaults()) {
            val old = saved[d.id]
            if (d.id == BASE_ID) {
                out.add(
                    (old ?: d).copy(
                        name = d.name, url = d.url, mirror = d.mirror, builtin = true, ruleCount = baseCount
                    )
                )
            } else {
                out.add(old ?: d)
            }
        }
        for (l in saved.values) {
            if (l.id != BASE_ID && defaults().none { it.id == l.id } && !l.builtin) out.add(l)
        }
        return out
    }

    private fun listFile(context: Context, id: String): File {
        val safe = id.lowercase(Locale.US).filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        return File(File(context.applicationContext.filesDir, "adblock"), "list_$safe.txt")
    }

    private fun baseParsed(context: Context): ParsedList {
        baseCache?.let { return it }
        synchronized(this) {
            baseCache?.let { return it }
            val app = context.applicationContext
            val sb = StringBuilder()
            for (i in 1..5) {
                try {
                    app.assets.open("blocklist.$i").bufferedReader().use { sb.append(it.readText().trim()) }
                } catch (_: Throwable) {
                }
            }
            val hosts = Blocker.decodeBundled(sb.toString())
            val rules = StringBuilder()
            for (h in hosts) rules.append("||").append(h).append("^\n")
            rules.append(BASE_PATH_RULES)
            val parsed = AdFilter.parseList(BASE_ID, rules.toString())
            baseCache = parsed
            return parsed
        }
    }

    fun version(context: Context): Int = try {
        prefs(context).getInt(KEY_VERSION, 0)
    } catch (_: Throwable) {
        0
    }

    private fun bumpVersion(context: Context) {
        try {
            prefs(context).edit().putInt(KEY_VERSION, version(context) + 1).apply()
        } catch (_: Throwable) {
        }
    }

    private fun buildEngine(app: Context): FilterEngine {
        val sources = ArrayList<ParsedList>()
        val all = lists(app)
        val base = all.firstOrNull { it.id == BASE_ID }
        if (base == null || base.enabled) sources.add(baseParsed(app))
        for (l in all) {
            if (l.builtin || l.id == BASE_ID || !l.enabled) continue
            val file = listFile(app, l.id)
            if (!file.isFile) continue
            try {
                val text = file.readText()
                if (text.isNotBlank()) sources.add(AdFilter.parseList(l.id, text))
            } catch (_: Throwable) {
            }
        }
        val custom = customRulesText(app)
        if (custom.isNotBlank()) sources.add(AdFilter.parseList(CUSTOM_ID, custom))
        return FilterEngine(sources)
    }

    fun engine(context: Context): FilterEngine {
        val app = context.applicationContext
        val v = version(app)
        val cached = cachedEngine
        if (cached != null && cachedVersion == v) return cached
        synchronized(this) {
            val again = cachedEngine
            if (again != null && cachedVersion == v) return again
            val built = buildEngine(app)
            cachedEngine = built
            cachedVersion = v
            return built
        }
    }

    fun warm(context: Context) {
        try {
            engine(context.applicationContext)
        } catch (_: Throwable) {
        }
    }

    fun engineIfReady(context: Context): FilterEngine? {
        val v = version(context.applicationContext)
        val cached = cachedEngine
        return if (cached != null && cachedVersion == v) cached else null
    }

    fun engineCounts(context: Context): EngineCounts {
        val engine = engine(context)
        return EngineCounts(engine.networkCount, engine.cosmeticCount, engine.skippedCount, engine.countsByList(), engine.breakdown)
    }

    fun snapshot(context: Context): Snapshot {
        val app = context.applicationContext
        val lists = lists(app)
        val counts = engineCounts(app)
        val active = lists.count { it.enabled && (it.builtin || it.id == BASE_ID || listFile(app, it.id).isFile) }
        return Snapshot(lists, counts, stats(app), customRulesText(app), active > 0)
    }

    fun blockingOnFor(context: Context, host: String, now: Long = System.currentTimeMillis()): Boolean {
        val app = context.applicationContext
        return when (AdRules.action(app, host, now)) {
            AdSiteAction.ALLOW -> false
            AdSiteAction.BLOCK -> true
            AdSiteAction.DEFAULT -> Prefs.isShieldOn(app, host)
        }
    }

    /**
     * Decides whether one browser request is blocked. Handles per-site allow/block, the site's
     * third-party policy, the shield switch and the compiled filter engine. Media is never blocked.
     */
    fun check(
        context: Context,
        url: String,
        pageUrl: String,
        isMainFrame: Boolean,
        accept: String?
    ): AdBlockHit? {
        if (isMainFrame) return null
        if (!BrowserUrl.isHttp(url)) return null
        val small = accept?.lowercase(Locale.US) ?: ""
        if (small.startsWith("video/") || small.startsWith("audio/")) return null
        if (MediaClassifier.isMediaRequest(url)) return null
        val app = context.applicationContext
        val pageHost = BrowserUrl.hostOf(pageUrl)
        val urlHost = BrowserUrl.hostOf(url)
        if (urlHost.isEmpty()) return null
        val now = System.currentTimeMillis()
        val siteRules = AdRules.all(app)
        val action = AdSiteRuleBook.find(siteRules, pageHost, AdSiteKind.SITE, now)?.action ?: AdSiteAction.DEFAULT
        if (action == AdSiteAction.ALLOW) return null
        val thirdParty = pageHost.isNotEmpty() && !AdFilter.sameSite(urlHost, pageHost)
        val policy = AdSiteRuleBook.find(siteRules, pageHost, AdSiteKind.THIRD_PARTY, now)?.action ?: AdSiteAction.DEFAULT
        val effectivePolicy = if (action == AdSiteAction.BLOCK && policy == AdSiteAction.DEFAULT) {
            AdSiteAction.BLOCK
        } else policy
        if (thirdParty && effectivePolicy == AdSiteAction.ALLOW) return null
        if (thirdParty && effectivePolicy == AdSiteAction.BLOCK && !MediaClassifier.isDirectFile(url, null)) {
            return AdBlockHit("third-party blocked for " + pageHost, "site", "thirdparty")
        }
        val shieldOn = when (action) {
            AdSiteAction.BLOCK -> true
            AdSiteAction.ALLOW -> false
            AdSiteAction.DEFAULT -> Prefs.isShieldOn(app, pageHost)
        }
        if (!shieldOn) return null
        val type = AdFilter.inferType(url, accept, isMainFrame)
        val hit = try {
            engine(app).decide(url, pageUrl, type)
        } catch (_: Throwable) {
            null
        } ?: return null
        if (!hit.blocked) return null
        return AdBlockHit(hit.rule, hit.listId, type.name, hit.redirect)
    }

    @Synchronized
    fun stats(context: Context): AdStats {
        val app = context.applicationContext
        val cached = statsCache
        if (cached != null) return cached
        val loaded = AdStatsCodec.parse(prefs(app).getString(KEY_STATS, null))
        statsCache = loaded
        return loaded
    }

    @Synchronized
    fun recordBlock(context: Context, siteHost: String, url: String, hit: AdBlockHit) {
        val app = context.applicationContext
        val trimmed = url.substringBefore('?').substringBefore('#').take(180)
        val sample = BlockSample(
            time = System.currentTimeMillis(),
            site = siteHost,
            url = trimmed,
            rule = hit.rule.take(240),
            list = hit.list,
            type = hit.type
        )
        val next = AdStatsCodec.record(stats(app), sample)
        statsCache = next
        try {
            prefs(app).edit().putString(KEY_STATS, AdStatsCodec.encode(next)).apply()
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun resetStats(context: Context) {
        val app = context.applicationContext
        statsCache = AdStats()
        try {
            prefs(app).edit().putString(KEY_STATS, AdStatsCodec.encode(AdStats())).apply()
        } catch (_: Throwable) {
        }
    }

    fun customRulesText(context: Context): String = try {
        prefs(context).getString(KEY_RULES, "") ?: ""
    } catch (_: Throwable) {
        ""
    }

    fun saveCustomRules(context: Context, text: String): CustomSave {
        val app = context.applicationContext
        val valid = ArrayList<String>()
        val errors = ArrayList<String>()
        var savedLines = 0
        val lines = text.lines()
        for ((i, raw) in lines.withIndex()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("!") || line.startsWith("[Adblock")) {
                valid.add(line)
                continue
            }
            val check = AdFilter.checkRule(line)
            if (check.ok) {
                valid.add(line)
                savedLines++
            } else {
                errors.add("Line " + (i + 1) + ": " + (check.error ?: "Invalid rule"))
            }
        }
        try {
            prefs(app).edit().putString(KEY_RULES, valid.joinToString("\n")).apply()
        } catch (_: Throwable) {
        }
        bumpVersion(app)
        return CustomSave(savedLines, errors)
    }

    fun addCustomRule(context: Context, line: String): Boolean {
        val app = context.applicationContext
        val clean = line.trim()
        if (clean.isEmpty()) return false
        val check = AdFilter.checkRule(clean)
        if (!check.ok) return false
        val existing = customRulesText(app).lines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        if (existing.contains(clean)) return true
        existing.add(clean)
        try {
            prefs(app).edit().putString(KEY_RULES, existing.joinToString("\n")).apply()
        } catch (_: Throwable) {
            return false
        }
        bumpVersion(app)
        return true
    }

    fun cosmeticCss(context: Context, pageHost: String): String {
        if (pageHost.isBlank()) return ""
        return cosmeticCssFrom(engine(context), pageHost)
    }

    fun cosmeticCssFrom(engine: FilterEngine, pageHost: String, pageUrl: String? = null): String {
        if (pageHost.isBlank()) return ""
        val selectors = engine.cosmeticSelectors(pageHost, pageUrl)
        val styles = engine.styleRulesFor(pageHost, pageUrl)
        if (selectors.isEmpty() && styles.isEmpty()) return ""
        val sb = StringBuilder()
        for (s in selectors) {
            sb.append(s).append("{display:none!important;}")
        }
        for (st in styles) sb.append(st)
        return sb.toString()
    }

    /** Scriptlets active for the page as a JSON array of [name, arg...] calls. */
    fun scriptletsJson(engine: FilterEngine, pageHost: String): String {
        val out = JSONArray()
        for (call in engine.scriptletsFor(pageHost)) {
            val inner = JSONArray()
            for (part in call) inner.put(part)
            out.put(inner)
        }
        return out.toString()
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val app = context.applicationContext
        val all = lists(app).map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveMeta(app, all)
        bumpVersion(app)
    }

    fun updateList(context: Context, id: String): ListUpdateResult {
        val app = context.applicationContext
        val list = lists(app).firstOrNull { it.id == id }
            ?: return ListUpdateResult(id, id, false, 0, false, "Unknown list")
        if (list.builtin || list.id == BASE_ID) {
            val count = baseParsed(app).ruleCount
            return ListUpdateResult(id, list.name, true, count, false, null)
        }
        val urls = ArrayList<String>()
        if (list.url.isNotBlank()) urls.add(list.url)
        if (list.mirror.isNotBlank() && list.mirror != list.url) urls.add(list.mirror)
        if (urls.isEmpty()) {
            saveError(app, id, "No URL for this list")
            return ListUpdateResult(id, list.name, false, list.ruleCount, false, "No URL for this list")
        }
        var lastError = "Update failed"
        for (u in urls) {
            val res = fetch(u, list.lastModified)
            if (res.notModified) {
                updateMeta(app, id) { it.copy(lastUpdate = System.currentTimeMillis(), error = "") }
                bumpVersion(app)
                return ListUpdateResult(id, list.name, true, list.ruleCount, true, null)
            }
            val body = res.body
            if (body == null) {
                lastError = res.error ?: "Update failed"
                continue
            }
            val parsed = AdFilter.parseList(id, body)
            if (parsed.ruleCount < 20) {
                lastError = "Not a filter list"
                continue
            }
            val ok = writeListFile(app, id, body)
            if (!ok) {
                lastError = "Could not save the list"
                continue
            }
            updateMeta(app, id) {
                it.copy(
                    ruleCount = parsed.ruleCount,
                    lastUpdate = System.currentTimeMillis(),
                    lastModified = res.lastModified ?: "",
                    error = ""
                )
            }
            bumpVersion(app)
            return ListUpdateResult(id, list.name, true, parsed.ruleCount, false, null)
        }
        saveError(app, id, lastError)
        return ListUpdateResult(id, list.name, false, list.ruleCount, false, lastError)
    }

    private fun writeListFile(context: Context, id: String, text: String): Boolean {
        return try {
            val target = listFile(context, id)
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, target.name + ".tmp")
            temp.writeText(text)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                target.writeText(text)
                temp.delete()
            }
            target.isFile && target.length() > 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun updateMeta(context: Context, id: String, change: (AdList) -> AdList) {
        val all = lists(context).map { if (it.id == id) change(it) else it }
        saveMeta(context, all)
    }

    private fun saveError(context: Context, id: String, message: String) {
        updateMeta(context, id) { it.copy(error = message.take(120)) }
    }

    fun updateEnabled(context: Context, force: Boolean): List<ListUpdateResult> {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val results = ArrayList<ListUpdateResult>()
        for (l in lists(app)) {
            if (l.builtin || l.id == BASE_ID || !l.enabled) continue
            val due = force || l.lastUpdate == 0L || now - l.lastUpdate > UPDATE_INTERVAL_MS
            if (!due) continue
            results.add(updateList(app, l.id))
        }
        return results
    }

    fun updateDue(context: Context): List<ListUpdateResult> = updateEnabled(context, false)

    fun addCustomList(context: Context, rawUrl: String): ListUpdateResult {
        val app = context.applicationContext
        val url = rawUrl.trim()
        if (!BrowserUrl.isHttp(url)) {
            return ListUpdateResult("", "Custom list", false, 0, false, "Enter an http or https URL")
        }
        val host = BrowserUrl.hostOf(url)
        if (host.isEmpty()) return ListUpdateResult("", "Custom list", false, 0, false, "Invalid URL")
        val existing = lists(app)
        if (existing.any { it.url == url }) {
            return ListUpdateResult("", "Custom list", false, 0, false, "List already added")
        }
        var n = 1
        while (existing.any { it.id == "custom_$n" }) n++
        val id = "custom_$n"
        val list = AdList(id, host, url, "", false, true, 0, 0L, "", "")
        saveMeta(app, existing + list)
        bumpVersion(app)
        return updateList(app, id)
    }

    fun removeList(context: Context, id: String): Boolean {
        val app = context.applicationContext
        if (id == BASE_ID || id == EASYLIST_ID || id == EASYPRIVACY_ID) return false
        val all = lists(app)
        if (all.none { it.id == id }) return false
        saveMeta(app, all.filterNot { it.id == id })
        try {
            listFile(app, id).delete()
        } catch (_: Throwable) {
        }
        bumpVersion(app)
        return true
    }

    private fun fetch(url: String, lastModified: String?): FetchOut {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", AppInfo.userAgent())
            conn.setRequestProperty("Accept-Encoding", "gzip")
            conn.setRequestProperty("Accept", "text/plain,*/*")
            if (!lastModified.isNullOrBlank()) conn.setRequestProperty("If-Modified-Since", lastModified)
            val code = conn.responseCode
            if (code == 304) return FetchOut(code, null, lastModified, null, true)
            if (code !in 200..299) return FetchOut(code, null, null, "HTTP $code", false)
            val encoding = conn.contentEncoding?.lowercase(Locale.US) ?: ""
            val raw = conn.inputStream
            val stream = if (encoding.contains("gzip")) GZIPInputStream(raw) else raw
            val bytes = stream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_LIST_BYTES) throw RuntimeException("List too large")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            val text = String(bytes, Charsets.UTF_8)
            FetchOut(code, text, conn.getHeaderField("Last-Modified"), null, false)
        } catch (t: Throwable) {
            val msg = t.message?.take(120) ?: "Network error"
            FetchOut(0, null, null, msg, false)
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
