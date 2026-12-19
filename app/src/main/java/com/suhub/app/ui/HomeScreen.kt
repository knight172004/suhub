package com.suhub.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Checksum
import com.suhub.app.DownloadService
import com.suhub.app.Duplicates
import com.suhub.app.Engine
import com.suhub.app.EngineState
import com.suhub.app.Files
import com.suhub.app.Format
import com.suhub.app.FormatKind
import com.suhub.app.FormatOption
import com.suhub.app.Haptics
import com.suhub.app.LinkProbeResult
import com.suhub.app.MediaFormats
import com.suhub.app.Mode
import com.suhub.app.Motion
import com.suhub.app.Prefs
import com.suhub.app.Preview
import com.suhub.app.PreviewReader
import com.suhub.app.Queue
import com.suhub.app.R
import com.suhub.app.ShareHandoff
import com.suhub.app.SharedItem
import com.suhub.app.SubtitleChoices
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.Thumbs
import com.suhub.app.Tokens
import com.suhub.app.Urls
import com.suhub.app.browser.SniffStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun HomeScreen(
    onOpenBrowser: () -> Unit = {},
    onOpenBrowserUrl: (String) -> Unit = {},
    onOpenTool: (String) -> Unit = {},
    onPlayFile: (Task) -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val systemClipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    }
    var link by rememberSaveable { mutableStateOf("") }
    var mode by remember { mutableStateOf(Mode.VIDEO) }
    var preview by remember { mutableStateOf<Preview?>(null) }
    var playlist by remember { mutableStateOf<com.suhub.app.PlaylistInfo?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var formatError by remember { mutableStateOf<String?>(null) }
    var formatsLoading by remember { mutableStateOf(false) }
    var justQueued by remember { mutableStateOf(false) }
    var queuedCount by remember { mutableStateOf(0) }
    var duplicateNote by remember { mutableStateOf<String?>(null) }
    var pickedFormat by remember { mutableStateOf<FormatOption?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }
    var audioContainer by remember { mutableStateOf(Prefs.audioContainer(context)) }
    var subLangs by remember { mutableStateOf(Prefs.subtitleLangs(context)) }
    var retry by remember { mutableStateOf(0) }
    var searchOpen by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var clipUrl by remember { mutableStateOf("") }
    var folderNote by remember { mutableStateOf<String?>(null) }
    var shareNote by remember { mutableStateOf<String?>(null) }
    val engineState by Engine.state.collectAsState()
    val ffmpegReady by Engine.ffmpegReady.collectAsState()
    val motion = Motion.enabled(context)
    val queueState by Queue.state.collectAsState()
    val browserQueueState by com.suhub.app.BrowserQueue.state.collectAsState()
    val allTasks = queueState.tasks + browserQueueState.tasks
    val doneTasks = remember(allTasks) {
        allTasks
            .filter { it.status == TaskStatus.DONE }
            .sortedByDescending { if (it.finishedAt > 0L) it.finishedAt else it.createdAt }
    }
    val recentDownloads = doneTasks.take(3)
    val activeDownloads = allTasks.count { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }
    var homeFree by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(allTasks.size) {
        homeFree = withContext(Dispatchers.IO) { Files.freeBytes(app) }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { Files.setDownloadTree(app, uri) }
                folderNote = if (ok) "Download folder set" else "Could not use that folder"
            }
        }
    }

    DisposableEffect(systemClipboard) {
        val listener = android.content.ClipboardManager.OnPrimaryClipChangedListener {
            clipUrl = clipboardLink(systemClipboard, context)
        }
        try {
            systemClipboard.addPrimaryClipChangedListener(listener)
        } catch (_: Throwable) {
        }
        clipUrl = clipboardLink(systemClipboard, context)
        onDispose {
            try {
                systemClipboard.removePrimaryClipChangedListener(listener)
            } catch (_: Throwable) {
            }
        }
    }

    val shared by ShareHandoff.pending.collectAsState()
    LaunchedEffect(shared) {
        val item = shared ?: return@LaunchedEffect
        when (item) {
            is SharedItem.Link -> {
                link = item.url
                retry += 1
                shareNote = null
                Haptics.confirm(view)
            }
            is SharedItem.Notice -> {
                shareNote = item.text
            }
        }
        ShareHandoff.clear()
    }

    val clean = link.trim()
    val valid = Urls.isUrl(clean)
    val showFab = clipUrl.isNotBlank() && clipUrl != clean
    val fabAction: () -> Unit = {
        Haptics.confirm(view)
        val target = clipUrl
        if (target.isNotBlank()) {
            val sniffed = SniffStore.bestFallback(target)
            val task = Task(
                id = UUID.randomUUID().toString(),
                url = target,
                mode = mode,
                audioContainer = audioContainer,
                referer = if (sniffed != null) target else "",
                fallbackUrl = sniffed?.url
            )
            val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
            if (dupe != null) {
                justQueued = false
                queuedCount = 0
                duplicateNote = Duplicates.message(dupe)
            } else {
                Queue.add(task)
                DownloadService.start(app)
                justQueued = true
                queuedCount = 1
                duplicateNote = null
                error = null
            }
        }
    }

    LaunchedEffect(clean, engineState, retry) {
        preview = null
        playlist = null
        error = null
        formatError = null
        formatsLoading = false
        loading = false
        justQueued = false
        queuedCount = 0
        duplicateNote = null
        pickedFormat = null
        sheetOpen = false
        if (!valid || engineState !is EngineState.Ready) return@LaunchedEffect
        loading = true
        formatsLoading = true
        launch {
            val fast = withContext(Dispatchers.IO) { fastPreview(clean) }
            if (fast != null && preview == null) {
                preview = fast
                loading = false
            }
        }
        try {
            val result = withContext(Dispatchers.IO) { PreviewReader.probe(app, clean) }
            when (result) {
                is LinkProbeResult.Single -> {
                    var p = result.preview
                    if (p.formats.isEmpty()) {
                        val probe = withContext(Dispatchers.IO) { PreviewReader.formats(app, clean) }
                        if (probe.error.isNotBlank()) {
                            formatError = probe.error
                        } else {
                            p = p.copy(
                                formats = probe.formats,
                                subtitleLangs = if (probe.subtitleLangs.isNotEmpty()) probe.subtitleLangs else p.subtitleLangs,
                                durationSec = if (p.durationSec > 0L) p.durationSec else probe.durationSec
                            )
                            if (probe.formats.isEmpty()) formatError = "The engine returned no formats for this link"
                        }
                    }
                    preview = p
                    pickedFormat = MediaFormats.defaultFor(mode, p.formats)
                    if (p.subtitleLangs.isNotEmpty()) {
                        SubtitleChoices.update(p.subtitleLangs)
                    }
                }
                is LinkProbeResult.Playlist -> {
                    playlist = result.info
                }
                null -> {
                    val line = PreviewReader.errorLine("")
                    error = line
                    formatError = line
                }
            }
        } catch (t: Throwable) {
            val line = PreviewReader.errorLine(t.message)
            error = line
            formatError = line
        } finally {
            loading = false
            formatsLoading = false
        }
    }

    val retryFormats: () -> Unit = {
        val target = clean
        if (target.isNotBlank() && !formatsLoading) {
            formatsLoading = true
            formatError = null
            scope.launch {
                val probe = withContext(Dispatchers.IO) { PreviewReader.formats(app, target) }
                formatsLoading = false
                if (probe.error.isNotBlank()) {
                    formatError = probe.error
                } else {
                    val base = preview
                    if (base != null) {
                        preview = base.copy(
                            formats = probe.formats,
                            subtitleLangs = if (probe.subtitleLangs.isNotEmpty()) probe.subtitleLangs else base.subtitleLangs,
                            durationSec = if (base.durationSec > 0L) base.durationSec else probe.durationSec
                        )
                    }
                    pickedFormat = MediaFormats.defaultFor(mode, probe.formats)
                    if (probe.formats.isEmpty()) formatError = "The engine returned no formats for this link"
                }
            }
        }
    }

    BackHandler(enabled = searchOpen || scanning || sheetOpen || playlist != null || preview != null || error != null) {
        when {
            sheetOpen -> sheetOpen = false
            playlist != null -> playlist = null
            searchOpen -> searchOpen = false
            scanning -> scanning = false
            preview != null || error != null -> {
                link = ""
                preview = null
                error = null
                formatError = null
                pickedFormat = null
            }
        }
    }

    if (searchOpen) {
        GlobalSearchOverlay(
            onClose = { searchOpen = false },
            onOpenUrl = { url ->
                searchOpen = false
                onOpenBrowserUrl(url)
            },
            onPlayFile = { task ->
                searchOpen = false
                onPlayFile(task)
            },
            onOpenTool = { id ->
                searchOpen = false
                onOpenTool(id)
            }
        )
        return
    }

    if (scanning) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Tokens.Space20.dp)
            ) {
                Spacer(Modifier.height(Tokens.Space16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Scan QR",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { scanning = false }) { Text("Close") }
                }
                Spacer(Modifier.height(Tokens.Space12.dp))
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    QrScanPanel(onScanned = { value ->
                        val found = Urls.first(value) ?: value.trim()
                        if (found.isNotBlank()) {
                            link = found
                            Haptics.confirm(view)
                            scanning = false
                        }
                    })
                }
            }
        }
        return
    }

    val currentPlaylist = playlist
    if (currentPlaylist != null) {
        PlaylistPicker(
            info = currentPlaylist,
            mode = mode,
            onMode = { mode = it },
            onCancel = { playlist = null }
        ) { entries ->
            val now = System.currentTimeMillis()
            val tasks = entries.sortedBy { it.index }.map { entry ->
                Task(
                    id = UUID.randomUUID().toString(),
                    url = entry.url,
                    mode = mode,
                    title = entry.title,
                    playlistIndex = entry.index,
                    sizeBytes = entry.sizeBytes,
                    createdAt = now
                )
            }
            val fresh = Duplicates.filterNew(Queue.snapshot().tasks, tasks)
            playlist = null
            if (fresh.isEmpty()) {
                justQueued = false
                queuedCount = 0
                duplicateNote = "Already in downloads"
            } else {
                Haptics.confirm(view)
                Queue.addAll(fresh)
                DownloadService.start(app)
                justQueued = true
                queuedCount = fresh.size
            }
        }
        return
    }

    val previewFormats = preview?.formats ?: emptyList()
    val wantedKind = if (mode == Mode.AUDIO) FormatKind.AUDIO else FormatKind.VIDEO
    val activeFormat: FormatOption? = pickedFormat
        ?.takeIf { it.kind == wantedKind }
        ?: MediaFormats.defaultFor(mode, previewFormats)

    val openPreview = preview
    if (sheetOpen && openPreview != null) {
        FormatSheet(
            preview = openPreview,
            mode = mode,
            selected = activeFormat,
            audioContainer = audioContainer,
            subtitleLangs = subLangs,
            onPickFormat = { option, pickedMode ->
                pickedFormat = option
                mode = pickedMode
            },
            onAudioContainer = { audioContainer = it },
            onSubtitleLangs = {
                subLangs = it
                Prefs.setSubtitleLangs(context, it)
            },
            formatError = formatError,
            formatsLoading = formatsLoading,
            onRetry = retryFormats,
            onClose = { sheetOpen = false }
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "SUHUB",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Box(
                        Modifier
                            .padding(start = 4.dp, bottom = 4.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                }
                IconButton(onClick = {
                    Haptics.tap(view)
                    searchOpen = true
                }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search")
                }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            HomeSearchPill(
                value = link,
                onValue = { link = it },
                onClear = { link = "" }
            )
            Spacer(Modifier.height(Tokens.Space20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HomeShortcut(R.drawable.ic_paste_24, "Paste") {
                    Haptics.tap(view)
                    val pasted = clipboard.getText()?.text
                    if (!pasted.isNullOrBlank()) {
                        link = Urls.first(pasted) ?: pasted.trim()
                    }
                }
                HomeShortcut(R.drawable.ic_qr_24, "Scan QR") {
                    Haptics.tap(view)
                    scanning = true
                }
                HomeShortcut(R.drawable.ic_browser_24, "Browser") {
                    Haptics.tap(view)
                    onOpenBrowser()
                }
                HomeShortcut(R.drawable.ic_folder_24, "Folder") {
                    Haptics.tap(view)
                    folderPicker.launch(null)
                }
            }
            if (folderNote != null) {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(folderNote.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            if (showFab) {
                Spacer(Modifier.height(Tokens.Space12.dp))
                OutlinedButton(
                    onClick = fabAction,
                    modifier = Modifier.fillMaxWidth().height(Tokens.Button.dp),
                    contentPadding = PaddingValues(horizontal = Tokens.Space8.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                ) { Text("Download copied link", fontSize = 13.sp, maxLines = 1) }
            }
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = mode == Mode.VIDEO,
                    onClick = { mode = Mode.VIDEO },
                    label = { Text("Video") }
                )
                Spacer(Modifier.width(Tokens.Space8.dp))
                FilterChip(
                    selected = mode == Mode.AUDIO,
                    onClick = { mode = Mode.AUDIO },
                    label = { Text("Audio") }
                )
            }
            if (mode == Mode.AUDIO) {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AUDIO_CONTAINERS.forEach { container ->
                        FilterChip(
                            selected = audioContainer == container,
                            onClick = {
                                audioContainer = container
                                Prefs.setAudioContainer(context, container)
                            },
                            label = { Text(container) },
                            modifier = Modifier.padding(end = Tokens.Space8.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(Tokens.Space16.dp))
            Button(
                onClick = {
                    if (mode == Mode.AUDIO && !ffmpegReady) {
                        error = "Audio conversion needs ffmpeg, which is not available"
                    } else {
                        Haptics.confirm(view)
                        error = null
                        val sniffed = SniffStore.bestFallback(clean)
                        val picked = activeFormat
                        // Only a single combined file comes out byte for byte as the source served it;
                        // merging, converting or embedding subtitles rewrites the file, so no check there.
                        val plainSingle = mode == Mode.VIDEO && picked != null && picked.hasVideo && picked.hasAudio &&
                            !(subLangs.isNotEmpty() && Prefs.subtitleEmbed(context))
                        val sourceHash = if (plainSingle) {
                            Checksum.formatHash(picked?.sha256, picked?.md5)?.let { Checksum.encode(it) } ?: ""
                        } else {
                            ""
                        }
                        val task = Task(
                            id = UUID.randomUUID().toString(),
                            url = clean,
                            mode = mode,
                            formatId = activeFormat?.selector,
                            title = preview?.title ?: "",
                            sizeBytes = if (mode == Mode.VIDEO) (activeFormat?.sizeBytes ?: preview?.sizeBytes ?: 0L) else 0L,
                            referer = if (sniffed != null) clean else "",
                            fallbackUrl = sniffed?.url,
                            audioContainer = audioContainer,
                            quality = activeFormat?.qualityLabel ?: "",
                            sourceHash = sourceHash
                        )
                        val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
                        if (dupe != null) {
                            justQueued = false
                            queuedCount = 0
                            duplicateNote = Duplicates.message(dupe)
                        } else {
                            Queue.add(task)
                            DownloadService.start(app)
                            justQueued = true
                            queuedCount = 1
                            duplicateNote = null
                        }
                    }
                },
                enabled = valid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Button.dp),
                shape = RoundedCornerShape(Tokens.Radius16.dp)
            ) { Text("Download") }

            val queuedMessage = if (queuedCount > 1) "Added $queuedCount items" else "Added to downloads"
            if (motion) {
                AnimatedVisibility(
                    visible = justQueued,
                    enter = fadeIn() + scaleIn(initialScale = 0.94f),
                    exit = fadeOut()
                ) {
                    Text(
                        text = queuedMessage,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = Tokens.Space8.dp)
                    )
                }
            } else if (justQueued) {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(queuedMessage, color = MaterialTheme.colorScheme.primary)
            }

            duplicateNote?.let { message ->
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            shareNote?.let { message ->
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(message, color = MaterialTheme.colorScheme.primary)
            }

            if (loading) {
                Spacer(Modifier.height(Tokens.Space16.dp))
                PreviewSkeleton()
            }

            error?.let { message ->
                Spacer(Modifier.height(Tokens.Space8.dp))
                ErrorState(text = message, actionLabel = "Retry", onAction = {
                    Haptics.tap(view)
                    retry += 1
                })
            }

            preview?.let { p ->
                Spacer(Modifier.height(Tokens.Space16.dp))
                PreviewCard(p)
                Spacer(Modifier.height(Tokens.Space12.dp))
                OutlinedButton(
                    onClick = { sheetOpen = true },
                    modifier = Modifier.height(Tokens.Button.dp),
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                ) {
                    val label = activeFormat?.label ?: "Best quality"
                    Text("Format: $label")
                }
            }
            Spacer(Modifier.height(Tokens.Space24.dp))
            QuickStatsRow(active = activeDownloads, done = doneTasks.size, free = homeFree?.let { Files.human(it) })
            if (recentDownloads.isNotEmpty()) {
                Spacer(Modifier.height(Tokens.Space16.dp))
                Text(
                    text = "Recent downloads",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                recentDownloads.forEach { task ->
                    RecentDownloadRow(task = task, onOpen = { Files.open(context, task) })
                    Spacer(Modifier.height(Tokens.Space8.dp))
                }
            }
            Spacer(Modifier.height(Tokens.Space24.dp))
        }

    }
}

/** The big rounded search pill at the top of Home: paste, type or edit the link here. */
@Composable
private fun HomeSearchPill(value: String, onValue: (String) -> Unit, onClear: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(Tokens.Radius28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.Space16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Tokens.Icon20.dp)
            )
            Spacer(Modifier.width(Tokens.Space12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = "Paste a link",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValue,
                    singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Clear",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Tokens.Icon20.dp)
                    )
                }
            }
        }
    }
}

/** A circular shortcut: the icon sits in a round teal-tinted button with its name under it. */
@Composable
private fun HomeShortcut(icon: Int, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Tokens.Icon24.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PreviewCard(preview: Preview) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, preview.thumbUrl, preview.url) {
        value = withContext(Dispatchers.IO) {
            preview.thumbUrl?.let { Thumbs.load(context.applicationContext, it) }
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = preview.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(Tokens.Radius12.dp))
                )
                Spacer(Modifier.height(Tokens.Space12.dp))
            }
            Text(
                text = preview.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Tokens.Space4.dp))
            val bits = ArrayList<String>()
            if (preview.channel.isNotBlank()) bits.add(preview.channel)
            val dur = Format.duration(preview.durationSec)
            if (dur.isNotEmpty()) bits.add(dur)
            if (preview.sizeBytes > 0L) bits.add(Files.human(preview.sizeBytes))
            if (bits.isNotEmpty()) {
                Text(
                    text = bits.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun clipboardLink(cm: android.content.ClipboardManager, context: Context): String {
    return try {
        val clip = cm.primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        val parts = ArrayList<String>()
        for (i in 0 until clip.itemCount) {
            val text = try {
                clip.getItemAt(i).coerceToText(context)?.toString().orEmpty()
            } catch (_: Throwable) {
                ""
            }
            if (text.isNotBlank()) parts.add(text)
        }
        Urls.first(parts.joinToString(" ")).orEmpty()
    } catch (_: Throwable) {
        ""
    }
}

@Composable
private fun QuickStatsRow(active: Int, done: Int, free: String?) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Tokens.Space12.dp),
            horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
        ) {
            HomeStat("Active", active.toString(), Modifier.weight(1f))
            HomeStat("Completed", done.toString(), Modifier.weight(1f))
            HomeStat("Free space", free ?: "...", Modifier.weight(1f))
        }
    }
}

