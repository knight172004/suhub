package com.suhub.app.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.suhub.app.AnalyzeResult
import com.suhub.app.AppLock
import com.suhub.app.ArchiveExtractor
import com.suhub.app.DownloadService
import com.suhub.app.Duplicates
import com.suhub.app.FileOps
import com.suhub.app.Files
import com.suhub.app.Format
import com.suhub.app.Hashing
import com.suhub.app.LinkAnalyzer
import com.suhub.app.LinkImport
import com.suhub.app.LockPin
import com.suhub.app.MediaInspect
import com.suhub.app.MediaInfo
import com.suhub.app.Mode
import com.suhub.app.Prefs
import com.suhub.app.Queue
import com.suhub.app.Queues
import com.suhub.app.StorageAnalyzer
import com.suhub.app.Task
import com.suhub.app.Tokens
import com.suhub.app.Urls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class ToolKind(val id: String, val title: String, val subtitle: String) {
    LINK("link", "Link analyzer", "Paste a link, see the engine answer and HTTP headers"),
    META("meta", "Video metadata inspector", "Container, streams, codecs and bitrates of a file"),
    HASH("hash", "File hash generator", "MD5 and SHA-256 with progress"),
    ZIP("zip", "Archive extractor", "Unzip into a chosen folder, safely"),
    IMPORT("import", "Batch URL importer", "Add links from a text file or pasted list"),
    STORAGE("storage", "Storage analyzer", "Folder sizes and the largest files"),
    FILES("files", "Private file manager", "Move, rename and delete, plus the hidden folder"),
    QR("qr", "QR code scanner", "Scan a QR link into the queue or browser"),
    LOCK("lock", "App lock", "PIN or fingerprint on start and after a timeout");

    companion object {
        fun byId(id: String?): ToolKind? = values().firstOrNull { it.id == id }
    }
}

@Composable
fun ToolsCentreCard(onOpenBrowser: (String) -> Unit) {
    var open by remember { mutableStateOf<ToolKind?>(null) }
    val pending by ToolsHandoff.pending.collectAsState()
    LaunchedEffect(pending) {
        val wanted = ToolKind.byId(pending)
        if (wanted != null) {
            open = wanted
            ToolsHandoff.clear()
        }
    }
    SectionCard("Tools centre") {
        ToolKind.values().forEach { kind ->
            ToolRow(kind.title, kind.subtitle) { open = kind }
        }
    }
    open?.let { kind ->
        ToolHost(kind = kind, onClose = { open = null }, onOpenBrowser = onOpenBrowser)
    }
}

@Composable
private fun ToolRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Tokens.Space8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}

private fun titleFor(kind: ToolKind): String = kind.title

