package com.suhub.app

/**
 * Parallel connections for yt-dlp fragments and HTTP Range segments, shown as the fast download
 * multiplier (2x to 30x like SoulBrowser).
 */
object Fragments {
    const val DEFAULT = 6
    const val MIN = 2
    const val MAX = 30
    val choices: List<Int> = listOf(2, 4, 6, 8, 10, 12, 16, 20, 24, 30)

    fun normalize(count: Int): Int = count.coerceIn(MIN, MAX)

    fun label(count: Int): String = normalize(count).toString() + "x"
}
