package com.suhub.app

import android.content.Context
import com.suhub.app.db.DownloadHistoryRepository
import com.suhub.app.db.SuhubDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/** Completed downloads, newest last in the list. Kept separately from the queue so clearing it leaves files alone. */
object HistoryStore {
    const val MAX = 300
    const val MAX_AGE_MS = 30L * 24L * 60L * 60L * 1000L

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
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { DownloadHistoryRepository(SuhubDb.get(app)).add(task) }
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun list(context: Context): List<Entry> {
        return try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { DownloadHistoryRepository(SuhubDb.get(app)).list() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** Keeps only entries newer than [maxAgeMs] before [now]; the pure half of the cleanup. */
    fun pruned(entries: List<Entry>, now: Long, maxAgeMs: Long = MAX_AGE_MS): List<Entry> =
        entries.filter { it.time >= now - maxAgeMs }

    @Synchronized
    fun prune(context: Context, now: Long = System.currentTimeMillis()) {
        try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { DownloadHistoryRepository(SuhubDb.get(app)).prune(now) }
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun clear(context: Context) {
        try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { DownloadHistoryRepository(SuhubDb.get(app)).clear() }
        } catch (_: Throwable) {
        }
    }
}
