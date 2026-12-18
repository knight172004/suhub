package com.suhub.app

/** One byte range of a split direct download. */
data class Segment(val index: Int, val start: Long, val end: Long) {
    val length: Long get() = end - start + 1L
}

/**
 * Plans HTTP Range downloads for direct files. Kept free of Android and network types so the
 * splitting, resuming and reassembly rules can be unit tested.
 */
object Segments {
    const val MIN_TOTAL = 1024L * 1024L
    const val MIN_SEGMENT = 512L * 1024L
    const val MAX_SEGMENTS = 30
    const val MAX_ATTEMPTS = 3

    /** Whether a file of [total] bytes that answered a range request should be split into [count] parts. */
    fun shouldSplit(total: Long, acceptsRanges: Boolean, count: Int): Boolean {
        if (!acceptsRanges) return false
        if (count <= 1) return false
        return total >= MIN_TOTAL
    }

    /** Contiguous byte ranges covering 0..total-1, never smaller than [MIN_SEGMENT]. */
    fun plan(total: Long, count: Int): List<Segment> {
        if (total <= 0L) return emptyList()
        val wanted = count.coerceIn(1, MAX_SEGMENTS)
        val fit = (total / MIN_SEGMENT).toInt().coerceAtLeast(1)
        val parts = wanted.coerceAtMost(fit)
        if (parts <= 1) return listOf(Segment(0, 0L, total - 1L))
        val size = (total + parts - 1L) / parts
        val list = ArrayList<Segment>(parts)
        var start = 0L
        for (i in 0 until parts) {
            val end = if (i == parts - 1) total - 1L else (start + size - 1L).coerceAtMost(total - 1L)
            if (start <= end) list.add(Segment(list.size, start, end))
            start = end + 1L
        }
        return list
    }

    /** The first byte still missing from a part file that already holds [have] bytes. */
    fun nextOffset(segment: Segment, have: Long): Long =
        (segment.start + have.coerceIn(0L, segment.length)).coerceAtMost(segment.end + 1L)

    fun rangeHeader(from: Long, to: Long): String = "bytes=$from-$to"

    /** Trims a Content-Range like "bytes 0-99/100" to its total size, or -1 when unreadable. */
    fun totalFromContentRange(value: String?): Long {
        val raw = value?.trim().orEmpty()
        val slash = raw.lastIndexOf('/')
        if (slash < 0 || slash == raw.length - 1) return -1L
        val tail = raw.substring(slash + 1).trim()
        return tail.toLongOrNull()?.takeIf { it > 0L } ?: -1L
    }

    /** Trims a Content-Range like "bytes 0-99/100" to its start byte, or -1 when unreadable. */
    fun startFromContentRange(value: String?): Long {
        val raw = value?.trim().orEmpty()
        if (!raw.startsWith("bytes", ignoreCase = true)) return -1L
        val body = raw.substring(5).trim()
        val dash = body.indexOf('-')
        if (dash <= 0) return -1L
        return body.substring(0, dash).trim().toLongOrNull() ?: -1L
    }
}
