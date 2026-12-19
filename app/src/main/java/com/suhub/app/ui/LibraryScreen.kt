package com.suhub.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.FileOps
import com.suhub.app.Files
import com.suhub.app.Haptics
import com.suhub.app.Library
import com.suhub.app.LibraryFile
import com.suhub.app.LibraryKind
import com.suhub.app.LibrarySort
import com.suhub.app.Playlists
import com.suhub.app.Queue
import com.suhub.app.Renames
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.Tokens
import com.suhub.app.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    onPlay: (List<PlayerItem>, Int) -> Unit,
    onGoHome: () -> Unit = {},
    onOpenBrowserUrl: (String) -> Unit = {},
    onOpenTool: (String) -> Unit = {},
    onPlayFile: (Task) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val appState by Queue.state.collectAsState()
    val browserState by com.suhub.app.BrowserQueue.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.NEWEST) }
    var sortMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Task?>(null) }
    var moveTarget by remember { mutableStateOf<Task?>(null) }
    var moveError by remember { mutableStateOf<String?>(null) }
    var playlists by remember { mutableStateOf(Playlists.load(context)) }
    var showPlaylists by rememberSaveable { mutableStateOf(false) }
    var selectMode by rememberSaveable { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var createDialog by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var pdfUri by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<Task?>(null) }
    val deleteWithUndo: (Task) -> Unit = { task ->
        scope.launch {
            val app = context.applicationContext
            val entry = withContext(Dispatchers.IO) { Trash.put(app, task) }
            val queue = com.suhub.app.Queues.of(task.lane)
            queue.remove(task.id)
            if (entry != null) {
                val result = snackbar.showSnackbar(
                    message = "Moved to trash",
                    actionLabel = "Undo",
                    withDismissAction = false,
                    duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.ActionPerformed) {
                    val saved = withContext(Dispatchers.IO) { Trash.restore(app, entry.id) }
                    if (saved != null) {
                        queue.add(
                            task.copy(
                                fileUri = saved.uri,
                                fileName = saved.name,
                                sizeBytes = saved.size,
                                status = TaskStatus.DONE
                            )
                        )
                    }
                }
            }
        }
    }

    // Both download systems save into the same library.
    val done = (appState.tasks + browserState.tasks)
        .filter { it.status == TaskStatus.DONE && !it.fileUri.isNullOrBlank() }
    val all = remember(done) { Library.files(done) }
    val grouped = remember(all, query, sort) { Library.group(all, query, sort) }

    BackHandler(enabled = searchOpen || pdfUri != null || showPlaylists || selectMode) {
        when {
            pdfUri != null -> pdfUri = null
            showPlaylists -> showPlaylists = false
            searchOpen -> searchOpen = false
            selectMode -> {
                selectMode = false
                selected.clear()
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

    val openPdf = pdfUri
    if (openPdf != null) {
        PdfViewerOverlay(uri = openPdf, onClose = { pdfUri = null })
        return
    }

    if (showPlaylists) {
        PlaylistsScreen(
            playlists = playlists,
            tasks = done,
            onBack = { showPlaylists = false },
            onPlay = onPlay,
            onChange = { updated ->
                playlists = updated
                Playlists.save(context, updated)
            }
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Tokens.Space20.dp)
    ) {
        item {
            Spacer(Modifier.height(Tokens.Space20.dp))
            ScreenHeader(title = "Library") {
                IconButton(onClick = {
                    Haptics.tap(view)
                    searchOpen = true
                }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search")
                }
                Box {
                    TextButton(onClick = { sortMenu = true }) {
                        Text(sort.label, maxLines = 1)
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Sort",
                            modifier = Modifier.size(Tokens.Icon20.dp)
                        )
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        LibrarySort.values().forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    sort = option
                                    sortMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }
        item {
            val videoCount = all.count { it.kind == LibraryKind.VIDEO }
            val audioCount = all.count { it.kind == LibraryKind.AUDIO }
            val parts = ArrayList<String>()
            if (videoCount > 0) parts.add(videoCount.toString() + if (videoCount == 1) " video" else " videos")
            if (audioCount > 0) parts.add(audioCount.toString() + " audio")
            val line = if (all.isEmpty()) {
                "0 files"
            } else {
                val total = all.size.toString() + if (all.size == 1) " file" else " files"
                if (parts.isEmpty()) total else total + " · " + parts.joinToString(" · ")
            }
            Text(
                text = line,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(Tokens.Space12.dp))
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search library") },
                singleLine = true,
                shape = RoundedCornerShape(Tokens.Radius16.dp)
            )
            Spacer(Modifier.height(Tokens.Space12.dp))
        }
        item {
            if (selectMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selected.size.toString() + " selected",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { createDialog = true },
                        enabled = selected.isNotEmpty()
                    ) { Text("Create playlist") }
                    TextButton(onClick = {
                        selected.clear()
                        selectMode = false
                    }) { Text("Cancel") }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showPlaylists = true }) { Text("Playlists") }
                    TextButton(onClick = {
                        selected.clear()
                        selectMode = true
                    }) { Text("Select") }
                }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
        }

        if (all.isEmpty()) {
            item {
                EmptyState(
                    text = "No media yet. Downloaded videos and audio show up here.",
                    actionLabel = "Open Home",
                    onAction = onGoHome,
                    modifier = Modifier.padding(top = Tokens.Space12.dp)
                )
            }
        } else if (grouped.isEmpty()) {
            item {
                EmptyState(
                    text = "No matches",
                    actionLabel = "Clear search",
                    onAction = { query = "" },
                    modifier = Modifier.padding(top = Tokens.Space8.dp)
                )
            }
        } else {
            grouped.forEach { (kind, files) ->
                item(key = "header_" + kind.name) {
                    Text(
                        text = if (kind == LibraryKind.VIDEO) "Video" else "Audio",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = Tokens.Space4.dp, bottom = Tokens.Space8.dp)
                    )
                }
                itemsIndexed(files, key = { _, file -> file.task.id }) { index, file ->
                    LibraryRow(
                        file = file,
                        onPlay = {
                            onPlay(
                                files.map { it.toPlayerItem() },
                                index
                            )
                        },
                        onRename = { renameTarget = file.task },
                        onMove = {
                            moveError = null
                            moveTarget = file.task
                        },
                        onPdf = { uri -> pdfUri = uri },
                        onDelete = { pendingDelete = file.task },
                        selectMode = selectMode,
                        selected = selected.contains(file.task.id),
                        onToggleSelect = {
                            if (selected.contains(file.task.id)) {
                                selected.remove(file.task.id)
                            } else {
                                selected.add(file.task.id)
                            }
                        }
                    )
                    Spacer(Modifier.height(Tokens.Space8.dp))
                }
            }
        }
        item { Spacer(Modifier.height(Tokens.Space24.dp)) }
    }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(Tokens.Space8.dp)
        )
    }

    pendingDelete?.let { task ->
        val name = task.fileName.ifBlank { task.title.ifBlank { task.url } }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Move to trash?") },
            text = { Text(name + " will be removed. You can undo for 24 hours.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    deleteWithUndo(task)
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (createDialog) {
        CreatePlaylistDialog(
            suggestedName = "Playlist " + (playlists.size + 1),
            itemCount = selected.size,
            onDismiss = { createDialog = false },
            onCreate = { name ->
                val updated = Playlists.create(playlists, name, selected.toList(), System.currentTimeMillis())
                if (updated != playlists) {
                    playlists = updated
                    Playlists.save(context, updated)
                    selected.clear()
                    selectMode = false
                    createDialog = false
                }
            }
        )
    }

    renameTarget?.let { task ->
        RenameDialog(task = task, onDismiss = { renameTarget = null })
    }

    moveTarget?.let { task ->
        MoveFileDialog(
            fileName = task.fileName.ifBlank { task.title },
            error = moveError,
            onDismiss = {
                moveTarget = null
                moveError = null
            },
            onPick = { dest ->
                val ref = FileOps.FileRef(task.fileUri ?: "", task.fileName, task.sizeBytes, "")
                when (val result = FileOps.move(context, ref, dest)) {
                    is FileOps.MoveResult.Moved -> {
                        com.suhub.app.Queues.of(task.lane).update(task.id) {
                            it.copy(
                                fileUri = result.ref.uri,
                                fileName = result.ref.name,
                                sizeBytes = result.ref.sizeBytes
                            )
                        }
                        moveTarget = null
                        moveError = null
                    }
                    FileOps.MoveResult.SameFolder -> moveError = "Already in that folder"
                    FileOps.MoveResult.Failed -> moveError = "Could not move this file"
                }
            }
        )
    }
}

fun LibraryFile.toPlayerItem(): PlayerItem =
    PlayerItem(
        uri = task.fileUri ?: "",
        title = task.title.ifBlank { task.fileName },
        fileName = task.fileName.ifBlank { task.title }
    )

fun Task.toPlayerItem(): PlayerItem =
    PlayerItem(
        uri = fileUri ?: "",
        title = title.ifBlank { fileName },
        fileName = fileName.ifBlank { title }
    )

@Composable
private fun LibraryRow(
    file: LibraryFile,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onPdf: (String) -> Unit = {},
    onDelete: () -> Unit = {},
    selectMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val task = file.task
    var menu by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                Haptics.tap(view)
                if (selectMode) onToggleSelect() else onPlay()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Tokens.Space16.dp, end = Tokens.Space4.dp, top = Tokens.Space12.dp, bottom = Tokens.Space12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelect() }
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.fileName.ifBlank { task.title },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(Tokens.Space4.dp))
                val bits = ArrayList<String>()
                bits.add(Files.human(task.sizeBytes))
                val stamp = if (task.finishedAt > 0L) task.finishedAt else task.createdAt
                if (stamp > 0L) bits.add(formatDate(stamp))
                if (task.duplicateOf.isNotBlank()) bits.add("Duplicate of " + task.duplicateOf)
                Text(
                    text = bits.joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!selectMode) Box {
                IconButton(onClick = { menu = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "More",
                        modifier = Modifier.size(Tokens.Icon24.dp)
                    )
                }
                val isPdf = task.fileName.endsWith(".pdf", ignoreCase = true) && !task.fileUri.isNullOrBlank()
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (isPdf) {
                        DropdownMenuItem(
                            text = { Text("Open in PDF viewer") },
                            onClick = {
                                menu = false
                                onPdf(task.fileUri ?: "")
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Open with") },
                        onClick = {
                            menu = false
                            Files.open(context, task)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        onClick = {
                            menu = false
                            Files.share(context, task)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            menu = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move") },
                        onClick = {
                            menu = false
                            onMove()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        onClick = {
                            menu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RenameDialog(task: Task, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(task.fileName.ifBlank { task.title }) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        failed = false
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                )
                if (failed) {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Text(
                        text = "Could not rename this file",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val result = Renames.rename(context, task, text)
                if (result != null) {
                    com.suhub.app.Queues.of(task.lane).update(task.id) { it.copy(fileName = result.name, fileUri = result.uri) }
                    onDismiss()
                } else {
                    failed = true
                }
            }) { Text("Rename") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatDate(millis: Long): String = try {
    SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(millis))
} catch (_: Throwable) {
    ""
}
