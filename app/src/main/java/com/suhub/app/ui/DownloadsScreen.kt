package com.suhub.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Checksum
import com.suhub.app.DownloadService
import com.suhub.app.Files
import com.suhub.app.Format
import com.suhub.app.Library
import com.suhub.app.Net
import com.suhub.app.NotifPermission
import com.suhub.app.Prefs
import com.suhub.app.Queue
import com.suhub.app.ScheduleTime
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.Tokens

@Composable
fun DownloadsScreen(onPlay: (List<PlayerItem>, Int) -> Unit) {
    val context = LocalContext.current
    val state by Queue.state.collectAsState()
    val active = state.tasks.filter { it.status != TaskStatus.DONE }
    val done = state.tasks.filter { it.status == TaskStatus.DONE }
    val playableDone = done.filter {
        !it.fileUri.isNullOrBlank() && Library.kindOf(it.fileName.ifBlank { it.title }) != null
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Tokens.Space20.dp)
    ) {
        Spacer(Modifier.height(Tokens.Space20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Downloads",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (state.tasks.any { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }) {
                TextButton(onClick = {
                    val nowPaused = !state.paused
                    Queue.setPaused(nowPaused)
                    if (!nowPaused) DownloadService.start(context)
                }) { Text(if (state.paused) "Resume" else "Pause") }
            }
        }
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
            Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        active.forEach { task ->
            ActiveRow(task)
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
                DoneRow(task = task, onPlay = playAction)
                Spacer(Modifier.height(Tokens.Space12.dp))
            }
        }
        Spacer(Modifier.height(Tokens.Space24.dp))
    }
}

@Composable
private fun ActiveRow(task: Task) {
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
                TaskStatus.RUNNING -> {
                    LinearProgressIndicator(
                        progress = task.progress.coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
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
                            IconButton(onClick = { Queue.moveUp(task.id) }) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Move up",
                                    modifier = Modifier.size(Tokens.Icon24.dp)
                                )
                            }
                            IconButton(onClick = { Queue.moveDown(task.id) }) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Move down",
                                    modifier = Modifier.size(Tokens.Icon24.dp)
                                )
                            }
                        }
                        TextButton(onClick = {
                            DownloadService.cancel(context, task.id)
                        }) { Text("Cancel") }
                    }
                    TaskStatus.FAILED, TaskStatus.CANCELLED -> {
                        if (task.fallbackUrl != null) {
                            TextButton(onClick = {
                                val found = task.fallbackUrl ?: return@TextButton
                                Queue.update(task.id) {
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
                            Queue.retry(task.id)
                            DownloadService.start(context)
                        }) { Text("Retry") }
                        TextButton(onClick = { Queue.remove(task.id) }) { Text("Remove") }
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
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(Tokens.Chart.dp)
    ) {
        val max = (samples.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val step = if (samples.size > 1) size.width / (samples.size - 1) else size.width
        val path = Path()
        samples.forEachIndexed { index, value ->
            val x = index * step
            val y = size.height - (value.toFloat() / max) * size.height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun DoneRow(task: Task, onPlay: (() -> Unit)?) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Tokens.Space4.dp))
            Text(
                text = (if (task.fileName.isNotBlank()) task.fileName else task.url) + " · " + Files.human(task.sizeBytes),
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
                TextButton(onClick = {
                    Files.deleteFile(context, task)
                    Queue.remove(task.id)
                }) { Text("Delete") }
            }
        }
    }
}
