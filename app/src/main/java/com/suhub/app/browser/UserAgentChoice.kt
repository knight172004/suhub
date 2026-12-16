package com.suhub.app.browser

/** Picks the user agent for a page load: desktop mode beats a custom string beats the WebView default. */
object UserAgentChoice {
    const val DESKTOP =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    fun resolve(desktop: Boolean, custom: String, defaultUa: String): String {
        if (desktop) return DESKTOP
        val trimmed = custom.trim()
        if (trimmed.isNotEmpty()) return trimmed
        return defaultUa
    }
}
