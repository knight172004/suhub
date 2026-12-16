package com.suhub.app

import android.content.Context
import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent error log: a capped ring buffer in filesDir/errors.log. The newest lines are kept
 * and the oldest are dropped first, so the file never grows past [MAX_LINES] lines or
 * [MAX_CHARS] characters. Links lose their query and fragment before they are written.
 */
object ErrorLog {
    const val MAX_LINES = 200
    const val MAX_CHARS = 48 * 1024
    private const val FILE = "errors.log"
    private val URL = Regex("""https?://[^\s"'<>]+""")

    /** Cuts any query or fragment off a link so a share of the log does not leak tokens. */
    fun sanitize(message: String): String =
        URL.replace(message) { match ->
            val link = match.value
            val cut = listOf(link.indexOf('?'), link.indexOf('#')).filter { it > 0 }.minOrNull()
            if (cut != null) link.substring(0, cut) else link
        }

    /** Keeps the newest lines that fit in [maxChars], dropping the oldest first. */
    fun trim(lines: List<String>, maxLines: Int, maxChars: Int): List<String> {
        val newest = lines.takeLast(maxLines.coerceAtLeast(1))
        val kept = ArrayDeque<String>()
        var total = 0
        for (line in newest.asReversed()) {
            val size = line.length + 1
            if (kept.isNotEmpty() && total + size > maxChars) break
            kept.addFirst(line)
            total += size
        }
        return kept.toList()
    }

    fun append(lines: List<String>, line: String): List<String> = trim(lines + line, MAX_LINES, MAX_CHARS)

    fun format(time: Long, tag: String, message: String): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(time))
        val clean = sanitize(message).replace('\n', ' ').trim().take(400)
        return "$stamp $tag: $clean"
    }

    fun describe(error: Throwable): String {
        val name = error.javaClass.simpleName.ifBlank { "Error" }
        val message = error.message?.trim().orEmpty()
        return if (message.isEmpty()) name else name + ": " + message
    }

    private fun file(context: Context): File = File(context.applicationContext.filesDir, FILE)

    @Synchronized
    fun record(context: Context, tag: String, message: String) {
        try {
            val target = file(context)
            val existing = if (target.isFile) target.readLines() else emptyList()
            target.writeText(append(existing, format(System.currentTimeMillis(), tag, message)).joinToString("\n"))
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun record(context: Context, tag: String, error: Throwable) {
        record(context, tag, describe(error))
    }

    @Synchronized
    fun read(context: Context): List<String> = try {
        val target = file(context)
        if (target.isFile) target.readLines() else emptyList()
    } catch (_: Throwable) {
        emptyList()
    }

    @Synchronized
    fun clear(context: Context) {
        try {
            file(context).delete()
        } catch (_: Throwable) {
        }
    }

    /** For the coroutine scopes in the app: an uncaught coroutine failure lands in the log. */
    fun handler(context: Context): CoroutineExceptionHandler {
        val app = context.applicationContext
        return CoroutineExceptionHandler { _, error -> record(app, "coroutine", error) }
    }
}
