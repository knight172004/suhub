package com.suhub.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Files
import com.suhub.app.HistoryStore
import com.suhub.app.Queue
import com.suhub.app.TaskStatus
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryCard() {
    val context = LocalContext.current
    val appState by Queue.state.collectAsState()
    val browserState by com.suhub.app.BrowserQueue.state.collectAsState()
    var entries by remember { mutableStateOf<List<HistoryStore.Entry>?>(null) }

    val doneCount = (appState.tasks + browserState.tasks).count { it.status == TaskStatus.DONE }
    LaunchedEffect(doneCount) {
        val app = context.applicationContext
        entries = withContext(Dispatchers.IO) { HistoryStore.list(app) }
    }

    val list = entries
    SectionCard("Download history") {
        if (list == null) {
            SkeletonList(rows = 3)
        } else if (list.isEmpty()) {
            EmptyState("No completed downloads yet")
        } else {
            list.takeLast(20).reversed().forEach { entry ->
                Column(Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp)) {
                    Text(
                        text = entry.fileName.ifBlank { entry.title.ifBlank { entry.url } },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val bits = ArrayList<String>()
                    if (entry.sizeBytes > 0L) bits.add(Files.human(entry.sizeBytes))
                    if (entry.time > 0L) bits.add(formatTime(entry.time))
                    if (bits.isNotEmpty()) {
                        Text(
                            text = bits.joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            if (list.size > 20) {
                Spacer(Modifier.height(Tokens.Space4.dp))
                Text(
                    text = "Showing last 20 of " + list.size,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Button(
                onClick = {
                    HistoryStore.clear(context.applicationContext)
                    entries = emptyList()
                },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Clear history") }
        }
    }
}

private fun formatTime(millis: Long): String = try {
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
} catch (_: Throwable) {
    ""
}
