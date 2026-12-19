package com.suhub.app

import android.content.Context
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.HeaderScope
import com.suhub.app.browser.MediaAuth
import com.suhub.app.browser.MediaDetect
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The Suhub browser engine's downloader (never yt-dlp): our own HLS, DASH and direct-pair
 * fetcher. Reads playlists and MPD manifests with the page session (Referer, User-Agent,
 * cookies and host-scoped auth headers), decrypts AES-128 HLS segments when the key is in
 * the manifest (identity key format only; DRM is refused), downloads segments with retries
 * and Range support, joins streams and merges them to MP4 with ffmpeg when its binary is on
 * the device, otherwise with the platform muxer.
 */
object HlsDownloader {
    private const val CONNECT_MS = 15_000
    private const val READ_MS = 30_000
    private const val MAX_ATTEMPTS = 3
    private const val RETRY_DELAY_MS = 700L
    private const val BUFFER = 128 * 1024
    private const val FFMPEG_TIMEOUT_SEC = 90L

    suspend fun download(
        context: Context,
        task: Task,
        tempDir: File,
        notify: (String, Int, String) -> Unit
    ) {
        try {
            execute(context, task, tempDir, notify)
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
        }
    }

    /** Runs the Suhub engine for this task and finalizes it; throws so Auto can fall back. */
    suspend fun execute(
        context: Context,
        task: Task,
        tempDir: File,
        notify: (String, Int, String) -> Unit
    ) {
        val formatId = task.formatId
        val videoFile = File(tempDir, "suhub-video.ts")
        val audioFile = File(tempDir, "suhub-audio.ts")
        val keyCache = HashMap<String, ByteArray>()
        when {
            RouteCodec.isPair(formatId) -> {
                val audioUrl = RouteCodec.audioUrl(formatId)
                saveFetched(task, task.url, null, videoFile, notify, 0, 45)
                if (audioUrl.isNotBlank() && BrowserUrl.isHttp(audioUrl)) {
                    saveFetched(task, audioUrl, null, audioFile, { _, _, _ -> }, 45, 45)
                }
            }
            RouteCodec.isDash(formatId) -> {
                val text = fetchText(task, task.url)
                val base = lastBaseUrl(task.url)
                val pick = DashEngine.pick(text, base, RouteCodec.dashHeight(formatId), task.mode == Mode.AUDIO)
                if (pick.refusal.isNotBlank()) throw IOException(pick.refusal)
                val playlist = MediaPlaylist(
                    segments = pick.segments.mapIndexed { i, uri -> HlsSegment(uri, 0.0, i.toLong()) },
                    initUri = pick.initUri,
                    durationSec = pick.durationSec,
                    live = false,
                    encrypted = false,
                    refusal = ""
                )
                downloadSegments(task, playlist, videoFile, notify, 0, 80, keyCache)
            }
            else -> {
                val playlist = fetchPlaylist(task, task.url)
                if (playlist.refusal.isNotBlank()) throw IOException(playlist.refusal)
                downloadSegments(task, playlist, videoFile, notify, 0, 80, keyCache)
                val audioUrl = RouteCodec.audioUrl(formatId)
                if (audioUrl.isNotBlank() && BrowserUrl.isHttp(audioUrl)) {
                    val audioPlaylist = fetchPlaylist(task, audioUrl)
                    if (audioPlaylist.refusal.isBlank()) {
                        downloadSegments(task, audioPlaylist, audioFile, { _, _, _ -> }, 80, 18, keyCache)
                    }
                }
            }
        }
        if (Queues.of(task.lane).statusOf(task.id) == TaskStatus.CANCELLED) {
            Queues.of(task.lane).cancel(task.id)
            return
        }
        if (Queues.of(task.lane).statusOf(task.id) == TaskStatus.PAUSED) return
        val inputs = ArrayList<File>()
        inputs.add(videoFile)
        if (audioFile.exists() && audioFile.length() > 0L) inputs.add(audioFile)
        val wantedExt = if (task.mode == Mode.AUDIO) "m4a" else "mp4"
        val merged = File(tempDir, "suhub-merged." + wantedExt)
        var muxedOk = false
        if (inputs.size >= 2) {
            muxedOk = mergeWithFfmpeg(context, inputs, merged, task.mode == Mode.AUDIO)
            if (!muxedOk) muxedOk = MediaRemux.toMp4(inputs, merged) && merged.length() > 0L
        } else {
            muxedOk = mergeWithFfmpeg(context, inputs, merged, task.mode == Mode.AUDIO)
            if (!muxedOk) muxedOk = MediaRemux.toMp4(inputs, merged) && merged.length() > 0L
        }
        if (Queues.of(task.lane).statusOf(task.id) == TaskStatus.PAUSED) return
        if (Queues.of(task.lane).statusOf(task.id) == TaskStatus.CANCELLED) return
        val output = if (muxedOk && merged.length() > 0L) merged else videoFile
        val requested = task.fileName.ifBlank { task.title.ifBlank { "video" } + "." + wantedExt }
        val name = if (muxedOk) withExtension(requested, wantedExt) else withExtension(requested, "ts")
        finish(context, task, output, name, notify)
    }

