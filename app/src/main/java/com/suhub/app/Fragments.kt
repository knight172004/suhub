package com.suhub.app

/** Parallel connections for yt-dlp fragments and HTTP Range segments. */
object Fragments {
    const val DEFAULT = 4
    val choices: List<Int> = listOf(1, 2, 4, 8)

    fun normalize(count: Int): Int = when {
        count <= 1 -> 1
        count >= 8 -> 8
        else -> choices.minByOrNull { kotlin.math.abs(it - count) } ?: DEFAULT
    }

    fun label(count: Int): String = if (count <= 1) "1" else count.toString()
}
