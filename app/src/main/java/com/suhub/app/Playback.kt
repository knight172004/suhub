package com.suhub.app

import android.content.Context
import android.content.Intent
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.MediaClock
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.RendererConfiguration
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.text.TextOutput
import com.suhub.app.ui.PlayerItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One shared ExoPlayer for the whole app so playback survives leaving the player screen,
 * keeps going in the background through PlaybackService and is controlled from the mini strip.
 */
object Playback {
    data class NowPlaying(
        val items: List<PlayerItem>,
        val index: Int,
        val title: String,
        val isPlaying: Boolean
    )

    /** Subtitle delay in milliseconds, read by the text renderer on every frame. */
    @Volatile
    var subtitleOffsetMs: Long = 0L

    private val _now = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _now

    private val _sleep = MutableStateFlow(SleepOption.OFF)
    val sleep: StateFlow<SleepOption> = _sleep

    private val _ab = MutableStateFlow(AbRepeat())
    val ab: StateFlow<AbRepeat> = _ab

    var sessionId: Long = 0L
        private set

    private var exo: ExoPlayer? = null
    private var app: Context? = null
    private var currentItems: List<PlayerItem> = emptyList()
    private val subtitleConfigs = HashMap<String, MediaItem.SubtitleConfiguration>()
    private var sleepJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerStarted = false

    fun player(context: Context): ExoPlayer {
        val appContext = context.applicationContext
        app = appContext
        val existing = exo
        if (existing != null) return existing
        val factory = OffsetRenderersFactory(appContext)
        val created = ExoPlayer.Builder(appContext, factory).build()
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        created.setAudioAttributes(attrs, true)
        created.setHandleAudioBecomingNoisy(true)
        created.addListener(listener)
        exo = created
        AudioEq.attach(appContext, created.audioSessionId)
        startTicker(appContext)
        return created
    }

    fun open(context: Context, items: List<PlayerItem>, startIndex: Int, requestId: Long) {
        if (items.isEmpty()) return
        val appContext = context.applicationContext
        val p = player(appContext)
        val safe = startIndex.coerceIn(0, items.lastIndex)
        if (sessionId == requestId && p.mediaItemCount > 0) {
            startService(appContext)
            updateNow()
            return
        }
        saveCurrent()
        sessionId = requestId
        currentItems = items
        subtitleConfigs.clear()
        subtitleOffsetMs = 0L
        _ab.value = AbRepeat()
        setSleep(SleepOption.OFF)
        val media = items.map { toMediaItem(it) }
        val startPos = Positions.get(appContext, items[safe].uri)
        p.setMediaItems(media, safe, startPos)
        p.prepare()
        p.playWhenReady = true
        AudioEq.attach(appContext, p.audioSessionId)
        startService(appContext)
        updateNow()
    }

    fun attachSubtitle(context: Context, uri: Uri, mime: String) {
        val p = exo ?: return
        val item = p.currentMediaItem ?: return
        if (currentItems.isEmpty()) return
        val config = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLanguage("und")
            .setLabel("External")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        subtitleConfigs[item.mediaId] = config
        val index = p.currentMediaItemIndex
        val position = p.currentPosition.coerceAtLeast(0L)
        val playing = p.playWhenReady
        val speed = p.playbackParameters.speed
        val media = currentItems.map { toMediaItem(it) }
        p.setMediaItems(media, index, position)
        p.setPlaybackSpeed(speed)
        p.prepare()
        p.playWhenReady = playing
    }

    fun setSleep(option: SleepOption) {
        _sleep.value = option
        sleepJob?.cancel()
        sleepJob = null
        if (option.minutes > 0) {
            sleepJob = scope.launch {
                delay(option.minutes * 60_000L)
                val p = exo
                if (p != null && (p.isPlaying || p.playWhenReady)) {
                    p.pause()
                }
                _sleep.value = SleepOption.OFF
            }
        }
    }

    fun setPointA() {
        _ab.value = _ab.value.withA(exo?.currentPosition ?: 0L)
    }

    fun setPointB() {
        val next = _ab.value.withB(exo?.currentPosition ?: 0L)
        _ab.value = next
        if (next.active) {
            val p = exo
            val pos = p?.currentPosition ?: 0L
            val a = next.aMs
            val b = next.bMs
            if (p != null && a != null && b != null && (pos < a || pos > b)) {
                p.seekTo(a)
            }
        }
    }

    fun clearAb() {
        _ab.value = AbRepeat()
    }

