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

/**
 * Owns yt-dlp and ffmpeg setup. prepare() runs once at app start with a 60 second timeout,
 * a failure leaves a Failed state that the Tools tab can retry, and the automatic engine
 * update only ever runs after the engine is ready and nothing is downloading.
 */
object Engine {
    private const val TIMEOUT_SECONDS = 60L
    private const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state

    private val _version = MutableStateFlow<String?>(null)
    val version: StateFlow<String?> = _version

    private val _updating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = _updating

    private val _updateNote = MutableStateFlow<String?>(null)
    val updateNote: StateFlow<String?> = _updateNote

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
                val prefs = context.getSharedPreferences("suhub", Context.MODE_PRIVATE)
                val last = prefs.getLong("engine_checked_at", 0L)
                val now = System.currentTimeMillis()
                if (now - last > CHECK_INTERVAL_MS && _state.value is EngineState.Ready && !Queue.hasActive()) {
                    prefs.edit().putLong("engine_checked_at", now).apply()
                    runUpdate(context, manual = false)
                }
            } catch (_: Throwable) {
            }
        }
    }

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
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            _version.value = readVersion(context)
            if (status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                if (manual) _updateNote.value = "Engine is up to date"
            } else {
                _updateNote.value = "Engine updated to " + (_version.value ?: "the latest version")
            }
        } catch (t: Throwable) {
            _updateNote.value = "Update failed: " + cleanMessage(t)
        } finally {
            _updating.value = false
        }
    }
}
