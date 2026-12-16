package com.suhub.app

import android.content.Context
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.HeaderScope
import com.suhub.app.browser.MediaClassifier
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay

/** Downloads a direct file (mp4, mp3, zip, pdf, apk or Content-Disposition response) over HTTP. */
object DirectDownloader {

    suspend fun download(
        context: Context,
        task: Task,
        tempDir: File,
        connections: ConcurrentHashMap<String, HttpURLConnection>,
        notify: (String, Int, String) -> Unit
    ) {
        var conn: HttpURLConnection? = null
        try {
            if (!BrowserUrl.isHttp(task.url)) throw IOException("Unsupported link")
            val opened = URL(task.url).openConnection() as HttpURLConnection
            conn = opened
            opened.connectTimeout = 15_000
            opened.readTimeout = 30_000
            opened.instanceFollowRedirects = true
            opened.requestMethod = "GET"
            opened.setRequestProperty("User-Agent", task.userAgent.ifBlank { PreviewReader.USER_AGENT })
            if (task.referer.isNotBlank()) opened.setRequestProperty("Referer", task.referer)
            opened.setRequestProperty("Accept", "*/*")
            val scoped = HeaderScope.cookieFor(task.cookieHost, task.url, task.cookie)
            if (scoped.isNotBlank()) opened.setRequestProperty("Cookie", scoped)
            connections[task.id] = opened

            val code = opened.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val sourceHash = Checksum.fromHeaders(
                opened.getHeaderField("Content-MD5"),
                opened.getHeaderField("Repr-Digest"),
                opened.getHeaderField("Digest"),
                opened.getHeaderField("x-goog-hash")
            )
            val digest = sourceHash?.let { Checksum.newDigest(it.algo) }
            val outFile = File(tempDir, "direct.tmp")
            val total = opened.contentLengthLong
            val startedAt = System.currentTimeMillis()
            var downloaded = 0L
            var lastEmit = 0L
            opened.inputStream.use { input ->
                outFile.outputStream().use { output ->
                    val buf = ByteArray(128 * 1024)
                    val limitBytes = SpeedLimit.bytesPerSec(Prefs.speedLimitKbps(context))
                    while (true) {
                        if (Queue.statusOf(task.id) == TaskStatus.CANCELLED) throw IOException("Cancelled")
                        if (Prefs.wifiOnly(context) && !Net.isWifi(context)) throw IOException("WIFI_LOST")
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        digest?.update(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (limitBytes > 0L) {
                            val pause = SpeedLimit.pauseMs(downloaded, now - startedAt, limitBytes)
                            if (pause > 0L) delay(pause)
                        }
                        if (now - lastEmit >= 180L) {
                            lastEmit = now
                            val fraction = if (total > 0L) {
                                (downloaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            val elapsed = ((now - startedAt) / 1000.0).coerceAtLeast(0.001)
                            val speed = Files.human((downloaded / elapsed).toLong()) + "/s"
                            val eta = if (total > 0L && downloaded > 0L) {
                                ((total - downloaded) / (downloaded / elapsed)).toLong()
                            } else {
                                -1L
                            }
                            Queue.update(task.id, save = false) { item ->
                                item.copy(progress = fraction, speed = speed, eta = eta)
                            }
                            notify(task.title, (fraction * 100).toInt(), speed)
                        }
                    }
                }
            }
            if (Queue.statusOf(task.id) == TaskStatus.CANCELLED) {
                Queue.cancel(task.id)
                return
            }
            var verified = ""
            if (sourceHash != null && digest != null) {
                val actual = Checksum.hex(digest.digest())
                if (!Checksum.matches(sourceHash, actual)) {
                    Queue.update(task.id) {
                        it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = Checksum.MISMATCH)
                    }
                    return
                }
                verified = Checksum.RESULT_OK
            }
            val disposition = opened.getHeaderField("Content-Disposition")
            val finalUrl = opened.url?.toString() ?: task.url
            val name = Files.safeName(MediaClassifier.fileName(disposition, finalUrl))
            val saved = Files.exportDirect(context, outFile, name)
            val title = name.substringBeforeLast('.', name).ifBlank { task.title.ifBlank { name } }
            val finishedAt = System.currentTimeMillis()
            Queue.update(task.id) {
                it.copy(
                    status = TaskStatus.DONE,
                    progress = 1f,
                    speed = "",
                    eta = -1L,
                    title = title,
                    fileUri = saved.uri,
                    fileName = saved.name,
                    sizeBytes = saved.size,
                    error = null,
                    checksum = verified,
                    finishedAt = finishedAt
                )
            }
            Queue.snapshot().tasks.firstOrNull { it.id == task.id }?.let { HistoryStore.add(context, it) }
            notify(title, 100, "")
        } catch (t: Throwable) {
            if (Queue.statusOf(task.id) != TaskStatus.CANCELLED) {
                if (Prefs.wifiOnly(context) && !Net.isWifi(context)) {
                    Queue.update(task.id) {
                        it.copy(status = TaskStatus.QUEUED, progress = 0f, speed = "", eta = -1L, error = null)
                    }
                    return
                }
                val message = (t.message ?: "Download failed")
                    .lineSequence()
                    .firstOrNull()
                    ?.trim()
                    .orEmpty()
                    .ifBlank { "Download failed" }
                Queue.update(task.id) {
                    it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = message)
                }
            }
        } finally {
            connections.remove(task.id)
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