    fun toggle() {
        val p = exo ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(p.currentMediaItemIndex.coerceAtLeast(0), 0L)
            }
            p.play()
        }
    }

    fun saveNow() {
        saveCurrent()
    }

    fun stop(context: Context) {
        saveCurrent()
        val p = exo
        if (p != null) {
            try {
                p.pause()
                p.stop()
                p.clearMediaItems()
            } catch (_: Throwable) {
            }
        }
        subtitleConfigs.clear()
        currentItems = emptyList()
        sessionId = 0L
        _now.value = null
        _ab.value = AbRepeat()
        _sleep.value = SleepOption.OFF
        sleepJob?.cancel()
        sleepJob = null
        subtitleOffsetMs = 0L
        AudioEq.release()
        try {
            context.applicationContext.stopService(Intent(context.applicationContext, PlaybackService::class.java))
        } catch (_: Throwable) {
        }
    }

    private fun toMediaItem(item: PlayerItem): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(Uri.parse(item.uri))
            .setMediaId(item.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title.ifBlank { item.fileName })
                    .build()
            )
        val sub = subtitleConfigs[item.uri]
        if (sub != null) {
            builder.setSubtitleConfigurations(listOf(sub))
        }
        return builder.build()
    }

    private fun startService(context: Context) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
        } catch (_: Throwable) {
            try {
                context.startService(Intent(context, PlaybackService::class.java))
            } catch (_: Throwable) {
            }
        }
    }

    private fun startTicker(appContext: Context) {
        if (tickerStarted) return
        tickerStarted = true
        scope.launch {
            var lastSave = 0L
            while (isActive) {
                val p = exo
                if (p != null && p.mediaItemCount > 0) {
                    val position = p.currentPosition
                    val target = _ab.value.loopTarget(position)
                    if (target != null && p.isPlaying) {
                        p.seekTo(target)
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastSave >= 2000L) {
                        lastSave = now
                        if (p.isPlaying) saveCurrent()
                    }
                }
                delay(100L)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateNow()
            if (!isPlaying) saveCurrent()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && _sleep.value == SleepOption.END) {
                exo?.pause()
                _sleep.value = SleepOption.OFF
            }
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                _ab.value = AbRepeat()
            }
            updateNow()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                if (_sleep.value == SleepOption.END) {
                    exo?.pause()
                    _sleep.value = SleepOption.OFF
                }
                saveCurrent()
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            AudioEq.attach(app, audioSessionId)
        }
    }

    private fun updateNow() {
        val p = exo ?: return
        if (p.mediaItemCount == 0) {
            _now.value = null
            return
        }
        val index = p.currentMediaItemIndex.coerceIn(0, p.mediaItemCount - 1)
        val item = currentItems.getOrNull(index) ?: return
        _now.value = NowPlaying(
            items = currentItems,
            index = index,
            title = item.title.ifBlank { item.fileName },
            isPlaying = p.isPlaying
        )
    }

    private fun saveCurrent() {
        val p = exo ?: return
        val context = app ?: return
        try {
            if (p.mediaItemCount == 0) return
            val item = p.currentMediaItem ?: return
            val duration = p.duration
            Positions.save(
                context,
                item.mediaId,
                p.currentPosition.coerceAtLeast(0L),
                if (duration > 0L) duration else 0L
            )
        } catch (_: Throwable) {
        }
    }
}

/** Wraps the text renderer so the subtitle delay offset shifts when cues appear. */
private class OffsetTextRenderer(
    private val delegate: Renderer,
    private val offsetUs: () -> Long
) : Renderer {
    override fun getName(): String = delegate.name

    override fun getTrackType(): Int = delegate.trackType

    override fun getCapabilities(): RendererCapabilities = delegate.capabilities

    override fun init(index: Int, playerId: PlayerId, clock: Clock) =
        delegate.init(index, playerId, clock)

    override fun getMediaClock(): MediaClock? = delegate.mediaClock

    override fun getState(): Int = delegate.state

    override fun enable(
        configuration: RendererConfiguration,
        formats: Array<out Format>,
        stream: SampleStream,
        positionUs: Long,
        joining: Boolean,
        mayRenderStartOfStream: Boolean,
        startPositionUs: Long,
        offsetUs: Long,
        mediaPeriodId: MediaSource.MediaPeriodId
    ) = delegate.enable(
        configuration,
        formats,
        stream,
        positionUs,
        joining,
        mayRenderStartOfStream,
        startPositionUs,
        offsetUs,
        mediaPeriodId
    )

    override fun start() = delegate.start()

    override fun replaceStream(
        formats: Array<out Format>,
        stream: SampleStream,
        startPositionUs: Long,
        offsetUs: Long,
        mediaPeriodId: MediaSource.MediaPeriodId
    ) = delegate.replaceStream(formats, stream, startPositionUs, offsetUs, mediaPeriodId)

    override fun getStream(): SampleStream? = delegate.stream

    override fun hasReadStreamToEnd(): Boolean = delegate.hasReadStreamToEnd()

    override fun getReadingPositionUs(): Long = delegate.readingPositionUs

    override fun getDurationToProgressUs(positionUs: Long, elapsedRealtimeUs: Long): Long =
        delegate.getDurationToProgressUs(positionUs, elapsedRealtimeUs)

    override fun setCurrentStreamFinal() = delegate.setCurrentStreamFinal()

    override fun isCurrentStreamFinal(): Boolean = delegate.isCurrentStreamFinal

    override fun maybeThrowStreamError() = delegate.maybeThrowStreamError()

    override fun resetPosition(positionUs: Long) = delegate.resetPosition(positionUs)

    override fun setPlaybackSpeed(currentPlaybackSpeed: Float, targetPlaybackSpeed: Float) =
        delegate.setPlaybackSpeed(currentPlaybackSpeed, targetPlaybackSpeed)

    override fun enableMayRenderStartOfStream() = delegate.enableMayRenderStartOfStream()

    override fun setTimeline(timeline: Timeline) = delegate.setTimeline(timeline)

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        val adjusted = (positionUs - offsetUs()).coerceAtLeast(0L)
        delegate.render(adjusted, elapsedRealtimeUs)
    }

    override fun isReady(): Boolean = delegate.isReady

    override fun isEnded(): Boolean = delegate.isEnded

    override fun stop() = delegate.stop()

    override fun disable() = delegate.disable()

    override fun reset() = delegate.reset()

    override fun release() = delegate.release()

    override fun handleMessage(messageType: Int, message: Any?) = delegate.handleMessage(messageType, message)
}

