package com.suhub.app

import java.util.Locale

/**
 * Attribute parser shared by our HLS and DASH readers and by the page media detector:
 * reads key="value" pairs (quoted or unquoted) and upper-cases the keys.
 */
object ManifestAttrs {
    private val re = Regex("""([A-Za-z0-9:_-]+)\s*=\s*(?:"([^"]*)"|([^,\s>]*))""")

    fun of(raw: String): Map<String, String> {
        val out = HashMap<String, String>()
        re.findAll(raw).forEach { m ->
            val key = m.groupValues[1].uppercase(Locale.US)
            val value = m.groupValues[2].ifEmpty { m.groupValues[3] }
            if (!out.containsKey(key)) out[key] = value
        }
        return out
    }
}
