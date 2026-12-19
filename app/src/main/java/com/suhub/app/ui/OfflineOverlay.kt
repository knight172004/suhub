package com.suhub.app.ui

import android.graphics.Color
import android.webkit.WebView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.OfflinePage
import com.suhub.app.browser.OfflineStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OfflineOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val pages = remember(version, controller.dataVersion) { OfflineStore.list(context) }
    var openPage by remember { mutableStateOf<OfflinePage?>(null) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val viewer = openPage
        if (viewer != null) {
            OfflineViewer(viewer, onBack = { openPage = null })
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Tokens.Space20.dp)
            ) {
                Spacer(Modifier.height(Tokens.Space16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Saved pages",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Spacer(Modifier.height(Tokens.Space12.dp))
                if (pages.isEmpty()) {
                    EmptyState("No pages saved yet", actionLabel = "Close", onAction = onClose)
                } else {
                    LazyColumn(Modifier.weight(1f)) {
                        items(pages) { page ->
                            Card(
                                shape = RoundedCornerShape(Tokens.Radius16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(Tokens.Space12.dp)
                                ) {
                                    Text(page.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(Tokens.Space4.dp))
                                    Text(
                                        text = BrowserUrl.displayUrl(page.url),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(Tokens.Space4.dp))
                                    val date = remember(page.id) {
                                        SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(page.time))
                                    }
                                    Text(
                                        text = date + " · " + (page.size / 1024) + " KB",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.height(Tokens.Space4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { openPage = page }) { Text("Open") }
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = {
                                            OfflineStore.delete(context, page.id)
                                            version += 1
                                        }) { Text("Delete") }
                                    }
                                }
                            }
                            Spacer(Modifier.height(Tokens.Space8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineViewer(page: OfflinePage, onBack: () -> Unit) {
    val context = LocalContext.current
    val html = remember(page.id) { OfflineStore.html(context, page.id) ?: "" }
    val web = remember(page.id) {
        WebView(context).apply {
            settings.javaScriptEnabled = false
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            setBackgroundColor(Color.TRANSPARENT)
        }
    }
    LaunchedEffect(page.id) {
        if (html.isNotBlank()) {
            web.loadDataWithBaseURL(page.url, html, "text/html", "utf-8", null)
        }
    }
    DisposableEffect(web) {
        onDispose {
            try {
                web.stopLoading()
                web.destroy()
            } catch (_: Throwable) {
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(Tokens.Row.dp)
                .padding(horizontal = Tokens.Space12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Text(
                text = page.title,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (html.isBlank()) {
            Text("This page could not be read", modifier = Modifier.padding(Tokens.Space20.dp))
        } else {
            AndroidView(
                factory = { web },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}
