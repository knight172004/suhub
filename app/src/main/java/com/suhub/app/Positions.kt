package com.suhub.app

import android.content.Context

/** Remembered playback position per file, kept in SharedPreferences. */
object Positions {
    private const val STORE = "positions"

    fun get(context: Context, key: String): Long {
        if (key.isEmpty()) return 0L
        return try {
            context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE).getLong(key, 0L)
        } catch (_: Throwable) {
            0L
        }
    }

    fun save(context: Context, key: String, positionMs: Long, durationMs: Long) {
        if (key.isEmpty()) return
        val clean = Resume.positionToSave(positionMs, durationMs)
        val prefs = context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        if (clean <= 0L) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putLong(key, clean).apply()
        }
    }
}

object Resume {
    /** A position under 2s or within 5s of the end starts the file over instead of resuming. */
    fun positionToSave(positionMs: Long, durationMs: Long): Long {
        if (positionMs < 2000L) return 0L
        if (durationMs > 0L && positionMs >= durationMs - 5000L) return 0L
        return positionMs
    }

    /** Where to start playback from given a stored position and the file's duration. */
    fun startAt(savedMs: Long, durationMs: Long): Long = positionToSave(savedMs, durationMs)
}
