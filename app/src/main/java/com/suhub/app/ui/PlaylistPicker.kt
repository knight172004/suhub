package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Files
import com.suhub.app.Format
import com.suhub.app.Mode
import com.suhub.app.PlaylistEntry
import com.suhub.app.PlaylistInfo
import com.suhub.app.Tokens

@Composable
fun PlaylistPicker(
    info: PlaylistInfo,
    mode: Mode,
    onMode: (Mode) -> Unit,
    onCancel: () -> Unit,
    onQueue: (List<PlaylistEntry>) -> Unit
) {
    var chosen by remember(info) { mutableStateOf(info.entries.map { it.index }.toSet()) }
    val picked = info.entries.filter { it.index in chosen }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = info.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCancel) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space4.dp))
            val meta = ArrayList<String>()
            meta.add("${picked.size} of ${info.count} selected")
            val totalDur = picked.sumOf { it.durationSec }
            if (totalDur > 0L) meta.add(Format.duration(totalDur))
            val totalSize = picked.sumOf { it.sizeBytes }
            if (totalSize > 0L) meta.add(Files.human(totalSize))
            Text(
                text = meta.joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { chosen = info.entries.map { it.index }.toSet() }) { Text("Select all") }
                TextButton(onClick = { chosen = emptySet() }) { Text("None") }
                Spacer(Modifier.width(Tokens.Space8.dp))
                FilterChip(
                    selected = mode == Mode.VIDEO,
                    onClick = { onMode(Mode.VIDEO) },
                    label = { Text("Video") }
                )
                Spacer(Modifier.width(Tokens.Space8.dp))
                FilterChip(
                    selected = mode == Mode.AUDIO,
                    onClick = { onMode(Mode.AUDIO) },
                    label = { Text("Audio") }
                )
            }
            if (info.entries.isEmpty()) {
                EmptyState(
                    text = "No items in this playlist",
                    actionLabel = "Close",
                    onAction = onCancel,
                    modifier = Modifier.weight(1f)
                )
            }
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(info.entries, key = { it.index }) { entry ->
                    val checked = entry.index in chosen
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                chosen = if (checked) chosen - entry.index else chosen + entry.index
                            }
                            .padding(vertical = Tokens.Space4.dp)
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { value ->
                                chosen = if (value) chosen + entry.index else chosen - entry.index
                            }
                        )
                        Spacer(Modifier.width(Tokens.Space8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.index.toString() + ". " + entry.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val bits = ArrayList<String>()
                            val dur = Format.duration(entry.durationSec)
                            if (dur.isNotEmpty()) bits.add(dur)
                            if (entry.sizeBytes > 0L) bits.add(Files.human(entry.sizeBytes))
                            if (bits.isNotEmpty()) {
                                Text(
                                    text = bits.joinToString(" · "),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Button(
                onClick = { onQueue(picked) },
                enabled = picked.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Button.dp),
                shape = RoundedCornerShape(Tokens.Radius16.dp)
            ) { Text("Download " + picked.size + " items") }
            Spacer(Modifier.height(Tokens.Space16.dp))
        }
    }
}
