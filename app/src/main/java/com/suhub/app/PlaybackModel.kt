package com.suhub.app

import kotlin.math.abs
import kotlin.math.roundToInt

/** Sleep timer choices offered by the player. */
enum class SleepOption(val label: String, val minutes: Int) {
    OFF("Off", 0),
    MIN15("15 minutes", 15),
    MIN30("30 minutes", 30),
    MIN60("60 minutes", 60),
    END("End of video", -1)
}

/** A-B loop points in milliseconds. */
data class AbRepeat(val aMs: Long? = null, val bMs: Long? = null) {
    val active: Boolean get() = aMs != null && bMs != null && bMs > aMs

    /** Returns the seek target when playback has reached B, or null to keep playing. */
    fun loopTarget(positionMs: Long): Long? {
        val a = aMs ?: return null
        val b = bMs ?: return null
        if (b <= a) return null
        return if (positionMs >= b) a else null
    }

    fun withA(positionMs: Long): AbRepeat {
        val a = positionMs.coerceAtLeast(0L)
        val b = bMs?.takeIf { it > a }
        return AbRepeat(a, b)
    }

    fun withB(positionMs: Long): AbRepeat {
        val a = aMs ?: return this
        if (positionMs <= a + 300L) return this
        return copy(bMs = positionMs)
    }

    fun clear(): AbRepeat = AbRepeat()
}

object PlayerSpeeds {
    val values: List<Float> = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)

    fun label(speed: Float): String {
        val v = (speed * 100).roundToInt()
        return when {
            v % 100 == 0 -> (v / 100).toString() + "x"
            v % 10 == 0 -> (v / 100).toString() + "." + ((v % 100) / 10) + "x"
            else -> {
                val frac = (v % 100).toString().padStart(2, '0')
                (v / 100).toString() + "." + frac + "x"
            }
        }
    }
}

object PlayerGesture {
    /** Horizontal swipe across the full width covers up to 90 seconds (or the whole file if shorter). */
    fun seekDelta(dragX: Float, width: Float, durationMs: Long): Long {
        if (width <= 0f || dragX == 0f) return 0L
        val span = durationMs.coerceAtLeast(1L).coerceAtMost(90_000L)
        return ((dragX / width) * span).toLong()
    }

    fun offsetLabel(offsetMs: Long): String {
        val sign = when {
            offsetMs > 0L -> "+"
            offsetMs < 0L -> "-"
            else -> ""
        }
        val absMs = abs(offsetMs)
        val whole = absMs / 1000L
        val tenths = (absMs % 1000L) / 100L
        return if (tenths == 0L) sign + whole + "s" else sign + whole + "." + tenths + "s"
    }
}

object SubtitleFile {
    fun mimeFor(name: String): String {
        val clean = name.trim().lowercase()
        return if (clean.endsWith(".vtt") || clean.endsWith(".webvtt")) "text/vtt" else "application/x-subrip"
    }
}
