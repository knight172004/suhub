package com.suhub.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.DownloadPlanner
import com.suhub.app.Files
import com.suhub.app.Format
import com.suhub.app.Prefs
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.DetectedResource
import com.suhub.app.browser.MediaDetect
import com.suhub.app.browser.MediaDetector
import com.suhub.app.browser.MediaVariant
import com.suhub.app.browser.RequestRecord
import com.suhub.app.browser.ResourceKind
import com.suhub.app.browser.SitePerms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MediaResourcesOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val active = controller.activeTab()
    val siteHost = BrowserUrl.hostOf(active?.url)
    val all by MediaDetector.resources.collectAsState()
    var version by remember { mutableStateOf(0) }
    var kindFilter by remember { mutableStateOf<ResourceKind?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var chosen by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var customName by remember { mutableStateOf("") }
    var engineChoice by remember { mutableStateOf(Prefs.browserEngine(context)) }
    var note by remember { mutableStateOf<String?>(null) }
    var folderLabel by remember { mutableStateOf(Files.downloadFolderLabel(context)) }

    val globalOn = remember(version) { Prefs.browserDetect(context) }
    val siteOn = remember(version, siteHost) {
        siteHost.isBlank() || SitePerms.detect(context, siteHost)
    }
    val siteList = remember(all, siteHost) {
        if (siteHost.isBlank()) all else all.filter { it.siteHost == siteHost }
    }
    val visible = remember(siteList, kindFilter) {
        val filtered = if (kindFilter == null) siteList else siteList.filter { it.kind == kindFilter }
        filtered.groupBy { it.groupKey }.entries
            .sortedByDescending { entry -> entry.value.maxOfOrNull { it.addedAt } ?: 0L }
            .flatMap { entry ->
                entry.value.sortedWith(
                    compareBy<DetectedResource> { it.kind.ordinal }.thenByDescending { it.addedAt }
                )
            }
    }
    val groupSize = remember(visible) { visible.groupingBy { it.groupKey }.eachCount() }
    val visibleIds = visible.filter { MediaDetector.isDownloadable(it) }.map { it.id }.toSet()
    val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selected }

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                val app = context.applicationContext
                val ok = withContext(Dispatchers.IO) { Files.setDownloadTree(app, uri) }
                folderLabel = Files.downloadFolderLabel(app)
                note = if (ok) "Folder set to " + Files.treeLabel(app) else "Could not use that folder"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Detected media",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClose) { Text("Close") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto-detect media", modifier = Modifier.weight(1f), fontSize = 14.sp)
                Switch(
                    checked = globalOn,
                    onCheckedChange = {
                        Prefs.setBrowserDetect(context, it)
                        version += 1
                    }
                )
            }
            if (siteHost.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Detect on " + siteHost, modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(
                        checked = siteOn,
                        onCheckedChange = {
                            SitePerms.setDetect(context, siteHost, it)
                            version += 1
                        }
                    )
                }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
            ) {
                FilterChip(selected = kindFilter == null, onClick = { kindFilter = null }, label = { Text("All") })
                ResourceKind.values().forEach { kind ->
                    FilterChip(
                        selected = kindFilter == kind,
                        onClick = { kindFilter = kind },
                        label = { Text(kind.label) }
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Engine · " + MediaDetector.engineStatus(siteList.size, siteHost),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                listOf("auto" to "Auto", "ytdlp" to "yt-dlp", "suhub" to "Suhub engine").forEach { (id, label) ->
                    FilterChip(
                        selected = engineChoice == id,
                        onClick = {
                            engineChoice = id
                            Prefs.setBrowserEngine(context, id)
                        },
                        label = { Text(label) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    selected = if (allSelected) selected - visibleIds else selected + visibleIds
                }) { Text(if (allSelected) "Clear all" else "Select all") }
                Spacer(Modifier.weight(1f))
                Text(
                    text = visible.size.toString() + " found · " + selected.size + " selected",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                if (visible.isEmpty()) {
                    Text(
                        text = "Nothing detected on this site yet. Play the media or reload the page.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
                var lastGroup = ""
                visible.forEach { res ->
                    if (res.groupKey.isNotBlank() && res.groupKey != lastGroup && (groupSize[res.groupKey] ?: 0) > 1) {
                        Text(
                            text = res.groupKey + " · " + groupSize[res.groupKey] + " related",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = Tokens.Space8.dp)
                        )
                    }
                    lastGroup = res.groupKey
                    val current = res.variants.firstOrNull { it.id == chosen[res.id] } ?: MediaDetector.defaultVariant(res)
                    ResourceRow(
                        res = res,
                        checked = res.id in selected,
                        chosenLabel = current?.label.orEmpty(),
                        onChecked = { checked ->
                            selected = if (checked) selected + res.id else selected - res.id
                        },
                        onCopy = {
                            clipboard.setText(AnnotatedString(res.url))
                            note = "Link copied"
                        },
                        onShare = {
                            try {
                                val send = Intent(Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, res.url)
                                context.startActivity(
                                    Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Throwable) {
                            }
                        },
                        onRetry = {
                            MediaDetector.refreshResource(context.applicationContext, res.id)
                            active?.let { controller.reload(it) }
                            note = "Refreshing the link with the page session"
                        }
                    )
                    if (res.variants.isNotEmpty()) {
                        val currentId = chosen[res.id] ?: current?.id
                        res.variants.forEach { v ->
                            VariantRow(
                                variant = v,
                                selected = v.id == currentId,
                                onSelect = { chosen = chosen + (res.id to v.id) }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Folder · " + folderLabel,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { treePicker.launch(null) },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Folder") }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("File name, or prefix for a batch") },
                singleLine = true,
                shape = RoundedCornerShape(Tokens.Radius16.dp)
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        val ordered = (visible + siteList).distinctBy { it.id }.filter { it.id in selected && MediaDetector.isDownloadable(it) }
                        if (ordered.isEmpty()) {
                            note = "Select at least one item"
                        } else {
                            val outcome = MediaDetector.queueSelected(
                                context.applicationContext,
                                ordered,
                                chosen,
                                customName,
                                engineChoice
                            )
                            note = buildString {
                                append("Added " + outcome.added)
                                if (outcome.skipped > 0) append(", duplicates " + outcome.skipped)
                                if (outcome.refused > 0) append(", refused " + outcome.refused)
                            }
                            selected = emptySet()
                        }
                    },
                    enabled = visible.any { it.id in selected && MediaDetector.isDownloadable(it) },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Download") }
                Spacer(Modifier.width(Tokens.Space8.dp))
                OutlinedButton(
                    onClick = {
                        val all = (visible + siteList).distinctBy { it.id }.filter { MediaDetector.isDownloadable(it) }
                        if (all.isEmpty()) {
                            note = "Nothing to download"
                        } else {
                            val outcome = MediaDetector.queueSelected(
                                context.applicationContext,
                                all,
                                chosen,
                                customName,
                                engineChoice
                            )
                            note = buildString {
                                append("Added " + outcome.added)
                                if (outcome.skipped > 0) append(", duplicates " + outcome.skipped)
                                if (outcome.refused > 0) append(", refused " + outcome.refused)
                            }
                            selected = emptySet()
                        }
                    },
                    enabled = visible.any { MediaDetector.isDownloadable(it) },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Download all") }
                note?.let { text ->
                    Spacer(Modifier.width(Tokens.Space12.dp))
                    Text(
                        text = text,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
        }
    }

}

@Composable
private fun ResourceRow(
    res: DetectedResource,
    checked: Boolean,
    chosenLabel: String,
    onChecked: (Boolean) -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(Tokens.Radius16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Tokens.Space4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Tokens.Space12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked, onCheckedChange = onChecked, enabled = MediaDetector.isDownloadable(res))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = res.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val facts = ArrayList<String>()
                    facts.add(res.kind.label)
                    if (res.engineName.isNotBlank()) facts.add(res.engineName)
                    facts.add(MediaDetect.statusLabel(res.refusal, res.drm))
                    if (res.format.isNotBlank()) facts.add(res.format)
                    if (res.resolution.isNotBlank()) facts.add(res.resolution)
                    if (res.durationSec > 0L) facts.add(Format.duration(res.durationSec))
                    if (res.codec.isNotBlank()) facts.add(res.codec)
                    if (res.bitrateKbps > 0) facts.add(res.bitrateKbps.toString() + " kbps")
                    if (res.sizeBytes > 0L) facts.add(Files.human(res.sizeBytes))
                    if (res.variants.isNotEmpty()) facts.add(res.variants.size.toString() + " streams")
                    Text(
                        text = facts.joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Source: " + res.sourceHost.ifBlank { BrowserUrl.hostOf(res.url) },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            val reason = res.refusal.ifBlank { res.drm }
            if (reason.isNotBlank()) {
                Spacer(Modifier.height(Tokens.Space4.dp))
                Text(reason, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
            val canRefresh = res.refusal == MediaDetect.REFUSE_AUTH ||
                res.refusal == MediaDetect.REFUSE_EXPIRED ||
                res.refusal == MediaDetect.REFUSE_MANIFEST ||
                res.refusal == MediaDetect.REFUSE_NOT_STREAM ||
                res.drm.isNotBlank() ||
                res.format == "HLS" ||
                res.format == "DASH"
            if (canRefresh) {
                TextButton(onClick = onRetry) { Text("Refresh link") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space4.dp)) {
                TextButton(onClick = onCopy) { Text("Copy link") }
                TextButton(onClick = onShare) { Text("Share link") }
            }
        }
    }
}

@Composable
private fun VariantRow(
    variant: MediaVariant,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val available = DownloadPlanner.variantAvailable(variant)
    Surface(
        shape = RoundedCornerShape(Tokens.Radius12.dp),
        color = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Tokens.Space20.dp, top = Tokens.Space4.dp, bottom = Tokens.Space4.dp)
            .clickable(enabled = available, onClick = onSelect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.Space8.dp, vertical = Tokens.Space4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = onSelect,
                enabled = available
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = DownloadPlanner.variantFacts(variant),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = DownloadPlanner.variantStatus(variant),
                    fontSize = 11.sp,
                    color = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun NetworkRequestsOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    val all by MediaDetector.requests.collectAsState()
    var version by remember { mutableStateOf(0) }
    val active = controller.activeTab()
    val currentSite = BrowserUrl.hostOf(active?.url)
    val globalOn = remember(version) { Prefs.browserDetect(context) }
    val sites = remember(all, currentSite) {
        all.groupBy { it.siteHost }.entries.sortedWith(
            compareByDescending<Map.Entry<String, List<RequestRecord>>> { it.key == currentSite }
                .thenByDescending { e -> e.value.maxOfOrNull { it.time } ?: 0L }
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Network requests",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClose) { Text("Close") }
            }
            Text(
                text = "Requests per site, ads and trackers hidden",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Media detection", modifier = Modifier.weight(1f), fontSize = 14.sp)
                Switch(
                    checked = globalOn,
                    onCheckedChange = {
                        Prefs.setBrowserDetect(context, it)
                        version += 1
                    }
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                if (sites.isEmpty()) {
                    Spacer(Modifier.height(Tokens.Space12.dp))
                    Text(
                        text = "No requests recorded yet. Open a site and play something.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
                sites.forEach { (site, records) ->
                    val ads = records.count { it.adTracker }
                    val clean = records.filterNot { it.adTracker }.sortedByDescending { it.time }
                    Spacer(Modifier.height(Tokens.Space12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(site, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = clean.size.toString() + " requests · " + ads + " ads/trackers hidden",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = remember(version, site) { SitePerms.detect(context, site) },
                            onCheckedChange = {
                                SitePerms.setDetect(context, site, it)
                                version += 1
                            }
                        )
                    }
                    clean.take(80).forEach { rec -> RequestLine(rec) }
                    Row {
                        TextButton(onClick = { MediaDetector.clearSite(site) }) { Text("Clear site") }
                    }
                }
                Spacer(Modifier.height(Tokens.Space16.dp))
            }
        }
    }
}

@Composable
private fun RequestLine(rec: RequestRecord) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Tokens.Space4.dp)
    ) {
        Text(
            text = rec.kind + " · " + rec.host,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = rec.url,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
