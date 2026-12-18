package com.suhub.app

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * One-tap undo for deleted downloads: the file is copied into an in-app trash folder first,
 * the original is removed only after the copy is safely on disk, and the entry is purged
 * after 24 hours.
 */
object Trash {
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    data class Entry(
        val id: String,
        val taskId: String,
        val name: String,
        val originalUri: String,
        val sizeBytes: Long,
        val createdAt: Long
    )

    fun root(context: Context): File = File(context.applicationContext.filesDir, "trash")

    fun put(context: Context, task: Task): Entry? {
        val uri = task.fileUri ?: return null
        if (uri.isBlank()) return null
        val app = context.applicationContext
        val id = UUID.randomUUID().toString()
        val dir = File(root(app), id)
        try {
            if (!dir.exists()) dir.mkdirs()
        } catch (_: Throwable) {
            return null
        }
        val name = Files.safeName(task.fileName.ifBlank { task.title.ifBlank { "file" } })
        val copy = File(dir, "content")
        try {
            val input = openStream(app, uri)
            if (input == null) {
                dir.deleteRecursively()
                return null
            }
            input.use { ins ->
                copy.outputStream().use { outs -> ins.copyTo(outs, 128 * 1024) }
            }
        } catch (_: Throwable) {
            dir.deleteRecursively()
            return null
        }
        val entry = Entry(id, task.id, name, uri, copy.length(), System.currentTimeMillis())
        try {
            val obj = JSONObject()
            obj.put("id", entry.id)
            obj.put("taskId", entry.taskId)
            obj.put("name", entry.name)
            obj.put("originalUri", entry.originalUri)
            obj.put("sizeBytes", entry.sizeBytes)
            obj.put("createdAt", entry.createdAt)
            File(dir, "meta.json").writeText(obj.toString())
        } catch (_: Throwable) {
            dir.deleteRecursively()
            return null
        }
        // The copy is complete; now remove the original file.
        Files.deleteFile(app, task)
        return entry
    }

    private fun openStream(context: Context, uriStr: String): InputStream? {
        val local = Files.localFile(context, uriStr)
        if (local != null && local.exists()) {
            return try {
                local.inputStream()
            } catch (_: Throwable) {
                null
            }
        }
        if (uriStr.startsWith("/")) {
            val file = File(uriStr)
            if (file.exists()) {
                return try {
                    file.inputStream()
                } catch (_: Throwable) {
                    null
                }
            }
        }
        return try {
            context.contentResolver.openInputStream(Uri.parse(uriStr))
        } catch (_: Throwable) {
            null
        }
    }

    fun restore(context: Context, entryId: String): Files.Saved? {
        val app = context.applicationContext
        val dir = File(root(app), entryId)
        val meta = readMeta(dir) ?: return null
        val content = File(dir, "content")
        if (!content.exists()) return null
        val saved = try {
            Files.exportDirect(app, content, meta.name)
        } catch (_: Throwable) {
            null
        }
        if (saved != null) {
            try {
                dir.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
        return saved
    }

    fun purge(context: Context) {
        val app = context.applicationContext
        val dir = root(app)
        val now = System.currentTimeMillis()
        try {
            dir.listFiles()?.forEach { child ->
                if (!child.isDirectory) {
                    child.delete()
                    return@forEach
                }
                val meta = readMeta(child)
                val created = meta?.createdAt ?: child.lastModified()
                if (created <= 0L || now - created > DAY_MS) {
                    child.deleteRecursively()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun readMeta(dir: File): Entry? {
        return try {
            val file = File(dir, "meta.json")
            if (!file.exists()) return null
            val obj = JSONObject(file.readText())
            Entry(
                id = obj.optString("id"),
                taskId = obj.optString("taskId"),
                name = obj.optString("name"),
                originalUri = obj.optString("originalUri"),
                sizeBytes = obj.optLong("sizeBytes"),
                createdAt = obj.optLong("createdAt")
            )
        } catch (_: Throwable) {
            null
        }
    }
}
