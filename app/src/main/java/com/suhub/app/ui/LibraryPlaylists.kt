package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.suhub.app.Playlist
import com.suhub.app.Playlists
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.Tokens

@Composable
fun PlaylistsScreen(
    playlists: List<Playlist>,
    tasks: List<Task>,
    onBack: () -> Unit,
    onPlay: (List<PlayerItem>, Int) -> Unit,
    onChange: (List<Playlist>) -> Unit
) {
    var openId by remember { mutableStateOf<String?>(null) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val byId = remember(tasks) { tasks.associateBy { it.id } }

    fun itemsOf(playlist: Playlist): List<PlayerItem> = playlist.itemIds.mapNotNull { id ->
        val task = byId[id] ?: return@mapNotNull null
        if (task.status == TaskStatus.DONE && !task.fileUri.isNullOrBlank()) task.toPlayerItem() else null
    }

    val open = openId?.let { id -> playlists.firstOrNull { it.id == id } }
    Box(Modifier.fillMaxSize()) {
    if (open != null) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            item {
                Spacer(Modifier.height(Tokens.Space20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { openId = null }) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(Tokens.Icon24.dp)
                        )
                    }
                    Text(
                        text = open.name,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    TextButton(onClick = {
                        val list = itemsOf(open)
                        if (list.isNotEmpty()) onPlay(list, 0)
                    }) { Text("Play") }
                    TextButton(onClick = {
                        renameId = open.id
                        renameText = open.name
                    }) { Text("Rename") }
                    TextButton(onClick = {
                        confirmDeleteId = open.id
                    }) { Text("Delete") }
                }
                Spacer(Modifier.height(Tokens.Space8.dp))
            }
            val remaining = open.itemIds.mapNotNull { id -> byId[id] }
            if (remaining.isEmpty()) {
                item {
                    EmptyState(
                        text = "This playlist is empty",
                        actionLabel = "Back",
                        onAction = { openId = null }
                    )
                }
            } else {
                items(remaining, key = { it.id }) { task ->
                    Card(
                        shape = RoundedCornerShape(Tokens.Radius20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = Tokens.Space8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = Tokens.Space16.dp, end = Tokens.Space4.dp, top = Tokens.Space8.dp, bottom = Tokens.Space8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = task.fileName.ifBlank { task.title },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = {
                                val prev = playlists
                                onChange(Playlists.removeItem(prev, open.id, task.id))
                                scope.launch {
                                    val r = snackbar.showSnackbar(
                                        message = "Removed from playlist",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Long
                                    )
                                    if (r == SnackbarResult.ActionPerformed) onChange(prev)
                                }
                            }) { Text("Remove") }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Tokens.Space24.dp)) }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            item {
                Spacer(Modifier.height(Tokens.Space20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(Tokens.Icon24.dp)
                        )
                    }
                    Text(
                        text = "Playlists",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                }
                Spacer(Modifier.height(Tokens.Space12.dp))
            }
            if (playlists.isEmpty()) {
                item {
                    EmptyState(
                        text = "No playlists yet. Select items in the Library to create one.",
                        actionLabel = "Back",
                        onAction = onBack
                    )
                }
            } else {
                items(playlists, key = { it.id }) { playlist ->
                    Card(
                        shape = RoundedCornerShape(Tokens.Radius20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = Tokens.Space8.dp)
                            .clickable { openId = playlist.id }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Tokens.Space16.dp)
                        ) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(Tokens.Space4.dp))
                            Text(
                                text = playlist.itemIds.size.toString() + if (playlist.itemIds.size == 1) " item" else " items",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start
                            ) {
                                TextButton(onClick = {
                                    val list = itemsOf(playlist)
                                    if (list.isNotEmpty()) onPlay(list, 0)
                                }) { Text("Play") }
                                TextButton(onClick = {
                                    renameId = playlist.id
                                    renameText = playlist.name
                                }) { Text("Rename") }
                                TextButton(onClick = {
                                    confirmDeleteId = playlist.id
                                }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Tokens.Space24.dp)) }
        }
    }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(Tokens.Space8.dp)
        )
    }

    confirmDeleteId?.let { id ->
        val target = playlists.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text("Delete playlist?") },
            text = { Text((target?.name ?: "This playlist") + " will be deleted. Your downloaded files stay on the phone.") },
            confirmButton = {
                TextButton(onClick = {
                    val prev = playlists
                    confirmDeleteId = null
                    if (openId == id) openId = null
                    onChange(Playlists.remove(prev, id))
                    scope.launch {
                        val r = snackbar.showSnackbar(
                            message = "Playlist deleted",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Long
                        )
                        if (r == SnackbarResult.ActionPerformed) onChange(prev)
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) { Text("Cancel") }
            }
        )
    }

    renameId?.let { id ->
        AlertDialog(
            onDismissRequest = { renameId = null },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onChange(Playlists.rename(playlists, id, renameText))
                        renameId = null
                    },
                    enabled = renameText.isNotBlank()
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameId = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CreatePlaylistDialog(
    suggestedName: String,
    itemCount: Int,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf(suggestedName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(
                    text = itemCount.toString() + if (itemCount == 1) " item selected" else " items selected",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name) },
                enabled = name.isNotBlank() && itemCount > 0
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
