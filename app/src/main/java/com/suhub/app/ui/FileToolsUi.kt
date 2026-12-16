package com.suhub.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Backups
import com.suhub.app.DownloadService
import com.suhub.app.DuplicateGroup
import com.suhub.app.FileDuplicates
import com.suhub.app.FileEntry
import com.suhub.app.FileOps
import com.suhub.app.Files
import com.suhub.app.Queue
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FileToolsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<FileOps.FileRef>?>(null) }
    var duplicates by remember { mutableStateOf<List<DuplicateGroup>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    SectionCard("Files") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        val app = context.applicationContext
                        val scanned = withContext(Dispatchers.IO) { FileOps.scan(app) }
                        files = scanned
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("File manager") }
            Spacer(Modifier.width(Tokens.Space8.dp))
            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        val app = context.applicationContext
                        val groups = withContext(Dispatchers.IO) {
                            val scanned = FileOps.scan(app)
                            FileDuplicates.groups(
                                scanned.map { FileEntry(it.uri, it.name, it.sizeBytes, it.location) }
                            )
                        }
                        duplicates = groups
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Find duplicates") }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }

    files?.let { list ->
        FileManagerDialog(
            filesIn = list,
            onDismiss = { files = null },
            onChanged = { files = it }
        )
    }
    duplicates?.let { groups ->
        DuplicateDialog(groups = groups, onDismiss = { duplicates = null })
    }
}

@Composable
fun BackupCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        val app = context.applicationContext
                        val text = Backups.makeBackup(app)
                        val out = context.contentResolver.openOutputStream(uri) ?: return@withContext false
                        out.use { it.write(text.toByteArray()) }
                        true
                    } catch (_: Throwable) {
                        false
                    }
                }
                note = if (ok) "Backup saved" else "Could not save backup"
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    try {
                        val app = context.applicationContext
                        val raw = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                        Backups.restore(app, raw)
                    } catch (_: Throwable) {
                        Backups.RestoreResult(0, 0, false)
                    }
                }
                if (!result.applied) {
                    note = "Invalid backup file"
                } else {
                    val skipped = if (result.skipped > 0) ", skipped " + result.skipped else ""
                    note = "Settings restored, added " + result.added + " links" + skipped
                    if (result.added > 0) DownloadService.start(context)
                }
            }
        }
    }

    SectionCard("Backup") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            OutlinedButton(
                onClick = { saveLauncher.launch("suhub-backup.json") },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Back up") }
            Spacer(Modifier.width(Tokens.Space8.dp))
            OutlinedButton(
                onClick = { openLauncher.launch(arrayOf("application/json", "text/plain", "text/*")) },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Restore") }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DuplicateDialog(groups: List<DuplicateGroup>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(groups) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Duplicate files") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (current.isEmpty()) {
                    Text("No duplicate files found", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                } else {
                    current.forEach { group ->
                        Text(
                            text = group.name + " · " + Files.human(group.sizeBytes),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(Tokens.Space4.dp))
                        group.entries.forEach { entry ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (entry.location.isNotBlank()) {
                                        Text(
                                            text = entry.location,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                TextButton(onClick = {
                                    if (FileOps.delete(context, entry.uri)) {
                                        Queue.snapshot().tasks
                                            .filter { it.fileUri == entry.uri }
                                            .forEach { Queue.remove(it.id) }
                                        current = current.mapNotNull { g ->
                                            val left = g.entries.filterNot { it.uri == entry.uri }
                                            if (left.size > 1) g.copy(entries = left) else null
                                        }
                                    }
                                }) { Text("Delete") }
                            }
                        }
                        Spacer(Modifier.height(Tokens.Space8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun FileManagerDialog(
    filesIn: List<FileOps.FileRef>,
    onDismiss: () -> Unit,
    onChanged: (List<FileOps.FileRef>) -> Unit
) {
    val context = LocalContext.current
    var files by remember(filesIn) { mutableStateOf(filesIn) }
    var menuUri by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<FileOps.FileRef?>(null) }
    var moveTarget by remember { mutableStateOf<FileOps.FileRef?>(null) }
    var moveError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("File manager") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (files.isEmpty()) {
                    Text("No files in the download folder", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                } else {
                    files.take(200).forEach { file ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val bits = ArrayList<String>()
                                bits.add(Files.human(file.sizeBytes))
                                if (file.location.isNotBlank()) bits.add(file.location)
                                Text(
                                    text = bits.joinToString(" · "),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box {
                                IconButton(onClick = { menuUri = file.uri }) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = "More",
                                        modifier = Modifier.size(Tokens.Icon24.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuUri == file.uri,
                                    onDismissRequest = { menuUri = null }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        onClick = {
                                            menuUri = null
                                            renameTarget = file
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Move") },
                                        onClick = {
                                            menuUri = null
                                            moveError = null
                                            moveTarget = file
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete") },
                                        onClick = {
                                            menuUri = null
                                            if (FileOps.delete(context, file.uri)) {
                                                Queue.snapshot().tasks
                                                    .filter { it.fileUri == file.uri }
                                                    .forEach { Queue.remove(it.id) }
                                                files = files.filterNot { it.uri == file.uri }
                                                onChanged(files)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    renameTarget?.let { target ->
        RenameFileDialog(
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                val updated = FileOps.rename(context, target, newName)
                if (updated != null) {
                    files = files.map { if (it.uri == target.uri) updated else it }
                    Queue.snapshot().tasks
                        .filter { it.fileUri == target.uri }
                        .forEach { t -> Queue.update(t.id) { it.copy(fileUri = updated.uri, fileName = updated.name) } }
                    onChanged(files)
                    renameTarget = null
                    true
                } else {
                    false
                }
            }
        )
    }

    moveTarget?.let { target ->
        MoveFileDialog(
            fileName = target.name,
            error = moveError,
            onDismiss = {
                moveTarget = null
                moveError = null
            },
            onPick = { dest ->
                when (val result = FileOps.move(context, target, dest)) {
                    is FileOps.MoveResult.Moved -> {
                        files = files.map { if (it.uri == target.uri) result.ref else it }
                        Queue.snapshot().tasks
                            .filter { it.fileUri == target.uri }
                            .forEach { t ->
                                Queue.update(t.id) {
                                    it.copy(fileUri = result.ref.uri, fileName = result.ref.name, sizeBytes = result.ref.sizeBytes)
                                }
                            }
                        onChanged(files)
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

@Composable
fun RenameFileDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean
) {
    var text by remember { mutableStateOf(initial) }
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
                if (!onConfirm(text)) failed = true
            }) { Text("Rename") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun MoveFileDialog(
    fileName: String,
    error: String?,
    onDismiss: () -> Unit,
    onPick: (FileOps.Dest) -> Unit
) {
    val context = LocalContext.current
    val dests = remember { FileOps.destinations(context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move") },
        text = {
            Column {
                Text(fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(Tokens.Space8.dp))
                dests.forEach { dest ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Tokens.Row.dp)
                            .clickable { onPick(dest) }
                    ) {
                        Text(dest.title)
                    }
                }
                error?.let {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
