package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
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
    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(topStart = Tokens.Radius16.dp, topEnd = Tokens.Radius16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                Spacer(Modifier.width(Tokens.Space8.dp))
                Text(
                    text = prompt.originalHost.ifBlank { "unknown" } + " → " + prompt.destHost.ifBlank { "unknown" },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = Tokens.Space4.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(if (expanded) "Hide URL" else "URL", fontSize = 11.sp)
                }
            }
            if (expanded) {
                Text(
                    text = prompt.destUrl,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Tokens.Space4.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { remember = !remember },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = remember,
                    onCheckedChange = { remember = it },
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(Tokens.Space4.dp))
                Text("Remember my choice", fontSize = 12.sp, maxLines = 1)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { onOpenCurrent(remember) },
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(Tokens.ButtonCompact.dp)
                ) { Text("Open in Current Tab", fontSize = 11.sp, maxLines = 1) }
                TextButton(
                    onClick = { onOpenNewTab(remember) },
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(Tokens.ButtonCompact.dp)
                ) { Text("Open in New Tab", fontSize = 11.sp, maxLines = 1) }
                TextButton(
                    onClick = { onBlock(remember) },
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(Tokens.ButtonCompact.dp)
                ) { Text(if (isPopup) "Block Pop-up" else "Block Redirect", fontSize = 11.sp, maxLines = 1) }
            }
        }
    }
}
