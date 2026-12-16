package com.suhub.app.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** One per-site allow/block choice for redirects or pop-ups, temporary or permanent. */
data class GuardRule(
    val host: String,
    val kind: GuardKind,
    val action: GuardRuleAction,
    val permanent: Boolean,
    val expiresAt: Long
)

/** Pure rule book: matching, replacing and JSON round trip, testable on the JVM. */
object GuardRuleBook {

    const val TEMP_TTL_MS = 30 * 60 * 1000L

    fun normalizeHost(host: String): String = host.trim().lowercase(Locale.US).trimEnd('.')

    /** Matches the host exactly or through any parent domain. */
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

    fun active(rules: List<GuardRule>, now: Long): List<GuardRule> =
        rules.filter { it.permanent || it.expiresAt > now }

    fun find(rules: List<GuardRule>, host: String, kind: GuardKind, now: Long): GuardRule? {
        val clean = normalizeHost(host)
        if (clean.isEmpty()) return null
        return active(rules, now)
            .filter { it.kind == kind && matches(it.host, clean) }
            .maxByOrNull { it.host.length }
    }

    fun put(rules: List<GuardRule>, rule: GuardRule): List<GuardRule> {
        val clean = normalizeHost(rule.host)
        if (clean.isEmpty()) return rules
        val kept = rules.filterNot { normalizeHost(it.host) == clean && it.kind == rule.kind }
        return kept + rule.copy(host = clean)
    }

    fun removeSite(rules: List<GuardRule>, host: String): List<GuardRule> {
        val clean = normalizeHost(host)
        if (clean.isEmpty()) return rules
        return rules.filterNot { normalizeHost(it.host) == clean }
    }

    fun parse(raw: String?): List<GuardRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<GuardRule>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val host = normalizeHost(o.optString("host", ""))
                if (host.isEmpty()) continue
                val kind = try {
                    GuardKind.valueOf(o.optString("kind", "REDIRECT"))
                } catch (_: Throwable) {
                    GuardKind.REDIRECT
                }
                val action = try {
                    GuardRuleAction.valueOf(o.optString("action", "ALLOW"))
                } catch (_: Throwable) {
                    GuardRuleAction.ALLOW
                }
                out.add(
                    GuardRule(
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

    fun encode(rules: List<GuardRule>): String {
        val arr = JSONArray()
        rules.forEach { r ->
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

/** Stored per-site rules, kept as one encrypted-free JSON preference like the other browser site switches. */
object GuardRules {
    private const val FILE = "suhub_guard_rules"
    private const val KEY = "rules"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Synchronized
    fun all(context: Context): List<GuardRule> =
        GuardRuleBook.parse(prefs(context).getString(KEY, "[]"))

    @Synchronized
    private fun save(context: Context, rules: List<GuardRule>) {
        try {
            prefs(context).edit().putString(KEY, GuardRuleBook.encode(rules)).apply()
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun rule(context: Context, host: String, kind: GuardKind, now: Long = System.currentTimeMillis()): GuardRule? =
        GuardRuleBook.find(all(context), host, kind, now)

    fun decision(context: Context, host: String, kind: GuardKind, now: Long = System.currentTimeMillis()): GuardRuleAction? =
        rule(context, host, kind, now)?.action

    @Synchronized
    fun set(
        context: Context,
        host: String,
        kind: GuardKind,
        action: GuardRuleAction,
        permanent: Boolean,
        now: Long = System.currentTimeMillis()
    ) {
        val clean = GuardRuleBook.normalizeHost(host)
        if (clean.isEmpty()) return
        val rule = GuardRule(
            host = clean,
            kind = kind,
            action = action,
            permanent = permanent,
            expiresAt = if (permanent) 0L else now + GuardRuleBook.TEMP_TTL_MS
        )
        save(context, GuardRuleBook.put(all(context), rule))
    }

    @Synchronized
    fun resetSite(context: Context, host: String) {
        save(context, GuardRuleBook.removeSite(all(context), host))
    }

    @Synchronized
    fun resetAll(context: Context) {
        save(context, emptyList())
    }

    fun count(context: Context, now: Long = System.currentTimeMillis()): Int =
        GuardRuleBook.active(all(context), now).size

    fun summary(context: Context, host: String, kind: GuardKind, now: Long = System.currentTimeMillis()): String {
        val r = rule(context, host, kind, now) ?: return "Ask"
        val label = if (r.action == GuardRuleAction.BLOCK) "Blocked" else "Allowed"
        return if (r.permanent) label else "$label (temporary)"
    }
}
