package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMent
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.suhub.app.Prefs
import com.suhub.app.Tokens
import com.suhub.app.browser.SearchEngine

@Composable
fun SettingsCard(light: Boolean, onLightChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var engine by remember { mutableStateOf(Prefs.searchEngine(context)) }
    var engineMenu by remember { mutableStateOf(false) }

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
}
