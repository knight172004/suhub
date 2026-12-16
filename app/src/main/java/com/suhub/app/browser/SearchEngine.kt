package com.suhub.app.browser

import java.net.URLEncoder

enum class SearchEngine(val label: String, val template: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    STARTPAGE("Startpage", "https://www.startpage.com/sp/search?query=%s"),
    YANDEX("Yandex", "https://yandex.com/search/?text=%s"),
    YOUTUBE("YouTube", "https://www.youtube.com/results?search_query=%s");

    fun searchUrl(query: String): String = template.format(encode(query.trim()))

    companion object {
        fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

        fun fromName(name: String?): SearchEngine =
            values().firstOrNull { it.name == name } ?: GOOGLE
    }
}