@Composable
private fun ToolHost(kind: ToolKind, onClose: () -> Unit, onOpenBrowser: (String) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(Tokens.Space20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = titleFor(kind),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Spacer(Modifier.height(Tokens.Space12.dp))
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when (kind) {
                        ToolKind.LINK -> LinkAnalyzerPanel()
                        ToolKind.META -> MetadataPanel()
                        ToolKind.HASH -> HashPanel()
                        ToolKind.ZIP -> ZipPanel()
                        ToolKind.IMPORT -> ImportPanel()
                        ToolKind.STORAGE -> StoragePanel()
                        ToolKind.FILES -> PrivateFilesPanel()
                        ToolKind.QR -> QrPanel(onOpenBrowser = onOpenBrowser, onClose = onClose)
                        ToolKind.LOCK -> LockPanel()
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkAnalyzerPanel() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AnalyzeResult?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Paste a link") },
            singleLine = true,
            shape = RoundedCornerShape(Tokens.Radius16.dp)
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
            OutlinedButton(
                onClick = {
                    val pasted = clipboard.getText()?.text
                    if (!pasted.isNullOrBlank()) link = Urls.first(pasted) ?: pasted.trim()
                },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Paste") }
            Button(
                onClick = {
                    val clean = Urls.first(link) ?: link.trim()
                    if (!Urls.isUrl(clean)) {
                        result = AnalyzeResult(clean, null, null, "", "That is not a link")
                        return@Button
                    }
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            LinkAnalyzer.analyze(context.applicationContext, clean)
                        }
                        result = r
                        busy = false
                    }
                },
                enabled = !busy && link.isNotBlank(),
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text(if (busy) "Reading..." else "Analyze") }
        }
        Spacer(Modifier.height(Tokens.Space12.dp))
        result?.let { r ->
            InfoLine("Title", r.facts?.title?.ifBlank { "-" } ?: "-")
            InfoLine("Uploader", r.facts?.uploader?.ifBlank { "-" } ?: "-")
            InfoLine(
                "Duration",
                if (r.facts != null && r.facts.durationSec > 0) Format.duration(r.facts.durationSec) else "-"
            )
            InfoLine("Formats", r.facts?.formatsCount?.toString() ?: "-")
            InfoLine(
                "Best formats",
                r.facts?.bestFormats?.joinToString(" | ")?.ifBlank { "-" } ?: "-"
            )
            InfoLine(
                "Subtitles",
                r.facts?.subtitleLangs?.joinToString(", ")?.ifBlank { "None" } ?: "-"
            )
            InfoLine("Playlist entries", r.facts?.playlistCount?.toString() ?: "-")
            r.head?.let { h ->
                Spacer(Modifier.height(Tokens.Space12.dp))
                Text("HTTP HEAD", style = MaterialTheme.typography.titleSmall)
                InfoLine("Status", h.status.toString())
                InfoLine("Content type", h.contentType.ifBlank { "-" })
                InfoLine("Size", if (h.contentLength > 0) Files.human(h.contentLength) else "Unknown")
                InfoLine("Supports range", if (h.acceptsRanges) "Yes" else "No")
            }
            r.note?.let {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            if (r.raw.isNotBlank()) {
                Spacer(Modifier.height(Tokens.Space12.dp))
                Text("Engine answer", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(Tokens.Space4.dp))
                SelectionContainer {
                    Text(r.raw, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun MetadataPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<MediaInfo?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            note = null
            info = null
            fileName = Files.queryDisplayName(context, uri) ?: uri.toString()
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    MediaInspect.inspect(context.applicationContext, uri.toString())
                }
                info = loaded
                if (loaded == null) note = "Could not read this file"
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Button(
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = !busy,
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text(if (busy) "Reading..." else "Pick file") }
        if (fileName.isNotBlank()) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(Tokens.Space12.dp))
        info?.let { m ->
            InfoLine("Container", m.container.ifBlank { "-" })
            InfoLine("Duration", if (m.durationMs > 0) Format.duration(m.durationMs / 1000L) else "-")
            InfoLine("Resolution", if (m.width > 0 && m.height > 0) m.width.toString() + "x" + m.height else "-")
            InfoLine("Frame rate", if (m.fps > 0f) String.format("%.2f fps", m.fps) else "-")
            InfoLine("Bitrate", if (m.bitrate > 0) (m.bitrate / 1000).toString() + " kbps" else "-")
            InfoLine("Video codec", m.videoCodec.ifBlank { "-" })
            InfoLine("Audio codec", m.audioCodec.ifBlank { "-" })
            InfoLine("Audio tracks", m.audioTracks.toString())
            InfoLine("Subtitle tracks", if (m.subtitleTracks > 0) {
                m.subtitleTracks.toString() +
                    (if (m.subtitleLangs.isNotEmpty()) " (" + m.subtitleLangs.joinToString(", ") + ")" else "")
            } else "0")
            InfoLine("Size", if (m.sizeBytes > 0) Files.human(m.sizeBytes) else "-")
            if (m.tracks.isNotEmpty()) {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text("Tracks", style = MaterialTheme.typography.titleSmall)
                m.tracks.forEach { line ->
                    Text(line, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun HashPanel() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var result by remember { mutableStateOf<Hashing.Both?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            progress = 0f
            result = null
            note = null
            fileName = Files.queryDisplayName(context, uri) ?: uri.toString()
            val main = Handler(Looper.getMainLooper())
            scope.launch {
                val computed = withContext(Dispatchers.IO) {
                    try {
                        val total = try {
                            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                        } catch (_: Throwable) {
                            -1L
                        }
                        val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
                        input.use {
                            Hashing.both(it, if (total > 0) total else -1L) { p ->
                                main.post { progress = p }
                            }
                        }
                    } catch (_: Throwable) {
                        null
                    }
                }
                result = computed
                if (computed == null) note = "Could not read this file"
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Button(
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = !busy,
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text(if (busy) "Hashing..." else "Pick file") }
        if (fileName.isNotBlank()) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (busy) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text("Progress ${(progress * 100).toInt()}%", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        result?.let { both ->
            Spacer(Modifier.height(Tokens.Space12.dp))
            Text("MD5", style = MaterialTheme.typography.titleSmall)
            SelectionContainer { Text(both.md5, fontSize = 13.sp) }
            TextButton(onClick = { clipboard.setText(AnnotatedString(both.md5)) }) { Text("Copy MD5") }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text("SHA-256", style = MaterialTheme.typography.titleSmall)
            SelectionContainer { Text(both.sha256, fontSize = 13.sp) }
            TextButton(onClick = { clipboard.setText(AnnotatedString(both.sha256)) }) { Text("Copy SHA-256") }
        }
    }
}

@Composable
private fun ZipPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zipUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var zipName by remember { mutableStateOf("") }
    var treeUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var treeName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0L) }
    var note by remember { mutableStateOf<String?>(null) }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            zipUri = uri
            zipName = Files.queryDisplayName(context, uri) ?: uri.toString()
            note = null
        }
    }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            treeUri = uri
            treeName = Files.treeLabel(context).ifBlank { "Chosen folder" }
            note = null
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
            OutlinedButton(
                onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                enabled = !busy,
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Pick zip") }
            OutlinedButton(
                onClick = { treePicker.launch(null) },
                enabled = !busy,
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Pick folder") }
        }
        Spacer(Modifier.height(Tokens.Space8.dp))
        InfoLine("Archive", zipName.ifBlank { "-" })
        InfoLine("Into", treeName.ifBlank { "-" })
        Spacer(Modifier.height(Tokens.Space8.dp))
        Button(
            onClick = {
                val zip = zipUri ?: return@Button
                val tree = treeUri ?: return@Button
                busy = true
                progress = 0L
                note = null
                val main = Handler(Looper.getMainLooper())
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try {
                            context.contentResolver.takePersistableUriPermission(
                                tree,
                                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        } catch (_: Throwable) {
                        }
                        ArchiveExtractor.extract(context.applicationContext, zip, tree) { bytes ->
                            main.post { progress = bytes }
                        }
                    }
                    note = when {
                        result.error != null -> result.error
                        else -> "Extracted " + result.files + " files · " + Files.human(result.bytes) +
                            (if (result.skipped > 0) " · skipped " + result.skipped else "")
                    }
                    busy = false
                }
            },
            enabled = !busy && zipUri != null && treeUri != null,
            modifier = Modifier.height(Tokens.Button.dp)
        ) { Text(if (busy) "Extracting..." else "Extract") }
        if (busy) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text("Written " + Files.human(progress), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ImportPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    } catch (_: Throwable) {
                        ""
                    }
                }
                val links = LinkImport.parse(raw)
                note = addLinks(context, links)
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Paste links, one per line") },
            shape = RoundedCornerShape(Tokens.Radius16.dp)
        )
        Spacer(Modifier.height(Tokens.Space8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        val links = withContext(Dispatchers.Default) { LinkImport.parse(text) }
                        note = addLinks(context, links)
                    }
                },
                enabled = text.isNotBlank(),
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Add links") }
            OutlinedButton(
                onClick = { picker.launch(arrayOf("text/plain", "text/*")) },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Pick file") }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

private fun addLinks(context: Context, links: List<String>): String {
    if (links.isEmpty()) return "No links found"
    val now = System.currentTimeMillis()
    val tasks = links.map { url ->
        Task(
            id = UUID.randomUUID().toString(),
            url = url,
            mode = Mode.VIDEO,
            createdAt = now
        )
    }
    val fresh = Duplicates.filterNew(Queues.tasks(), tasks)
    if (fresh.isEmpty()) return "Already in downloads"
    Queue.addAll(fresh)
    DownloadService.start(context)
    val skipped = tasks.size - fresh.size
    return if (skipped > 0) "Added ${fresh.size}, skipped $skipped" else "Added " + fresh.size + " links"
}

@Composable
private fun StoragePanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<StorageAnalyzer.Report?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refresh) {
        busy = true
        val loaded = withContext(Dispatchers.IO) { StorageAnalyzer.scan(context.applicationContext) }
        report = loaded
        busy = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { refresh += 1 },
                enabled = !busy,
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text(if (busy) "Scanning..." else "Rescan") }
            Spacer(Modifier.width(Tokens.Space12.dp))
            report?.let {
                Text("App storage " + Files.human(it.totalBytes), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        report?.let { r ->
            Spacer(Modifier.height(Tokens.Space12.dp))
            Text("Folders", style = MaterialTheme.typography.titleSmall)
            r.folders.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = (row.depth * Tokens.Space16).dp, top = Tokens.Space4.dp, bottom = Tokens.Space4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = (if (row.isDir) row.name else row.name) + if (row.isDir) "/" else "",
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(Files.human(row.sizeBytes), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            Text("Largest files", style = MaterialTheme.typography.titleSmall)
            if (r.files.isEmpty()) {
                Text("No files found", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            r.files.forEach { f ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            Files.human(f.sizeBytes) + " · " + f.location,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                StorageAnalyzer.deleteFile(context.applicationContext, f)
                            }
                            note = if (ok) "Deleted " + f.name else "Could not delete " + f.name
                            refresh += 1
                        }
                    }) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
private fun PrivateFilesPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<FileOps.FileRef>>(emptyList()) }
    var privates by remember { mutableStateOf<List<FileOps.FileRef>>(emptyList()) }
    var refresh by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<FileOps.FileRef?>(null) }
    var moveTarget by remember { mutableStateOf<FileOps.FileRef?>(null) }
    var moveError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refresh) {
        busy = true
        val loaded = withContext(Dispatchers.IO) {
            val normal = FileOps.scan(context.applicationContext)
            val hidden = FileOps.scanPrivateFolder(context.applicationContext)
            normal to hidden
        }
        files = loaded.first
        privates = loaded.second
        busy = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { refresh += 1 },
                enabled = !busy,
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text(if (busy) "Reading..." else "Rescan") }
            Spacer(Modifier.width(Tokens.Space12.dp))
            Text(
                "Private folder keeps .nomedia so the gallery skips it",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        Spacer(Modifier.height(Tokens.Space12.dp))
        Text("Downloads", style = MaterialTheme.typography.titleSmall)
        if (files.isEmpty()) {
            Text("No files in the download folder", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        files.take(150).forEach { file ->
            FileActionRow(
                file = file,
                onRename = { renameTarget = file },
                onMove = {
                    moveError = null
                    moveTarget = file
                },
                onDelete = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { FileOps.delete(context.applicationContext, file.uri) }
                        if (ok) {
                            Queues.all().forEach { q ->
                                q.snapshot().tasks.filter { it.fileUri == file.uri }.forEach { q.remove(it.id) }
                            }
                            note = "Deleted " + file.name
                            refresh += 1
                        } else {
                            note = "Could not delete " + file.name
                        }
                    }
                },
                onPrivate = {
                    scope.launch {
                        val moved = withContext(Dispatchers.IO) {
                            FileOps.moveToPrivate(context.applicationContext, file)
                        }
                        if (moved != null) {
                            Queues.tasks().filter { it.fileUri == file.uri }.forEach { t ->
                                Queues.of(t.lane).update(t.id) {
                                    it.copy(fileUri = moved.uri, fileName = moved.name, sizeBytes = moved.sizeBytes)
                                }
                            }
                            note = "Moved to private folder"
                            refresh += 1
                        } else {
                            note = "Could not move this file"
                        }
                    }
                },
                privateButton = true
            )
        }
        Spacer(Modifier.height(Tokens.Space12.dp))
        Text("Private folder", style = MaterialTheme.typography.titleSmall)
        if (privates.isEmpty()) {
            Text("Private folder is empty", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        privates.forEach { file ->
            FileActionRow(
                file = file,
                onRename = { renameTarget = file },
                onMove = null,
                onDelete = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { FileOps.delete(context.applicationContext, file.uri) }
                        if (ok) {
                            Queues.all().forEach { q ->
                                q.snapshot().tasks.filter { it.fileUri == file.uri }.forEach { q.remove(it.id) }
                            }
                            note = "Deleted " + file.name
                            refresh += 1
                        } else {
                            note = "Could not delete " + file.name
                        }
                    }
                },
                onPrivate = null,
                privateButton = false
            )
        }
    }
    renameTarget?.let { target ->
        RenameFileDialog(
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                val updated = FileOps.rename(context, target, newName)
                if (updated != null) {
                    Queues.tasks().filter { it.fileUri == target.uri }.forEach { t ->
                        Queues.of(t.lane).update(t.id) { it.copy(fileUri = updated.uri, fileName = updated.name) }
                    }
                    renameTarget = null
                    note = "Renamed to " + updated.name
                    refresh += 1
                    true
                } else {
                    false
                }
            }
        )
    }
    moveTarget?.let { target ->
        MoveFileDialog(
            fileName = target.name,
            error = moveError,
            onDismiss = {
                moveTarget = null
                moveError = null
            },
            onPick = { dest ->
                when (val result = FileOps.move(context, target, dest)) {
                    is FileOps.MoveResult.Moved -> {
                        Queues.tasks().filter { it.fileUri == target.uri }.forEach { t ->
                            Queues.of(t.lane).update(t.id) {
                                it.copy(fileUri = result.ref.uri, fileName = result.ref.name, sizeBytes = result.ref.sizeBytes)
                            }
                        }
                        moveTarget = null
                        moveError = null
                        note = "Moved to " + dest.title
                        refresh += 1
                    }
                    FileOps.MoveResult.SameFolder -> moveError = "Already in that folder"
                    FileOps.MoveResult.Failed -> moveError = "Could not move this file"
                }
            }
        )
    }
}

@Composable
private fun FileActionRow(
    file: FileOps.FileRef,
    onRename: () -> Unit,
    onMove: (() -> Unit)?,
    onDelete: () -> Unit,
    onPrivate: (() -> Unit)?,
    privateButton: Boolean
) {
    Column(Modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp)) {
        Text(file.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            Files.human(file.sizeBytes) + " · " + file.location,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space4.dp)) {
            TextButton(onClick = onRename) { Text("Rename") }
            if (onMove != null) TextButton(onClick = onMove) { Text("Move") }
            if (privateButton && onPrivate != null) TextButton(onClick = onPrivate) { Text("Private") }
            TextButton(onClick = onDelete) { Text("Delete") }
        }
    }
}

