package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Prefs
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserLayout

/** Edit the bottom toolbar, the overflow menu, the layout and the browser gestures. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserCustomizeOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    var toolbar by remember { mutableStateOf(Prefs.browserToolbar(context)) }
    var toolbarPos by remember { mutableStateOf(Prefs.browserToolbarPos(context)) }
    var addressPos by remember { mutableStateOf(Prefs.addressBarPos(context)) }
    var tabBar by remember { mutableStateOf(Prefs.tabBarPos(context)) }
    var searchVisible by remember { mutableStateOf(Prefs.searchBarVisible(context)) }
    var searchPos by remember { mutableStateOf(Prefs.searchBarPos(context)) }
    var suggestions by remember { mutableStateOf(Prefs.searchSuggestions(context)) }
    var menuOrder by remember {
        mutableStateOf(Prefs.browserMenuOrder(context).filter { it in BrowserLayout.menuChoices })
    }
    var menuHidden by remember { mutableStateOf(Prefs.browserMenuHidden(context)) }
    var leftEdge by remember { mutableStateOf(Prefs.gestureLeftEdge(context)) }
    var rightEdge by remember { mutableStateOf(Prefs.gestureRightEdge(context)) }
    var longPress by remember { mutableStateOf(Prefs.gestureLongPress(context)) }
    var sheet by remember { mutableStateOf("") }

    fun saveToolbar(next: List<String>) {
        toolbar = next
        Prefs.setBrowserToolbar(context, next)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Customize browser",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onClose) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Bottom toolbar", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                    FilterChip(
                        selected = toolbarPos == "bottom",
                        onClick = {
                            toolbarPos = "bottom"
                            Prefs.setBrowserToolbarPos(context, "bottom")
                        },
                        label = { Text("Show") }
                    )
                    FilterChip(
                        selected = toolbarPos == "off",
                        onClick = {
                            toolbarPos = "off"
                            Prefs.setBrowserToolbarPos(context, "off")
                        },
                        label = { Text("Off") }
                    )
                }
                toolbar.forEachIndexed { index, id ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BrowserLayout.toolbarLabel(id),
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { saveToolbar(BrowserLayout.move(toolbar, id, -1)) },
                            enabled = index > 0
                        ) { Text("Up") }
                        TextButton(
                            onClick = { saveToolbar(BrowserLayout.move(toolbar, id, 1)) },
                            enabled = index < toolbar.size - 1
                        ) { Text("Down") }
                        TextButton(onClick = { saveToolbar(BrowserLayout.toggle(toolbar, id, false)) }) { Text("Remove") }
                    }
                }
                val available = BrowserLayout.toolbarChoices.filter { it !in toolbar }
                if (available.isNotEmpty()) {
                    Spacer(Modifier.height(Tokens.Space4.dp))
                    Text("Add a button", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    available.forEach { id ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { saveToolbar(BrowserLayout.toggle(toolbar, id, true)) }
                                .padding(vertical = Tokens.Space4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = false, onCheckedChange = { saveToolbar(BrowserLayout.toggle(toolbar, id, true)) })
                            Text(BrowserLayout.toolbarLabel(id), fontSize = 14.sp)
                        }
                    }
                }

                Spacer(Modifier.height(Tokens.Space20.dp))
                Text("Layout", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text("Address bar", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                    listOf("top" to "Top", "bottom" to "Bottom").forEach { (key, label) ->
                        FilterChip(
                            selected = addressPos == key,
                            onClick = {
                                addressPos = key
                                Prefs.setAddressBarPos(context, key)
                            },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text("Tab bar", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                    listOf("off" to "Off", "top" to "Top", "bottom" to "Bottom").forEach { (key, label) ->
                        FilterChip(
                            selected = tabBar == key,
                            onClick = {
                                tabBar = key
                                controller.setTabBarPos(key)
                            },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Tokens.Row.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Search bar on the start page", modifier = Modifier.weight(1f))
                    Switch(
                        checked = searchVisible,
                        onCheckedChange = {
                            searchVisible = it
                            Prefs.setSearchBarVisible(context, it)
                        }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                    listOf("top" to "Top", "bottom" to "Bottom").forEach { (key, label) ->
                        FilterChip(
                            selected = searchPos == key,
                            onClick = {
                                searchPos = key
                                Prefs.setSearchBarPos(context, key)
                            },
                            label = { Text(label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Tokens.Row.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Search suggestions from history and bookmarks", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(
                        checked = suggestions,
                        onCheckedChange = {
                            suggestions = it
                            Prefs.setSearchSuggestions(context, it)
                        }
                    )
                }

                Spacer(Modifier.height(Tokens.Space20.dp))
                Text("Overflow menu", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space4.dp))
                Text(
                    text = "Hide or reorder the items in the browser menu.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                menuOrder.forEachIndexed { index, id ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BrowserLayout.menuLabel(id),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val next = BrowserLayout.move(menuOrder, id, -1)
                                menuOrder = next
                                Prefs.setBrowserMenuOrder(context, next)
                            },
                            enabled = index > 0
                        ) { Text("Up") }
                        TextButton(
                            onClick = {
                                val next = BrowserLayout.move(menuOrder, id, 1)
                                menuOrder = next
                                Prefs.setBrowserMenuOrder(context, next)
                            },
                            enabled = index < menuOrder.size - 1
                        ) { Text("Down") }
                        Switch(
                            checked = id !in menuHidden,
                            onCheckedChange = { on ->
                                val next = if (on) menuHidden - id else menuHidden + id
                                menuHidden = next
                                Prefs.setBrowserMenuHidden(context, next)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(Tokens.Space20.dp))
                Text("Gestures", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                GestureRow("Swipe from left edge", leftEdge) { sheet = "left" }
                GestureRow("Swipe from right edge", rightEdge) { sheet = "right" }
                GestureRow("Long press bottom toolbar", longPress) { sheet = "long" }
                Text(
                    text = "Edge swipes start in the first 16dp of the left or right edge of the page. The long press action runs from the bottom toolbar background.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(Tokens.Space24.dp))
            }
        }
    }

    if (sheet.isNotEmpty()) {
        val title = when (sheet) {
            "left" -> "Swipe from left edge"
            "right" -> "Swipe from right edge"
            else -> "Long press bottom toolbar"
        }
        val current = when (sheet) {
            "left" -> leftEdge
            "right" -> rightEdge
            else -> longPress
        }
        ModalBottomSheet(onDismissRequest = { sheet = "" }) {
            Column(Modifier.padding(horizontal = Tokens.Space20.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                BrowserLayout.gestureChoices.forEach { action ->
                    val label = BrowserLayout.actionLabels[action] ?: action
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                when (sheet) {
                                    "left" -> {
                                        leftEdge = action
                                        Prefs.setGestureLeftEdge(context, action)
                                    }
                                    "right" -> {
                                        rightEdge = action
                                        Prefs.setGestureRightEdge(context, action)
                                    }
                                    else -> {
                                        longPress = action
                                        Prefs.setGestureLongPress(context, action)
                                    }
                                }
                                sheet = ""
                            }
                            .padding(vertical = Tokens.Space12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = (if (action == current) "• " else "") + label,
                            fontSize = 15.sp
                        )
                    }
                }
                Spacer(Modifier.height(Tokens.Space16.dp))
            }
        }
    }
}

@Composable
private fun GestureRow(label: String, action: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Tokens.Space8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(
            text = BrowserLayout.actionLabels[action] ?: action,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp
        )
    }
}
