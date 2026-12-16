package com.suhub.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON format for backing up the app's settings and queue links. Pure JVM code so the
 * serialization and validation can be unit tested; Android file access lives in Backups.
 */
object BackupCodec {
    const val MARKER = "suhub-backup"
    const val VERSION = 1

    data class Settings(
        val lightTheme: Boolean,
        val searchEngine: String,
        val shieldDisabled: List<String>,
        val speedLimitKbps: Int,
        val fragments: Int,
        val wifiOnly: Boolean,
        val filenameTemplate: String,
        val subtitleLangs: List<String>,
        val subtitleEmbed: Boolean,
        val audioContainer: String,
        val scheduleMinutes: Int,
        val privateFolder: Boolean
    )

    data class Link(
        val url: String,
        val mode: String,
        val formatId: String?,
        val title: String,
        val quality: String,
        val audioContainer: String,
        val direct: Boolean,
        val referer: String,
        val userAgent: String,
        val cookie: String,
        val cookieHost: String
    )

    data class Data(val settings: Settings, val links: List<Link>)

    fun encode(settings: Settings, links: List<Link>): String {
        val root = JSONObject()
        root.put("marker", MARKER)
        root.put("version", VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        val s = JSONObject()
        s.put("lightTheme", settings.lightTheme)
        s.put("searchEngine", settings.searchEngine)
        s.put("shieldDisabled", JSONArray(settings.shieldDisabled))
        s.put("speedLimitKbps", settings.speedLimitKbps)
        s.put("fragments", settings.fragments)
        s.put("wifiOnly", settings.wifiOnly)
        s.put("filenameTemplate", settings.filenameTemplate)
        s.put("subtitleLangs", JSONArray(settings.subtitleLangs))
        s.put("subtitleEmbed", settings.subtitleEmbed)
        s.put("audioContainer", settings.audioContainer)
        s.put("scheduleMinutes", settings.scheduleMinutes)
        s.put("privateFolder", settings.privateFolder)
        root.put("settings", s)
        val arr = JSONArray()
        links.forEach { link ->
            val o = JSONObject()
            o.put("url", link.url)
            o.put("mode", link.mode)
            if (link.formatId != null) o.put("formatId", link.formatId) else o.put("formatId", JSONObject.NULL)
            o.put("title", link.title)
            o.put("quality", link.quality)
            o.put("audioContainer", link.audioContainer)
            o.put("direct", link.direct)
            o.put("referer", link.referer)
            o.put("userAgent", link.userAgent)
            o.put("cookie", link.cookie)
            o.put("cookieHost", link.cookieHost)
            arr.put(o)
        }
        root.put("links", arr)
        return root.toString()
    }

    /** Returns null when the file is not a valid Suhub backup; nothing is applied in that case. */
    fun decode(raw: String?): Data? {
        if (raw.isNullOrBlank()) return null
        val root = try {
            JSONObject(raw)
        } catch (_: Throwable) {
            return null
        }
        if (root.optString("marker", "") != MARKER) return null
        val version = root.opt("version") as? Number ?: return null
        if (version.toInt() != VERSION) return null
        val s = root.optJSONObject("settings") ?: return null
        val settings = try {
            readSettings(s)
        } catch (_: Throwable) {
            return null
        }
        val linkArr = root.optJSONArray("links") ?: return null
        val links = ArrayList<Link>()
        for (i in 0 until linkArr.length()) {
            val o = linkArr.optJSONObject(i) ?: continue
            val url = (o.opt("url") as? String)?.trim().orEmpty()
            if (url.isEmpty()) continue
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            val mode = if (o.optString("mode", "VIDEO") == "AUDIO") "AUDIO" else "VIDEO"
            val formatId = if (o.isNull("formatId")) null else o.optString("formatId", "").ifBlank { null }
            val container = o.optString("audioContainer", "mp3").let {
                if (it in setOf("m4a", "mp3", "opus", "flac")) it else "mp3"
            }
            links.add(
                Link(
                    url = url,
                    mode = mode,
                    formatId = formatId,
                    title = o.optString("title", ""),
                    quality = o.optString("quality", ""),
                    audioContainer = container,
                    direct = o.optBoolean("direct", false),
                    referer = o.optString("referer", ""),
                    userAgent = o.optString("userAgent", ""),
                    cookie = o.optString("cookie", ""),
                    cookieHost = o.optString("cookieHost", "")
                )
            )
        }
        return Data(settings, links)
    }

    private fun readSettings(o: JSONObject): Settings {
        fun bool(key: String): Boolean {
            val v = o.opt(key)
            if (v !is Boolean) throw IllegalArgumentException(key)
            return v
        }

        fun int(key: String): Int {
            val v = o.opt(key)
            if (v !is Number) throw IllegalArgumentException(key)
            return v.toInt()
        }

        fun str(key: String): String {
            val v = o.opt(key)
            if (v !is String) throw IllegalArgumentException(key)
            return v
        }

        fun strList(key: String): List<String> {
            val a = o.optJSONArray(key) ?: throw IllegalArgumentException(key)
            val out = ArrayList<String>()
            for (i in 0 until a.length()) {
                val v = a.opt(i)
                if (v !is String) throw IllegalArgumentException(key)
                out.add(v)
            }
            return out
        }

        val container = str("audioContainer")
        val schedule = int("scheduleMinutes")
        return Settings(
            lightTheme = bool("lightTheme"),
            searchEngine = str("searchEngine"),
            shieldDisabled = strList("shieldDisabled"),
            speedLimitKbps = int("speedLimitKbps").coerceAtLeast(0),
            fragments = Fragments.normalize(int("fragments")),
            wifiOnly = bool("wifiOnly"),
            filenameTemplate = Templates.normalize(str("filenameTemplate")),
            subtitleLangs = strList("subtitleLangs"),
            subtitleEmbed = bool("subtitleEmbed"),
            audioContainer = if (container in setOf("m4a", "mp3", "opus", "flac")) container else "mp3",
            scheduleMinutes = if (schedule < 0) ScheduleTime.OFF else schedule % 1440,
            privateFolder = bool("privateFolder")
        )
    }
}
