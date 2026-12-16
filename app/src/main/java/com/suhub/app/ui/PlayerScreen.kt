package com.suhub.app.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.suhub.app.Format
import com.suhub.app.Library
import com.suhub.app.LibraryKind
import com.suhub.app.Playback
import com.suhub.app.PlayerGesture
import com.suhub.app.PlayerSpeeds
import com.suhub.app.R
import com.suhub.app.SleepOption
import com.suhub.app.SubtitleFile
import com.suhub.app.Tokens
import kotlinx.coroutines.delay
import kotlin.math.abs

data class PlayerItem(val uri: String, val title: String, val fileName: String)

@Composable
fun PlayerScreen(
    items: List<PlayerItem>,
    startIndex: Int,
    requestId: Long,
    onClose: () -> Unit
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val safeStart = startIndex.coerceIn(0, items.lastIndex)
    val exo = remember { Playback.player(context) }
    var index by remember { mutableStateOf(safeStart) }
    var isPlaying by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableStateOf(0) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableStateOf(0f) }
    var speed by remember { mutableStateOf(exo.playbackParameters.speed) }
    var speedMenu by remember { mutableStateOf(false) }
    var subsMenu by remember { mutableStateOf(false) }
    var audioMenu by remember { mutableStateOf(false) }
    var timerMenu by remember { mutableStateOf(false) }
    var abMenu by remember { mutableStateOf(false) }
    var textGroups by remember { mutableStateOf(exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }) }
    var audioGroups by remember { mutableStateOf(exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }) }
    var subtitleTouched by remember { mutableStateOf(false) }
    var pendingExternal by remember { mutableStateOf(false) }
    var landscape by remember { mutableStateOf(false) }
    var inPip by remember { mutableStateOf(false) }
    var gestureLabel by remember { mutableStateOf<String?>(null) }
    var boxWidth by remember { mutableStateOf(1) }
    var boxHeight by remember { mutableStateOf(1) }
    var syncDialog by remember { mutableStateOf(false) }
    var eqDialog by remember { mutableStateOf(false) }
    val sleepOption by Playback.sleep.collectAsState()
    val ab by Playback.ab.collectAsState()

    val pipSupported = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {
            }
            val name = displayName(context, uri)
            val mime = SubtitleFile.mimeFor(name)
            pendingExternal = true
            subtitleTouched = true
            Playback.attachSubtitle(context, uri, mime)
            gestureLabel = "Subtitle loaded"
        }
    }

    fun bump() {
        interaction += 1
        controlsVisible = true
    }

    fun saveNow() {
        Playback.saveNow()
    }

    fun restoreWindow() {
        try {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            val window = activity?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Throwable) {
        }
    }

    fun setLandscape(on: Boolean) {
        landscape = on
        try {
            activity?.requestedOrientation = if (on) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val window = activity?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                if (on) {
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun selectSubtitle(groupIndex: Int) {
        subtitleTouched = true
        val params = exo.trackSelectionParameters.buildUpon()
        if (groupIndex < 0) {
            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            params.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            val group = textGroups.getOrNull(groupIndex) ?: return
            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            params.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            params.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        }
        exo.trackSelectionParameters = params.build()
    }

    fun selectAudio(groupIndex: Int, trackIndex: Int) {
        val group = audioGroups.getOrNull(groupIndex) ?: return
        val params = exo.trackSelectionParameters.buildUpon()
        params.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        params.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
        exo.trackSelectionParameters = params.build()
    }

    fun seekBy(deltaMs: Long, label: String) {
        val d = exo.duration
        var target = exo.currentPosition + deltaMs
        if (d > 0L) {
            target = target.coerceIn(0L, d)
        } else {
            target = target.coerceAtLeast(0L)
        }
        exo.seekTo(target)
        positionMs = target
        gestureLabel = label
    }

    fun togglePlay() {
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun closePlayer() {
        saveNow()
        setLandscape(false)
        onClose()
    }

    fun enterPip() {
        if (!pipSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val video = exo.videoSize
            var ratio = Rational(16, 9)
            if (video.width > 0 && video.height > 0) {
                var w = video.width
                var h = video.height
                val max = 2.39
                val min = 1 / 2.39
                val value = w.toDouble() / h.toDouble()
                if (value > max) {
                    w = (h * max).toInt()
                }
                if (value < min) {
                    h = (w / min).toInt()
                }
                if (w > 0 && h > 0) ratio = Rational(w, h)
            }
            activity?.enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(ratio).build()
            )
        } catch (_: Throwable) {
        }
    }

    BackHandler {
        closePlayer()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val act = context as? Activity
            when (event) {
                Lifecycle.Event.ON_PAUSE -> if (act?.isInPictureInPictureMode == true) inPip = true
                Lifecycle.Event.ON_RESUME -> if (act?.isInPictureInPictureMode != true) inPip = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    controlsVisible = true
                }
                if (state == Player.STATE_READY) {
                    val d = exo.duration
                    if (d > 0L) durationMs = d
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                index = exo.currentMediaItemIndex
                val key = mediaItem?.mediaId ?: return
                val resume = com.suhub.app.Positions.get(context, key)
                if (resume > 0L && exo.currentPosition < 1000L) {
                    exo.seekTo(resume)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
                textGroups = groups
                audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
                if (pendingExternal) {
                    val extIndex = groups.indexOfFirst { g ->
                        g.length > 0 && (g.getTrackFormat(0).label == "External" || g.getTrackFormat(0).language == "und")
                    }
                    if (extIndex >= 0) {
                        selectSubtitle(extIndex)
                        pendingExternal = false
                    }
                } else if (!subtitleTouched && groups.isNotEmpty() && groups.none { it.isSelected }) {
                    selectSubtitle(0)
                    subtitleTouched = false
                }
            }
        }
        exo.addListener(listener)
        onDispose {
            try {
                exo.removeListener(listener)
            } catch (_: Throwable) {
            }
            saveNow()
        }
    }

    LaunchedEffect(requestId) {
        Playback.open(context, items, safeStart, requestId)
        speed = exo.playbackParameters.speed
    }

    DisposableEffect(Unit) {
        onDispose {
            restoreWindow()
        }
    }

    LaunchedEffect(exo) {
        while (true) {
            if (!scrubbing) {
                positionMs = exo.currentPosition.coerceAtLeast(0L)
                val d = exo.duration
                durationMs = if (d > 0L) d else 0L
            }
            delay(250L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, interaction, scrubbing) {
        if (controlsVisible && isPlaying && !scrubbing) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureLabel) {
        if (gestureLabel != null) {
            delay(900L)
            gestureLabel = null
        }
    }

    val currentItem = items.getOrNull(index.coerceIn(0, items.lastIndex)) ?: items.first()
    val audioOnly = Library.kindOf(currentItem.fileName.ifBlank { currentItem.title }) == LibraryKind.AUDIO
    val totalMs = durationMs.coerceAtLeast(1L)
    val totalAudioTracks = audioGroups.sumOf { it.length }
    val selectedSubtitleLabel = remember(textGroups) {
        val selected = textGroups.firstOrNull { it.isSelected }
        if (selected != null) subtitleLabel(selected) else "CC"
    }
    val selectedAudioLabel = remember(audioGroups) {
        val group = audioGroups.firstOrNull { it.isSelected }
        if (group != null) audioLabel(group, 0) else "Audio"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                boxWidth = it.width.coerceAtLeast(1)
                boxHeight = it.height.coerceAtLeast(1)
            }
            .background(Color.Black)
            .pointerInput(exo) {
                detectTapGestures(
                    onTap = {
                        if (controlsVisible) {
                            controlsVisible = false
                        } else {
                            bump()
                        }
                    },
                    onDoubleTap = { offset ->
                        val w = boxWidth.coerceAtLeast(1).toFloat()
                        when {
                            offset.x < w / 3f -> seekBy(-10_000L, "-10s")
                            offset.x > w * 2f / 3f -> seekBy(10_000L, "+10s")
                            else -> {
                                val willPlay = !exo.isPlaying
                                if (willPlay) exo.play() else exo.pause()
                                gestureLabel = if (willPlay) "Playing" else "Paused"
                            }
                        }
                    }
                )
            }
            .pointerInput(exo, boxWidth, boxHeight) {
                var mode = 0
                var startX = 0f
                var totalX = 0f
                var totalY = 0f
                var startPos = 0L
                var targetPos = 0L
                var startBright = 0.5f
                var startVol = 0
                var maxVol = 1
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                detectDragGestures(
                    onDragStart = { offset ->
                        mode = 0
                        startX = offset.x
                        totalX = 0f
                        totalY = 0f
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        totalX += drag.x
                        totalY += drag.y
                        if (mode == 0) {
                            if (abs(totalX) > abs(totalY)) {
                                mode = 3
                                startPos = exo.currentPosition.coerceAtLeast(0L)
                                targetPos = startPos
                            } else if (startX < boxWidth / 2f) {
                                mode = 1
                                startBright = currentBrightness(activity)
                            } else {
                                mode = 2
                                if (audioManager != null) {
                                    maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                }
                            }
                        }
                        val w = boxWidth.coerceAtLeast(1).toFloat()
                        val h = boxHeight.coerceAtLeast(1).toFloat()
                        when (mode) {
                            3 -> {
                                val dur = durationMs.takeIf { it > 0L } ?: exo.duration.coerceAtLeast(0L)
                                val delta = PlayerGesture.seekDelta(totalX, w, dur)
                                var target = startPos + delta
                                target = if (dur > 0L) target.coerceIn(0L, dur) else target.coerceAtLeast(0L)
                                targetPos = target
                                gestureLabel = Format.duration(target / 1000L)
                            }
                            1 -> {
                                val next = (startBright - totalY / h).coerceIn(0.01f, 1f)
                                applyBrightness(activity, next)
                                gestureLabel = "Brightness " + (next * 100).toInt() + "%"
                            }
                            2 -> {
                                if (audioManager != null) {
                                    val delta = (-totalY / h) * maxVol
                                    val next = (startVol + delta).toInt().coerceIn(0, maxVol)
                                    if (next != audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                                        try {
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                                        } catch (_: Throwable) {
                                        }
                                    }
                                    gestureLabel = "Volume " + (next * 100 / maxVol) + "%"
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        if (mode == 3) {
                            exo.seekTo(targetPos)
                            positionMs = targetPos
                        }
                        mode = 0
                    },
                    onDragCancel = {
                        mode = 0
                    }
                )
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                }
            },
            update = { playerView ->
                if (playerView.player !== exo) playerView.player = exo
            },
            onRelease = { playerView -> playerView.player = null },
            modifier = Modifier.fillMaxSize()
        )

        if (audioOnly && !inPip) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = currentItem.title.ifBlank { currentItem.fileName },
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = Tokens.Space24.dp)
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(
                    text = "Audio",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 13.sp
                )
            }
        }

        gestureLabel?.let { label ->
            Surface(
                modifier = Modifier.align(Alignment.Center),
                shape = RoundedCornerShape(Tokens.Radius16.dp),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = Tokens.Space16.dp, vertical = Tokens.Space8.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !inPip,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.72f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.82f)
                            )
                        )
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { closePlayer() }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close player",
                                tint = Color.White,
                                modifier = Modifier.size(Tokens.Icon24.dp)
                            )
                        }
                        Text(
                            text = currentItem.title.ifBlank { currentItem.fileName },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (pipSupported) {
                            IconButton(onClick = { bump(); enterPip() }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_pip_24),
                                    contentDescription = "Picture in picture",
                                    tint = Color.White,
                                    modifier = Modifier.size(Tokens.Icon24.dp)
                                )
                            }
                        }
                        IconButton(onClick = { bump(); setLandscape(!landscape) }) {
                            Icon(
                                painter = painterResource(
                                    if (landscape) R.drawable.ic_fullscreen_exit_24 else R.drawable.ic_fullscreen_24
                                ),
                                contentDescription = if (landscape) "Exit full screen" else "Full screen",
                                tint = Color.White,
                                modifier = Modifier.size(Tokens.Icon24.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Slider(
                            value = (if (scrubbing) scrubMs else positionMs.toFloat()).coerceIn(0f, totalMs.toFloat()),
                            onValueChange = {
                                scrubbing = true
                                scrubMs = it
                                bump()
                            },
                            onValueChangeFinished = {
                                exo.seekTo(scrubMs.toLong().coerceAtLeast(0L))
                                scrubbing = false
                                bump()
                            },
                            valueRange = 0f..totalMs.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                            )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Tokens.Space8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = Format.duration((if (scrubbing) scrubMs.toLong() else positionMs) / 1000L),
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp
                            )
                            Text(
                                text = Format.duration(durationMs / 1000L),
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.height(Tokens.Space4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            IconButton(
                                onClick = {
                                    bump()
                                    if (exo.hasPreviousMediaItem()) exo.seekToPreviousMediaItem()
                                },
                                enabled = exo.hasPreviousMediaItem()
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_skip_previous_24),
                                    contentDescription = "Previous",
                                    tint = Color.White.copy(alpha = if (exo.hasPreviousMediaItem()) 1f else 0.35f),
                                    modifier = Modifier.size(Tokens.Icon24.dp)
                                )
                            }
                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(Tokens.Radius12.dp)
                            ) {
                                Text(
                                    text = "-10",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable {
                                            bump()
                                            seekBy(-10_000L, "-10s")
                                        }
                                        .padding(horizontal = Tokens.Space8.dp, vertical = Tokens.Space8.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    bump()
                                    togglePlay()
                                },
                                modifier = Modifier.size(52.dp)
                            ) {
                                if (isPlaying) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_pause_24),
                                        contentDescription = "Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(34.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Play",
                                        tint = Color.White,
                                        modifier = Modifier.size(38.dp)
                                    )
                                }
                            }
                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(Tokens.Radius12.dp)
                            ) {
                                Text(
                                    text = "+10",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable {
                                            bump()
                                            seekBy(10_000L, "+10s")
                                        }
                                        .padding(horizontal = Tokens.Space8.dp, vertical = Tokens.Space8.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    bump()
                                    if (exo.hasNextMediaItem()) exo.seekToNextMediaItem()
                                },
                                enabled = exo.hasNextMediaItem()
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_skip_next_24),
                                    contentDescription = "Next",
                                    tint = Color.White.copy(alpha = if (exo.hasNextMediaItem()) 1f else 0.35f),
                                    modifier = Modifier.size(Tokens.Icon24.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                PlayerChip(PlayerSpeeds.label(speed)) {
                                    bump()
                                    speedMenu = true
                                }
                                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                    PlayerSpeeds.values.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(PlayerSpeeds.label(option)) },
                                            onClick = {
                                                speed = option
                                                exo.setPlaybackSpeed(option)
                                                speedMenu = false
                                                bump()
                                            }
                                        )
                                    }
                                }
                            }
                            Box {
                                PlayerChip(if (textGroups.isEmpty()) "CC" else selectedSubtitleLabel) {
                                    bump()
                                    subsMenu = true
                                }
                                DropdownMenu(expanded = subsMenu, onDismissRequest = { subsMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Load subtitle file") },
                                        onClick = {
                                            subsMenu = false
                                            subtitlePicker.launch(arrayOf("*/*"))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Off") },
                                        onClick = {
                                            selectSubtitle(-1)
                                            subsMenu = false
                                            bump()
                                        }
                                    )
                                    textGroups.forEachIndexed { i, group ->
                                        DropdownMenuItem(
                                            text = { Text(subtitleLabel(group)) },
                                            onClick = {
                                                selectSubtitle(i)
                                                subsMenu = false
                                                bump()
                                            }
                                        )
                                    }
                                }
                            }
                            if (totalAudioTracks > 1) {
                                Box {
                                    PlayerChip(selectedAudioLabel) {
                                        bump()
                                        audioMenu = true
                                    }
                                    DropdownMenu(expanded = audioMenu, onDismissRequest = { audioMenu = false }) {
                                        audioGroups.forEachIndexed { gi, group ->
                                            for (ti in 0 until group.length) {
                                                DropdownMenuItem(
                                                    text = { Text(audioTrackLabel(group, gi, ti)) },
                                                    onClick = {
                                                        selectAudio(gi, ti)
                                                        audioMenu = false
                                                        bump()
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            PlayerChip("Sync " + PlayerGesture.offsetLabel(Playback.subtitleOffsetMs)) {
                                bump()
                                syncDialog = true
                            }
                            Box {
                                PlayerChip(sleepChipLabel(sleepOption)) {
                                    bump()
                                    timerMenu = true
                                }
                                DropdownMenu(expanded = timerMenu, onDismissRequest = { timerMenu = false }) {
                                    SleepOption.values().forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (sleepOption == option) option.label + "  ✓" else option.label
                                                )
                                            },
                                            onClick = {
                                                Playback.setSleep(option)
                                                timerMenu = false
                                                bump()
                                            }
                                        )
                                    }
                                }
                            }
                            Box {
                                PlayerChip(if (ab.active) "A-B on" else "A-B") {
                                    bump()
                                    abMenu = true
                                }
                                DropdownMenu(expanded = abMenu, onDismissRequest = { abMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Set A at " + Format.duration(exo.currentPosition.coerceAtLeast(0L) / 1000L)) },
                                        onClick = {
                                            Playback.setPointA()
                                            abMenu = false
                                            bump()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Set B at " + Format.duration(exo.currentPosition.coerceAtLeast(0L) / 1000L)) },
                                        enabled = ab.aMs != null,
                                        onClick = {
                                            Playback.setPointB()
                                            abMenu = false
                                            bump()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Clear") },
                                        enabled = ab.aMs != null || ab.bMs != null,
                                        onClick = {
                                            Playback.clearAb()
                                            abMenu = false
                                            bump()
                                        }
                                    )
                                }
                            }
                            PlayerChip("EQ") {
                                bump()
                                eqDialog = true
                            }
                        }
                        Spacer(Modifier.height(Tokens.Space8.dp))
                    }
                }
            }
        }
    }

    if (syncDialog) {
        SubtitleSyncDialog(
            initialMs = Playback.subtitleOffsetMs,
            onDismiss = { syncDialog = false },
            onChange = { ms ->
                Playback.subtitleOffsetMs = ms
                if (!exo.isPlaying) {
                    try {
                        exo.seekTo(exo.currentPosition.coerceAtLeast(0L))
                    } catch (_: Throwable) {
                    }
                }
            }
        )
    }

    if (eqDialog) {
        EqualizerDialog(onDismiss = { eqDialog = false })
    }
}

