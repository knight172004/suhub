package com.suhub.app.browser

import android.content.Context
import com.suhub.app.Vault
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class OfflinePage(
    val id: String,
    val title: String,
    val url: String,
    val time: Long,
    val size: Long
)

/** Saved offline pages: one self-contained HTML file each plus a small JSON index. */
object OfflineStore {
    private const val INDEX = "offline.json"
    private const val MAX_PAGES = 60
    private const val DIR = "offline"

    private fun dir(context: Context): File {
        val d = File(context.applicationContext.filesDir, DIR)
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun indexFile(context: Context) = File(context.applicationContext.filesDir, INDEX)

    private fun htmlFile(context: Context, id: String) = File(dir(context), id + ".html")

    private fun load(context: Context): JSONObject = try {
        val f = indexFile(context)
        val raw = if (f.isFile) Vault.readText(f) else null
        if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
    } catch (_: Throwable) {
        JSONObject()
    }

    @Synchronized
    fun list(context: Context): List<OfflinePage> {
        val out = ArrayList<OfflinePage>()
        val arr = load(context).optJSONArray("pages") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            if (id.isEmpty()) continue
            out.add(
                OfflinePage(
                    id = id,
                    title = o.optString("title", ""),
                    url = o.optString("url", ""),
                    time = o.optLong("time", 0L),
                    size = o.optLong("size", 0L)
                )
            )
        }
        return out.sortedByDescending { it.time }
    }

    @Synchronized
    private fun writeIndex(context: Context, pages: List<OfflinePage>) {
        try {
            val arr = JSONArray()
            pages.forEach { page ->
                val o = JSONObject()
                o.put("id", page.id)
                o.put("title", page.title)
                o.put("url", page.url)
                o.put("time", page.time)
                o.put("size", page.size)
                arr.put(o)
            }
            val root = JSONObject()
            root.put("pages", arr)
            val f = indexFile(context)
            val tmp = File(f.parentFile, INDEX + ".tmp")
            Vault.writeText(tmp, root.toString())
            if (!tmp.renameTo(f)) {
                Vault.writeText(f, root.toString())
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun save(context: Context, title: String, url: String, html: String): OfflinePage {
        val id = System.currentTimeMillis().toString()
        val file = htmlFile(context, id)
        Vault.writeText(file, html)
        val page = OfflinePage(
            id = id,
            title = title.trim().ifBlank { BrowserUrl.displayUrl(url) }.ifBlank { "Saved page" },
            url = url,
            time = System.currentTimeMillis(),
            size = file.length()
        )
        val pages = (list(context) + page).sortedByDescending { it.time }
        if (pages.size > MAX_PAGES) {
            pages.drop(MAX_PAGES).forEach { old -> try { htmlFile(context, old.id).delete() } catch (_: Throwable) {} }
        }
        writeIndex(context, pages.take(MAX_PAGES))
        return page
    }

    @Synchronized
    fun html(context: Context, id: String): String? {
        return try {
            val f = htmlFile(context, id)
            if (f.isFile) Vault.readText(f) else null
        } catch (_: Throwable) {
            null
        }
    }

    @Synchronized
    fun delete(context: Context, id: String) {
        try { htmlFile(context, id).delete() } catch (_: Throwable) {}
        val pages = list(context).filterNot { it.id == id }
        writeIndex(context, pages)
    }

    /** Removes every saved offline page and its index; returns how many pages were dropped. */
    @Synchronized
    fun clearAll(context: Context): Int {
        val pages = list(context)
        try {
            dir(context).listFiles()?.forEach { f -> try { f.delete() } catch (_: Throwable) {} }
        } catch (_: Throwable) {
        }
        try {
            indexFile(context).delete()
        } catch (_: Throwable) {
        }
        return pages.size
    }
}
