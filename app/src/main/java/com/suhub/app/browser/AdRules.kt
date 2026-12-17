package com.suhub.app.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class AdSiteKind { SITE, THIRD_PARTY }

enum class AdSiteAction { DEFAULT, ALLOW, BLOCK }

/** One per-site ad blocking rule: allowlist (ads allowed) or blocklist (strict), temporary or permanent. */
data class AdSiteRule(
    val host: String,
    val kind: AdSiteKind,
    val action: AdSiteAction,
    val permanent: Boolean,
    val expiresAt: Long
)

/** Pure rule book for per-site ad rules: matching, replacing and JSON round trip. */
object AdSiteRuleBook {

    const val TEMP_TTL_MS = 30 * 60 * 1000L

    fun normalizeHost(host: String): String = host.trim().lowercase(Locale.US).trimEnd('.')

    fun matches(ruleHost: String, host: String): Boolean {
        val rh = normalizeHost(ruleHost)
        var h = normalizeHost(host)
        if (rh.isEmpty() || h.isEmpty()) return false
        if (rh == h) return true
        var dot = h.indexOf('.')
        while (dot > 0) {
            h = h.substring(dot + 1)
            if (rh == h) return true
            dot = h.indexOf('.')
        }
        return false
    }

    fun active(rules: List<AdSiteRule>, now: Long): List<AdSiteRule> =
        rules.filter { it.permanent || it.expiresAt > now }

    fun find(rules: List<AdSiteRule>, host: String, kind: AdSiteKind, now: Long): AdSiteRule? {
        val clean = normalizeHost(host)
        if (clean.isEmpty()) return null
        return active(rules, now)
            .filter { it.kind == kind && matches(it.host, clean) }
            .maxByOrNull { it.host.length }
    }

    fun put(rules: List<AdSiteRule>, rule: AdSiteRule): List<AdSiteRule> {
        val clean = normalizeHost(rule.host)
        if (clean.isEmpty()) return rules
        val kept = rules.filterNot { normalizeHost(it.host) == clean && it.kind == rule.kind }
        if (rule.action == AdSiteAction.DEFAULT) return kept
        return kept + rule.copy(host = clean)
    }

    fun removeSite(rules: List<AdSiteRule>, host: String): List<AdSiteRule> {
        val clean = normalizeHost(host)
        if (clean.isEmpty()) return rules
        return rules.filterNot { normalizeHost(it.host) == clean }
    }

    fun parse(raw: String?): List<AdSiteRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<AdSiteRule>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val host = normalizeHost(o.optString("host", ""))
                if (host.isEmpty()) continue
                val kind = try {
                    AdSiteKind.valueOf(o.optString("kind", "SITE"))
                } catch (_: Throwable) {
                    AdSiteKind.SITE
                }
                val action = try {
                    AdSiteAction.valueOf(o.optString("action", "DEFAULT"))
                } catch (_: Throwable) {
                    AdSiteAction.DEFAULT
                }
                out.add(
                    AdSiteRule(
                        host = host,
                        kind = kind,
                        action = action,
                        permanent = o.optBoolean("permanent", true),
                        expiresAt = o.optLong("expiresAt", 0L)
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun encode(rules: List<AdSiteRule>): String {
        val arr = JSONArray()
        for (r in rules) {
            val o = JSONObject()
            o.put("host", r.host)
            o.put("kind", r.kind.name)
            o.put("action", r.action.name)
            o.put("permanent", r.permanent)
            o.put("expiresAt", r.expiresAt)
            arr.put(o)
        }
        return arr.toString()
    }
}

/** Stored per-site ad blocking rules, kept as one local preference file like the other browser site switches. */
object AdRules {
    private const val FILE = "suhub_ad_site_rules"
    private const val KEY = "rules"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Synchronized
    fun all(context: Context): List<AdSiteRule> =
        AdSiteRuleBook.parse(prefs(context).getString(KEY, "[]"))

    @Synchronized
    private fun save(context: Context, rules: List<AdSiteRule>) {
        try {
            prefs(context).edit().putString(KEY, AdSiteRuleBook.encode(rules)).apply()
        } catch (_: Throwable) {
        }
    }

    fun decision(context: Context, host: String, kind: AdSiteKind, now: Long = System.currentTimeMillis()): AdSiteAction =
        AdSiteRuleBook.find(all(context), host, kind, now)?.action ?: AdSiteAction.DEFAULT

    fun action(context: Context, host: String, now: Long = System.currentTimeMillis()): AdSiteAction =
        decision(context, host, AdSiteKind.SITE, now)

    fun thirdParty(context: Context, host: String, now: Long = System.currentTimeMillis()): AdSiteAction =
        decision(context, host, AdSiteKind.THIRD_PARTY, now)

    @Synchronized
    fun set(
        context: Context,
        host: String,
        kind: AdSiteKind,
        action: AdSiteAction,
        permanent: Boolean,
        now: Long = System.currentTimeMillis()
    ) {
        val clean = AdSiteRuleBook.normalizeHost(host)
        if (clean.isEmpty()) return
        val rule = AdSiteRule(
            host = clean,
            kind = kind,
            action = action,
            permanent = permanent,
            expiresAt = if (permanent) 0L else now + AdSiteRuleBook.TEMP_TTL_MS
        )
        save(context, AdSiteRuleBook.put(all(context), rule))
    }

    @Synchronized
    fun resetSite(context: Context, host: String) {
        save(context, AdSiteRuleBook.removeSite(all(context), host))
    }

    @Synchronized
    fun resetAll(context: Context) {
        save(context, emptyList())
    }

    fun summary(context: Context, host: String, kind: AdSiteKind, now: Long = System.currentTimeMillis()): String {
        val r = AdSiteRuleBook.find(all(context), host, kind, now) ?: return "Default"
        val label = when (r.action) {
            AdSiteAction.ALLOW -> if (kind == AdSiteKind.THIRD_PARTY) "Allowed" else "Ads allowed"
            AdSiteAction.BLOCK -> if (kind == AdSiteKind.THIRD_PARTY) "Blocked" else "Site blocked (strict)"
            AdSiteAction.DEFAULT -> "Default"
        }
        return if (r.permanent) label else "$label (temporary)"
    }
}
