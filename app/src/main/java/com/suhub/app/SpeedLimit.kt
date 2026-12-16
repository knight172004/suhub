package com.suhub.app

/**
 * Speed limit decisions, kept free of Android types so they can be unit tested.
 * The stored value is in KB/s (0 = unlimited), applied to each download separately.
 */
object SpeedLimit {
    const val UNLIMITED = 0
    val choices: List<Int> = listOf(0, 512, 1024, 2048, 5120)

    fun label(kbps: Int): String = when {
        kbps <= 0 -> "Unlimited"
        kbps >= 1024 && kbps % 1024 == 0 -> (kbps / 1024).toString() + " MB/s"
        kbps >= 1024 -> String.format(java.util.Locale.US, "%.1f MB/s", kbps / 1024.0)
        else -> kbps.toString() + " KB/s"
    }

    /** The value for yt-dlp's --limit-rate, or null when there is no limit. */
    fun ytdlpArg(kbps: Int): String? {
        if (kbps <= 0) return null
        return kbps.toString() + "K"
    }

    /** Bytes per second for a limit in KB/s, or 0 when unlimited. */
    fun bytesPerSec(kbps: Int): Long = if (kbps <= 0) 0L else kbps.toLong() * 1024L

    /**
     * How many milliseconds to pause after downloading [downloadedBytes] in [elapsedMs],
     * so the average stays at or under [bytesPerSec]. 0 means no pause is needed.
     */
    fun pauseMs(downloadedBytes: Long, elapsedMs: Long, bytesPerSec: Long): Long {
        if (bytesPerSec <= 0L || downloadedBytes <= 0L) return 0L
        val targetMs = downloadedBytes * 1000L / bytesPerSec
        return (targetMs - elapsedMs).coerceAtLeast(0L)
    }
}
