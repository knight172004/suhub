package com.suhub.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Prefs
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserStore
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.TabEntry
import com.suhub.app.browser.TabsModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabsOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var viewMode by remember { mutableStateOf(Prefs.tabViewMode(context)) }
    var query by remember { mutableStateOf("") }
    var groupBySite by remember { mutableStateOf(true) }
    var menuId by remember { mutableStateOf<String?>(null) }
    var historyId by remember { mutableStateOf<String?>(null) }

    val tabs = controller.tabs
    val version = controller.dataVersion
    val entries = tabs.map { TabEntry(it.id, it.title, it.url, it.isPrivate) }
    val sections = remember(entries, query, groupBySite) { TabsModel.grouped(entries, query, groupBySite) }
    val flat = remember(entries, query) { TabsModel.search(entries, query) }
    val closed = controller.lastClosed

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tabs", fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                    Text(
                        text = TabsModel.heading(tabs.size) + " · long press a tab for more",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                TextButton(onClick = onClose) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search tabs") },
                shape = RoundedCornerShape(Tokens.Radius16.dp)
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
            ) {
                FilterChip(
                    selected = viewMode == "list",
                    onClick = {
                        viewMode = "list"
                        Prefs.setTabViewMode(context, "list")
                    },
                    label = { Text("List") }
                )
                FilterChip(
                    selected = viewMode == "grid",
                    onClick = {
                        viewMode = "grid"
                        Prefs.setTabViewMode(context, "grid")
                    },
                    label = { Text("Simple") }
                )
                FilterChip(
                    selected = groupBySite,
                    onClick = { groupBySite = !groupBySite },
                    label = { Text("Group by site") }
                )
                OutlinedButton(
                    onClick = { controller.closeAllTabs() },
                    enabled = tabs.isNotEmpty(),
                    modifier = Modifier.height(Tokens.ButtonCompact.dp)
                ) { Text("Close all") }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (flat.isEmpty()) {
                    Text(
                        text = if (query.isBlank()) "No open tabs" else "No tabs match \"" + query + "\"",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                } else if (viewMode == "grid") {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(Tokens.Space8.dp),
                        horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
                    ) {
                        gridItems(flat, key = { it.id }) { entry ->
                            GridTabCard(
                                entry = entry,
                                active = entry.id == controller.activeId,
                                onSelect = {
                                    controller.selectTab(entry.id)
                                    onClose()
                                },
                                onClose = { controller.closeTab(entry.id) },
                                onLong = { menuId = entry.id }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
                    ) {
                        sections.forEach { section ->
                            if (section.label.isNotBlank()) {
                                item(key = "header-" + section.label) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = Tokens.Space4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = section.label,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = section.tabs.size.toString(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                            items(section.tabs, key = { it.id }) { entry ->
                                TabCard(
                                    entry = entry,
                                    active = entry.id == controller.activeId,
                                    onSelect = {
                                        controller.selectTab(entry.id)
                                        onClose()
                                    },
                                    onClose = { controller.closeTab(entry.id) },
                                    onLong = { menuId = entry.id }
                                )
                            }
                        }
                    }
                }
            }
            if (closed != null) {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Surface(
                    shape = RoundedCornerShape(Tokens.Radius16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.Space12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Closed " + closed.tabs.size + " tab" + (if (closed.tabs.size == 1) "" else "s"),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { controller.undoClose() }) { Text("Undo") }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Tokens.Space12.dp),
                horizontalArrangement = Arrangement.spacedBy(Tokens.Space12.dp)
            ) {
                Button(
                    onClick = { if (controller.newTab(false) != null) onClose() },
                    enabled = tabs.size < BrowserStore.MAX_TABS,
                    modifier = Modifier
                        .weight(1f)
                        .height(Tokens.Button.dp),
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                ) { Text("New tab") }
                OutlinedButton(
                    onClick = { if (controller.newTab(true) != null) onClose() },
                    enabled = tabs.size < BrowserStore.MAX_TABS,
                    modifier = Modifier
                        .weight(1f)
                        .height(Tokens.Button.dp),
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                ) { Text("Private") }
            }
        }
    }

    val menuTab = tabs.firstOrNull { it.id == menuId }
    if (menuTab != null) {
        val entry = TabEntry(menuTab.id, menuTab.title, menuTab.url, menuTab.isPrivate)
        AlertDialog(
            onDismissRequest = { menuId = null },
            title = { Text(TabsModel.label(entry), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    TextButton(onClick = {
                        controller.closeTab(menuTab.id)
                        menuId = null
                    }) { Text("Close tab") }
                    TextButton(onClick = {
                        controller.closeOtherTabs(menuTab.id)
                        menuId = null
                    }) { Text("Close other tabs") }
                    TextButton(onClick = {
                        controller.closeAllTabs()
                        menuId = null
                    }) { Text("Close all tabs") }
                    TextButton(onClick = {
                        controller.duplicateTab(menuTab.id)
                        menuId = null
                    }, enabled = menuTab.url != null) { Text("Duplicate tab") }
                    TextButton(onClick = {
                        menuTab.url?.let { clipboard.setText(AnnotatedString(it)) }
                        menuId = null
                    }, enabled = menuTab.url != null) { Text("Copy link") }
                    TextButton(onClick = {
                        historyId = menuTab.id
                        menuId = null
                    }, enabled = menuTab.history.isNotEmpty()) { Text("Tab history") }
                }
            },
            confirmButton = { TextButton(onClick = { menuId = null }) { Text("Cancel") } }
        )
    }

    val historyTab = tabs.firstOrNull { it.id == historyId }
    if (historyTab != null) {
        val items = historyTab.history
        AlertDialog(
            onDismissRequest = { historyId = null },
            title = { Text("Tab history") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (items.isEmpty()) {
                        Text("No history on this tab", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items.forEachIndexed { index, url ->
                        val current = index == historyTab.historyIndex
                        TextButton(onClick = {
                            controller.loadHistoryAt(historyTab, index)
                            historyId = null
                            onClose()
                        }) {
                            Text(
                                text = (if (current) "• " else "") + BrowserUrl.displayUrl(url),
                                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyId = null }) { Text("Close") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabCard(
    entry: TabEntry,
    active: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onLong: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(Tokens.Radius16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onSelect, onLongClick = onLong)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Tokens.Space12.dp, top = Tokens.Space8.dp, bottom = Tokens.Space8.dp, end = Tokens.Space4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (entry.isPrivate) {
                        Text(
                            "Private",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(Tokens.Space8.dp))
                    }
                    Text(
                        text = TabsModel.label(entry),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (entry.url == null) "Start page" else BrowserUrl.displayUrl(entry.url),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close tab")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridTabCard(
    entry: TabEntry,
    active: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onLong: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(Tokens.Radius16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .combinedClickable(onClick = onSelect, onLongClick = onLong)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Tokens.Space8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.isPrivate) {
                    Text("Private", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(Tokens.Space4.dp))
                }
                Text(
                    text = TabsModel.label(entry),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onClose, modifier = Modifier.width(28.dp).height(28.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close tab", modifier = Modifier.width(16.dp).height(16.dp))
                }
            }
            Text(
                text = if (entry.url == null) "Start page" else BrowserUrl.displayUrl(entry.url),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
