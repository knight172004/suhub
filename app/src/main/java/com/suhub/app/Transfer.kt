package com.suhub.app

import java.util.Locale

/**
 * Speed samples, smoothed speed and ETA estimates, kept free of Android types so they can be
 * unit tested on the JVM. All speeds are bytes per second.
 */
object Transfer {
    const val MAX_SAMPLES = 40
    const val WINDOW_MS = 4000L
    private const val ROLLING_POINTS = 5

    data class Point(val atMs: Long, val bytes: Long)

    /** Bytes per second over the trailing window of samples. 0 when there is nothing to measure. */
    fun speedBps(points: List<Point>): Long {
        if (points.size < 2) return 0L
        val last = points.last()
        var first = points.first()
        for (p in points) {
            if (last.atMs - p.atMs in 0..WINDOW_MS && p.atMs < last.atMs) {
                first = p
                break
            }
        }
        val dt = last.atMs - first.atMs
        if (dt <= 0L) return 0L
        val delta = last.bytes - first.bytes
        if (delta <= 0L) return 0L
        return delta * 1000L / dt
    }

    /** Seconds left at [bps], or -1 when the total is unknown or there is no speed yet. */
    fun etaSeconds(totalBytes: Long, doneBytes: Long, bps: Long): Long {
        if (totalBytes <= 0L || doneBytes <= 0L) return -1L
        val left = totalBytes - doneBytes
        if (left <= 0L) return 0L
        if (bps <= 0L) return -1L
        return left / bps
    }

    /** Average of the last few speed samples, used where only a line speed is known. */
    fun rollingBps(samples: List<Long>): Long {
        if (samples.isEmpty()) return 0L
        val tail = samples.takeLast(ROLLING_POINTS).filter { it > 0L }
        if (tail.isEmpty()) return 0L
        return tail.sum() / tail.size
    }

    fun pushSample(samples: List<Long>, bps: Long): List<Long> {
        val clean = bps.coerceAtLeast(0L)
        val next = samples + clean
        return if (next.size > MAX_SAMPLES) next.takeLast(MAX_SAMPLES) else next
    }

    /** Parses labels like "1.2MiB/s", "850KiB/s" or "2.00MB/s" into bytes per second. */
    fun bpsFromLabel(label: String?): Long {
        val raw = label?.trim().orEmpty()
        if (raw.isEmpty()) return 0L
        val match = LABEL.find(raw) ?: return 0L
        val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val unit = match.groupValues[2].uppercase(Locale.US)
        val power = when (unit.firstOrNull()) {
            'K' -> 1024.0
            'M' -> 1024.0 * 1024.0
            'G' -> 1024.0 * 1024.0 * 1024.0
            else -> 1.0
        }
        return (value * power).toLong().coerceAtLeast(0L)
    }

    fun rate(bps: Long): String = if (bps <= 0L) "" else human(bps) + "/s"

    fun human(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        return when {
            bytes < kb -> "$bytes B"
            bytes < kb * kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            bytes < kb * kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
            else -> String.format(Locale.US, "%.2f GB", bytes / (kb * kb * kb))
        }
    }

    private val LABEL = Regex("""([0-9]+(?:\.[0-9]+)?)\s*([KMG]?i?B)\s*/\s*s?""", RegexOption.IGNORE_CASE)
}

/** Collects progress points for one running download and answers speed and ETA. */
class ProgressMeter(private val totalBytes: Long) {
    private val points = ArrayList<Transfer.Point>()

    data class Snapshot(val bps: Long, val etaSeconds: Long)

    @Synchronized
    fun snapshot(doneBytes: Long, nowMs: Long): Snapshot {
        points.add(Transfer.Point(nowMs, doneBytes))
        while (points.size > 2 && nowMs - points[1].atMs > Transfer.WINDOW_MS) {
            points.removeAt(0)
        }
        val bps = Transfer.speedBps(points)
        return Snapshot(bps, Transfer.etaSeconds(totalBytes, doneBytes, bps))
    }
}
