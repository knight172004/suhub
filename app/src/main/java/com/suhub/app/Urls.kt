package com.suhub.app

object Urls {
    private val pattern = Regex("""https?://[^\s"'<>]+""")

    fun first(raw: String?): String? = all(raw).firstOrNull()

    fun all(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        pattern.findAll(raw).forEach { match ->
            val clean = match.value.trim().trimEnd('.', ',', ')', ']', '"', '\'')
            if (isUrl(clean)) out.add(clean)
        }
        return out.toList()
    }

    fun isUrl(value: String): Boolean {
        val trimmed = value.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return false
        val host = trimmed.substringAfter("://").substringBefore("/").substringBefore("?").substringBefore("#")
        return host.isNotBlank() && !host.startsWith(".")
    }
}
