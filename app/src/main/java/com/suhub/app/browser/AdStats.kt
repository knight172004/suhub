package com.suhub.app.browser

import org.json.JSONArray
import org.json.JSONObject

data class BlockSample(
    val time: Long,
    val site: String,
    val url: String,
    val rule: String,
    val list: String,
    val type: String
)

data class AdStats(
    val total: Long = 0L,
    val perSite: Map<String, Long> = emptyMap(),
    val recent: List<BlockSample> = emptyList()
)

/** Local-only record of real blocked requests: running total, per-site counts and recent rule hits. */
object AdStatsCodec {
    const val MAX_RECENT = 40
    const val MAX_SITES = 300

    fun parse(raw: String?): AdStats {
        if (raw.isNullOrBlank()) return AdStats()
        return try {
            val obj = JSONObject(raw)
            val total = obj.optLong("total", 0L).coerceAtLeast(0L)
            val sites = LinkedHashMap<String, Long>()
            val sitesObj = obj.optJSONObject("sites")
            if (sitesObj != null) {
                val keys = sitesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = sitesObj.optLong(k, 0L)
                    if (k.isNotBlank() && v > 0L) sites[k] = v
                }
            }
            val recent = ArrayList<BlockSample>()
            val arr = obj.optJSONArray("recent")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    recent.add(
                        BlockSample(
                            time = o.optLong("time", 0L),
                            site = o.optString("site", ""),
                            url = o.optString("url", ""),
                            rule = o.optString("rule", ""),
                            list = o.optString("list", ""),
                            type = o.optString("type", "")
                        )
                    )
                }
            }
            AdStats(total, sites, recent)
        } catch (_: Throwable) {
            AdStats()
        }
    }

    fun encode(stats: AdStats): String {
        val obj = JSONObject()
        obj.put("total", stats.total)
        val sites = JSONObject()
        val sorted = stats.perSite.entries.sortedByDescending { it.value }.take(MAX_SITES)
        for (e in sorted) sites.put(e.key, e.value)
        obj.put("sites", sites)
        val arr = JSONArray()
        for (s in stats.recent.take(MAX_RECENT)) {
            val o = JSONObject()
            o.put("time", s.time)
            o.put("site", s.site)
            o.put("url", s.url)
            o.put("rule", s.rule)
            o.put("list", s.list)
            o.put("type", s.type)
            arr.put(o)
        }
        obj.put("recent", arr)
        return obj.toString()
    }

    fun record(stats: AdStats, sample: BlockSample): AdStats {
        val total = stats.total + 1L
        val sites = LinkedHashMap(stats.perSite)
        val siteKey = sample.site.ifBlank { "-" }
        sites[siteKey] = (sites[siteKey] ?: 0L) + 1L
        val trimmedSites = if (sites.size > MAX_SITES) {
            sites.entries.sortedByDescending { it.value }.take(MAX_SITES).associate { it.key to it.value }
        } else sites
        val recent = ArrayList<BlockSample>(MAX_RECENT)
        recent.add(sample)
        for (s in stats.recent) {
            if (recent.size >= MAX_RECENT) break
            recent.add(s)
        }
        return AdStats(total, trimmedSites, recent)
    }
}
