package com.suhub.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.os.StatFs
import android.webkit.MimeTypeMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.Locale
import java.util.UUID

/** What a share or view intent handed to the app. */
sealed class SharedItem {
    abstract val id: Long

    data class Link(val url: String, override val id: Long = System.nanoTime()) : SharedItem()

    data class Notice(val text: String, override val id: Long = System.nanoTime()) : SharedItem()
}

/** Carries a share or an opened link from the activity to the UI. */
object ShareHandoff {
    private val _pending = MutableStateFlow<SharedItem?>(null)
    val pending: StateFlow<SharedItem?> = _pending

    private val _view = MutableStateFlow<String?>(null)
    val view: StateFlow<String?> = _view

    fun offer(item: SharedItem) {
        _pending.value = item
    }

    fun clear() {
        _pending.value = null
    }

    fun openInBrowser(url: String) {
        _view.value = url
    }

    fun clearView() {
        _view.value = null
    }
}

/** Reading shared text, HTML and text files. The link parsers are pure and tested. */
object ShareIntake {
    const val MAX_TEXT_FILE = 64 * 1024

    /** First http(s) link in shared text or HTML, empty when there is none. */
    fun extractLink(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return Urls.first(text) ?: ""
    }

    /** Every http(s) link in a shared text file, in order and without duplicates. */
    fun extractLinks(text: String?): List<String> = Urls.all(text)

    /** True for a shared text file whose links should be queued rather than copied. */
    fun isTextFile(mime: String, name: String?): Boolean {
        val cleanMime = mime.trim().lowercase(Locale.US)
        if (cleanMime.startsWith("text/")) return true
        val cleanName = name?.trim()?.lowercase(Locale.US).orEmpty()
        return cleanName.endsWith(".txt") || cleanName.endsWith(".html") ||
            cleanName.endsWith(".htm") || cleanName.endsWith(".m3u") || cleanName.endsWith(".m3u8")
    }

    fun mimeOf(context: Context, uri: Uri): String = try {
        context.contentResolver.getType(uri).orEmpty()
    } catch (_: Throwable) {
        ""
    }

    fun displayName(context: Context, uri: Uri): String? = queryColumn(context, uri, OpenableColumns.DISPLAY_NAME)

    fun sizeOf(context: Context, uri: Uri): Long = try {
        val raw = queryColumn(context, uri, OpenableColumns.SIZE)
        raw?.toLongOrNull() ?: -1L
    } catch (_: Throwable) {
        -1L
    }

    private fun queryColumn(context: Context, uri: Uri, column: String): String? = try {
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(column)
                if (index >= 0 && !cursor.isNull(index)) cursor.getString(index) else null
            } else {
                null
            }
        }
    } catch (_: Throwable) {
        null
    }

    /** The shared file is copied once to app storage and once to its destination, so both fit. */
    fun fitsForCopy(sizeBytes: Long, freeBytes: Long, margin: Long = 4L * 1024L * 1024L): Boolean =
        sizeBytes <= 0L || freeBytes > sizeBytes * 2L + margin

    /** First [max] bytes of a shared text stream read as UTF-8. */
    fun readTextHead(context: Context, uri: Uri, max: Int = MAX_TEXT_FILE): String {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(max)
                var total = 0
                while (total < max) {
                    val read = input.read(buffer, total, max - total)
                    if (read <= 0) break
                    total += read
                }
                String(buffer, 0, total, Charsets.UTF_8)
            } ?: ""
        } catch (_: Throwable) {
            ""
        }
    }
}

/** Saves a shared file as-is into the download folder and records it as a finished item. */
object ShareFiles {
    data class Saved(val name: String, val uri: String, val size: Long)

    private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")

    fun copyIn(context: Context, uri: Uri, rawName: String?, mime: String): Saved? {
        val app = context.applicationContext
        val incoming = ShareIntake.sizeOf(app, uri)
        val free = try {
            StatFs(app.filesDir.absolutePath).availableBytes
        } catch (_: Throwable) {
            -1L
        }
        if (free >= 0L && incoming > 0L && !ShareIntake.fitsForCopy(incoming, free)) return null
        val extFromMime = try {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        } catch (_: Throwable) {
            null
        }
        var name = rawName?.trim().orEmpty()
        if (name.isEmpty()) {
            name = "shared-" + System.currentTimeMillis()
            if (!extFromMime.isNullOrBlank()) name = name + "." + extFromMime
        } else if (name.substringAfterLast('.', "").isEmpty() && !extFromMime.isNullOrBlank()) {
            name = name + "." + extFromMime
        }
        name = Files.safeName(name)
        val tempDir = File(Files.tempRoot(app), "share-" + System.currentTimeMillis())
        try {
            if (!tempDir.exists()) tempDir.mkdirs()
            val temp = File(tempDir, name)
            val opened = app.contentResolver.openInputStream(uri)
            if (opened == null) {
                try {
                    tempDir.deleteRecursively()
                } catch (_: Throwable) {
                }
                return null
            }
            opened.use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output, 128 * 1024)
                }
            }
            val saved = Files.exportDirect(app, temp, name)
            val size = if (saved.size > 0L) saved.size else temp.length()
            val now = System.currentTimeMillis()
            val base = saved.name.substringBeforeLast('.', saved.name).ifBlank { saved.name }
            val ext = saved.name.substringAfterLast('.', "").lowercase(Locale.US)
            val task = Task(
                id = UUID.randomUUID().toString(),
                url = uri.toString(),
                mode = if (ext in AUDIO_EXT) Mode.AUDIO else Mode.VIDEO,
                title = base,
                status = TaskStatus.DONE,
                progress = 1f,
                fileUri = saved.uri,
                fileName = saved.name,
                sizeBytes = size,
                direct = true,
                createdAt = now,
                finishedAt = now
            )
            Queue.add(task)
            HistoryStore.add(app, task)
            try {
                tempDir.deleteRecursively()
            } catch (_: Throwable) {
            }
            return Saved(saved.name, saved.uri, size)
        } catch (t: Throwable) {
            ErrorLog.record(app, "share", t)
            try {
                tempDir.deleteRecursively()
            } catch (_: Throwable) {
            }
            return null
        }
    }
}
