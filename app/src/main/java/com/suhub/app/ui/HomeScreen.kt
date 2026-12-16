package com.suhub.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.DownloadService
import com.suhub.app.Engine
import com.suhub.app.EngineState
import com.suhub.app.Files
import com.suhub.app.Format
import com.suhub.app.Mode
import com.suhub.app.Preview
import com.suhub.app.PreviewReader
import com.suhub.app.Queue
import com.suhub.app.Task
import com.suhub.app.Thumbs
import com.suhub.app.Tokens
import com.suhub.app.Urls
import com.suhub.app.browser.SniffStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val app = context.applicationContext
    val clipboard = LocalClipboardManager.current
    var link by rememberSaveable { mutableStateOf("") }
    var mode by remember { mutableStateOf(Mode.VIDEO) }
    var preview by remember { mutableStateOf<Preview?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var justQueued by remember { mutableStateOf(false) }
    val engineState by Engine.state.collectAsState()

    val clean = link.trim()
    val valid = Urls.isUrl(clean)

    LaunchedEffect(clean, engineState) {
        preview = null
        error = null
        loading = false
        justQueued = false
        if (!valid || engineState !is EngineState.Ready) return@LaunchedEffect
        delay(600)
        loading = true
        try {
            val result = withContext(Dispatchers.IO) { PreviewReader.read(app, clean) }
            if (result != null) preview = result else error = "Could not read this link"
        } catch (t: Throwable) {
            error = "Could not read this link"
        } finally {
            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Tokens.Space20.dp)
    ) {
        Spacer(Modifier.height(Tokens.Space20.dp))
        Text(
            text = "SUHUB",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(Tokens.Space16.dp))
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Paste a link") },
            singleLine = true,
            shape = RoundedCornerShape(Tokens.Radius16.dp),
            trailingIcon = {
                if (link.isNotEmpty()) {
                    IconButton(onClick = { link = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                    }
                }
            }
        )
        Spacer(Modifier.height(Tokens.Space12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    val pasted = clipboard.getText()?.text
                    if (!pasted.isNullOrBlank()) {
                        link = Urls.first(pasted) ?: pasted.trim()
                    }
                },
                modifier = Modifier.height(Tokens.Button.dp),
                shape = RoundedCornerShape(Tokens.Radius16.dp)
            ) { Text("Paste") }
            Spacer(Modifier.width(Tokens.Space8.dp))
            FilterChip(
                selected = mode == Mode.VIDEO,
                onClick = { mode = Mode.VIDEO },
                label = { Text("Video") }
            )
            Spacer(Modifier.width(Tokens.Space8.dp))
            FilterChip(
                selected = mode == Mode.AUDIO,
                onClick = { mode = Mode.AUDIO },
                label = { Text("Audio") }
            )
        }
        Spacer(Modifier.height(Tokens.Space16.dp))
        Button(
            onClick = {
                val sniffed = SniffStore.bestFallback(clean)
                val task = Task(
                    id = UUID.randomUUID().toString(),
                    url = clean,
                    mode = mode,
                    formatId = if (mode == Mode.VIDEO) preview?.bestFormatId else null,
                    title = preview?.title ?: "",
                    sizeBytes = if (mode == Mode.VIDEO) (preview?.sizeBytes ?: 0L) else 0L,
                    referer = if (sniffed != null) clean else "",
                    fallbackUrl = sniffed?.url
                )
                Queue.add(task)
                DownloadService.start(app)
                justQueued = true
            },
            enabled = valid,
            modifier = Modifier
                .fillMaxWidth()
                .height(Tokens.Button.dp),
            shape = RoundedCornerShape(Tokens.Radius16.dp)
        ) { Text("Download") }

        if (justQueued) {
            Spacer(Modifier.height(Tokens.Space8.dp))
            Text("Added to downloads", color = MaterialTheme.colorScheme.primary)
        }

        if (loading) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(Tokens.Icon20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(Tokens.Space8.dp))
                Text("Reading link...", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        error?.let { message ->
            Spacer(Modifier.height(Tokens.Space16.dp))
            Text(message, color = MaterialTheme.colorScheme.error)
        }

        preview?.let { p ->
            Spacer(Modifier.height(Tokens.Space16.dp))
            PreviewCard(p)
        }
        Spacer(Modifier.height(Tokens.Space24.dp))
    }
}

@Composable
private fun PreviewCard(preview: Preview) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, preview.thumbUrl, preview.url) {
        value = withContext(Dispatchers.IO) {
            preview.thumbUrl?.let { Thumbs.load(context.applicationContext, it) }
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = preview.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(Tokens.Radius12.dp))
                )
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
            Text(
                text = preview.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Tokens.Space4.dp))
            val bits = ArrayList<String>()
            if (preview.channel.isNotBlank()) bits.add(preview.channel)
            val dur = Format.duration(preview.durationSec)
            if (dur.isNotEmpty()) bits.add(dur)
            if (preview.sizeBytes > 0L) bits.add(Files.human(preview.sizeBytes))
            if (bits.isNotEmpty()) {
                Text(
                    text = bits.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
