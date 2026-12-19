package com.suhub.app

import android.content.Context

/** Engine update and file name preferences, kept in the same store as the rest of the app settings. */
object AppSettings {
    private const val NAME = "suhub"
    private const val KEY_ENGINE_CHANNEL = "engine_channel"
    private const val KEY_ENGINE_AUTO_UPDATE = "engine_auto_update"
    private const val KEY_RESTRICT_FILENAMES = "restrict_filenames"

    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** Which yt-dlp channel the engine follows: stable or nightly. */
    fun engineChannel(context: Context): String =
        EngineSettings.channel(store(context).getString(KEY_ENGINE_CHANNEL, EngineSettings.STABLE))

    fun setEngineChannel(context: Context, channel: String) {
        store(context).edit().putString(KEY_ENGINE_CHANNEL, EngineSettings.channel(channel)).apply()
    }

    /** How often the engine checks for an update on its own: off, daily, weekly or monthly. */
    fun engineAutoUpdate(context: Context): String =
        EngineSettings.interval(store(context).getString(KEY_ENGINE_AUTO_UPDATE, EngineSettings.AUTO_WEEKLY))

    fun setEngineAutoUpdate(context: Context, interval: String) {
        store(context).edit().putString(KEY_ENGINE_AUTO_UPDATE, EngineSettings.interval(interval)).apply()
    }

    /** When on, saved file names are limited to ASCII letters, digits, dot, underscore and hyphen. */
    fun restrictFilenames(context: Context): Boolean =
        store(context).getBoolean(KEY_RESTRICT_FILENAMES, false)

    fun setRestrictFilenames(context: Context, value: Boolean) {
        store(context).edit().putBoolean(KEY_RESTRICT_FILENAMES, value).apply()
    }
}
