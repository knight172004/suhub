package com.suhub.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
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
import com.suhub.app.DownloadService
import com.suhub.app.Duplicates
import com.suhub.app.Fragments
import com.suhub.app.LinkImport
import com.suhub.app.Mode
import com.suhub.app.Prefs
import com.suhub.app.Queue
import com.suhub.app.ScheduleAlarm
import com.suhub.app.ScheduleTime
import com.suhub.app.SpeedLimit
import com.suhub.app.Task
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun DownloadToolsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var limit by remember { mutableStateOf(Prefs.speedLimitKbps(context)) }
    var limitMenu by remember { mutableStateOf(false) }
    var fragments by remember { mutableStateOf(Prefs.fragments(context)) }
    var fragmentsMenu by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(Prefs.wifiOnly(context)) }
    var note by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = LinkImport.export(Queue.snapshot())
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
                note = when {
                    !ok -> "Could not export links"
                    text.isEmpty() -> "Queue is empty"
                    else -> "Links exported"
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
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
                    note = "No links found in the file"
                } else {
                    val now = System.currentTimeMillis()
                    val tasks = links.map { url ->
                        Task(
                            id = UUID.randomUUID().toString(),
                            url = url,
                            mode = Mode.VIDEO,
                            createdAt = now
                        )
                    }
                    val fresh = Duplicates.filterNew(Queue.snapshot().tasks, tasks)
                    if (fresh.isEmpty()) {
                        note = "Already in downloads"
                    } else {
                        Queue.addAll(fresh)
                        DownloadService.start(context)
                        val skipped = tasks.size - fresh.size
                        note = if (skipped > 0) "Added ${fresh.size}, skipped $skipped" else "Added " + fresh.size + " links"
                    }
                }
            }
        }
    }

    SectionCard("Downloads") {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .clickable { limitMenu = true }
            ) {
                Text("Speed limit", modifier = Modifier.weight(1f))
                Text(
                    text = SpeedLimit.label(limit),
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "Speed limit",
                    tint = MaterialTheme.colorScheme.primary
                )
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
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .clickable { fragmentsMenu = true }
            ) {
                Text("Fragments", modifier = Modifier.weight(1f))
                Text(
                    text = Fragments.label(fragments),
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "Fragments",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            DropdownMenu(expanded = fragmentsMenu, onDismissRequest = { fragmentsMenu = false }) {
                Fragments.choices.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(Fragments.label(option)) },
                        onClick = {
                            fragments = option
                            Prefs.setFragments(context, option)
                            fragmentsMenu = false
                        }
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)
        ) {
            Text("Wi-Fi only", modifier = Modifier.weight(1f))
            Switch(
                checked = wifiOnly,
                onCheckedChange = {
                    wifiOnly = it
                    Prefs.setWifiOnly(context, it)
                }
            )
        }
        ScheduleStartRow()
        Spacer(Modifier.height(Tokens.Space8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            OutlinedButton(
                onClick = { exportLauncher.launch("suhub-links.txt") },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Export links") }
            Spacer(Modifier.width(Tokens.Space8.dp))
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("text/plain", "text/*")) },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Import links") }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleStartRow() {
    val context = LocalContext.current
    var minutes by remember { mutableStateOf(Prefs.scheduleMinutes(context)) }
    var picker by remember { mutableStateOf(false) }
    var exactOk by remember { mutableStateOf(ScheduleAlarm.canExact(context)) }

    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(Tokens.Row.dp)
                .clickable {
                    exactOk = ScheduleAlarm.canExact(context)
                    picker = true
                }
        ) {
            Text("Scheduled start", modifier = Modifier.weight(1f))
            Text(
                text = if (minutes < 0) "Off" else ScheduleTime.label(minutes),
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = "Scheduled start",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        if (picker) {
            val start = if (minutes < 0) DEFAULT_SCHEDULE_MINUTES else minutes
            val state = rememberTimePickerState(
                initialHour = start / 60,
                initialMinute = start % 60,
                is24Hour = true
            )
            AlertDialog(
                onDismissRequest = { picker = false },
                title = { Text("Scheduled start") },
                text = { TimePicker(state = state) },
                confirmButton = {
                    TextButton(onClick = {
                        val chosen = state.hour * 60 + state.minute
                        minutes = chosen
                        Prefs.setScheduleMinutes(context, chosen)
                        ScheduleAlarm.arm(context)
                        exactOk = ScheduleAlarm.canExact(context)
                        picker = false
                    }) { Text("Set") }
                },
                dismissButton = {
                    Row {
                        if (minutes >= 0) {
                            TextButton(onClick = {
                                minutes = ScheduleTime.OFF
                                Prefs.setScheduleMinutes(context, ScheduleTime.OFF)
                                ScheduleAlarm.arm(context)
                                picker = false
                            }) { Text("Turn off") }
                        }
                        TextButton(onClick = { picker = false }) { Text("Cancel") }
                    }
                }
            )
        }
    }
    if (minutes >= 0 && !exactOk) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Allow exact alarms so it starts on time",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Throwable) {
                }
            }) { Text("Allow") }
        }
    }
}

private const val DEFAULT_SCHEDULE_MINUTES = 120
