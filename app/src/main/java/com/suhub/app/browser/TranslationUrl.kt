package com.suhub.app.browser

import java.util.Locale

/** Builds the Google Translate web proxy link for a page so the tab keeps reading in place. */
object TranslationUrl {
    val languages: List<Pair<String, String>> = listOf(
        "en" to "English",
        "ar" to "Arabic",
        "fr" to "French",
        "de" to "German",
        "es" to "Spanish",
        "it" to "Italian",
        "pt" to "Portuguese",
        "ru" to "Russian",
        "tr" to "Turkish",
        "hi" to "Hindi",
        "id" to "Indonesian",
        "fa" to "Persian",
        "ur" to "Urdu"
    )

    fun languageLabel(code: String): String =
        languages.firstOrNull { it.first == code }?.second ?: code

    fun isValidLanguage(code: String): Boolean =
        languages.any { it.first == code.trim().lowercase(Locale.US) }

    fun proxyHost(host: String): String {
        val clean = host.trim().lowercase(Locale.US).trimEnd('.')
        if (clean.isEmpty()) return ""
        val dashed = clean.replace("-", "--").replace(".", "-")
        return dashed + ".translate.goog"
    }

    /** The translated version of [pageUrl] in [lang], or empty when the link cannot be translated. */
    fun build(pageUrl: String, lang: String): String {
        if (!BrowserUrl.isHttp(pageUrl)) return ""
        val code = lang.trim().lowercase(Locale.US)
        if (code.isEmpty()) return ""
        val host = BrowserUrl.hostOf(pageUrl)
        val proxy = proxyHost(host)
        if (proxy.isEmpty()) return ""
        val rest = pageUrl.substringAfter("://", pageUrl)
        val slash = rest.indexOf('/')
        val pathAndQuery = if (slash >= 0) rest.substring(slash) else "/"
        val basePath = pathAndQuery.substringBefore('#').ifEmpty { "/" }
        val path = basePath.substringBefore('?')
        val query = basePath.substringAfter('?', "")
        val kept = query.split('&')
            .filter { it.isNotBlank() && !it.startsWith("_x_tr_") }
            .toMutableList()
        kept.add("_x_tr_sl=auto")
        kept.add("_x_tr_tl=" + code)
        kept.add("_x_tr_hl=en")
        val pathPart = if (path.startsWith("/")) path else "/$path"
        return "https://$proxy$pathPart?" + kept.joinToString("&")
    }
}
