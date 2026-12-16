package com.suhub.app

import android.content.Context
import com.suhub.app.db.PlaylistRepository
import com.suhub.app.db.SuhubDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Playlist(
    val id: String,
    val name: String,
    val itemIds: List<String>,
    val createdAt: Long
)

/** Library playlists: pure list edits, stored as rows in the Room database. */
object Playlists {
    fun create(
        list: List<Playlist>,
        name: String,
        itemIds: List<String>,
        now: Long,
        id: String = UUID.randomUUID().toString()
    ): List<Playlist> {
        val clean = name.trim()
        if (clean.isEmpty() || itemIds.isEmpty()) return list
        return list + Playlist(id, clean, itemIds.distinct(), now)
    }

    fun rename(list: List<Playlist>, id: String, name: String): List<Playlist> {
        val clean = name.trim()
        if (clean.isEmpty()) return list
        return list.map { if (it.id == id) it.copy(name = clean) else it }
    }

    fun remove(list: List<Playlist>, id: String): List<Playlist> = list.filterNot { it.id == id }

    fun removeItem(list: List<Playlist>, playlistId: String, taskId: String): List<Playlist> =
        list.map { p ->
            if (p.id == playlistId) p.copy(itemIds = p.itemIds.filterNot { it == taskId }) else p
        }

    fun encode(list: List<Playlist>): String {
        val arr = JSONArray()
        list.forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("createdAt", p.createdAt)
            val items = JSONArray()
            p.itemIds.forEach { items.put(it) }
            obj.put("items", items)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(text: String): List<Playlist> {
        val out = ArrayList<Playlist>()
        try {
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val items = ArrayList<String>()
                val arrItems = obj.optJSONArray("items")
                if (arrItems != null) {
                    for (j in 0 until arrItems.length()) {
                        val v = arrItems.optString(j).trim()
                        if (v.isNotEmpty() && !items.contains(v)) items.add(v)
                    }
                }
                out.add(Playlist(id, name, items, obj.optLong("createdAt", 0L)))
            }
        } catch (_: Throwable) {
            return emptyList()
        }
        return out
    }

    fun load(context: Context): List<Playlist> {
        return try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { PlaylistRepository(SuhubDb.get(app)).load() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun save(context: Context, list: List<Playlist>) {
        try {
            val app = context.applicationContext
            runBlocking(Dispatchers.IO) { PlaylistRepository(SuhubDb.get(app)).save(list) }
        } catch (_: Throwable) {
        }
    }
}
