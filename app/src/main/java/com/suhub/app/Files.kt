package com.suhub.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException
import java.util.Locale

object Files {
    private const val SUBDIR = "Suhub"

    data class Saved(val uri: String, val path: String?, val size: Long, val name: String)

    fun tempRoot(context: Context): File = File(context.filesDir, "downloads")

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

    fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            "zip" -> "application/zip"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            else -> "*/*"
        }
    }

    fun safeName(raw: String): String {
        var name = raw.replace('/', '_').replace('\u0000', '_').trim()
        if (name.isEmpty()) name = "suhub-" + System.currentTimeMillis()
        if (name.length > 120) {
            val dot = name.lastIndexOf('.')
            name = if (dot > 0 && name.length - dot <= 6) {
                name.substring(0, 100) + name.substring(dot)
            } else {
                name.substring(0, 110)
            }
        }
        return name
    }

    /** Copies a finished temp file into the public Movies/Suhub or Music/Suhub collection. */
    fun export(context: Context, src: File, name: String, audio: Boolean): Saved =
        exportInternal(context, src, name, if (audio) 1 else 0)

    /** Direct browser files: audio to Music/Suhub, video to Movies/Suhub, anything else to Download/Suhub. */
    fun exportDirect(context: Context, src: File, name: String): Saved {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        val kind = when (ext) {
            "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac" -> 1
            "mp4", "m4v", "webm", "mkv", "mov", "3gp", "ts" -> 0
            else -> 2
        }
        return exportInternal(context, src, name, kind)
    }

    private fun exportInternal(context: Context, src: File, name: String, kind: Int): Saved {
        val clean = safeName(name)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportQ(context, src, clean, kind)
        } else {
            exportLegacy(src, clean, kind)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun exportQ(context: Context, src: File, name: String, kind: Int): Saved {
        val resolver = context.contentResolver
        val folder = when (kind) {
            1 -> Environment.DIRECTORY_MUSIC
            0 -> Environment.DIRECTORY_MOVIES
            else -> Environment.DIRECTORY_DOWNLOADS
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(name))
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/" + SUBDIR)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = when (kind) {
            1 -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            0 -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore insert failed")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("MediaStore open failed")
            out.use { output ->
                src.inputStream().use { input -> input.copyTo(output, 128 * 1024) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
            }
            throw t
        }
        return Saved(uri.toString(), null, src.length(), name)
    }

    @Suppress("DEPRECATION")
    private fun exportLegacy(src: File, name: String, kind: Int): Saved {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            when (kind) {
                1 -> Environment.DIRECTORY_MUSIC
                0 -> Environment.DIRECTORY_MOVIES
                else -> Environment.DIRECTORY_DOWNLOADS
            }
        )
        val dir = File(baseDir, SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        var target = File(dir, name)
        if (target.exists()) {
            val base = name.substringBeforeLast('.', name)
            val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
            var i = 1
            while (target.exists()) {
                target = File(dir, base + " (" + i + ")" + ext)
                i++
            }
        }
        src.copyTo(target, overwrite = true)
        return Saved("", target.absolutePath, target.length(), target.name)
    }

    fun open(context: Context, task: Task): Boolean {
        val uriStr = task.fileUri ?: return false
        val uri = Uri.parse(uriStr)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeFor(task.fileName.ifBlank { task.title }))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun share(context: Context, task: Task): Boolean {
        val uriStr = task.fileUri ?: return false
        val uri = Uri.parse(uriStr)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(mimeFor(task.fileName.ifBlank { task.title }))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun deleteFile(context: Context, task: Task): Boolean {
        return try {
            val uriStr = task.fileUri
            if (!uriStr.isNullOrEmpty()) {
                context.contentResolver.delete(Uri.parse(uriStr), null, null) >= 0
            } else {
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun freeBytes(context: Context): Long = try {
        StatFs(context.filesDir.absolutePath).availableBytes
    } catch (_: Throwable) {
        0L
    }

    fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        try {
            dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        } catch (_: Throwable) {
        }
        return total
    }

    fun appSize(context: Context): Long = dirSize(File(context.applicationInfo.dataDir))

    fun cacheSize(context: Context): Long = dirSize(context.cacheDir)

    fun tempSize(context: Context): Long = dirSize(tempRoot(context))

    /** Clears the temporary download folders and returns the bytes freed. */
    fun clearTemp(context: Context): Long {
        val dir = tempRoot(context)
        val before = dirSize(dir)
        try {
            dir.deleteRecursively()
        } catch (_: Throwable) {
        }
        try {
            dir.mkdirs()
        } catch (_: Throwable) {
        }
        return before
    }
}
