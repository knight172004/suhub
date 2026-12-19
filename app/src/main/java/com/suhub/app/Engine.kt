package com.suhub.app

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

sealed class EngineState {
    object Idle : EngineState()
    object Preparing : EngineState()
    object Ready : EngineState()
    data class Failed(val message: String) : EngineState()
}

/** What the last manual engine update ended in; the settings screen turns it into a sentence. */
sealed class EngineNote {
    object UpToDate : EngineNote()
    data class Updated(val version: String?) : EngineNote()
    data class Failed(val message: String) : EngineNote()
}

/**
 * The engine update choices: which yt-dlp channel to follow and how often to check.
 * Pure JVM so the arithmetic can be tested without a device.
 */
object EngineSettings {
    const val STABLE = "stable"
    const val NIGHTLY = "nightly"
    const val AUTO_OFF = "off"
    const val AUTO_DAILY = "daily"
    const val AUTO_WEEKLY = "weekly"
    const val AUTO_MONTHLY = "monthly"

    val channels = listOf(STABLE, NIGHTLY)
    val intervals = listOf(AUTO_OFF, AUTO_DAILY, AUTO_WEEKLY, AUTO_MONTHLY)

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun channel(raw: String?): String = if (raw == NIGHTLY) NIGHTLY else STABLE

    fun interval(raw: String?): String {
        val value = raw?.trim().orEmpty()
        return if (value in intervals) value else AUTO_WEEKLY
    }

    /** How long between automatic update checks; 0 when automatic updates are off. */
    fun intervalMs(raw: String?): Long = when (interval(raw)) {
        AUTO_DAILY -> DAY_MS
        AUTO_WEEKLY -> 7L * DAY_MS
        AUTO_MONTHLY -> 30L * DAY_MS
        else -> 0L
    }

    /** True when an automatic check is due: the interval is on and enough time has passed. */
    fun due(raw: String?, lastCheckMs: Long, nowMs: Long): Boolean {
        val every = intervalMs(raw)
        if (every <= 0L) return false
        if (lastCheckMs <= 0L) return true
        return nowMs - lastCheckMs >= every
    }

    fun youtubeChannel(raw: String?): YoutubeDL.UpdateChannel =
        if (channel(raw) == NIGHTLY) YoutubeDL.UpdateChannel.NIGHTLY else YoutubeDL.UpdateChannel.STABLE
}

/**
 * Owns yt-dlp and ffmpeg setup. prepare() runs once at app start with a 60 second timeout,
 * a failure leaves a Failed state that the settings screen can retry, and the automatic engine
 * update only ever runs after the engine is ready and nothing is downloading.
 */
object Engine {
    private const val TIMEOUT_SECONDS = 60L
    private const val PREFS = "suhub"
    private const val KEY_CHECKED_AT = "engine_checked_at"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state

    private val _version = MutableStateFlow<String?>(null)
    val version: StateFlow<String?> = _version

    private val _updating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = _updating

    private val _note = MutableStateFlow<EngineNote?>(null)
    val note: StateFlow<EngineNote?> = _note

    private val _ffmpegReady = MutableStateFlow(false)
    val ffmpegReady: StateFlow<Boolean> = _ffmpegReady

    val isFfmpegReady: Boolean get() = _ffmpegReady.value

    val isReady: Boolean get() = _state.value is EngineState.Ready

    @Synchronized
    fun prepare(context: Context) {
        val app = context.applicationContext
        val current = _state.value
        if (current is EngineState.Ready || current is EngineState.Preparing) return
        _state.value = EngineState.Preparing
        scope.launch {
            try {
                initWithTimeout(app)
                _version.value = readVersion(app)
                _state.value = EngineState.Ready
                maybeAutoUpdate(app)
            } catch (t: Throwable) {
                _state.value = EngineState.Failed(cleanMessage(t))
            }
        }
    }

    fun retry(context: Context) {
        if (_state.value is EngineState.Preparing) return
        prepare(context)
    }

    private fun initWithTimeout(app: Context) {
        val executor = Executors.newSingleThreadExecutor()
        val future = executor.submit(Runnable {
            YoutubeDL.getInstance().init(app)
            try {
                FFmpeg.getInstance().init(app)
                _ffmpegReady.value = true
            } catch (_: Throwable) {
                _ffmpegReady.value = false
            }
        })
        try {
            future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            future.cancel(true)
            throw RuntimeException("Engine setup timed out")
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } finally {
            executor.shutdownNow()
        }
    }

    private fun cleanMessage(t: Throwable): String {
        val raw = t.message ?: t.javaClass.simpleName
        return raw.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "Engine setup failed" }
    }

    fun readVersion(context: Context): String? = try {
        YoutubeDL.versionName(context)
    } catch (_: Throwable) {
        null
    }

    private fun maybeAutoUpdate(context: Context) {
        scope.launch {
            try {
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val last = prefs.getLong(KEY_CHECKED_AT, 0L)
                val now = System.currentTimeMillis()
                if (EngineSettings.due(AppSettings.engineAutoUpdate(context), last, now) &&
                    _state.value is EngineState.Ready && !Queue.hasActive()
                ) {
                    prefs.edit().putLong(KEY_CHECKED_AT, now).apply()
                    runUpdate(context, manual = false)
                }
            } catch (_: Throwable) {
            }
        }
    }

    /** Refresh the engine now from the chosen channel. */
    fun update(context: Context) {
        if (_updating.value || _state.value !is EngineState.Ready) return
        val app = context.applicationContext
        scope.launch {
            runUpdate(app, manual = true)
        }
    }

    private fun runUpdate(context: Context, manual: Boolean) {
        if (_updating.value) return
        _updating.value = true
        _note.value = null
        try {
            val channel = EngineSettings.youtubeChannel(AppSettings.engineChannel(context))
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
            _version.value = readVersion(context)
            if (status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                if (manual) _note.value = EngineNote.UpToDate
            } else {
                _note.value = EngineNote.Updated(_version.value)
            }
        } catch (t: Throwable) {
            _note.value = EngineNote.Failed(cleanMessage(t))
        } finally {
            _updating.value = false
        }
    }
}