@Composable
private fun PlayerChip(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(Tokens.Radius12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space8.dp)
    )
}

private fun subtitleLabel(group: Tracks.Group): String {
    if (group.length <= 0) return "Track"
    val format = group.getTrackFormat(0)
    val label = format.label?.takeIf { it.isNotBlank() }
    val language = format.language?.takeIf { it.isNotBlank() }
    return label ?: language?.uppercase() ?: "Track"
}

private fun audioLabel(group: Tracks.Group, index: Int): String {
    if (group.length <= 0) return "Audio " + (index + 1)
    val format = group.getTrackFormat(0)
    val label = format.label?.takeIf { it.isNotBlank() }
    val language = format.language?.takeIf { it.isNotBlank() }
    val parts = ArrayList<String>()
    if (label != null) parts.add(label)
    if (language != null && !language.equals(label, ignoreCase = true)) parts.add(language.uppercase())
    return if (parts.isEmpty()) "Audio " + (index + 1) else parts.joinToString(" · ")
}

private fun audioTrackLabel(group: Tracks.Group, groupIndex: Int, trackIndex: Int): String {
    if (trackIndex < group.length) {
        val format = group.getTrackFormat(trackIndex)
        val label = format.label?.takeIf { it.isNotBlank() }
        val language = format.language?.takeIf { it.isNotBlank() }
        val parts = ArrayList<String>()
        if (label != null) parts.add(label)
        if (language != null && !language.equals(label, ignoreCase = true)) parts.add(language.uppercase())
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
    }
    return audioLabel(group, groupIndex)
}

private fun sleepChipLabel(option: SleepOption): String = when (option) {
    SleepOption.OFF -> "Timer"
    SleepOption.MIN15 -> "15m"
    SleepOption.MIN30 -> "30m"
    SleepOption.MIN60 -> "60m"
    SleepOption.END -> "End timer"
}

private fun displayName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        } ?: uri.lastPathSegment ?: "subtitle.srt"
    } catch (_: Throwable) {
        uri.lastPathSegment ?: "subtitle.srt"
    }
}

private fun currentBrightness(activity: Activity?): Float {
    val window = activity?.window ?: return 0.5f
    val current = window.attributes.screenBrightness
    if (current >= 0f) return current
    return try {
        Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
    } catch (_: Throwable) {
        0.5f
    }
}

private fun applyBrightness(activity: Activity?, value: Float) {
    val window = activity?.window ?: return
    try {
        val attrs = window.attributes
        attrs.screenBrightness = value.coerceIn(0.01f, 1f)
        window.attributes = attrs
    } catch (_: Throwable) {
    }
}
