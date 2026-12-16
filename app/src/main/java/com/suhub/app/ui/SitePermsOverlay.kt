package com.suhub.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.CookieTools
import com.suhub.app.browser.SitePerms

@Composable
fun SitePermsOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val active = controller.activeTab()
    val hosts = remember(version, controller.dataVersion, active?.url) {
        CookieTools.knownHosts(context, active?.url)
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
                    text = "Site permissions",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClose) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            if (hosts.isEmpty()) {
                Text("Open a site first", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    hosts.forEach { host ->
                        val perm = SitePerms.get(context, host)
                        Card(
                            shape = RoundedCornerShape(Tokens.Radius16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space8.dp)
                            ) {
                                Text(host, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                PermRow("JavaScript", perm.javaScript) { value ->
                                    SitePerms.setJavaScript(context, host, value)
                                    controller.siteSettingsChanged(host)
                                    version += 1
                                }
                                PermRow("Images", perm.images) { value ->
                                    SitePerms.setImages(context, host, value)
                                    controller.siteSettingsChanged(host)
                                    version += 1
                                }
                                PermRow("Media detection", perm.detect) { value ->
                                    SitePerms.setDetect(context, host, value)
                                    version += 1
                                }
                                PermRow("Location", perm.location) { value ->
                                    SitePerms.setLocation(context, host, value)
                                    version += 1
                                }
                                PermRow("Camera & mic", perm.media) { value ->
                                    SitePerms.setMedia(context, host, value)
                                    version += 1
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

@Composable
private fun PermRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Tokens.Row.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
