package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.dp
import androidx.compose.ui.sp
import com.suhub.app.Engine
import com.suhub.app.EngineState
import com.suhub.app.Files
import com.suhub.app.Prefs
import com.suhub.app.browser.SearchEngine
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ToolsScreen(light: Boolean, onLightChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val engineState by Engine.state.collectAsState()
    val version by Engine.version.collectAsState()
    val updating by Engine.updating.collectAsState()
    val note by Engine.updateNote.collectAsState()

    var refresh by remember { mutableStateOf(0) }
    var engine by remember { mutableStateOf(Prefs.searchEngine(context)) }
    var engineMenu by remember { mutableStateOf(false) }
    var appSize by remember { mutableStateOf(0L) }
    var cacheSize by remember { mutableStateOf(0L) }
    var tempSize by remember { mutableStateOf(0L) }
    var clearedNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        val app = context.applicationContext
        val sizes = withContext(Dispatchers.IO) {
            Triple(Files.appSize(app), Files.cacheSize(app), Files.tempSize(app))
        }
        aptSize = sizes.first
        cacheSize = sizes.second
        tempSize = sizes.third
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Tokens.Space20.dp)
    ) {
        Spacer(Modifier.height(Tokens.Space20.dp))
        Text(text = "Tools", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(Tokens.Space16.dp))

        SectionCard("Engine") {
            val stateText = when (val s = engineState) {
                is EngineState.Ready -> "Ready"
                is EngineState.Preparing -> "Preparing..."
                is EngineState.Failed -> "Failed: " + s.message
                is EngineState.Idle -> "Not started"
            }
            InfoLine("Status", stateText)
            InfoLine("yt-dlp", version ?: "Not ready")
            if (engineState is EngineState.Failed) {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Button(
                    onClick = { Engine.retry(context) },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Retry") }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            Button(
                onClick = { Engine.update(context) },
                enabled = engineState is EngineState.Ready && !updating,
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text(if (updating) "Updating..." else "Update engine") }
            note?.let {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        }

        SectionCard("Storage") {
            InfoLine("App size", Files.human(appSize))
            InfoLine("Cache size", Files.human(cacheSize))
            InfoLine("Temp files", Files.human(tempSize))
            Spacer(Modifier.height(Tokens.Space8.dp))
            Button(
                onClick = {
                    val freed = Files.clearTemp(context.applicationContext)
                    clearedNote = "Cleared " + Files.human(freed)
                    refresh += 1
                },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Clear temp") }
            clearedNote?.let {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        }

        SectionCard("Settings") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)
            ) {
                Text("Light theme", modifier = Modifier.weight(1f))
                Switch(checked = light, onCheckedChange = onLightChange)
            }
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Tokens.Row.dp)
                        .clickable { engineMenu = true }
                ) {
                    Text("Search engine", modifier = Modifier.weight(1f))
                    Text(engine.label, color = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(expanded = engineMenu, onDismissRequest = { engineMenu = false }) {
                    SearchEngine.values().forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item.label) },
                            onClick = {
                                Prefs.setSearchEngine(context, item)
                                engine = item
                                engineMenu = false
                            }
                        )
                    }
                }
            }
        }

        SectionCard("About") {
            InfoLine("App", "Suhub")
            InfoLine("Version", "1.1.0")
            InfoLine("Engine", "yt-dlp + ffmpeg")
        }

        Spacer(Modifier.height(Tokens.Space8.dp))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Tokens.Space8.dp))
        Card(
            shape = RoundedCornerShape(Tokens.Radius20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(Tokens.Space16.dp),
                content = content
            )
        }
        Spacer(Modifier.height(Tokens.Space16.dp))
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp)) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
