package com.suhub.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Completed downloads, newest last in the file. Kept separately from the queue so clearing it leaves files alone. */
object HistoryStore {
    private const val FILE = "history.json"
    private const val MAX = 300

    data class Entry(
        val id: String,
        val url: String,
        val title: String,
        val fileName: String,
        val sizeBytes: Long,
        val time: Long
    )

    fun encode(entries: List<Entry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            val o = JSONObject()
            o.put("id", e.id)
            o.put("url", e.url)
            o.put("title", e.title)
            o.put("fileName", e.fileName)
            o.put("sizeBytes", e.sizeBytes)
            o.put("time", e.time)
            arr.put(o)
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<Entry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Entry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isEmpty()) continue
                out.add(
                    Entry(
                        id = id,
                        url = o.optString("url", ""),
                        title = o.optString("title", ""),
                        fileName = o.optString("fileName", ""),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        time = o.optLong("time", 0L)
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @Synchronized
    fun add(context: Context, task: Task) {
        try {
            val file = File(context.applicationContext.filesDir, FILE)
            val current = if (file.isFile) decode(file.readText()) else emptyList()
            val entry = Entry(
                id = task.id,
                url = task.url,
                title = task.title,
                fileName = task.fileName,
                sizeBytes = task.sizeBytes,
                time = if (task.finishedAt > 0L) task.finishedAt else System.currentTimeMillis()
            )
            val next = (current.filterNot { it.id == entry.id } + entry).takeLast(MAX)
            file.writeText(encode(next))
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun list(context: Context): List<Entry> {
        return try {
            val file = File(context.applicationContext.filesDir, FILE)
            if (file.isFile) decode(file.readText()) else emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @Synchronized
    fun clear(context: Context) {
        try {
            val file = File(context.applicationContext.filesDir, FILE)
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
        }
    }
}
