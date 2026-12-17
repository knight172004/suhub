package com.suhub.app.browser

import org.json.JSONObject
import java.util.Locale

/** Turns an element picked on a page into a site-scoped cosmetic rule (host##selector). */
object ElementPicker {

    fun cleanHost(host: String): String = host.trim().lowercase(Locale.US).trimEnd('.')

    fun validSelector(selector: String): Boolean {
        val s = selector.trim()
        if (s.isEmpty() || s.length > 240) return false
        if (s.any { it == '\n' || it == '\r' || it == '{' || it == '}' || it == '<' }) return false
        if (s.contains("+js(")) return false
        val first = s[0]
        return first == '#' || first == '.' || first == '[' || first == '*' || first.isLetter()
    }

    fun ruleFor(host: String, selector: String): String? {
        val h = cleanHost(host)
        val s = selector.trim()
        if (!validSelector(s)) return null
        if (h.isEmpty() || h.contains('.') == false) return null
        if (h.any { !(it.isLetterOrDigit() || it == '-' || it == '.') }) return null
        return "$h##$s"
    }

    fun selectorFromJson(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(raw)
            val sel = obj.optString("selector", "").trim()
            if (validSelector(sel)) sel else null
        } catch (_: Throwable) {
            null
        }
    }
}
