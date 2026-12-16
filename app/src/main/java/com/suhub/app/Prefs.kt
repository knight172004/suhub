package com.suhub.app

import android.content.Context

object Prefs {
    private const val NAME = "suhub"
    private const val KEY_LIGHT = "light_theme"

    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun lightTheme(context: Context): Boolean = store(context).getBoolean(KEY_LIGHT, false)

    fun setLightTheme(context: Context, light: Boolean) {
        store(context).edit().putBoolean(KEY_LIGHT, light).apply()
    }
}
