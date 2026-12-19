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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.suhub.app.Tokens
import com.suhub.app.browser.AdBlocker
import com.suhub.app.browser.AdRules
import com.suhub.app.browser.AdSiteAction
import com.suhub.app.browser.AdSiteKind
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatWhen(time: Long): String {
    if (time <= 0L) return "never"
    return try {
        SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(time))
    } catch (_: Throwable) {
        "earlier"
    }
}

private fun formatClock(time: Long): String {
    if (time <= 0L) return ""
    return try {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(time))
    } catch (_: Throwable) {
        ""
    }
}

/** Suhub Ad Blocker dashboard: lists, rule counts, real blocked counts, custom rules and site controls. */
@Composable
fun AdBlockerDashboard(controller: BrowserController?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stamp by remember { mutableStateOf(0) }
    var snapshot by remember { mutableStateOf<AdBlocker.Snapshot?>(null) }
    var updating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var customRules by remember { mutableStateOf("") }
    var rulesLoaded by remember { mutableStateOf(false) }
    var ruleErrors by remember { mutableStateOf<List<String>>(emptyList()) }
    var ruleNote by remember { mutableStateOf("") }
    var temporary by remember { mutableStateOf(false) }
    val controllerVersion = controller?.dataVersion ?: 0

    LaunchedEffect(stamp, controllerVersion) {
        val app = context.applicationContext
        val snap = withContext(Dispatchers.IO) { AdBlocker.snapshot(app) }
        snapshot = snap
        if (!rulesLoaded) {
            customRules = snap.customRules
            rulesLoaded = true
        }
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
                    text = "Ad blocker",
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
                val snap = snapshot
                if (snap == null) {
                    Text("Loading lists…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                } else {
                    // Protection status
                    Card(
                        shape = RoundedCornerShape(Tokens.Radius16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(Tokens.Space16.dp)) {
                            Text(
                                text = if (snap.protectionOn) "Protection active" else "Protection off",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp
                            )
                            Spacer(Modifier.height(Tokens.Space4.dp))
                            Text(
                                text = "Suhub Ad Blocker · native filter engine",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            InfoLine("Rules loaded", snap.counts.network.toString() + " network · " + snap.counts.cosmetic.toString() + " cosmetic")
                            val b = snap.counts.breakdown
                            InfoLine("Network rules active", b.networkRules.toString())
                            InfoLine("Exceptions active", b.exceptionRules.toString())
                            InfoLine("Generichide active", b.generichideRules.toString())
                            InfoLine("Redirect responses", b.redirectRules.toString())
                            InfoLine("Rules removed by \$badfilter", b.badfilterRemoved.toString())
                            InfoLine("Cosmetic selectors", b.cosmeticSelectors.toString())
                            InfoLine("Procedural selectors mapped", b.cosmeticProcedural.toString())
                            InfoLine("Style rules active", b.cosmeticStyles.toString())
                            InfoLine("Cosmetic rules skipped", b.cosmeticSkipped.toString())
                            InfoLine("Scriptlets active", b.scriptletsActive.toString())
                            InfoLine("Scriptlets skipped", b.scriptletsSkipped.toString())
                            InfoLine("CSP rules skipped", b.cspSkipped.toString())
                            InfoLine("Other options skipped", b.unsupportedSkipped.toString())
                            InfoLine("Requests blocked", snap.stats.total.toString())
                            InfoLine("Last list update", formatWhen(snap.lists.map { it.lastUpdate }.maxOrNull() ?: 0L))
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = {
                                        if (!updating) {
                                            updating = true
                                            message = "Updating lists…"
                                            scope.launch {
                                                val results = withContext(Dispatchers.IO) {
                                                    AdBlocker.updateEnabled(context.applicationContext, true)
                                                }
                                                updating = false
                                                if (results.isEmpty()) {
                                                    message = "No lists to update"
                                                } else {
                                                    val okCount = results.count { it.ok }
                                                    val failed = results.firstOrNull { !it.ok }
                                                    message = "Updated " + okCount + " of " + results.size + " lists" +
                                                        if (failed != null) " · " + failed.name + ": " + (failed.error ?: "failed") else ""
                                                }
                                                stamp += 1
                                            }
                                        }
                                    },
                                    enabled = !updating,
                                    modifier = Modifier.height(Tokens.Button.dp)
                                ) { Text("Update now") }
                                if (updating) {
                                    Spacer(Modifier.padding(horizontal = Tokens.Space8.dp))
                                    SuhubLoading(modifier = Modifier.height(20.dp).padding(horizontal = Tokens.Space8.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = {
                                    AdBlocker.resetStats(context.applicationContext)
                                    stamp += 1
                                }) { Text("Reset stats") }
                            }
                            if (message.isNotBlank()) {
                                Spacer(Modifier.height(Tokens.Space4.dp))
                                Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(Tokens.Space16.dp))
                    Text("Not applied and why", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Card(
                        shape = RoundedCornerShape(Tokens.Radius16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
                            val b = snap.counts.breakdown
                            Text(
                                "Procedural selectors that need page text, XPath or style matching: " + b.cosmeticSkipped + " skipped.",
                                fontSize = 12.sp
                            )
                            Text(
                                "Scriptlets outside the built-in set: " + b.scriptletsSkipped + " skipped as no-op.",
                                fontSize = 12.sp
                            )
                            Text(
                                "\$csp response headers: " + b.cspSkipped + " skipped, Android WebView cannot add response headers to page loads.",
                                fontSize = 12.sp
                            )
                            Text(
                                "Other network options: " + b.unsupportedSkipped + " skipped.",
                                fontSize = 12.sp
                            )
                            Text(
                                "\$badfilter lines that disabled a matching rule: " + b.badfilterRemoved + ".",
                                fontSize = 12.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(Tokens.Space16.dp))

                    // Lists
                    Text("Filter lists", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Card(
                        shape = RoundedCornerShape(Tokens.Radius16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
                            snap.lists.forEach { list ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(list.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        val line = if (list.builtin) {
                                            "Bundled · " + list.ruleCount + " rules"
                                        } else {
                                            list.ruleCount.toString() + " rules · " +
                                                (if (list.lastUpdate <= 0L) "not downloaded yet" else "updated " + formatWhen(list.lastUpdate))
                                        }
                                        Text(line, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                        if (!list.builtin && list.url.isNotBlank()) {
                                            Text(list.url, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                                        }
                                        if (list.error.isNotBlank()) {
                                            Text("Error: " + list.error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                                        }
                                        if (!list.builtin && list.id.startsWith("custom_")) {
                                            TextButton(
                                                onClick = {
                                                    AdBlocker.removeList(context.applicationContext, list.id)
                                                    message = "Removed " + list.name
                                                    stamp += 1
                                                },
                                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                                            ) { Text("Remove list", fontSize = 12.sp) }
                                        }
                                    }
                                    Switch(
                                        checked = list.enabled,
                                        onCheckedChange = { on ->
                                            AdBlocker.setEnabled(context.applicationContext, list.id, on)
                                            stamp += 1
                                        }
                                    )
                                }
                            }
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            OutlinedTextField(
                                value = customUrl,
                                onValueChange = { customUrl = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("Custom list URL") }
                            )
                            Spacer(Modifier.height(Tokens.Space4.dp))
                            OutlinedButton(
                                onClick = {
                                    val url = customUrl.trim()
                                    if (url.isEmpty()) {
                                        message = "Enter a list URL"
                                    } else {
                                        message = "Adding list…"
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                AdBlocker.addCustomList(context.applicationContext, url)
                                            }
                                            message = if (result.ok) {
                                                customUrl = ""
                                                "Added " + result.name + " · " + result.rules + " rules"
                                            } else {
                                                "Could not add the list: " + (result.error ?: "failed")
                                            }
                                            stamp += 1
                                        }
                                    }
                                },
                                modifier = Modifier.height(Tokens.Button.dp)
                            ) { Text("Add list") }
                        }
                    }
                    Spacer(Modifier.height(Tokens.Space16.dp))

                    // Current site controls
                    if (controller != null) {
                        val active = controller.activeTab()
                        val host = BrowserUrl.hostOf(active?.url)
                        if (host.isNotEmpty() && active?.showHome != true) {
                            Text("This site", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            Card(
                                shape = RoundedCornerShape(Tokens.Radius16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
                                    Text(host, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    val key = stamp + controllerVersion
                                    val siteSummary = remember(key, host) {
                                        AdRules.summary(context, host, AdSiteKind.SITE)
                                    }
                                    val tpSummary = remember(key, host) {
                                        AdRules.summary(context, host, AdSiteKind.THIRD_PARTY)
                                    }
                                    val shieldOn = remember(key, host) { AdBlocker.blockingOnFor(context, host) }
                                    Text("Shield: " + if (shieldOn) "On" else "Off", fontSize = 13.sp)
                                    Text("Site: " + siteSummary, fontSize = 13.sp)
                                    Text("Third-party: " + tpSummary, fontSize = 13.sp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Temporary rule (30 min)", modifier = Modifier.weight(1f), fontSize = 14.sp)
                                        Switch(checked = temporary, onCheckedChange = { temporary = it })
                                    }
                                    Row(Modifier.fillMaxWidth()) {
                                        TextButton(onClick = {
                                            controller.setSiteAdRule(host, AdSiteKind.SITE, AdSiteAction.ALLOW, !temporary)
                                            stamp += 1
                                        }) { Text("Allow ads") }
                                        TextButton(onClick = {
                                            controller.setSiteAdRule(host, AdSiteKind.SITE, AdSiteAction.BLOCK, !temporary)
                                            stamp += 1
                                        }) { Text("Block site") }
                                        TextButton(onClick = {
                                            controller.setSiteAdRule(host, AdSiteKind.SITE, AdSiteAction.DEFAULT, !temporary)
                                            stamp += 1
                                        }) { Text("Default") }
                                    }
                                    Row(Modifier.fillMaxWidth()) {
                                        TextButton(onClick = {
                                            controller.setSiteAdRule(host, AdSiteKind.THIRD_PARTY, AdSiteAction.ALLOW, !temporary)
                                            stamp += 1
                                        }) { Text("Allow 3rd-party") }
                                        TextButton(onClick = {
                                            controller.setSiteAdRule(host, AdSiteKind.THIRD_PARTY, AdSiteAction.BLOCK, !temporary)
                                            stamp += 1
                                        }) { Text("Block 3rd-party") }
                                        TextButton(onClick = {
                                            controller.setSiteAdRule(host, AdSiteKind.THIRD_PARTY, AdSiteAction.DEFAULT, !temporary)
                                            stamp += 1
                                        }) { Text("Default") }
                                    }
                                    Row(Modifier.fillMaxWidth()) {
                                        TextButton(onClick = {
                                            active?.let { controller.startElementPicker(it) }
                                            onClose()
                                        }) { Text("Pick element to hide") }
                                        TextButton(onClick = {
                                            controller.resetSiteAdRules(host)
                                            stamp += 1
                                        }) { Text("Reset site") }
                                    }
                                }
                            }
                            Spacer(Modifier.height(Tokens.Space16.dp))
                        }
                    }

                    // Custom rules editor
                    Text("Custom rules", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Card(
                        shape = RoundedCornerShape(Tokens.Radius16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
                            Text(
                                "One rule per line: ||domain^, @@||domain^ exception, ##selector, site.com##selector, /regex/ and options like \$third-party or \$domain=.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            OutlinedTextField(
                                value = customRules,
                                onValueChange = { customRules = it },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 4,
                                label = { Text("Rules") }
                            )
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            Button(
                                onClick = {
                                    val result = AdBlocker.saveCustomRules(context.applicationContext, customRules)
                                    ruleErrors = result.errors
                                    ruleNote = "Saved " + result.saved + " rules" +
                                        if (result.errors.isNotEmpty()) " · " + result.errors.size + " invalid lines skipped" else ""
                                    stamp += 1
                                },
                                modifier = Modifier.height(Tokens.Button.dp)
                            ) { Text("Save rules") }
                            if (ruleNote.isNotBlank()) {
                                Spacer(Modifier.height(Tokens.Space4.dp))
                                Text(ruleNote, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                            ruleErrors.forEach { err ->
                                Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(Tokens.Space16.dp))

                    // Blocked per site
                    if (snap.stats.perSite.isNotEmpty()) {
                        Text("Blocked per site", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Tokens.Space8.dp))
                        Card(
                            shape = RoundedCornerShape(Tokens.Radius16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
                                snap.stats.perSite.entries.sortedByDescending { it.value }.take(12).forEach { entry ->
                                    InfoLine(entry.key.ifBlank { "Other" }, entry.value.toString())
                                }
                            }
                        }
                        Spacer(Modifier.height(Tokens.Space16.dp))
                    }

                    // Recent blocked requests with the matching rule for debugging
                    if (snap.stats.recent.isNotEmpty()) {
                        Text("Recent blocked (rule debug)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Tokens.Space8.dp))
                        Card(
                            shape = RoundedCornerShape(Tokens.Radius16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
                                snap.stats.recent.take(20).forEach { block ->
                                    Column(Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp)) {
                                        Text(
                                            text = formatClock(block.time) + "  " + block.site,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(block.url, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                                        Text("Rule: " + block.rule + " [" + block.list + "]", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 2)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(Tokens.Space16.dp))
                    }
                }
                Spacer(Modifier.height(Tokens.Space16.dp))
            }
        }
    }
}

/** Tools card: live ad blocker summary and the way into the dashboard. */
@Composable
fun AdBlockerCard() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var stamp by remember { mutableStateOf(0) }
    var snapshot by remember { mutableStateOf<AdBlocker.Snapshot?>(null) }

    LaunchedEffect(stamp, open) {
        snapshot = withContext(Dispatchers.IO) { AdBlocker.snapshot(context.applicationContext) }
    }

    SectionCard("Ad blocker") {
        val snap = snapshot
        if (snap == null) {
            Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        } else {
            val b = snap.counts.breakdown
            val activeLists = snap.lists.count { it.enabled }
            InfoLine("Protection", if (snap.protectionOn) "Active" else "Off")
            InfoLine("Active lists", activeLists.toString())
            InfoLine("Lists enabled", activeLists.toString() + " of " + snap.lists.size)
            InfoLine("Network rules", snap.counts.network.toString())
            InfoLine("Cosmetic rules", snap.counts.cosmetic.toString())
            InfoLine("Scriptlets active", b.scriptletsActive.toString())
            InfoLine("Scriptlets skipped", b.scriptletsSkipped.toString())
            InfoLine("Requests blocked", snap.stats.total.toString())
        }
        Spacer(Modifier.height(Tokens.Space8.dp))
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text("Open ad blocker") }
    }

    if (open) {
        Dialog(
            onDismissRequest = {
                open = false
                stamp += 1
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                AdBlockerDashboard(null) {
                    open = false
                    stamp += 1
                }
            }
        }
    }
}
