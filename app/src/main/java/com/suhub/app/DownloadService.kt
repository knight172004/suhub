package com.suhub.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.suhub.app.browser.CookieExport
import com.suhub.app.browser.HeaderScope
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs downloads for both download systems in the background: the app lane (yt-dlp) and the
 * browser lane (the Suhub engine) each claim only their own rows, with their own pause flag and
 * their own concurrency, over one persistent notification. Pause, resume, cancel and retry are
 * per row; finished files of both lanes land in the same library. Temp files live in filesDir/downloads/<task id> and are removed
 * after every finished, failed or cancelled download; the finished file is copied into
 * Movies/Suhub or Music/Suhub.
 */
class DownloadService : Service() {

    private var scope: CoroutineScope? = null
    private var loop: Job? = null
    private val pumpActive = AtomicBoolean(false)
    private val pendingStarts = AtomicInteger(0)

    private val running: MutableSet<String> = Collections.synchronizedSet(mutableSetOf<String>())
    private val connections = ConcurrentHashMap<String, HttpURLConnection>()

    private var lastNotifyAt = 0L
    private var lastEmitAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ErrorLog.handler(applicationContext))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_CANCEL) {
            val id = intent.getStringExtra(EXTRA_ID)
            if (id != null) {
                if (running.contains(id)) {
                    try {
                        YoutubeDL.getInstance().destroyProcessById(id)
                    } catch (_: Throwable) {
                    }
                    try {
                        connections.remove(id)?.disconnect()
                        connections.keys.filter { it.startsWith("$id#") }.toList().forEach { key ->
                            connections.remove(key)?.disconnect()
                        }
                    } catch (_: Throwable) {
                    }
                }
                laneQueueOf(id).cancel(id)
                running.remove(id)
                try {
                    File(Files.tempRoot(this), id).deleteRecursively()
                } catch (_: Throwable) {
                }
            }
            if (loop?.isActive != true) finishUp()
            return START_NOT_STICKY
        }

        if (action == ACTION_PAUSE) {
            val id = intent.getStringExtra(EXTRA_ID)
            if (id != null) {
                laneQueueOf(id).pause(id)
                if (running.contains(id)) {
                    try {
                        YoutubeDL.getInstance().destroyProcessById(id)
                    } catch (_: Throwable) {
                    }
                    try {
                        connections.remove(id)?.disconnect()
                        connections.keys.filter { it.startsWith("$id#") }.toList().forEach { key ->
                            connections.remove(key)?.disconnect()
                        }
                    } catch (_: Throwable) {
                    }
                }
                running.remove(id)
            }
            if (loop?.isActive != true) finishUp()
            return START_NOT_STICKY
        }

        goForeground()
        pendingStarts.incrementAndGet()
        if (pumpActive.compareAndSet(false, true)) {
            loop = scope?.launch { pump() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        scope?.cancel()
    }

    /**
     * Runs the workers for every lane, then looks again for queued work. A start that arrives
     * while the workers are exiting is never lost: the pump either loops again or a fresh one
     * starts once this one has let go of the active flag.
     */
    private suspend fun pump() {
        try {
            while (true) {
                pendingStarts.set(0)
                Queues.initAll(applicationContext)
                coroutineScope {
                    for (lane in Queues.all()) {
                        repeat(lane.parallel) { launch { worker(lane) } }
                    }
                }
                val moreWork = Queues.all().any { q ->
                    !q.isPaused() && q.snapshot().tasks.any { it.status == TaskStatus.QUEUED }
                }
                if (!moreWork && pendingStarts.get() <= 0) break
            }
        } finally {
            pumpActive.set(false)
            if (pendingStarts.getAndSet(0) > 0 && pumpActive.compareAndSet(false, true)) {
                loop = scope?.launch { pump() }
            } else {
                finishUp()
            }
        }
    }

    private suspend fun worker(queue: LaneQueue) {
        while (true) {
            if (queue.isPaused()) break
            val queued = queue.snapshot().tasks.count { it.status == TaskStatus.QUEUED }
            if (queued == 0) break
            if (WifiRule.shouldWait(Prefs.wifiOnly(this), Net.isWifi(this) || Net.isVpnOrUnknown(this), queued)) {
                notifyWaitingForWifi()
                if (!awaitWifiOrPause(queue)) break
                continue
            }
            val task = queue.claimNext() ?: break
            running.add(task.id)
            try {
                downloadOne(task)
            } finally {
                running.remove(task.id)
            }
        }
    }

    /** The lane queue that owns a row, looked up across both download systems. */
    private fun laneQueueOf(id: String): LaneQueue {
        val browser = BrowserQueue.statusOf(id)
        return if (browser != null) BrowserQueue else Queue
    }

    /**
     * Waits for a Wi-Fi link through a network callback, with no polling: the first Wi-Fi
     * callback resumes the worker once, and pausing the queue ends the wait.
     */
    private suspend fun awaitWifiOrPause(queue: LaneQueue): Boolean = coroutineScope {
        // With a VPN up the active network has no Wi-Fi transport, so the Wi-Fi-only gate must
        // not hold the queue: a VPN link is treated as connected rather than waiting forever.
        if (Net.isVpnOrUnknown(applicationContext)) return@coroutineScope true
        val wifi = async { Net.awaitWifi(applicationContext) }
        val paused = async { queue.state.first { it.paused } }
        try {
            select<Boolean> {
                wifi.onAwait { it }
                paused.onAwait { false }
            }
        } finally {
            wifi.cancel()
            paused.cancel()
        }
    }

    private fun notifyWaitingForWifi() {
        val now = System.currentTimeMillis()
        if (now - lastNotifyAt < 1500L) return
        lastNotifyAt = now
        val notification: Notification = builder()
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Waiting for Wi-Fi")
            .setProgress(0, 0, true)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_ID, notification)
        } catch (_: Throwable) {
        }
    }

    private suspend fun awaitEngine(): Boolean {
        var waited = 0
        while (waited < 120) {
            when (Engine.state.value) {
                is EngineState.Ready -> return true
                is EngineState.Failed -> return false
                is EngineState.Preparing, is EngineState.Idle -> {
                    if (Engine.state.value is EngineState.Idle) Engine.prepare(this)
                }
            }
            delay(500L)
            waited++
        }
        return Engine.state.value is EngineState.Ready
    }

    private fun refreshTask(original: Task): Task {
        val session = try {
            com.suhub.app.browser.MediaDetector.refreshSessionFor(
                original.url,
                original.referer,
                original.cookie,
                original.cookieHost,
                original.authHeaders,
                original.userAgent
            )
        } catch (_: Throwable) {
            null
        }
        var updated = if (session == null) original else original.copy(
            url = session.url,
            cookie = session.cookie,
            cookieHost = session.cookieHost,
            authHeaders = session.authHeaders,
            referer = session.referer.ifBlank { original.referer },
            userAgent = session.userAgent.ifBlank { original.userAgent }
        )
        // Always read the live CookieManager: a CDN host may hold cookies the task never captured.
        val live = try {
            com.suhub.app.browser.MediaDetector.liveCookies(updated.url, updated.referer)
        } catch (_: Throwable) {
            "" to ""
        }
        if (live.first.isNotBlank()) {
            updated = updated.copy(cookie = live.first, cookieHost = live.second)
        } else if (updated.cookie.isNotBlank() &&
            HeaderScope.cookieFor(updated.cookieHost, updated.url, updated.cookie).isBlank()
        ) {
            updated = updated.copy(cookie = "", cookieHost = "")
        }
        if (updated != original) {
            Queues.of(original.lane).update(original.id) {
                it.copy(
                    url = updated.url,
                    cookie = updated.cookie,
                    cookieHost = updated.cookieHost,
                    authHeaders = updated.authHeaders,
                    referer = updated.referer,
                    userAgent = updated.userAgent
                )
            }
        }
        return updated
    }

    private suspend fun runYtdlp(
        task: Task,
        attempt: DownloadHeaders.Target,
        tempDir: File,
        cookieFile: String,
        callback: (Float, Long, String) -> Unit
    ): Boolean {
        val request = YoutubeDLRequest(attempt.url)
        val options = DownloadHeaders.commandArgs(
            task = task,
            target = attempt,
            cookieFile = cookieFile,
            fragments = Prefs.fragments(this),
            speedLimitKbps = Prefs.speedLimitKbps(this),
            stream = FormatSelect.isStream(attempt.url),
            ffmpegReady = Engine.isFfmpegReady
        )
        for ((option, value) in options) {
            if (value == null) request.addOption(option) else request.addOption(option, value)
        }

        val templateQuality = task.quality.ifBlank {
            if (task.mode == Mode.AUDIO) "audio" else "video"
        }
        val templateIndex = if (task.playlistIndex > 0) task.playlistIndex else 1
        val outputPattern = if (task.fileName.isNotBlank()) {
            Files.safeName(task.fileName)
        } else {
            Templates.toYtdlp(
                Prefs.filenameTemplate(this),
                quality = templateQuality,
                date = Templates.today(),
                index = templateIndex
            )
        }
        request.addOption("-o", File(tempDir, outputPattern).absolutePath)

        var sidecarSubs = false
        val customFormat = if (attempt.page) null else RouteCodec.ytdlpFormat(task.formatId)
        when (task.mode) {
            Mode.AUDIO -> {
                val container = task.audioContainer.trim().lowercase()
                val audioContainer = if (container in AUDIO_CONTAINERS) container else "mp3"
                request.addOption("-f", FormatSelect.selector(audio = true, custom = customFormat))
                request.addOption("-x")
                request.addOption("--audio-format", audioContainer)
                if (audioContainer != "flac") request.addOption("--audio-quality", "0")
                request.addOption("--embed-thumbnail")
                request.addOption("--add-metadata")
            }
            Mode.VIDEO -> {
                request.addOption("-f", FormatSelect.selector(audio = false, custom = customFormat))
                request.addOption("--merge-output-format", "mp4")
                val subLangs = Prefs.subtitleLangs(this)
                if (subLangs.isNotEmpty()) {
                    val embed = Prefs.subtitleEmbed(this)
                    if (embed && !Engine.isFfmpegReady) {
                        // Embedding needs ffmpeg: skip subtitles cleanly instead of failing the download.
                    } else {
                        request.addOption("--write-subs")
                        val auto = subLangs.contains("auto")
                        val explicit = subLangs.filter { it != "auto" }.sorted()
                        if (auto) request.addOption("--write-auto-subs")
                        request.addOption(
                            "--sub-langs",
                            if (explicit.isEmpty()) "all,-live_chat" else explicit.joinToString(",")
                        )
                        request.addOption("--sub-format", "srt/vtt/best")
                        if (embed) {
                            request.addOption("--embed-subs")
                        } else {
                            sidecarSubs = true
                        }
                    }
                }
            }
        }
        YoutubeDL.getInstance().execute(request, task.id, callback)
        return sidecarSubs
    }

    private suspend fun downloadOne(incoming: Task) {
        var task = refreshTask(incoming)
        val q = Queues.of(task.lane)
        val tempDir = File(Files.tempRoot(this), task.id)
        val jarName = "task-" + task.id + ".cookies.txt"
        var cookieFile = ""
        try {
            // A temp folder left by a paused or killed run is kept so a resume continues from it.
            val hadTemp = tempDir.exists() && tempDir.list()?.isNotEmpty() == true
            tempDir.mkdirs()

            val free = Files.freeBytes(this)
            val need = if (task.sizeBytes > 0L) task.sizeBytes + task.sizeBytes / 10 else 20L * 1024 * 1024
            if (free < need) {
                q.update(task.id) {
                    it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = "Not enough storage space")
                }
                return
            }

            q.update(task.id) {
                it.copy(
                    status = TaskStatus.RUNNING,
                    progress = if (hadTemp) it.progress else 0f,
                    speed = "",
                    eta = -1L,
                    error = null
                )
            }
            notifyProgress(task.title, 0, "")

            if (task.direct) {
                DirectDownloader.download(this, task, tempDir, connections) { title, percent, speed ->
                    notifyProgress(title, percent, speed)
                }
                return
            }

            // Legacy auto tags unwrap onto their Suhub route only; a browser task never reaches yt-dlp.
            val route = RouteCodec.routeFor(task.lane, task.formatId)
            if (route == RouteCodec.Route.HLS || route == RouteCodec.Route.PAIR ||
                route == RouteCodec.Route.DASH || route == RouteCodec.Route.DIRECT
            ) {
                val normalized = RouteCodec.normalized(task.formatId)
                if (normalized != null && normalized != task.formatId) {
                    task = task.copy(formatId = normalized)
                    q.update(task.id) { it.copy(formatId = normalized) }
                }
            }
            when (route) {
                RouteCodec.Route.HLS, RouteCodec.Route.PAIR, RouteCodec.Route.DASH -> {
                    HlsDownloader.download(this, task, tempDir) { title, percent, speed ->
                        notifyProgress(title, percent, speed)
                    }
                    return
                }
                RouteCodec.Route.DIRECT -> {
                    DirectDownloader.download(this, task, tempDir, connections) { title, percent, speed ->
                        notifyProgress(title, percent, speed)
                    }
                    return
                }
                RouteCodec.Route.UNSUPPORTED -> {
                    q.update(task.id) {
                        it.copy(
                            status = TaskStatus.FAILED,
                            speed = "",
                            eta = -1L,
                            error = "Not supported by the Suhub engine"
                        )
                    }
                    return
                }
                RouteCodec.Route.YTDLP -> Unit
            }

            if (!awaitEngine()) {
                ErrorLog.record(this, "engine", "engine not ready")
                q.update(task.id) {
                    it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = "Engine not ready")
                }
                return
            }

            if (task.mode == Mode.AUDIO && !Engine.isFfmpegReady) {
                q.update(task.id) {
                    it.copy(
                        status = TaskStatus.FAILED,
                        speed = "",
                        eta = -1L,
                        error = "Audio conversion needs ffmpeg, which is not available"
                    )
                }
                return
            }

            cookieFile = try {
                CookieExport.writeJar(applicationContext, jarName, task.url, task.referer)
            } catch (_: Throwable) {
                ""
            }

            val callback: (Float, Long, String) -> Unit = { progress, eta, line ->
                val fraction = if (progress < 0f) 0f else (progress / 100f).coerceIn(0f, 1f)
                val parsed = parseSpeed(line)
                val now = System.currentTimeMillis()
                if (now - lastEmitAt > 140L) {
                    lastEmitAt = now
                    val current = q.snapshot().tasks.firstOrNull { it.id == task.id }
                    val previous = current?.speedSamples ?: emptyList()
                    val bps = Transfer.bpsFromLabel(parsed)
                    val samples = if (bps > 0L) Transfer.pushSample(previous, bps) else previous
                    val rolling = Transfer.rollingBps(samples)
                    val label = if (rolling > 0L) Transfer.rate(rolling) else (parsed ?: current?.speed ?: "")
                    val size = if (current != null && current.sizeBytes > 0L) current.sizeBytes else task.sizeBytes
                    val doneBytes = if (size > 0L) (size * fraction).toLong() else 0L
                    val computedEta = if (size > 0L && rolling > 0L) {
                        Transfer.etaSeconds(size, doneBytes, rolling)
                    } else {
                        -1L
                    }
                    val finalEta = if (computedEta >= 0L) computedEta else eta
                    q.update(task.id, save = false) { item ->
                        item.copy(progress = fraction, eta = finalEta, speed = label, speedSamples = samples)
                    }
                    notifyProgress(task.title, (fraction * 100).toInt(), label)
                }
            }

            var sidecarSubs = false
            var lastFailure: Throwable? = null
            var finished = false
            for (attempt in DownloadHeaders.engineTargets(task)) {
                val preStatus = q.statusOf(task.id)
                if (preStatus == TaskStatus.CANCELLED || preStatus == TaskStatus.PAUSED) return
                try {
                    sidecarSubs = runYtdlp(task, attempt, tempDir, cookieFile, callback)
                    finished = true
                    break
                } catch (canceled: YoutubeDL.CanceledException) {
                    throw canceled
                } catch (t: Throwable) {
                    if (q.statusOf(task.id) == TaskStatus.PAUSED) return
                    if (q.statusOf(task.id) == TaskStatus.CANCELLED) return
                    lastFailure = t
                    try {
                        tempDir.listFiles()?.forEach { it.deleteRecursively() }
                    } catch (_: Throwable) {
                    }
                }
            }
            if (!finished) throw lastFailure ?: IOException("Download failed")
            if (q.statusOf(task.id) == TaskStatus.PAUSED) return
            if (q.statusOf(task.id) == TaskStatus.CANCELLED) return

            val output = pickOutput(tempDir) ?: throw IOException("No output file was produced")
            val expected = Checksum.decode(task.sourceHash)
            var verified = ""
            if (expected != null) {
                val actual = Checksum.fileHex(output, expected.algo)
                if (actual != null) {
                    if (!Checksum.matches(expected, actual)) {
                        q.update(task.id) {
                            it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = Checksum.MISMATCH)
                        }
                        return
                    }
                    verified = Checksum.RESULT_OK
                }
            }
            val saved = Files.export(this, output, output.name, task.mode == Mode.AUDIO)
            if (sidecarSubs) {
                try {
                    tempDir.listFiles()
                        ?.filter { it.isFile && it != output && SUBTITLE_EXTS.contains(it.extension.lowercase()) }
                        ?.forEach { sub -> Files.exportDirect(this, sub, sub.name) }
                } catch (_: Throwable) {
                }
            }
            val title = output.nameWithoutExtension.ifBlank { task.title }
            val finishedAt = System.currentTimeMillis()
            val existingFiles = q.snapshot().tasks
                .filter { it.id != task.id && it.status == TaskStatus.DONE && !it.fileUri.isNullOrBlank() }
                .map { FileEntry(it.fileUri.orEmpty(), it.fileName, it.sizeBytes) }
            val duplicateOf = FileDuplicates.duplicateName(saved.name, saved.size, saved.uri, existingFiles)
            q.update(task.id) {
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
            q.snapshot().tasks.firstOrNull { it.id == task.id }?.let { HistoryStore.add(this, it) }
            notifyProgress(title, 100, "")
        } catch (canceled: YoutubeDL.CanceledException) {
            if (q.statusOf(task.id) == TaskStatus.PAUSED) return
            q.cancel(task.id)
        } catch (t: Throwable) {
            val status = q.statusOf(task.id)
            if (status != TaskStatus.CANCELLED && status != TaskStatus.PAUSED) {
                ErrorLog.record(this, "download", t)
                if (Prefs.wifiOnly(this) && !Net.isWifi(this) && !Net.isVpnOrUnknown(this)) {
                    q.update(task.id) {
                        it.copy(status = TaskStatus.QUEUED, progress = 0f, speed = "", eta = -1L, error = null)
                    }
                    return
                }
                val message = if (task.mode == Mode.VIDEO && FormatSelect.isImageOnlyError(t.message)) {
                    FormatSelect.refusalMessage(t.message)
                } else {
                    DownloadErrors.message(t.message, hadReferer = task.referer.isNotBlank())
                }
                q.update(task.id) {
                    it.copy(status = TaskStatus.FAILED, speed = "", eta = -1L, error = message)
                }
            }
        } finally {
            val paused = q.statusOf(task.id) == TaskStatus.PAUSED
            if (!paused) {
                try {
                    tempDir.deleteRecursively()
                } catch (_: Throwable) {
                }
            }
            try {
                CookieExport.clearJar(applicationContext, jarName)
            } catch (_: Throwable) {
            }
            if (tempDir.parentFile?.exists() == true && tempDir.parentFile?.list()?.isEmpty() == true) {
                try {
                    tempDir.parentFile?.delete()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun pickOutput(dir: File): File? {
        val files = dir.listFiles() ?: return null
        return files
            .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            .maxByOrNull { it.length() }
    }

    private fun parseSpeed(line: String): String? {
        val match = SPEED.find(line) ?: return null
        return match.groupValues[1].replace(" ", "") + "/s"
    }

    private fun finishUp() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        stopSelf()
    }

    private fun goForeground() {
        createChannel()
        val notification = builder()
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Starting download")
            .setProgress(0, 0, true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ServiceCompat.startForeground(this, NOTIF_ID, notification, 0)
        }
    }

    private fun builder(): NotificationCompat.Builder {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setColor(ContextCompat.getColor(this, R.color.accent))
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
    }

    private fun notifyProgress(title: String, percent: Int, speed: String) {
        val now = System.currentTimeMillis()
        if (now - lastNotifyAt < 600L) return
        lastNotifyAt = now
        val text = if (percent > 0) {
            if (speed.isEmpty()) "$percent%" else "$percent% · $speed"
        } else {
            "Starting download"
        }
        val notification: Notification = builder()
            .setContentTitle(title.ifBlank { getString(R.string.app_name) })
            .setContentText(text)
            .setProgress(100, percent, percent <= 0)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_ID, notification)
        } catch (_: Throwable) {
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL = "suhub_downloads"
        private const val NOTIF_ID = 4310
        private const val ACTION_PROCESS = "com.suhub.app.action.PROCESS"
        private const val ACTION_CANCEL = "com.suhub.app.action.CANCEL"
        private const val ACTION_PAUSE = "com.suhub.app.action.PAUSE"
        private const val EXTRA_ID = "id"

        private val SPEED = Regex("""at\s+([0-9]+(?:\.[0-9]+)?\s*[KMG]?i?B/s)""")
        private val AUDIO_CONTAINERS = setOf("m4a", "mp3", "opus", "flac")
        private val SUBTITLE_EXTS = setOf("vtt", "srt", "ass", "ssa")

        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java).setAction(ACTION_PROCESS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context, id: String) {
            val queue = if (BrowserQueue.statusOf(id) != null) BrowserQueue else Queue
            queue.cancel(id)
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_ID, id)
            try {
                context.startService(intent)
            } catch (_: Throwable) {
            }
        }

        /** Pauses one download, keeping its temp files and the Suhub segment checkpoint. */
        fun pause(context: Context, id: String) {
            val queue = if (BrowserQueue.statusOf(id) != null) BrowserQueue else Queue
            val status = queue.statusOf(id) ?: return
            if (status != TaskStatus.QUEUED && status != TaskStatus.RUNNING) return
            queue.pause(id)
            if (status == TaskStatus.RUNNING) {
                val intent = Intent(context, DownloadService::class.java)
                    .setAction(ACTION_PAUSE)
                    .putExtra(EXTRA_ID, id)
                try {
                    context.startService(intent)
                } catch (_: Throwable) {
                }
            }
        }
    }
}
