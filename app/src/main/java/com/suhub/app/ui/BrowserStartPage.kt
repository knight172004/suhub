package com.suhub.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Prefs
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserStore
import com.suhub.app.browser.SearchSuggest

@Composable
fun StartPage(controller: BrowserController, version: Int) {
    val context = LocalContext.current
    val engine = Prefs.searchEngine(context)
    var query by remember { mutableStateOf("") }
    val frequent = remember(version) { BrowserStore.frequentSites(context, 6) }
    val bookmarks = remember(version) { BrowserStore.bookmarks(context) }
    val recent = remember(version) { BrowserStore.recent(context, 8) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(SuhubColors.StartTop, SuhubColors.StartBottom)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space20.dp))
            ScreenHeader(title = "Browser")
            val searchVisible = Prefs.searchBarVisible(context)
            val searchAtTop = Prefs.searchBarPos(context) == "top"
            val searchField: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(Tokens.Radius28.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        tonalElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.Space16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Tokens.Icon20.dp)
                            )
                            Spacer(Modifier.width(Tokens.Space12.dp))
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Search with " + engine.label,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 15.sp,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = {
                                        val tab = controller.activeTab()
                                        if (tab != null && query.isNotBlank()) {
                                            controller.navigateInput(tab, query)
                                            query = ""
                                        }
                                    }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    if (Prefs.searchSuggestions(context) && query.isNotBlank()) {
                        val pool = remember(version, query) {
                            val hist = BrowserStore.history(context).map { SearchSuggest.Item(it.title, it.url) }
                            val marks = BrowserStore.bookmarks(context).map { SearchSuggest.Item(it.title, it.url) }
                            hist + marks
                        }
                        val hits = remember(pool, query) { SearchSuggest.filter(query, pool) }
                        if (hits.isNotEmpty()) {
                            Spacer(Modifier.height(Tokens.Space4.dp))
                            Column(Modifier.fillMaxWidth()) {
                                hits.forEach { hit ->
                                    Text(
                                        text = hit.title,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                controller.openInActive(hit.url)
                                                query = ""
                                            }
                                            .padding(vertical = Tokens.Space8.dp, horizontal = Tokens.Space4.dp)
                                    )
                                }
                                val searchText = SearchSuggest.searchRow(query, engine.label)
                                if (searchText.isNotEmpty()) {
                                    Text(
                                        text = searchText,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val tab = controller.activeTab()
                                                if (tab != null) {
                                                    controller.navigateInput(tab, query)
                                                    query = ""
                                                }
                                            }
                                            .padding(vertical = Tokens.Space8.dp, horizontal = Tokens.Space4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            if (searchVisible && searchAtTop) {
                searchField()
                Spacer(Modifier.height(Tokens.Space8.dp))
            }
            FrequentSitesSection(frequent) { url -> controller.openInActive(url) }
            BookmarksSection(bookmarks) { url -> controller.openInActive(url) }
            RecentSection(recent) { url -> controller.openInActive(url) }
            if (searchVisible && !searchAtTop) {
                Spacer(Modifier.height(Tokens.Space12.dp))
                searchField()
            }
            Spacer(Modifier.height(Tokens.Space24.dp))
        }
    }
}
