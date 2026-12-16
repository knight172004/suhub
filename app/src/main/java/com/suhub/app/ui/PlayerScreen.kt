package com.suhub.app.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.media3.common.AudioAttributes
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
import com.suhub.app.Positions
import com.suhub.app.R
import com.suhub.app.Tokens
import kotlinx.coroutines.delay

data class PlayerItem(val uri: String, val title: String, val fileName: String)

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private fun speedLabel(speed: Float): String {
    val rounded = (speed * 100).toInt()
    return if (rounded % 100 == 0) "${rounded / 100}x" else "${rounded / 100}.${(rounded % 100) / 10}x"
}

@Composable
fun PlayerScreen(items: List<PlayerItem>, startIndex: Int, onClose: () -> Unit) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val safeStart = startIndex.coerceIn(0, items.lastIndex)
    var index by remember { mutableStateOf(safeStart) }
    val exo = remember { ExoPlayer.Builder(context).build() }

    var isPlaying by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableStateOf(0) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableStateOf(0f) }
    var speed by remember { mutableStateOf(1f) }
    var speedMenu by remember { mutableStateOf(false) }
    var subsMenu by remember { mutableStateOf(false) }
    var textGroups by remember { mutableStateOf<List<Tracks.Group>>(emptyList()) }
    var subtitleTouched by remember { mutableStateOf(false) }
    var landscape by remember { mutableStateOf(false) }
    var inPip by remember { mutableStateOf(false) }

    val pipSupported = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    fun bump() {
        interaction += 1
        controlsVisible = true
    }

    fun saveNow() {
        val item = exo.currentMediaItem ?: return
        val key = item.mediaId
        val d = exo.duration
        Positions.save(context, key, exo.currentPosition.coerceAtLeast(0L), if (d > 0L) d else 0L)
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
                if (value > max) { w = (h * max).toInt(); }
                if (value < min) { h = (w / min).toInt(); }
                if (w > 0 && h > 0) ratio = Rational(w, h)
            }
            activity?.enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(ratio).build()
            )
        } catch (_: Throwable) {
        }
    }

    BackHandler {
        saveNow()
        setLandscape(false)
        onClose()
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
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        exo.setAudioAttributes(attrs, true)
        exo.setHandleAudioBecomingNoisy(true)
        val media = items.map { item ->
            MediaItem.Builder()
                .setUri(Uri.parse(item.uri))
                .setMediaId(item.uri)
                .build()
        }
        val startPos = Positions.get(context, items[safeStart].uri)
        exo.setMediaItems(media, safeStart, startPos)
        exo.prepare()
        exo.playWhenReady = true
        onDispose {
            try {
                val item = exo.currentMediaItem
                if (item != null) {
                    val d = exo.duration
                    Positions.save(
                        context,
                        item.mediaId,
                        exo.currentPosition.coerceAtLeast(0L),
                        if (d > 0L) d else 0L
                    )
                }
            } catch (_: Throwable) {
            }
            try {
                exo.release()
            } catch (_: Throwable) {
            }
            restoreWindow()
        }
    }

    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    try {
                        val item = exo.currentMediaItem
                        if (item != null) {
                            val d = exo.duration
                            Positions.save(
                                context,
                                item.mediaId,
                                exo.currentPosition.coerceAtLeast(0L),
                                if (d > 0L) d else 0L
                            )
                        }
                    } catch (_: Throwable) {
                    }
                }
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
                val resume = Positions.get(context, key)
                if (resume > 0L && exo.currentPosition < 1000L) {
                    exo.seekTo(resume)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
                textGroups = groups
                if (!subtitleTouched && groups.isNotEmpty() && groups.none { it.isSelected }) {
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

    LaunchedEffect(exo) {
        while (true) {
            delay(2000L)
            try {
                val item = exo.currentMediaItem
                if (item != null) {
                    val d = exo.duration
                    Positions.save(
                        context,
                        item.mediaId,
                        exo.currentPosition.coerceAtLeast(0L),
                        if (d > 0L) d else 0L
                    )
                }
            } catch (_: Throwable) {
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, interaction, scrubbing) {
        if (controlsVisible && isPlaying && !scrubbing) {
            delay(3500L)
            controlsVisible = false
        }
    }

    val currentItem = items.getOrNull(index) ?: items.first()
    val audioOnly = Library.kindOf(currentItem.fileName.ifBlank { currentItem.title }) == LibraryKind.AUDIO
    val totalMs = durationMs.coerceAtLeast(1L)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (controlsVisible) {
                    controlsVisible = false
                } else {
                    bump()
                }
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
                        IconButton(onClick = {
                            saveNow()
                            setLandscape(false)
                            onClose()
                        }) {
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
                                            exo.seekTo((exo.currentPosition - 10_000L).coerceAtLeast(0L))
                                        }
                                        .padding(horizontal = Tokens.Space8.dp, vertical = Tokens.Space8.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    bump()
                                    if (exo.isPlaying) exo.pause() else exo.play()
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
                                            val d = exo.duration
                                            var target = exo.currentPosition + 10_000L
                                            if (d > 0L && target > d) target = d
                                            exo.seekTo(target.coerceAtLeast(0L))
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
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Box {
                                Text(
                                    text = speedLabel(speed),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable {
                                            bump()
                                            speedMenu = true
                                        }
                                        .padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space8.dp)
                                )
                                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                    SPEEDS.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(speedLabel(option)) },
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
                                val selectedLabel = remember(textGroups) {
                                    val selected = textGroups.firstOrNull { it.isSelected }
                                    if (selected != null) subtitleLabel(selected) else "CC"
                                }
                                Text(
                                    text = if (textGroups.isEmpty()) "CC" else selectedLabel,
                                    color = if (textGroups.isEmpty()) Color.White.copy(alpha = 0.4f) else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable(enabled = textGroups.isNotEmpty()) {
                                            bump()
                                            subsMenu = true
                                        }
                                        .padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space8.dp)
                                )
                                DropdownMenu(expanded = subsMenu, onDismissRequest = { subsMenu = false }) {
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
                            Spacer(Modifier.width(Tokens.Space8.dp))
                        }
                        Spacer(Modifier.height(Tokens.Space8.dp))
                    }
                }
            }
        }
    }
}

private fun subtitleLabel(group: Tracks.Group): String {
    if (group.length <= 0) return "Track"
    val format = group.getTrackFormat(0)
    val label = format.label?.takeIf { it.isNotBlank() }
    val language = format.language?.takeIf { it.isNotBlank() }
    return label ?: language?.uppercase() ?: "Track"
}