@Composable
private fun QrPanel(onOpenBrowser: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanned by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val value = scanned
    if (value == null) {
        QrScanPanel(onScanned = { result ->
            scanned = result.trim()
            note = null
        })
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("Scanned", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Tokens.Space8.dp))
            SelectionContainer { Text(value, fontSize = 14.sp) }
            Spacer(Modifier.height(Tokens.Space12.dp))
            if (Urls.isUrl(value)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                val link = Urls.first(value) ?: value
                                val now = System.currentTimeMillis()
                                val task = Task(
                                    id = UUID.randomUUID().toString(),
                                    url = link,
                                    mode = Mode.VIDEO,
                                    createdAt = now
                                )
                                val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
                                if (dupe != null) {
                                    note = Duplicates.message(dupe)
                                } else {
                                    Queue.add(task)
                                    DownloadService.start(context)
                                    note = "Added to downloads"
                                }
                            }
                        },
                        modifier = Modifier.height(Tokens.Button.dp)
                    ) { Text("Download") }
                    OutlinedButton(
                        onClick = {
                            val link = Urls.first(value) ?: value
                            onOpenBrowser(link)
                            onClose()
                        },
                        modifier = Modifier.height(Tokens.Button.dp)
                    ) { Text("Open") }
                }
            } else {
                Text("Not a link", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            note?.let {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            OutlinedButton(
                onClick = {
                    scanned = null
                    note = null
                },
                modifier = Modifier.height(Tokens.Button.dp)
            ) { Text("Scan again") }
        }
    }
}

