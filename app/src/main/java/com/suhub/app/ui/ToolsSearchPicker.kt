package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.suhub.app.Prefs
import com.suhub.app.Tokens
import com.suhub.app.browser.SearchEngine

@Composable
fun SearchEnginePicker() {
    val context = LocalContext.current
    var engine by remember { mutableStateOf(Prefs.searchEngine(context)) }
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(Tokens.Row.dp)
                .clickable { menu = true }
        ) {
            Text("Search engine", modifier = Modifier.weight(1f))
            Text(engine.label, color = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            SearchEngine.values().forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label) },
                    onClick = {
                        Prefs.setSearchEngine(context, item)
                        engine = item
                        menu = false
                    }
                )
            }
        }
    }
}