private class OffsetRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>
    ) {
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        for (i in out.indices) {
            val renderer = out[i]
            if (renderer !is OffsetTextRenderer) {
                out[i] = OffsetTextRenderer(renderer) { Playback.subtitleOffsetMs * 1000L }
            }
        }
    }
}

/** System audio equalizer attached to the player's audio session. */
object AudioEq {
    data class Band(val label: String, val level: Int)

    data class State(
        val available: Boolean = false,
        val enabled: Boolean = false,
        val preset: Int = 0,
        val presets: List<String> = emptyList(),
        val bands: List<Band> = emptyList(),
        val minLevel: Int = 0,
        val maxLevel: Int = 0
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var eq: Equalizer? = null
    private var context: Context? = null

    fun attach(ctx: Context?, sessionId: Int) {
        val appContext = ctx?.applicationContext ?: return
        context = appContext
        releaseEq()
        if (sessionId <= 0) return
        try {
            val equalizer = Equalizer(0, sessionId)
            eq = equalizer
            equalizer.enabled = Prefs.equalizerEnabled(appContext)
            val presets = try {
                (0 until equalizer.numberOfPresets.toInt()).map { equalizer.getPresetName(it.toShort()) }
            } catch (_: Throwable) {
                emptyList()
            }
            val preset = Prefs.equalizerPreset(appContext).coerceIn(0, (presets.size - 1).coerceAtLeast(0))
            if (presets.isNotEmpty()) {
                try {
                    equalizer.usePreset(preset.toShort())
                } catch (_: Throwable) {
                }
            }
            publish(equalizer, preset, presets)
        } catch (_: Throwable) {
            eq = null
            _state.value = State(available = false)
        }
    }

    private fun publish(equalizer: Equalizer, preset: Int, presets: List<String>) {
        val range = try {
            equalizer.bandLevelRange
        } catch (_: Throwable) {
            shortArrayOf(-1500, 1500)
        }
        val bands = try {
            (0 until equalizer.numberOfBands.toInt()).map { i ->
                val band = i.toShort()
                val label = try {
                    val hz = equalizer.getCenterFreq(band) / 1000
                    if (hz >= 1000) (hz / 1000).toString() + " kHz" else hz.toString() + " Hz"
                } catch (_: Throwable) {
                    "Band " + (i + 1)
                }
                val level = try {
                    equalizer.getBandLevel(band).toInt()
                } catch (_: Throwable) {
                    0
                }
                Band(label, level)
            }
        } catch (_: Throwable) {
            emptyList()
        }
        _state.value = State(
            available = true,
            enabled = try {
                equalizer.enabled
            } catch (_: Throwable) {
                false
            },
            preset = preset,
            presets = presets,
            bands = bands,
            minLevel = range.getOrNull(0)?.toInt() ?: -1500,
            maxLevel = range.getOrNull(1)?.toInt() ?: 1500
        )
    }

    fun setEnabled(on: Boolean) {
        val appContext = context ?: return
        Prefs.setEqualizerEnabled(appContext, on)
        val equalizer = eq
        if (equalizer != null) {
            try {
                equalizer.enabled = on
            } catch (_: Throwable) {
            }
        }
        _state.value = _state.value.copy(enabled = on)
    }

    fun setPreset(index: Int) {
        val appContext = context ?: return
        val equalizer = eq ?: return
        val safe = index.coerceIn(0, (_state.value.presets.size - 1).coerceAtLeast(0))
        Prefs.setEqualizerPreset(appContext, safe)
        try {
            equalizer.usePreset(safe.toShort())
        } catch (_: Throwable) {
        }
        publish(equalizer, safe, _state.value.presets)
    }

    fun setBandLevel(index: Int, level: Int) {
        val equalizer = eq ?: return
        val clean = level.coerceIn(_state.value.minLevel, _state.value.maxLevel)
        try {
            equalizer.setBandLevel(index.toShort(), clean.toShort())
        } catch (_: Throwable) {
        }
        publish(equalizer, _state.value.preset, _state.value.presets)
    }

    private fun releaseEq() {
        try {
            eq?.release()
        } catch (_: Throwable) {
        }
        eq = null
    }

    fun release() {
        releaseEq()
        _state.value = State()
    }
}
