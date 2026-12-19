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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import com.suhub.app.browser.AdRules
import com.suhub.app.browser.AdSiteAction
import com.suhub.app.browser.AdSiteKind
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.CookieTools
import com.suhub.app.browser.GuardKind
import com.suhub.app.browser.GuardRuleAction
import com.suhub.app.browser.GuardRules
import com.suhub.app.browser.SitePerms

@Composable
fun SitePermsOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    var temporary by remember { mutableStateOf(false) }
    val active = controller.activeTab()
    val activeHost = BrowserUrl.hostOf(active?.url)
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
                    text = "Site info",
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
                if (activeHost.isNotEmpty()) {
                    val stamp = controller.dataVersion + version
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
                            Text(activeHost, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                text = "Redirect & pop-up protection",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(Tokens.Space4.dp))
                            val redirectRule = remember(stamp, activeHost) {
                                GuardRules.summary(context, activeHost, GuardKind.REDIRECT)
                            }
                            val popupRule = remember(stamp, activeHost) {
                                GuardRules.summary(context, activeHost, GuardKind.POPUP)
                            }
                            Text("Redirects: " + redirectRule, fontSize = 13.sp)
                            Text("Pop-ups: " + popupRule, fontSize = 13.sp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(Tokens.Row.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Temporary rule (30 min)", modifier = Modifier.weight(1f), fontSize = 14.sp)
                                Switch(checked = temporary, onCheckedChange = { temporary = it })
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    controller.setSiteGuardRule(activeHost, GuardKind.REDIRECT, GuardRuleAction.ALLOW, !temporary)
                                    version += 1
                                }) { Text("Allow redirects") }
                                TextButton(onClick = {
                                    controller.setSiteGuardRule(activeHost, GuardKind.REDIRECT, GuardRuleAction.BLOCK, !temporary)
                                    version += 1
                                }) { Text("Block redirects") }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    controller.setSiteGuardRule(activeHost, GuardKind.POPUP, GuardRuleAction.ALLOW, !temporary)
                                    version += 1
                                }) { Text("Allow pop-ups") }
                                TextButton(onClick = {
                                    controller.setSiteGuardRule(activeHost, GuardKind.POPUP, GuardRuleAction.BLOCK, !temporary)
                                    version += 1
                                }) { Text("Block pop-ups") }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    controller.resetSiteGuardRules(activeHost)
                                    version += 1
                                }) { Text("Reset this site") }
                                TextButton(onClick = {
                                    controller.resetAllGuardRules()
                                    version += 1
                                }) { Text("Reset all rules") }
                            }
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            Text("Ad blocking", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            val siteAd = remember(stamp, activeHost, version) {
                                AdRules.summary(context, activeHost, AdSiteKind.SITE)
                            }
                            val thirdPartyAd = remember(stamp, activeHost, version) {
                                AdRules.summary(context, activeHost, AdSiteKind.THIRD_PARTY)
                            }
                            Text("Site: " + siteAd, fontSize = 13.sp)
                            Text("Third-party: " + thirdPartyAd, fontSize = 13.sp)
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    controller.setSiteAdRule(activeHost, AdSiteKind.SITE, AdSiteAction.ALLOW, !temporary)
                                    version += 1
                                }) { Text("Allow ads") }
                                TextButton(onClick = {
                                    controller.setSiteAdRule(activeHost, AdSiteKind.SITE, AdSiteAction.BLOCK, !temporary)
                                    version += 1
                                }) { Text("Block site") }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    controller.setSiteAdRule(activeHost, AdSiteKind.SITE, AdSiteAction.DEFAULT, !temporary)
                                    version += 1
                                }) { Text("Default site") }
                                TextButton(onClick = {
                                    controller.resetSiteAdRules(activeHost)
                                    version += 1
                                }) { Text("Reset ad rules") }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    controller.setSiteAdRule(activeHost, AdSiteKind.THIRD_PARTY, AdSiteAction.ALLOW, !temporary)
                                    version += 1
                                }) { Text("Allow 3rd-party") }
                                TextButton(onClick = {
                                    controller.setSiteAdRule(activeHost, AdSiteKind.THIRD_PARTY, AdSiteAction.BLOCK, !temporary)
                                    version += 1
                                }) { Text("Block 3rd-party") }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    controller.setSiteAdRule(activeHost, AdSiteKind.THIRD_PARTY, AdSiteAction.DEFAULT, !temporary)
                                    version += 1
                                }) { Text("Default 3rd-party") }
                            }
                        }
                    }
                    Spacer(Modifier.height(Tokens.Space12.dp))
                }
                if (hosts.isEmpty()) {
                    Text("Open a site first", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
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
