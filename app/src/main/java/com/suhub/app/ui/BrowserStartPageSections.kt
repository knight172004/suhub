package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import com.suhub.app.browser.BookmarkEntry
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.FrequentSite
import com.suhub.app.browser.HistoryEntry

@Composable
fun FrequentSitesSection(sites: List<FrequentSite>, onOpen: (String) -> Unit) {
    if (sites.isEmpty()) return
    Column {
        Spacer(Modifier.height(Tokens.Space20.dp))
        Text("Frequent sites", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Tokens.Space8.dp))
        sites.forEach { site ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(site.url) }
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
}

@Composable
fun BookmarksSection(marks: List<BookmarkEntry>, onOpen: (String) -> Unit) {
    if (marks.isEmpty()) return
    Column {
        Spacer(Modifier.height(Tokens.Space16.dp))
        Text("Bookmarks", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Tokens.Space8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
        ) {
            marks.forEach { mark ->
                FilterChip(
                    selected = false,
                    onClick = { onOpen(mark.url) },
                    label = { Text(mark.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }
}

@Composable
fun RecentSection(entries: List<HistoryEntry>, onOpen: (String) -> Unit) {
    if (entries.isEmpty()) return
    Column {
        Spacer(Modifier.height(Tokens.Space16.dp))
        Text("Recent", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Tokens.Space8.dp))
        entries.forEach { entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(entry.url) }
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
}