@Composable
private fun LockPanel() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AppLock.isEnabled(context)) }
    var timeout by remember { mutableStateOf(Prefs.appLockTimeoutSec(context)) }
    var biometric by remember { mutableStateOf(Prefs.appLockBiometric(context)) }
    var note by remember { mutableStateOf<String?>(null) }
    var showSetPin by remember { mutableStateOf(false) }
    var showDisable by remember { mutableStateOf(false) }
    var showChange by remember { mutableStateOf(false) }
    val hasBiometric = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && (
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ||
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_FACE) ||
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_IRIS)
            )
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)) {
            Text("App lock", modifier = Modifier.weight(1f))
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    if (checked) {
                        showSetPin = true
                    } else {
                        showDisable = true
                    }
                }
            )
        }
        Text(
            text = "Locks Suhub on start and when you come back after the timeout. Off by default.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        if (enabled) {
            Spacer(Modifier.height(Tokens.Space12.dp))
            Text("Lock after", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                TimeoutChip("Immediately", 0, timeout) { timeout = it; Prefs.setAppLockTimeoutSec(context, it) }
                TimeoutChip("1 min", 60, timeout) { timeout = it; Prefs.setAppLockTimeoutSec(context, it) }
                TimeoutChip("5 min", 300, timeout) { timeout = it; Prefs.setAppLockTimeoutSec(context, it) }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(Tokens.Row.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Fingerprint unlock")
                    if (!hasBiometric) {
                        Text("Not available on this device", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(
                    checked = biometric && hasBiometric,
                    enabled = hasBiometric,
                    onCheckedChange = {
                        biometric = it
                        Prefs.setAppLockBiometric(context, it)
                    }
                )
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)) {
                OutlinedButton(
                    onClick = { showChange = true },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Change PIN") }
                OutlinedButton(
                    onClick = { AppLock.lockNow() },
                    modifier = Modifier.height(Tokens.Button.dp)
                ) { Text("Lock now") }
            }
        }
        note?.let {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
    if (showSetPin) {
        PinSetDialog(
            title = "Set PIN",
            onDismiss = { showSetPin = false },
            onDone = { pin ->
                if (AppLock.setPin(context, pin)) {
                    enabled = true
                    showSetPin = false
                    note = "App lock on"
                    true
                } else {
                    false
                }
            }
        )
    }
    if (showDisable) {
        PinAskDialog(
            title = "Turn off app lock",
            confirm = "Turn off",
            onDismiss = { showDisable = false },
            onConfirm = { pin ->
                if (AppLock.disable(context, pin)) {
                    enabled = false
                    biometric = false
                    showDisable = false
                    note = "App lock off"
                    true
                } else {
                    false
                }
            }
        )
    }
    if (showChange) {
        PinChangeDialog(
            onDismiss = { showChange = false },
            onDone = { current, next ->
                if (AppLock.changePin(context, current, next)) {
                    showChange = false
                    note = "PIN changed"
                    true
                } else {
                    false
                }
            }
        )
    }
}

@Composable
private fun TimeoutChip(label: String, seconds: Int, current: Int, onPick: (Int) -> Unit) {
    if (current == seconds) {
        Button(onClick = { onPick(seconds) }, modifier = Modifier.height(Tokens.Button.dp)) { Text(label) }
    } else {
        OutlinedButton(onClick = { onPick(seconds) }, modifier = Modifier.height(Tokens.Button.dp)) { Text(label) }
    }
}

@Composable
private fun PinField(value: String, onValue: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onValue(raw.filter { it.isDigit() }.take(LockPin.MAX_LENGTH)) },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        shape = RoundedCornerShape(Tokens.Radius16.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun PinSetDialog(title: String, onDismiss: () -> Unit, onDone: (String) -> Boolean) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("4 to 8 digits", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Tokens.Space8.dp))
                PinField(first, { first = it; error = null }, "PIN")
                Spacer(Modifier.height(Tokens.Space8.dp))
                PinField(second, { second = it; error = null }, "Confirm PIN")
                error?.let {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !LockPin.validPin(first) -> error = "PIN needs 4 to 8 digits"
                    first != second -> error = "PINs do not match"
                    else -> if (!onDone(first)) error = "Could not save PIN"
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PinAskDialog(title: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                PinField(pin, { pin = it; error = null }, "Current PIN")
                error?.let {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (pin.isEmpty() || !onConfirm(pin)) error = "Wrong PIN"
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PinChangeDialog(onDismiss: () -> Unit, onDone: (String, String) -> Boolean) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change PIN") },
        text = {
            Column {
                PinField(current, { current = it; error = null }, "Current PIN")
                Spacer(Modifier.height(Tokens.Space8.dp))
                PinField(next, { next = it; error = null }, "New PIN")
                Spacer(Modifier.height(Tokens.Space8.dp))
                PinField(confirm, { confirm = it; error = null }, "Confirm PIN")
                error?.let {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !LockPin.validPin(next) -> error = "PIN needs 4 to 8 digits"
                    next != confirm -> error = "PINs do not match"
                    current.isEmpty() || !onDone(current, next) -> error = "Wrong PIN"
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
