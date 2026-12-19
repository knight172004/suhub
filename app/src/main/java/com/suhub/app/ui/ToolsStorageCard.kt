package com.suhub.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Files
import com.suhub.app.Prefs
import com.suhub.app.Queue
import com.suhub.app.TaskStatus
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StorageCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    var appSize by remember { mutableStateOf(0L) }
    var cacheSize by remember { mutableStateOf(0L) }
    var tempSize by remember { mutableStateOf(0L) }
    var orphanBytes by remember { mutableStateOf(0L) }
    var orphanCount by remember { mutableStateOf(0) }
    var logBytes by remember { mutableStateOf(0L) }
    var logCount by remember { mutableStateOf(0) }
    var freeBytes by remember { mutableStateOf(0L) }
    var folderLabel by remember { mutableStateOf("") }
    var hasTree by remember { mutableStateOf(Prefs.downloadTree(context).isNotEmpty()) }
    var privateOn by remember { mutableStateOf(Prefs.privateFolder(context)) }
    var note by remember { mutableStateOf<String?>(null) }
    var statsLoaded by remember { mutableStateOf(false) }

    val treePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val app = context.applicationContext
                val ok = withContext(Dispatchers.IO) { Files.setDownloadTree(app, uri) }
                hasTree = Prefs.downloadTree(app).isNotEmpty()
                note = if (ok) "Download folder set" else "Could not use that folder"
                refresh += 1
            }
        }
    }

    LaunchedEffect(refresh) {
        val app = context.applicationContext
        val activeIds = Queue.snapshot().tasks
            .filter {
                it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.PAUSED
            }
            .map { it.id }
            .toSet()
        val loaded = withContext(Dispatchers.IO) {
            val cleanup = Files.cleanupStats(app, activeIds)
            arrayOf(
                Files.appSize(app),
                Files.cacheSize(app),
                cleanup.tempBytes,
                cleanup.orphanBytes,
                cleanup.orphanCount.toLong(),
                cleanup.logBytes,
                cleanup.logCount.toLong(),
                Files.freeBytes(app)
            )
        }
        appSize = loaded[0]
        cacheSize = loaded[1]
        tempSize = loaded[2]
        orphanBytes = loaded[3]
        orphanCount = loaded[4].toInt()
        logBytes = loaded[5]
        logCount = loaded[6].toInt()
        freeBytes = loaded[7]
        folderLabel = Files.downloadFolderLabel(app)
        hasTree = Prefs.downloadTree(app).isNotEmpty()
        privateOn = Prefs.privateFolder(app)
        statsLoaded = true
    }

    SectionCard("Storage") {
        InfoLine("Download folder", folderLabel)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            OutlinedButton(
                onClick = { treePicker.launch(null) },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Choose folder") }
            if (hasTree) {
                Spacer(Modifier.width(Tokens.Space8.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val app = context.applicationContext
                            withContext(Dispatchers.IO) { Files.clearDownloadTree(app) }
                            hasTree = false
                            note = "Using the default folder"
                            refresh += 1
                        }
                    },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Use default") }
            }
        }
        Spacer(Modifier.height(Tokens.Space8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)
        ) {
            Text("Private folder", modifier = Modifier.weight(1f))
            Switch(
                checked = privateOn,
                onCheckedChange = { checked ->
                    privateOn = checked
                    Prefs.setPrivateFolder(context, checked)
                    scope.launch {
                        val app = context.applicationContext
                        val ok = withContext(Dispatchers.IO) { Files.syncPrivateMarker(app) }
                        note = when {
                            !ok -> "Could not write .nomedia in the folder"
                            checked -> "Private folder on"
                            else -> "Private folder off"
                        }
                        refresh += 1
                    }
                }
            )
        }
        Text(
            text = "Keeps the download folder out of the media scanner with .nomedia",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        if (!statsLoaded) {
            SkeletonList(rows = 3)
        } else {
            InfoLine("Free space", Files.human(freeBytes))
            InfoLine("App size", Files.human(appSize))
            InfoLine("Cache size", Files.human(cacheSize))
            InfoLine("Temp files", Files.human(tempSize))
            InfoLine("Orphan files", if (orphanCount == 0) "None" else orphanCount.toString() + " · " + Files.human(orphanBytes))
            InfoLine("Old logs", if (logCount == 0) "None" else logCount.toString() + " · " + Files.human(logBytes))
        }
        Spacer(Modifier.height(Tokens.Space8.dp))
        Button(
            onClick = {
                scope.launch {
                    val app = context.applicationContext
                    val activeIds = Queue.snapshot().tasks
                        .filter {
                            it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.PAUSED
                        }
                        .map { it.id }
                        .toSet()
                    val freed = withContext(Dispatchers.IO) { Files.clean(app, activeIds) }
                    note = "Cleaned " + Files.human(freed)
                    refresh += 1
                }
            },
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text("Clean") }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}
