package com.suhub.app

import java.util.Locale

object Format {
    fun duration(seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun percent(progress: Float): String = "${(progress.coerceIn(0f, 1f) * 100f).toInt()}%"
}
