package com.suhub.app

import org.json.JSONArray
import org.json.JSONObject

/** Pure JSON encode/decode for the persisted queue (testable on the JVM with org.json). */
object QueueCodec {

    private fun nullable(o: JSONObject, key: String): String? {
        if (o.isNull(key)) return null
        val value = o.optString(key, "")
        return if (value.isEmpty() || value == "null") null else value
    }

    fun encode(state: QueueState): String {
        val root = JSONObject()
        root.put("paused", state.paused)
        val arr = JSONArray()
        state.tasks.forEach { task ->
            val o = JSONObject()
            o.put("id", task.id)
            o.put("url", task.url)
            o.put("mode", task.mode.name)
            o.put("lane", task.lane.id)
            if (task.formatId != null) o.put("formatId", task.formatId) else o.put("formatId", JSONObject.NULL)
            o.put("title", task.title)
            o.put("playlistIndex", task.playlistIndex)
            o.put("status", task.status.name)
            o.put("progress", task.progress.toDouble())
            o.put("speed", task.speed)
            o.put("eta", task.eta)
            if (task.error != null) o.put("error", task.error) else o.put("error", JSONObject.NULL)
            if (task.fileUri != null) o.put("fileUri", task.fileUri) else o.put("fileUri", JSONObject.NULL)
            o.put("fileName", task.fileName)
            o.put("sizeBytes", task.sizeBytes)
            o.put("referer", task.referer)
            o.put("userAgent", task.userAgent)
            o.put("cookie", task.cookie)
            o.put("cookieHost", task.cookieHost)
            o.put("authHeaders", task.authHeaders)
            o.put("direct", task.direct)
            if (task.fallbackUrl != null) o.put("fallbackUrl", task.fallbackUrl) else o.put("fallbackUrl", JSONObject.NULL)
            o.put("audioContainer", task.audioContainer)
            o.put("quality", task.quality)
            o.put("sourceHash", task.sourceHash)
            o.put("checksum", task.checksum)
            o.put("duplicateOf", task.duplicateOf)
            o.put("createdAt", task.createdAt)
            o.put("finishedAt", task.finishedAt)
            arr.put(o)
        }
        root.put("tasks", arr)
        return root.toString()
    }

    fun decode(raw: String?): QueueState {
        if (raw.isNullOrBlank()) return QueueState()
        return try {
            val root = JSONObject(raw)
            val paused = root.optBoolean("paused", false)
            val arr = root.optJSONArray("tasks") ?: JSONArray()
            val tasks = ArrayList<Task>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                val url = o.optString("url", "")
                if (id.isEmpty() || url.isEmpty()) continue
                val mode = try {
                    Mode.valueOf(o.optString("mode", "VIDEO"))
                } catch (_: Throwable) {
                    Mode.VIDEO
                }
                val status = try {
                    TaskStatus.valueOf(o.optString("status", "QUEUED"))
                } catch (_: Throwable) {
                    TaskStatus.QUEUED
                }
                val formatId = nullable(o, "formatId")
                val error = nullable(o, "error")
                val fileUri = nullable(o, "fileUri")
                tasks.add(
                    Task(
                        id = id,
                        url = url,
                        mode = mode,
                        lane = Lane.of(o.optString("lane", Lane.APP.id)),
                        formatId = formatId,
                        title = o.optString("title", ""),
                        playlistIndex = o.optInt("playlistIndex", 0),
                        status = status,
                        progress = o.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                        speed = o.optString("speed", ""),
                        eta = o.optLong("eta", -1L),
                        error = error,
                        fileUri = fileUri,
                        fileName = o.optString("fileName", ""),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        referer = o.optString("referer", ""),
                        userAgent = o.optString("userAgent", ""),
                        cookie = o.optString("cookie", ""),
                        cookieHost = o.optString("cookieHost", ""),
                        authHeaders = o.optString("authHeaders", ""),
                        direct = o.optBoolean("direct", false),
                        fallbackUrl = nullable(o, "fallbackUrl"),
                        audioContainer = o.optString("audioContainer", "mp3").let { if (it.isBlank() || it == "null") "mp3" else it },
                        quality = o.optString("quality", ""),
                        sourceHash = o.optString("sourceHash", ""),
                        checksum = o.optString("checksum", ""),
                        duplicateOf = o.optString("duplicateOf", ""),
                        createdAt = o.optLong("createdAt", 0L),
                        finishedAt = o.optLong("finishedAt", 0L)
                    )
                )
            }
            QueueState(tasks = tasks, paused = paused)
        } catch (_: Throwable) {
            QueueState()
        }
    }
}