@Composable
private fun HomeStat(label: String, value: String, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(Tokens.Space4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun fastPreview(url: String): Preview? {
    val lower = url.lowercase(java.util.Locale.US)
    val isYt = lower.contains("youtube.com/watch") || lower.contains("youtu.be/") || lower.contains("youtube.com/shorts/")
    if (!isYt) return null
    var conn: java.net.HttpURLConnection? = null
    return try {
        val endpoint = "https://www.youtube.com/oembed?format=json&url=" + java.net.URLEncoder.encode(url, "UTF-8")
        conn = java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 4000
        conn.readTimeout = 4000
        conn.setRequestProperty("User-Agent", PreviewReader.USER_AGENT)
        if (conn.responseCode !in 200..299) return null
        val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        val o = org.json.JSONObject(body)
        val title = o.optString("title", "").trim()
        val thumb = o.optString("thumbnail_url", "").trim()
        if (title.isBlank() && thumb.isBlank()) {
            null
        } else {
            Preview(
                url = url,
                title = title.ifBlank { url },
                channel = o.optString("author_name", "").trim(),
                durationSec = 0L,
                sizeBytes = 0L,
                thumbUrl = thumb.ifBlank { null }
            )
        }
    } catch (_: Throwable) {
        null
    } finally {
        try {
            conn?.disconnect()
        } catch (_: Throwable) {
        }
    }
}

@Composable
private fun RecentDownloadRow(task: Task, onOpen: () -> Unit) {
    val name = task.fileName.ifBlank { task.title.ifBlank { task.url } }
    val ext = name.substringAfterLast('.', "").lowercase()
    val type = if (ext.isNotEmpty() && ext.length <= 6) ext else "file"
    val size = if (task.sizeBytes > 0L) Files.human(task.sizeBytes) else "—"
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = Tokens.Space16.dp, end = Tokens.Space8.dp, top = Tokens.Space8.dp, bottom = Tokens.Space8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = type + " · " + size,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onOpen) { Text("Open") }
        }
    }
}
