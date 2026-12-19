package com.suhub.app.ui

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
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.CookieTools

@Composable
fun CookieOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val active = controller.activeTab()
    val hosts = remember(version, controller.dataVersion, active?.url) {
        CookieTools.knownHosts(context, active?.url)
    }
    val rows = remember(version, controller.dataVersion, hosts) {
        hosts.map { host -> host to CookieTools.count(CookieTools.header(host)) }
    }
    val total = rows.sumOf { it.second }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Cookies",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (total > 0) {
                    TextButton(onClick = {
                        controller.clearAllCookies()
                        version += 1
                    }) { Text("Clear all") }
                }
                TextButton(onClick = onClose) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            if (rows.isEmpty()) {
                Text("No sites yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(rows) { (host, count) ->
                        Card(
                            shape = RoundedCornerShape(Tokens.Radius16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(host, maxLines = 1)
                                    Text(
                                        text = if (count == 1) "1 cookie" else "$count cookies",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                }
                                if (count > 0) {
                                    TextButton(onClick = {
                                        controller.deleteCookies(host)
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