    private fun finish(
        context: Context,
        task: Task,
        output: File,
        name: String,
        notify: (String, Int, String) -> Unit
    ) {
        val saved = Files.exportDirect(context, output, name)
        val title = saved.name.substringBeforeLast('.', saved.name).ifBlank {
            task.title.ifBlank { saved.name }
        }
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
                checksum = "",
                duplicateOf = duplicateOf,
                finishedAt = finishedAt
            )
        }
        Queues.of(task.lane).snapshot().tasks.firstOrNull { it.id == task.id }?.let { HistoryStore.add(context, it) }
        notify(title, 100, "")
    }

    private fun lastBaseUrl(fallback: String): String = lastUrl.get()?.takeIf { BrowserUrl.isHttp(it) } ?: fallback
    private val lastUrl = ThreadLocal<String?>()

    private fun fetchPlaylist(task: Task, url: String, depth: Int = 0): MediaPlaylist {
        if (!BrowserUrl.isHttp(url)) return MediaPlaylist(refusal = MediaDetect.REFUSE_UNSUPPORTED)
        val conn = open(task, url, null)
        return try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException(DownloadErrors.httpError(conn))
            val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
            val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val base = conn.url?.toString() ?: url
            lastUrl.set(base)
            val head = text.trimStart()
            if (contentType.contains("text/html") || head.startsWith("<!DOCTYPE", ignoreCase = true) ||
                head.startsWith("<html", ignoreCase = true)
            ) {
                return MediaPlaylist(refusal = MediaDetect.REFUSE_NOT_STREAM)
            }
            if (!head.startsWith("#EXTM3U") && !head.contains("#EXTINF")) {
                return MediaPlaylist(refusal = MediaDetect.REFUSE_MANIFEST)
            }
            if (head.contains("#EXT-X-STREAM-INF") || head.contains("#EXT-X-MEDIA:")) {
                if (depth >= 2) return MediaPlaylist(refusal = HlsEngine.REFUSE_NESTED)
                val info = MediaDetect.parseHls(text, base)
                if (info.drm.isNotBlank()) return MediaPlaylist(refusal = info.drm)
                if (info.refusal.isNotBlank()) return MediaPlaylist(refusal = info.refusal)
                val chosen = HlsEngine.bestVideo(info.variants)
                    ?: return MediaPlaylist(refusal = FormatSelect.NO_VARIANT)
                return fetchPlaylist(task, chosen.url, depth + 1)
            }
            HlsEngine.parseMediaPlaylist(text, base)
        } finally {
            try {
                conn.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun fetchText(task: Task, url: String): String {
        var last: Throwable? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                val conn = open(task, url, null)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException(DownloadErrors.httpError(conn))
                    val base = conn.url?.toString() ?: url
                    lastUrl.set(base)
                    return conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                } finally {
                    try {
                        conn.disconnect()
                    } catch (_: Throwable) {
                    }
                }
            } catch (t: Throwable) {
                last = t
                val status = Queues.of(task.lane).statusOf(task.id)
                if (status == TaskStatus.CANCELLED || status == TaskStatus.PAUSED) throw t
                if (attempt >= MAX_ATTEMPTS) throw t
                delay(RETRY_DELAY_MS * attempt)
            }
        }
        throw last ?: IOException("Unavailable manifest")
    }

    private suspend fun downloadSegments(
        task: Task,
        playlist: MediaPlaylist,
        outFile: File,
        notify: (String, Int, String) -> Unit,
        basePercent: Int,
        spanPercent: Int,
        keyCache: HashMap<String, ByteArray>
    ) {
        val total = playlist.segments.size.coerceAtLeast(1)
        val doneFile = File(outFile.parentFile, outFile.name + ".done")
        val startDone = if (outFile.exists() && outFile.length() > 0L) {
            HlsCheckpoint.read(doneFile, total)
        } else {
            0
        }
        if (startDone >= total && outFile.exists() && outFile.length() > 0L) {
            val pct = basePercent + spanPercent
            Queues.of(task.lane).update(task.id, save = false) { it.copy(progress = (pct / 100f).coerceIn(0f, 1f)) }
            notify(task.title, pct, "")
            return
        }
        val tmp = File(outFile.parentFile, outFile.name + ".seg")
        val startedAt = System.currentTimeMillis()
        var downloaded = if (startDone > 0) outFile.length() else 0L
        if (startDone == 0) {
            try {
                doneFile.delete()
            } catch (_: Throwable) {
            }
        }
        FileOutputStream(outFile, startDone > 0).use { out ->
            if (startDone == 0 && playlist.initUri.isNotBlank() && BrowserUrl.isHttp(playlist.initUri)) {
                val init = fetchWithRetry(task, playlist.initUri, null)
                out.write(init)
                downloaded += init.size.toLong()
            }
            for ((index, segment) in playlist.segments.withIndex()) {
                if (index < startDone) continue
                val status = Queues.of(task.lane).statusOf(task.id)
                if (status == TaskStatus.CANCELLED) throw IOException("Cancelled")
                if (status == TaskStatus.PAUSED) throw IOException("Paused")
                val raw = fetchWithRetry(task, segment.uri, segment.byteRange.takeIf { it.isNotBlank() })
                val bytes = if (segment.keyUri.isBlank()) {
                    raw
                } else {
                    val key = keyCache[segment.keyUri] ?: fetchWithRetry(task, segment.keyUri, null).also {
                        keyCache[segment.keyUri] = it
                    }
                    decryptAes128(raw, key, ivBytes(segment.keyIv, segment.sequence))
                }
                tmp.writeBytes(bytes)
                tmp.inputStream().use { it.copyTo(out, BUFFER) }
                downloaded += bytes.size.toLong()
                HlsCheckpoint.write(doneFile, index + 1)
                try {
                    tmp.delete()
                } catch (_: Throwable) {
                }
                val done = index + 1
                val pct = basePercent + (spanPercent * done / total)
                val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                val speed = Transfer.rate(downloaded * 1000L / elapsed)
                Queues.of(task.lane).update(task.id, save = false) {
                    it.copy(progress = (pct / 100f).coerceIn(0f, 1f), speed = speed)
                }
                notify(task.title, pct, speed)
            }
        }
        try {
            tmp.delete()
        } catch (_: Throwable) {
        }
    }

    private suspend fun saveFetched(
        task: Task,
        url: String,
        range: String?,
        outFile: File,
        notify: (String, Int, String) -> Unit,
        basePercent: Int,
        spanPercent: Int
    ) {
        val bytes = fetchWithRetry(task, url, range)
        val status = Queues.of(task.lane).statusOf(task.id)
        if (status == TaskStatus.PAUSED) throw IOException("Paused")
        if (status == TaskStatus.CANCELLED) throw IOException("Cancelled")
        outFile.writeBytes(bytes)
        val pct = basePercent + spanPercent
        Queues.of(task.lane).update(task.id, save = false) { it.copy(progress = (pct / 100f).coerceIn(0f, 1f)) }
        notify(task.title, pct, "")
    }

    private suspend fun fetchWithRetry(task: Task, url: String, range: String?): ByteArray {
        var attempt = 0
        while (true) {
            attempt++
            try {
                return fetchBytes(task, url, range)
            } catch (t: Throwable) {
                val status = Queues.of(task.lane).statusOf(task.id)
                if (status == TaskStatus.CANCELLED || status == TaskStatus.PAUSED) throw t
                if (attempt >= MAX_ATTEMPTS) throw t
                delay(RETRY_DELAY_MS * attempt)
            }
        }
    }

    private fun fetchBytes(task: Task, url: String, range: String?): ByteArray {
        val conn = open(task, url, range)
        return try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException(DownloadErrors.httpError(conn))
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(BUFFER)
                while (true) {
                    val status = Queues.of(task.lane).statusOf(task.id)
                    if (status == TaskStatus.CANCELLED) throw IOException("Cancelled")
                    if (status == TaskStatus.PAUSED) throw IOException("Paused")
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
            }
            out.toByteArray()
        } finally {
            try {
                conn.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun ivBytes(hex: String, sequence: Long): ByteArray {
        val clean = hex.trim().removePrefix("0x").removePrefix("0X")
        if (clean.length == 32 && clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            val out = ByteArray(16)
            for (i in 0 until 16) {
                out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }
        val iv = ByteArray(16)
        var v = sequence
        for (i in 15 downTo 0) {
            iv[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
        return iv
    }

    private fun decryptAes128(raw: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        if (key.size != 16) throw IOException("Unsupported HLS key length")
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(raw)
    }

    private fun findFfmpeg(context: Context): File? {
        val roots = ArrayList<File>()
        try {
            roots.add(context.getDir("youtubedl-android", Context.MODE_PRIVATE))
        } catch (_: Throwable) {
        }
        roots.add(context.filesDir)
        val seen = HashSet<String>()
        for (root in roots) {
            if (!root.exists()) continue
            val stack = ArrayDeque<File>()
            stack.add(root)
            var visited = 0
            while (stack.isNotEmpty() && visited < 2000) {
                val dir = stack.removeFirst()
                visited++
                val children = dir.listFiles() ?: continue
                for (c in children) {
                    if (c.isDirectory) {
                        if (seen.add(c.absolutePath) && c.name != "cache") stack.add(c)
                    } else if (c.name == "ffmpeg" && c.canExecute()) {
                        return c
                    }
                }
            }
        }
        return null
    }

    private fun mergeWithFfmpeg(
        context: Context,
        inputs: List<File>,
        outFile: File,
        audioOnly: Boolean
    ): Boolean {
        val ffmpeg = findFfmpeg(context) ?: return false
        return try {
            if (outFile.exists()) outFile.delete()
            val cmd = ArrayList<String>()
            cmd.add(ffmpeg.absolutePath)
            cmd.add("-y")
            cmd.add("-hide_banner")
            cmd.add("-loglevel")
            cmd.add("error")
            for (f in inputs) {
                cmd.add("-i")
                cmd.add(f.absolutePath)
            }
            if (audioOnly) {
                cmd.add("-vn")
                cmd.add("-c:a")
                cmd.add("copy")
            } else if (inputs.size >= 2) {
                cmd.add("-map")
                cmd.add("0:v:0?")
                cmd.add("-map")
                cmd.add("1:a:0?")
                cmd.add("-c")
                cmd.add("copy")
            } else {
                cmd.add("-c")
                cmd.add("copy")
            }
            cmd.add(outFile.absolutePath)
            val process = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val done = process.waitFor(FFMPEG_TIMEOUT_SEC, TimeUnit.SECONDS)
            if (!done) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0 && outFile.exists() && outFile.length() > 0L
        } catch (_: Throwable) {
            try {
                if (outFile.exists()) outFile.delete()
            } catch (_: Throwable) {
            }
            false
        }
    }

    private fun open(task: Task, url: String, range: String?): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_MS
        conn.readTimeout = READ_MS
        conn.instanceFollowRedirects = true
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", task.userAgent.ifBlank { PreviewReader.USER_AGENT })
        if (task.referer.isNotBlank()) conn.setRequestProperty("Referer", task.referer)
        conn.setRequestProperty("Accept", "*/*")
        if (range != null) conn.setRequestProperty("Range", range)
        val scoped = HeaderScope.cookieFor(task.cookieHost, url, task.cookie)
        if (scoped.isNotBlank()) conn.setRequestProperty("Cookie", scoped)
        MediaAuth.headersFor(task.authHeaders, url).forEach { (name, value) ->
            conn.setRequestProperty(name, value)
        }
        return conn
    }

    private fun withExtension(name: String, ext: String): String {
        val clean = name.trim().ifBlank { "video." + ext }
        val dot = clean.lastIndexOf('.')
        if (dot > 0 && dot < clean.length - 1) {
            val current = clean.substring(dot + 1).lowercase(Locale.US)
            if (current == ext) return clean
            if (current == "mp4" || current == "ts" || current == "m3u8" || current == "m4a" || current == "mp3") {
                return clean.substring(0, dot) + "." + ext
            }
        }
        return clean + "." + ext
    }

}
