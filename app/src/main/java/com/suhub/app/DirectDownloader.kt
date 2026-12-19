package com.suhub.app

import android.content.Context
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.HeaderScope
import com.suhub.app.browser.MediaAuth
import com.suhub.app.browser.MediaClassifier
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/**
 * Downloads a direct file (mp4, mp3, zip, pdf, apk or Content-Disposition response) over HTTP.
 * Files that answer a range request are split into parallel segments with a retry and resume per
 * segment; everything else streams in one connection.
 */
object DirectDownloader {

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val RETRY_DELAY_MS = 700L
    private const val BUFFER = 128 * 1024
    private const val EMIT_MS = 180L

    private class RangeUnsupported : IOException("Range not supported")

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
            val count = Prefs.fragments(context).coerceAtMost(Segments.MAX_SEGMENTS)
            val probe = open(task, connections, task.id, if (count > 1) "bytes=0-" else null)
            conn = probe
            val code = probe.responseCode
            if (code !in 200..299) throw IOException(DownloadErrors.httpError(probe))
            val sourceHash = Checksum.fromHeaders(
                probe.getHeaderField("Content-MD5"),
                probe.getHeaderField("Repr-Digest"),
                probe.getHeaderField("Digest"),
                probe.getHeaderField("x-goog-hash")
            )
            val disposition = probe.getHeaderField("Content-Disposition")
            val finalUrl = probe.url?.toString() ?: task.url
            val fromRange = Segments.totalFromContentRange(probe.getHeaderField("Content-Range"))
            val total = if (fromRange > 0L) fromRange else probe.contentLengthLong
            val outFile = File(tempDir, "direct.tmp")
            val split = Segments.shouldSplit(total, code == 206, count)

            var verified = ""
            if (split) {
                connections.remove(task.id)
                try {
                    probe.disconnect()
                } catch (_: Throwable) {
                }
                conn = null
                val segments = Segments.plan(total, count)
                if (downloadSegments(context, task, tempDir, segments, total, connections, notify)) {
                    assemble(tempDir, segments, outFile)
                    val checked = verifyFile(task, outFile, sourceHash)
                    if (checked == null) return
                    verified = checked
                } else {
                    val single = open(task, connections, task.id, null)
                    conn = single
                    val singleCode = single.responseCode
                    if (singleCode !in 200..299) throw IOException(DownloadErrors.httpError(single))
                    val checked = streamSingle(
                        context, task, single, outFile, single.contentLengthLong, sourceHash, notify
                    )
                    if (checked == null) return
                    verified = checked
                }
            } else {
                val checked = streamSingle(context, task, probe, outFile, total, sourceHash, notify)
                if (checked == null) return
                verified = checked
            }

