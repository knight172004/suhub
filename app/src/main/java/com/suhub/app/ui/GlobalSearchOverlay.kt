package com.suhub.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.GlobalSearch
import com.suhub.app.Haptics
import com.suhub.app.Queue
import com.suhub.app.SearchFile
import com.suhub.app.SearchHit
import com.suhub.app.SearchKind
import com.suhub.app.SearchLink
import com.suhub.app.SearchTool
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One search box over downloaded files, bookmarks, history and tools. */
@Composable
fun GlobalSearchOverlay(
    onClose: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onPlayFile: (Task) -> Unit,
    onOpenTool: (String) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val appState by Queue.state.collectAsState()
    val browserState by com.suhub.app.BrowserQueue.state.collectAsState()
    val allTasks = appState.tasks + browserState.tasks
    var query by remember { mutableStateOf("") }
    var bookmarks by remember { mutableStateOf<List<SearchLink>>(emptyList()) }
    var history by remember { mutableStateOf<List<SearchLink>>(emptyList()) }
    val focusRequester = remember { FocusRequester() }

    BackHandler { onClose() }

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {
        }
        val app = context.applicationContext
        val loaded = withContext(Dispatchers.IO) {
            val marks = BrowserStore.bookmarks(app).map { SearchLink(it.url, it.title) }
            val visits = BrowserStore.history(app).map { SearchLink(it.url, it.title) }
            marks to visits
        }
        bookmarks = loaded.first
        history = loaded.second
    }

    val doneTasks = remember(allTasks) { allTasks.filter { it.status == TaskStatus.DONE } }
    val byId = remember(doneTasks) { doneTasks.associateBy { it.id } }
    val files = remember(doneTasks) {
        doneTasks.map { SearchFile(it.id, it.fileName.ifBlank { it.title }, it.title) }
    }
    val tools = remember {
        ToolKind.values().map { SearchTool(it.id, it.title, it.subtitle) }
    }
    val hits = remember(query, files, bookmarks, history) {
        GlobalSearch.search(query, files, bookmarks, history, tools)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                    placeholder = { Text("Search files, bookmarks, history, tools") },
                    singleLine = true,
                    shape = RoundedCornerShape(Tokens.Radius16.dp)
                )
                Spacer(Modifier.width(Tokens.Space8.dp))
                TextButton(onClick = onClose) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            when {
                query.isBlank() -> EmptyState("Search downloads, bookmarks, history and tools")
                hits.isEmpty() -> EmptyState("No matches", actionLabel = "Clear", onAction = { query = "" })
                else -> LazyColumn(modifier = Modifier.weight(1f)) {
                    items(hits, key = { it.kind.name + ":" + it.id }) { hit ->
                        SearchRow(
                            hit = hit,
                            onClick = {
                                Haptics.tap(view)
                                when (hit.kind) {
                                    SearchKind.FILE -> byId[hit.id]?.let(onPlayFile)
                                    SearchKind.BOOKMARK -> if (hit.url.isNotBlank()) onOpenUrl(hit.url)
                                    SearchKind.HISTORY -> if (hit.url.isNotBlank()) onOpenUrl(hit.url)
                                    SearchKind.TOOL -> onOpenTool(hit.id)
                                }
                            }
                        )
                        Spacer(Modifier.height(Tokens.Space8.dp))
                    }
                }
            }
            Spacer(Modifier.height(Tokens.Space16.dp))
        }
    }
}

@Composable
private fun SearchRow(hit: SearchHit, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(Tokens.Radius16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Tokens.Space12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hit.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hit.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(Tokens.Space4.dp))
                    Text(
                        text = hit.subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(Tokens.Space8.dp))
            Text(
                text = hit.kind.label,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp
            )
        }
    }
}
