package com.suhub.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.ErrorLog
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app error log in Tools: the last entries, copy, share and clear. */
@Composable
fun ErrorLogCard() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        val app = context.applicationContext
        lines = withContext(Dispatchers.IO) { ErrorLog.read(app) }
    }

    SectionCard("Error log") {
        if (lines.isEmpty()) {
            Text(
                text = "No errors recorded",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
        } else {
            Text(
                text = lines.size.toString() + " entries, newest last",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
            SelectionContainer {
                Text(
                    text = lines.takeLast(12).joinToString("\n"),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 18,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val app = context.applicationContext
                            val text = withContext(Dispatchers.IO) { ErrorLog.read(app).joinToString("\n") }
                            if (text.isBlank()) {
                                note = "Nothing to copy"
                            } else {
                                clipboard.setText(AnnotatedString(text))
                                note = "Copied"
                            }
                        }
                    },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Copy") }
                Spacer(Modifier.width(Tokens.Space8.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val app = context.applicationContext
                            val text = withContext(Dispatchers.IO) { ErrorLog.read(app).joinToString("\n") }
                            if (text.isBlank()) {
                                note = "Nothing to share"
                            } else {
                                val send = Intent(Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, text)
                                try {
                                    context.startActivity(
                                        Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                    note = "Shared"
                                } catch (_: Throwable) {
                                    note = "No app to share with"
                                }
                            }
                        }
                    },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Share") }
                Spacer(Modifier.width(Tokens.Space8.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val app = context.applicationContext
                            withContext(Dispatchers.IO) { ErrorLog.clear(app) }
                            lines = emptyList()
                            note = "Cleared"
                        }
                    },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Clear") }
            }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}