            if (Queues.of(task.lane).statusOf(task.id) == TaskStatus.CANCELLED) {
                Queues.of(task.lane).cancel(task.id)
                return
            }
            if (Queues.of(task.lane).statusOf(task.id) == TaskStatus.PAUSED) return
            val name = Files.safeName(if (task.fileName.isNotBlank()) task.fileName else MediaClassifier.fileName(disposition, finalUrl))
            val saved = Files.exportDirect(context, outFile, name)
            val title = name.substringBeforeLast('.', name).ifBlank { task.title.ifBlank { name } }
            val finishedAt = System.currentTimeMillis()
            val existingFiles = Queues.of(task.lane).snapshot().tasks
                .filter { it.id != task.id && it.status == TaskStatus.DONE && !it.fileUri.isNullOrBlank() }
                .map { FileEntry(it.fileUri.orEmpty(), it.fileName, it.sizeBytes) }
            val duplicateOf = FileDuplicates.duplicateName(saved.name, saved.size, saved.uri, existingFiles)
            Queues.of(task.lane).update(task.id) {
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
                    duplicateOf = duplicateOf,
                    finishedAt = finishedAt
                )
            }
            Queues.of(task.lane).snapshot().tasks.firstOrNull { it.id == task.id }?.let { HistoryStore.add(context, it) }
            notify(title, 100, "")
        } catch (t: Throwable) {
            val status = Queues.of(task.lane).statusOf(task.id)
            if (status != TaskStatus.CANCELLED && status != TaskStatus.PAUSED) {
                if (Prefs.wifiOnly(context) && !Net.isWifi(context)) {
                    Queues.of(task.lane).update(task.id) {
                        it.copy(status = TaskStatus.QUEUED, progress = 0f, speed = "", eta = -1L, error = null)
                    }
                    return
                }
                val message = DownloadErrors.message(
                    t.message,
                    timedOut = t is SocketTimeoutException,
                    hadReferer = task.referer.isNotBlank()
                )
                Queues.of(task.lane).update(task.id) {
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

    private suspend fun streamSingle(
        context: Context,
        task: Task,
        conn: HttpURLConnection,
        outFile: File,
        total: Long,
        sourceHash: SourceHash?,
        notify: (String, Int, String) -> Unit
    ): String? {
        val digest = sourceHash?.let { Checksum.newDigest(it.algo) }
        val meter = ProgressMeter(total)
        val startedAt = System.currentTimeMillis()
        var downloaded = 0L
        var lastEmit = 0L
        val limitBytes = SpeedLimit.bytesPerSec(Prefs.speedLimitKbps(context))
        conn.inputStream.use { input ->
            outFile.outputStream().use { output ->
                val buf = ByteArray(BUFFER)
                while (true) {
                    val status = Queues.of(task.lane).statusOf(task.id)
                    if (status == TaskStatus.CANCELLED) throw IOException("Cancelled")
                    if (status == TaskStatus.PAUSED) throw IOException("Paused")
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
                    if (now - lastEmit >= EMIT_MS) {
                        lastEmit = now
                        emit(task, downloaded, total, meter, now, notify)
                    }
                }
            }
        }
        val endStatus = Queues.of(task.lane).statusOf(task.id)
        if (endStatus == TaskStatus.CANCELLED) throw IOException("Cancelled")
        if (endStatus == TaskStatus.PAUSED) throw IOException("Paused")
        if (sourceHash != null && digest != null) {
            val actual = Checksum.hex(digest.digest())
            if (!Checksum.matches(sourceHash, actual)) {
                Queues.of(task.lane).update(task.id) {
                    it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = Checksum.MISMATCH)
                }
                return null
            }
            return Checksum.RESULT_OK
        }
        return ""
    }

    private suspend fun downloadSegments(
        context: Context,
        task: Task,
        tempDir: File,
        segments: List<Segment>,
        total: Long,
        connections: ConcurrentHashMap<String, HttpURLConnection>,
        notify: (String, Int, String) -> Unit
    ): Boolean {
        val prior = segments.sumOf { segment ->
            val part = partFile(tempDir, segment.index)
            if (part.exists()) part.length().coerceAtMost(segment.length) else 0L
        }
        val progress = AtomicLong(prior)
        val meter = ProgressMeter(total)
        val startedAt = System.currentTimeMillis()
        val limitBytes = SpeedLimit.bytesPerSec(Prefs.speedLimitKbps(context))
        val emitLock = Any()
        var lastEmit = 0L
        try {
            coroutineScope {
                segments.map { segment ->
                    async(Dispatchers.IO) {
                        val part = partFile(tempDir, segment.index)
                        var attempt = 0
                        while (part.length() < segment.length) {
                            attempt++
                            val key = task.id + "#" + segment.index
                            val have = if (part.exists()) part.length() else 0L
                            val from = Segments.nextOffset(segment, have)
                            if (from > segment.end) break
                            try {
                                val conn = open(task, connections, key, Segments.rangeHeader(from, segment.end))
                                try {
                                    val code = conn.responseCode
                                    if (code == 200) throw RangeUnsupported()
                                    if (code != 206) throw IOException("HTTP $code")
                                    val rangeStart = Segments.startFromContentRange(conn.getHeaderField("Content-Range"))
                                    if (rangeStart >= 0L && rangeStart != from) throw IOException("Range mismatch")
                                    conn.inputStream.use { input ->
                                        FileOutputStream(part, true).use { output ->
                                            val buf = ByteArray(BUFFER)
                                            while (true) {
                                                val status = Queues.of(task.lane).statusOf(task.id)
                                                if (status == TaskStatus.CANCELLED) {
                                                    throw IOException("Cancelled")
                                                }
                                                if (status == TaskStatus.PAUSED) {
                                                    throw IOException("Paused")
                                                }
                                                if (Prefs.wifiOnly(context) && !Net.isWifi(context)) {
                                                    throw IOException("WIFI_LOST")
                                                }
                                                val read = input.read(buf)
                                                if (read <= 0) break
                                                output.write(buf, 0, read)
                                                val done = progress.addAndGet(read.toLong())
                                                val now = System.currentTimeMillis()
                                                if (limitBytes > 0L) {
                                                    val pause = SpeedLimit.pauseMs(done, now - startedAt, limitBytes)
                                                    if (pause > 0L) delay(pause)
                                                }
                                                synchronized(emitLock) {
                                                    if (now - lastEmit >= EMIT_MS) {
                                                        lastEmit = now
                                                        emit(task, done, total, meter, now, notify)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    connections.remove(key)
                                    try {
                                        conn.disconnect()
                                    } catch (_: Throwable) {
                                    }
                                }
                                if (part.length() >= segment.length) break
                                if (attempt >= Segments.MAX_ATTEMPTS) {
                                    throw IOException("Segment ${segment.index + 1} failed")
                                }
                            } catch (r: RangeUnsupported) {
                                throw r
                            } catch (t: Throwable) {
                                val status = Queues.of(task.lane).statusOf(task.id)
                                if (status == TaskStatus.CANCELLED || status == TaskStatus.PAUSED) throw t
                                if (Prefs.wifiOnly(context) && !Net.isWifi(context)) throw t
                                if (attempt >= Segments.MAX_ATTEMPTS) throw t
                                delay(RETRY_DELAY_MS * attempt)
                            }
                        }
                        if (part.length() != segment.length) {
                            throw IOException("Segment ${segment.index + 1} incomplete")
                        }
                    }
                }.awaitAll()
            }
            return true
        } catch (r: RangeUnsupported) {
            return false
        }
    }

    private fun assemble(tempDir: File, segments: List<Segment>, outFile: File) {
        outFile.outputStream().use { out ->
            for (segment in segments) {
                val part = partFile(tempDir, segment.index)
                if (part.length() != segment.length) {
                    throw IOException("Segment ${segment.index + 1} incomplete")
                }
                part.inputStream().use { input -> input.copyTo(out, BUFFER) }
            }
        }
        for (segment in segments) partFile(tempDir, segment.index).delete()
    }

    private fun verifyFile(task: Task, file: File, sourceHash: SourceHash?): String? {
        if (sourceHash == null) return ""
        val actual = Checksum.fileHex(file, sourceHash.algo) ?: return ""
        if (!Checksum.matches(sourceHash, actual)) {
            Queues.of(task.lane).update(task.id) {
                it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = Checksum.MISMATCH)
            }
            return null
        }
        return Checksum.RESULT_OK
    }

    private fun emit(
        task: Task,
        done: Long,
        total: Long,
        meter: ProgressMeter,
        now: Long,
        notify: (String, Int, String) -> Unit
    ) {
        val snap = meter.snapshot(done, now)
        val fraction = if (total > 0L) {
            (done.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val speedLabel = Transfer.rate(snap.bps)
        Queues.of(task.lane).update(task.id, save = false) { item ->
            item.copy(
                progress = fraction,
                speed = speedLabel,
                eta = snap.etaSeconds,
                speedSamples = Transfer.pushSample(item.speedSamples, snap.bps)
            )
        }
        notify(task.title, (fraction * 100).toInt(), speedLabel)
    }

    private fun open(
        task: Task,
        connections: ConcurrentHashMap<String, HttpURLConnection>,
        key: String,
        range: String?
    ): HttpURLConnection {
        val conn = URL(task.url).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.instanceFollowRedirects = true
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", task.userAgent.ifBlank { PreviewReader.USER_AGENT })
        if (task.referer.isNotBlank()) conn.setRequestProperty("Referer", task.referer)
        conn.setRequestProperty("Accept", "*/*")
        if (range != null) conn.setRequestProperty("Range", range)
        val scoped = HeaderScope.cookieFor(task.cookieHost, task.url, task.cookie)
        if (scoped.isNotBlank()) conn.setRequestProperty("Cookie", scoped)
        MediaAuth.headersFor(task.authHeaders, task.url).forEach { (name, value) ->
            conn.setRequestProperty(name, value)
        }
        connections[key] = conn
        return conn
    }

    private fun partFile(tempDir: File, index: Int): File = File(tempDir, "direct.part.$index")

}
