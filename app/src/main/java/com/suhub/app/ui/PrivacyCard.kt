package com.suhub.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Files
import com.suhub.app.Haptics
import com.suhub.app.Prefs
import com.suhub.app.Privacy
import com.suhub.app.ScheduleWork
import com.suhub.app.Tokens
import com.suhub.app.WipeInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Private data: what is kept, one-tap clear with the list shown first, and the daily auto clean switch. */
@Composable
fun PrivacyCard() {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    var input by remember { mutableStateOf<WipeInput?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var autoClean by remember { mutableStateOf(Prefs.privacyAutoClean(context)) }

    LaunchedEffect(refresh) {
        val app = context.applicationContext
        input = withContext(Dispatchers.IO) { Privacy.snapshot(app) }
    }

    SectionCard("Privacy") {
        Text(
            text = "Stored encrypted on the phone: browser history, bookmarks and session, queue links and cookies, download history, saved offline pages and the chosen folder path.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        val current = input
        if (current == null) {
            SkeletonList(rows = 2)
        } else {
            Privacy.items(current).forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.label,
                        color = if (item.clears) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = item.detail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(Tokens.Space8.dp))
        Button(
            onClick = { confirm = true },
            enabled = current != null,
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text("Clear private data") }
        Spacer(Modifier.height(Tokens.Space12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)
        ) {
            Text("Auto clean private data", modifier = Modifier.weight(1f))
            Switch(
                checked = autoClean,
                onCheckedChange = { on ->
                    autoClean = on
                    Prefs.setPrivacyAutoClean(context, on)
                    try {
                        ScheduleWork.armCleanup(context.applicationContext)
                    } catch (_: Throwable) {
                    }
                    note = if (on) "Auto clean on, runs with the daily cleanup" else "Auto clean off"
                }
            )
        }
        Text(
            text = "Clears the same list once a day on its own. Off by default.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }

    if (confirm) {
        val current = input ?: WipeInput(0, 0, 0L, 0, 0L, 0)
        val rows = Privacy.items(current)
        val clearing = Privacy.toClear(current)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear private data") },
            text = {
                Column {
                    Text(
                        text = if (clearing.isEmpty()) "Nothing to clear right now" else "This will clear:",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    rows.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.label,
                                color = if (item.clears) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = item.detail,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = false
                        Haptics.confirm(view)
                        scope.launch {
                            val app = context.applicationContext
                            val before = withContext(Dispatchers.IO) { Privacy.wipe(app) }
                            input = withContext(Dispatchers.IO) { Privacy.snapshot(app) }
                            val bytes = Privacy.totalBytes(before)
                            note = if (clearing.isEmpty()) "Nothing to clear" else if (bytes > 0L) "Cleared, " + Files.human(bytes) + " freed" else "Cleared"
                        }
                    },
                    enabled = clearing.isNotEmpty()
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Cancel") }
            }
        )
    }
}
