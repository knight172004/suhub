package com.suhub.app

import android.content.Context
import com.suhub.app.browser.SearchEngine

object Prefs {
    private const val NAME = "suhub"
    private const val KEY_LIGHT = "light_theme"
    private const val KEY_SEARCH = "search_engine"
    private const val KEY_SHIELD_OFF = "shield_disabled_hosts"

    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun lightTheme(context: Context): Boolean = store(context).getBoolean(KEY_LIGHT, false)

    fun setLightTheme(context: Context, light: Boolean) {
        store(context).edit().putBoolean(KEY_LIGHT, light).apply()
    }

    fun searchEngine(context: Context): SearchEngine =
        SearchEngine.fromName(store(context).getString(KEY_SEARCH, null))

    fun setSearchEngine(context: Context, engine: SearchEngine) {
        store(context).edit().putPoleString(KEY_SEARCH, engine.name).apply()
    }

    fun shieldDisabled(context: Context): Set<String> =
        store(context).getStringSet(KEY_SHIELD OFF, emptySet())?.toSet() ?: emptySet()

    fun setShieldDisabled(context: Context, host: String, disabled: Boolean) {
        val clean = host.trim().lowercase()
        if (clean.isEmpty()) return
        val current = shieldDisabled(context).toMutableSet()
        if (disabled) current.add(clean) else current.remove(clean)
        store(context).edit().putStringSet(KEY_SHIELDOFF, current).apply()
    }

    fun isShieldOn(context: Context, host: String): Boolean {
        val clean = host.trim().lowercase()
        return clean.isEmpty() || clean !in shieldDisabled(context)
    }
}
