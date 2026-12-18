package com.suhub.app.browser

/** Pure math for the scrolling screenshot: scroll offsets and how many rows each capture adds. */
object ScrollShot {
    const val MAX_HEIGHT = 12000
    const val MIN_VIEWPORT = 1

    fun totalHeight(docHeight: Int, max: Int = MAX_HEIGHT): Int {
        if (docHeight <= 0) return 0
        return docHeight.coerceAtMost(if (max > 0) max else MAX_HEIGHT)
    }

    /** Scroll offsets in pixels, from 0 while the next offset is before the captured height. */
    fun offsets(docHeight: Int, viewportHeight: Int, max: Int = MAX_HEIGHT): List<Int> {
        val total = totalHeight(docHeight, max)
        val step = viewportHeight.coerceAtLeast(MIN_VIEWPORT)
        if (total <= 0) return emptyList()
        val out = ArrayList<Int>()
        var offset = 0
        while (offset < total) {
            out.add(offset)
            if (total - offset <= step) break
            offset += step
        }
        return out
    }

    /** Rows to copy from a viewport capture when [already] pixels were stitched before it. */
    fun rowsFor(offset: Int, viewportHeight: Int, total: Int): Int {
        if (total <= 0) return 0
        val start = offset.coerceAtLeast(0)
        val remaining = total - start
        if (remaining <= 0) return 0
        return remaining.coerceAtMost(viewportHeight.coerceAtLeast(MIN_VIEWPORT))
    }
}
