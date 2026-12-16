package com.suhub.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import com.suhub.app.browser.GuardKind
import com.suhub.app.browser.GuardPrompt

@Composable
fun GuardDialog(
    prompt: GuardPrompt,
    onOpenCurrent: (Boolean) -> Unit,
    onOpenNewTab: (Boolean) -> Unit,
    onBlock: (Boolean) -> Unit
) {
    var expanded by remember(prompt.destUrl) { mutableStateOf(false) }
    var remember by remember(prompt.destUrl) { mutableStateOf(false) }
    val isPopup = prompt.kind == GuardKind.POPUP
    val title = when {
        isPopup && prompt.automatic -> "Automatic pop-up"
        isPopup -> "Open pop-up?"
        prompt.automatic -> "Automatic redirect"
        else -> "Open link?"
    }
    val automaticLine = when {
        isPopup && prompt.automatic -> "This pop-up was opened automatically by the page."
        isPopup -> "This site wants to open a pop-up."
        prompt.automatic -> "This redirect happened automatically."
        else -> "This link was triggered by the page."
    }
    AlertDialog(
        onDismissRequest = { onBlock(remember) },
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = automaticLine,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(Tokens.Space12.dp))
                Text("From: " + prompt.originalHost.ifBlank { "unknown" }, fontSize = 14.sp)
                Spacer(Modifier.height(Tokens.Space4.dp))
                Text("To: " + prompt.destHost.ifBlank { "unknown" }, fontSize = 14.sp)
                Spacer(Modifier.height(Tokens.Space4.dp))
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 0.dp)
                ) {
                    Text(if (expanded) "Hide full URL" else "Show full URL", fontSize = 13.sp)
                }
                if (expanded) {
                    Text(
                        text = prompt.destUrl,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = Tokens.Space8.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = remember, onCheckedChange = { remember = it })
                    Text("Remember my choice", fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onOpenNewTab(remember) }) { Text("Open in New Tab") }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onOpenCurrent(remember) }) { Text("Open in Current Tab") }
                TextButton(onClick = { onBlock(remember) }) {
                    Text(if (isPopup) "Block Pop-up" else "Block Redirect")
                }
            }
        }
    )
}
