package com.suhub.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Checksum
import com.suhub.app.DownloadService
import com.suhub.app.Duplicates
import com.suhub.app.Files
import com.suhub.app.Format
import com.suhub.app.Fragments
import com.suhub.app.LinkImport
import com.suhub.app.Mode
import com.suhub.app.Haptics
import com.suhub.app.Library
import com.suhub.app.Net
import com.suhub.app.NotifPermission
import com.suhub.app.Prefs
import com.suhub.app.Lane
import com.suhub.app.LaneQueue
import com.suhub.app.Queues
import com.suhub.app.ScheduleTime
import com.suhub.app.SpeedLimit
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.Tokens
import com.suhub.app.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.UUID

@Composable
fun DownloadsScreen(
    onPlay: (List<PlayerItem>, Int) -> Unit,
    onOpenBrowser: () -> Unit = {},
    lane: Lane = Lane.APP,
    onLaneChange: (Lane) -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext
    // Each download system keeps its own queue and its own rows; this screen shows one at a time.
    val queue = Queues.of(lane)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var optionsOpen by remember { mutableStateOf(false) }
    var optionsNote by remember { mutableStateOf<String?>(null) }
    var folderLabel by remember { mutableStateOf(Files.downloadFolderLabel(context)) }
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<Task?>(null) }
    val deleteWithUndo: (Task) -> Unit = { task ->
        scope.launch {
            val entry = withContext(Dispatchers.IO) { Trash.put(app, task) }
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

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { Files.setDownloadTree(app, uri) }
                folderLabel = Files.downloadFolderLabel(app)
                optionsNote = if (ok) "Folder set to " + Files.treeLabel(app) else "Could not use that folder"
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                val text = LinkImport.export(queue.snapshot())
                val ok = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write((if (text.isEmpty()) "" else text + "\n").toByteArray())
                        }
                        true
                    } catch (_: Throwable) {
                        false
                    }
                }
                optionsNote = when {
                    !ok -> "Could not export links"
                    text.isEmpty() -> "Queue is empty"
                    else -> "Links exported"
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val links = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                            LinkImport.parse(reader.readText())
                        } ?: emptyList()
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
                if (links.isEmpty()) {
                    optionsNote = "No links found in the file"
                } else {
                    val now = System.currentTimeMillis()
                    val tasks = links.map { url ->
                        Task(id = UUID.randomUUID().toString(), url = url, mode = Mode.VIDEO, createdAt = now)
                    }
                    val fresh = Duplicates.filterNew(queue.snapshot().tasks, tasks)
                    if (fresh.isEmpty()) {
                        optionsNote = "Already in downloads"
                    } else {
                        queue.addAll(fresh)
                        DownloadService.start(context)
                        val skipped = tasks.size - fresh.size
                        optionsNote = if (skipped > 0) "Added ${fresh.size}, skipped $skipped" else "Added " + fresh.size + " links"
                    }
                }
            }
        }
    }
    val state by queue.state.collectAsState()
    val active = state.tasks.filter { it.status != TaskStatus.DONE }
    val done = state.tasks.filter { it.status == TaskStatus.DONE }
    val playableDone = remember(done) {
        done.filter {
            !it.fileUri.isNullOrBlank() && Library.kindOf(it.fileName.ifBlank { it.title }) != null
        }
    }
    val waitingWifi = Prefs.wifiOnly(context) &&
        !Net.isWifi(context) &&
        state.tasks.any { it.status == TaskStatus.QUEUED }
    val notifOff = !NotifPermission.granted(context) &&
        state.tasks.any { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }
    val scheduleMinutes = Prefs.scheduleMinutes(context)
    val scheduledLine = if (scheduleMinutes >= 0 && state.tasks.any { it.status == TaskStatus.QUEUED }) {
        ScheduleTime.line(scheduleMinutes)
    } else {
        ""
    }

    val activeCount = state.tasks.count { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }
    val running = state.tasks.filter { it.status == TaskStatus.RUNNING }
    val speedBps = running.sumOf { it.speedSamples.lastOrNull() ?: 0L }
    val speedLabel = if (speedBps > 0L) Files.human(speedBps) + "/s" else "0 B/s"
    val now = System.currentTimeMillis()
    val doneToday = state.tasks.count { task ->
        task.status == TaskStatus.DONE &&
            isToday(if (task.finishedAt > 0L) task.finishedAt else task.createdAt, now)
    }
    var freeBytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(done.size, activeCount) {
        freeBytes = withContext(Dispatchers.IO) { Files.freeBytes(app) }
    }

    val finishedCount = done.size
    var lastFinished by remember { mutableStateOf(finishedCount) }
    LaunchedEffect(finishedCount) {
        if (finishedCount > lastFinished) Haptics.complete(view)
        lastFinished = finishedCount
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Tokens.Space20.dp)
    ) {
        Spacer(Modifier.height(Tokens.Space20.dp))
        ScreenHeader(title = "Downloads")
        Spacer(Modifier.height(Tokens.Space8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
        ) {
            listOf(Lane.APP to "App", Lane.BROWSER to "Browser").forEach { (id, label) ->
                FilterChip(
                    selected = lane == id,
                    onClick = { onLaneChange(id) },
                    label = { Text(label, fontSize = 12.sp, maxLines = 1) }
                )
            }
        }
        Spacer(Modifier.height(Tokens.Space8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
        ) {
            if (done.isNotEmpty()) {
                OutlinedButton(
                    onClick = { queue.clearFinished() },
                    modifier = Modifier.height(Tokens.ButtonCompact.dp),
                    contentPadding = PaddingValues(horizontal = Tokens.Space12.dp, vertical = 0.dp)
                ) { Text("Clear finished", fontSize = 12.sp, maxLines = 1) }
            }
            OutlinedButton(
                onClick = { optionsOpen = true },
                modifier = Modifier.height(Tokens.ButtonCompact.dp),
                contentPadding = PaddingValues(horizontal = Tokens.Space12.dp, vertical = 0.dp)
            ) { Text("Options", fontSize = 12.sp, maxLines = 1) }
            if (state.tasks.any { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }) {
                OutlinedButton(
                    onClick = {
                        Haptics.tap(view)
                        val nowPaused = !state.paused
                        queue.setPaused(nowPaused)
                        if (!nowPaused) DownloadService.start(context)
                    },
                    modifier = Modifier.height(Tokens.ButtonCompact.dp),
                    contentPadding = PaddingValues(horizontal = Tokens.Space12.dp, vertical = 0.dp)
                ) { Text(if (state.paused) "Resume" else "Pause", fontSize = 12.sp, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(Tokens.Space12.dp))
        DashboardCard(
            active = activeCount,
            speed = speedLabel,
            doneToday = doneToday,
            free = freeBytes?.let { Files.human(it) }
        )
        Spacer(Modifier.height(Tokens.Space12.dp))

        if (waitingWifi) {
            Text(
                text = "Waiting for Wi-Fi",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
        }

        if (notifOff) {
            Text(
                text = "Notifications are off. Allow them in phone settings to see download progress in the shade",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
        }

        if (scheduledLine.isNotEmpty()) {
            Text(
                text = scheduledLine,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
        }

        if (active.isEmpty() && done.isEmpty()) {
            EmptyState(
                text = "Nothing here yet",
                actionLabel = "Open browser",
                onAction = onOpenBrowser
            )
        }

        active.forEach { task ->
            key(task.id) {
                AppearIn { ActiveRow(task, queue) }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
        }

        if (done.isNotEmpty()) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text("Completed", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Tokens.Space8.dp))
            done.forEach { task ->
                val index = playableDone.indexOfFirst { it.id == task.id }
                val playAction: (() -> Unit)? = if (index >= 0) {
                    { onPlay(playableDone.map { it.toPlayerItem() }, index) }
                } else {
                    null
                }
                key(task.id) {
                    AppearIn {
                        DoneRow(task = task, onPlay = playAction, onDelete = { pendingDelete = task })
                    }
                }
                Spacer(Modifier.height(Tokens.Space12.dp))
            }
        }
        Spacer(Modifier.height(Tokens.Space24.dp))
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

    if (optionsOpen) {
        DownloadOptionsDialog(
            folderLabel = folderLabel,
            note = optionsNote,
            onChangeFolder = { treePicker.launch(null) },
            onClearFinished = {
                queue.clearFinished()
                optionsNote = "Finished downloads cleared"
            },
            onExport = { exportLauncher.launch("suhub-links.txt") },
            onImport = { importLauncher.launch(arrayOf("text/plain", "text/*")) },
            onClose = { optionsOpen = false }
        )
    }
}

@Composable
private fun DownloadOptionsDialog(
    folderLabel: String,
    note: String?,
    onChangeFolder: () -> Unit,
    onClearFinished: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var limit by remember { mutableStateOf(Prefs.speedLimitKbps(context)) }
    var limitMenu by remember { mutableStateOf(false) }
    var multiplier by remember { mutableStateOf(Prefs.fragments(context)) }
    var wifiOnly by remember { mutableStateOf(Prefs.wifiOnly(context)) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Download options") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Tokens.Row.dp)
                            .clickable { limitMenu = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Speed limit", modifier = Modifier.weight(1f))
                        Text(SpeedLimit.label(limit), color = MaterialTheme.colorScheme.primary)
                    }
                    DropdownMenu(expanded = limitMenu, onDismissRequest = { limitMenu = false }) {
                        SpeedLimit.choices.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(SpeedLimit.label(option)) },
                                onClick = {
                                    limit = option
                                    Prefs.setSpeedLimitKbps(context, option)
                                    limitMenu = false
                                }
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Fast download", modifier = Modifier.weight(1f))
                    Text(Fragments.label(multiplier), color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = multiplier.toFloat(),
                    onValueChange = { multiplier = Fragments.normalize(it.toInt()) },
                    onValueChangeFinished = { Prefs.setFragments(context, multiplier) },
                    valueRange = Fragments.MIN.toFloat()..Fragments.MAX.toFloat(),
                    steps = Fragments.MAX - Fragments.MIN - 1,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Wi-Fi only", modifier = Modifier.weight(1f))
                    Switch(
                        checked = wifiOnly,
                        onCheckedChange = {
                            wifiOnly = it
                            Prefs.setWifiOnly(context, it)
                        }
                    )
                }
                Text(
                    text = "Folder · " + folderLabel,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onChangeFolder, modifier = Modifier.height(Tokens.ButtonDialog.dp)) { Text("Change folder") }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = onClearFinished, modifier = Modifier.height(Tokens.ButtonDialog.dp)) { Text("Clear finished") }
                }
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onExport, modifier = Modifier.height(Tokens.ButtonDialog.dp)) { Text("Export links") }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = onImport, modifier = Modifier.height(Tokens.ButtonDialog.dp)) { Text("Import links") }
                }
                note?.let {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

@Composable
private fun DashboardCard(active: Int, speed: String, doneToday: Int, free: String?) {
    Card(
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Tokens.Space12.dp),
            horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
        ) {
            Metric(label = "Active", value = active.toString(), modifier = Modifier.weight(1f))
            Metric(label = "Speed", value = speed, modifier = Modifier.weight(1f))
            Metric(label = "Done today", value = doneToday.toString(), modifier = Modifier.weight(1f))
            Metric(label = "Free space", value = free ?: "...", modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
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

private fun isToday(millis: Long, now: Long): Boolean {
    if (millis <= 0L) return false
    val cal = Calendar.getInstance()
    cal.timeInMillis = now
    val year = cal.get(Calendar.YEAR)
    val day = cal.get(Calendar.DAY_OF_YEAR)
    cal.timeInMillis = millis
    return cal.get(Calendar.YEAR) == year && cal.get(Calendar.DAY_OF_YEAR) == day
}

@Composable
private fun ActiveRow(task: Task, queue: LaneQueue) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
            Text(
                text = task.title.ifBlank { task.url },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
            when (task.status) {
                TaskStatus.QUEUED -> Text("Waiting", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TaskStatus.PAUSED -> {
                    val bits = ArrayList<String>()
                    bits.add("Paused")
                    if (task.progress > 0f) bits.add(Format.percent(task.progress))
                    Text(
                        text = bits.joinToString(" · "),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp
                    )
                }
                TaskStatus.RUNNING -> {
                    SmoothProgress(progress = task.progress)
                    Spacer(Modifier.height(Tokens.Space4.dp))
                    val eta = Format.duration(task.eta)
                    val bits = ArrayList<String>()
                    bits.add(Format.percent(task.progress))
                    if (task.speed.isNotBlank()) bits.add(task.speed)
                    if (eta.isNotEmpty()) bits.add("ETA $eta")
                    Text(
                        text = bits.joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    if (task.speedSamples.size > 1) {
                        Spacer(Modifier.height(Tokens.Space8.dp))
                        SpeedChart(task.speedSamples)
                    }
                }
                TaskStatus.FAILED -> Text(
                    text = "Failed: " + (task.error ?: "unknown error"),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp
                )
                TaskStatus.CANCELLED -> Text("Cancelled", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TaskStatus.DONE -> {}
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                when (task.status) {
                    TaskStatus.QUEUED, TaskStatus.RUNNING -> {
                        if (task.status == TaskStatus.QUEUED) {
                            IconButton(onClick = { queue.moveUp(task.id) }) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Move up",
                                    modifier = Modifier.size(Tokens.Icon24.dp)
                                )
                            }
                            IconButton(onClick = { queue.moveDown(task.id) }) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Move down",
                                    modifier = Modifier.size(Tokens.Icon24.dp)
                                )
                            }
                        }
                        TextButton(onClick = {
                            DownloadService.pause(context, task.id)
                        }) { Text("Pause") }
                        TextButton(onClick = {
                            DownloadService.cancel(context, task.id)
                        }) { Text("Cancel") }
                    }
                    TaskStatus.PAUSED -> {
                        TextButton(onClick = {
                            queue.resume(task.id)
                            DownloadService.start(context)
                        }) { Text("Resume") }
                        TextButton(onClick = {
                            DownloadService.cancel(context, task.id)
                        }) { Text("Cancel") }
                    }
                    TaskStatus.FAILED, TaskStatus.CANCELLED -> {
                        if (task.fallbackUrl != null) {
                            TextButton(onClick = {
                                val found = task.fallbackUrl ?: return@TextButton
                                queue.update(task.id) {
                                    it.copy(
                                        url = found,
                                        direct = true,
                                        formatId = null,
                                        status = TaskStatus.QUEUED,
                                        progress = 0f,
                                        speed = "",
                                        eta = -1L,
                                        error = null,
                                        fallbackUrl = null,
                                        referer = it.referer.ifBlank { task.url }
                                    )
                                }
                                DownloadService.start(context)
                            }) { Text("Use found file") }
                        }
                        TextButton(onClick = {
                            queue.retry(task.id)
                            DownloadService.start(context)
                        }) { Text("Retry") }
                        TextButton(onClick = { queue.remove(task.id) }) { Text("Remove") }
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun SpeedChart(samples: List<Long>) {
    val color = MaterialTheme.colorScheme.primary
    val maxSpeed = remember(samples) {
        (samples.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(Tokens.Chart.dp)
    ) {
        val count = samples.size
        if (count > 0) {
            val step = if (count > 1) size.width / (count - 1) else size.width
            var lastX = 0f
            var lastY = size.height - (samples[0].toFloat() / maxSpeed) * size.height
            for (index in 1 until count) {
                val x = index * step
                val y = size.height - (samples[index].toFloat() / maxSpeed) * size.height
                drawLine(
                    color = color,
                    start = Offset(lastX, lastY),
                    end = Offset(x, y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                lastX = x
                lastY = y
            }
        }
    }
}

@Composable
private fun DoneRow(task: Task, onPlay: (() -> Unit)?, onDelete: () -> Unit) {
    val context = LocalContext.current
    val display = task.fileName.ifBlank { task.title.ifBlank { task.url } }
    val ext = display.substringAfterLast('.', "").lowercase()
    val type = if (ext.isNotEmpty() && ext.length <= 6) ext else "file"
    val size = if (task.sizeBytes > 0L) Files.human(task.sizeBytes) else "—"
    Card(
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
            Text(
                text = display,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Tokens.Space4.dp))
            Text(
                text = type + " · " + size,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (task.checksum == Checksum.RESULT_OK) {
                Spacer(Modifier.height(Tokens.Space4.dp))
                Text(
                    text = "Checksum verified",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp
                )
            }
            if (task.duplicateOf.isNotBlank()) {
                Spacer(Modifier.height(Tokens.Space4.dp))
                Text(
                    text = "Duplicate of " + task.duplicateOf,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (onPlay != null) {
                    TextButton(onClick = onPlay) { Text("Play") }
                }
                TextButton(onClick = { Files.open(context, task) }) { Text("Open") }
                TextButton(onClick = { Files.share(context, task) }) { Text("Share") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
    }
}
