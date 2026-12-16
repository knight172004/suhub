package com.suhub.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/** Renames a saved download in place, in MediaStore or on disk. */
object Renames {
    fun rename(context: Context, task: Task, raw: String): String? {
        val uriStr = task.fileUri ?: return null
        val trimmed = raw.trim().ifEmpty { return null }
        val current = task.fileName.ifBlank { task.title }
        val ext = current.substringAfterLast('.', "")
        var target = Files.safeName(trimmed)
        if (ext.isNotEmpty() && !target.contains('.')) target = target + "." + ext
        return try {
            if (uriStr.startsWith("content://")) {
                val uri = Uri.parse(uriStr)
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, target)
                    put(MediaStore.MediaColumns.MIME_TYPE, Files.mimeFor(target))
                }
                val changed = try {
                    context.contentResolver.update(uri, values, null, null)
                } catch (_: Throwable) {
                    context.contentResolver.update(
                        uri,
                        ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, target) },
                        null,
                        null
                    )
                }
                if (changed > 0) target else null
            } else {
                val old = File(uriStr)
                if (!old.isFile) return null
                val dest = File(old.parentFile, target)
                if (dest.exists() && dest.absolutePath != old.absolutePath) {
                    val base = target.substringBeforeLast('.', target)
                    val suffix = if (target.contains('.')) "." + target.substringAfterLast('.') else ""
                    var i = 1
                    var candidate = dest
                    while (candidate.exists()) {
                        candidate = File(old.parentFile, base + " (" + i + ")" + suffix)
                        i++
                    }
                    if (old.renameTo(candidate)) candidate.name else null
                } else if (old.renameTo(dest)) {
                    dest.name
                } else {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }
}
