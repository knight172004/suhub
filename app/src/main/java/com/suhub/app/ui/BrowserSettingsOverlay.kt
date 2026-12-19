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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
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
import com.suhub.app.browser.GuardMode

@Composable
fun BrowserSettingsOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    var custom by remember { mutableStateOf(Prefs.customUserAgent(context)) }
    var desktop by remember { mutableStateOf(Prefs.desktopMode(context)) }
    var noise by remember { mutableStateOf(Prefs.fingerprintNoise(context)) }
    var guardMode by remember { mutableStateOf(Prefs.guardMode(context)) }
    var tabBar by remember { mutableStateOf(Prefs.tabBarPos(context)) }
    var tabMode by remember { mutableStateOf(Prefs.tabViewMode(context)) }
    var imagesBlocked by remember { mutableStateOf(Prefs.imagesBlockedAll(context)) }
    var textZoom by remember { mutableStateOf(Prefs.pageTextZoom(context)) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Browser settings",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onClose) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Redirect & pop-up protection", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                GuardMode.values().forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                guardMode = mode
                                controller.setGuardMode(mode)
                            }
                            .padding(vertical = Tokens.Space4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = guardMode == mode,
                            onClick = {
                                guardMode = mode
                                controller.setGuardMode(mode)
                            }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(mode.label, fontSize = 15.sp)
                            Text(
                                text = mode.detail,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Text(
                    text = "Temporary site rules last 30 minutes. Remember my choice in the dialog saves a permanent rule.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                OutlinedButton(
                    onClick = { controller.resetAllGuardRules() },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Reset all site rules") }
                Spacer(Modifier.height(Tokens.Space20.dp))
                Text("User agent", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(
                    text = "Default: " + controller.defaultUserAgent(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Custom user agent") }
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            custom = ""
                            Prefs.setCustomUserAgent(context, "")
                            controller.onUserAgentChanged()
                        },
                        modifier = Modifier.height(Tokens.Button.dp)
                    ) { Text("Use default") }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            Prefs.setCustomUserAgent(context, custom)
                            controller.onUserAgentChanged()
                        },
                        modifier = Modifier.height(Tokens.Button.dp)
                    ) { Text("Save") }
                }
                Spacer(Modifier.height(Tokens.Space16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Tokens.Row.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Desktop mode", modifier = Modifier.weight(1f))
                    Switch(
                        checked = desktop,
                        onCheckedChange = {
                            desktop = it
                            controller.setDesktopMode(it)
                        }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Tokens.Row.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Fingerprint noise", modifier = Modifier.weight(1f))
                    Switch(
                        checked = noise,
                        onCheckedChange = {
                            noise = it
                            controller.setFingerprintNoise(it)
                        }
                    )
                }
                Text(
                    text = "Desktop mode loads pages with a desktop user agent and viewport. Fingerprint noise adds small canvas and WebGL variation.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(Tokens.Space20.dp))
                Text("Tabs", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text("Tab manager layout", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                    FilterChip(
                        selected = tabMode == "list",
                        onClick = {
                            tabMode = "list"
                            controller.setTabViewMode("list")
                        },
                        label = { Text("List") }
                    )
                    FilterChip(
                        selected = tabMode == "grid",
                        onClick = {
                            tabMode = "grid"
                            controller.setTabViewMode("grid")
                        },
                        label = { Text("Simple") }
                    )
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
                Spacer(Modifier.height(Tokens.Space16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Tokens.Row.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Block images on all sites", modifier = Modifier.weight(1f))
                    Switch(
                        checked = imagesBlocked,
                        onCheckedChange = {
                            imagesBlocked = it
                            controller.toggleImagesBlockedAll()
                        }
                    )
                }
                Spacer(Modifier.height(Tokens.Space20.dp))
                Text("Page", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Text size", modifier = Modifier.weight(1f))
                    Text(textZoom.toString() + "%", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                    value = textZoom.toFloat(),
                    onValueChange = { raw ->
                        val snapped = (Math.round(raw / 5f) * 5).coerceIn(80, 160)
                        textZoom = snapped
                    },
                    onValueChangeFinished = { controller.setPageTextZoom(textZoom) },
                    valueRange = 80f..160f,
                    steps = 15,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Makes text on pages larger or smaller without changing the page layout.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(Tokens.Space20.dp))
            }
        }
    }
}
