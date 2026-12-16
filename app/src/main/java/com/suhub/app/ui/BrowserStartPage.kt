package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Prefs
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserStore
import com.suhub.app.browser.BrowserUrl

@Composable
fun StartPage(controller: BrowserController, version: Int) {
    val context = LocalContext.current
    val engine = Prefs.searchEngine(context)
    var query by remember { mutableStateOf("") }
    val frequent = remember(version) { BrowserStore.frequentSites(context, 6) }
    val bookmarks = remember(version) { BrowserStore.bookmarks(context) }
    val recent = remember(version) { BrowserStore.recent(context, 8) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space20.dp))
            Text("Browser", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(Tokens.Space12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search with " + engine.label) },
                singleLine = true,
                shape = RoundedCornerShape(Tokens.Radius16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    val tab = controller.activeTab()
                    if (tab != null && query.isNotBlank()) {
                        controller.navigateInput(tab, query)
                        query = ""
                    }
                })
            )
            if (frequent.isNotEmpty()) {
                Spacer(Modifier.height(Tokens.Space20.dp))
                Text("Frequent sites", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                frequent.forEach { site ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { controller.openInActive(site.url) }
                            .padding(vertical = Tokens.Space8.dp)
                    ) {
                        Text(site.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = site.host,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (bookmarks.isNotEmpty()) {
                Spacer(Modifier.height(Tokens.Space16.dp))
                Text("Bookmarks", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
                ) {
                    bookmarks.forEach { mark ->
                        FilterChip(
                            selected = false,
                            onClick = { controller.openInActive(mark.url) },
                            label = { Text(mark.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
            if (recent.isNotEmpty()) {
                Spacer(Modifier.height(Tokens.Space16.dp))
                Text("Recent", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                recent.forEach { entry ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { controller.openInActive(entry.url) }
                            .padding(vertical = Tokens.Space8.dp)
                    ) {
                        Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = BrowserUrl.displayUrl(entry.url),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.height(Tokens.Space24.dp))
        }
    }
}
