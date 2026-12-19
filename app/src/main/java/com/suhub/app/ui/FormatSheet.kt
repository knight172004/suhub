package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Files
import com.suhub.app.FormatOption
import com.suhub.app.MediaFormats
import com.suhub.app.Mode
import com.suhub.app.Prefs
import com.suhub.app.Preview
import com.suhub.app.Tokens

val AUDIO_CONTAINERS = listOf("m4a", "mp3", "opus", "flac")

@Composable
fun FormatSheet(
    preview: Preview,
    mode: Mode,
    selected: FormatOption?,
    audioContainer: String,
    subtitleLangs: Set<String>,
    onPickFormat: (FormatOption, Mode) -> Unit,
    onAudioContainer: (String) -> Unit,
    onSubtitleLangs: (Set<String>) -> Unit,
    formatError: String? = null,
    formatsLoading: Boolean = false,
    onRetry: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val videos = MediaFormats.video(preview.formats)
    val audios = MediaFormats.audio(preview.formats)
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Formats", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onClose) { Text("Done") }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Spacer(Modifier.height(Tokens.Space8.dp))
                Text("Video", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                if (formatsLoading) {
                    Text("Loading formats…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (videos.isEmpty() && !formatError.isNullOrBlank()) {
                    Text("Could not load the formats", color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(Tokens.Space4.dp))
                    Text(formatError ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    if (onRetry != null) {
                        Spacer(Modifier.height(Tokens.Space8.dp))
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.height(Tokens.ButtonCompact.dp)
                        ) { Text("Retry") }
                    }
                } else if (videos.isEmpty()) {
                    Text("No video formats were returned", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (onRetry != null) {
                        Spacer(Modifier.height(Tokens.Space8.dp))
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.height(Tokens.ButtonCompact.dp)
                        ) { Text("Retry") }
                    }
                } else {
                    if (!formatError.isNullOrBlank()) {
                        Text(formatError ?: "", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                        if (onRetry != null) {
                            Spacer(Modifier.height(Tokens.Space4.dp))
                            OutlinedButton(
                                onClick = onRetry,
                                modifier = Modifier.height(Tokens.ButtonCompact.dp)
                            ) { Text("Retry") }
                        }
                        Spacer(Modifier.height(Tokens.Space8.dp))
                    }
                    videos.forEach { option ->
                        FormatRow(
                            option = option,
                            selected = mode == Mode.VIDEO && selected?.id == option.id,
                            onClick = { onPickFormat(option, Mode.VIDEO) }
                        )
                    }
                }
                Spacer(Modifier.height(Tokens.Space16.dp))
                Text("Audio", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AUDIO_CONTAINERS.forEach { container ->
                        FilterChip(
                            selected = audioContainer == container,
                            onClick = {
                                onAudioContainer(container)
                                Prefs.setAudioContainer(context, container)
                            },
                            label = { Text(container) },
                            modifier = Modifier.padding(end = Tokens.Space8.dp)
                        )
                    }
                }
                Spacer(Modifier.height(Tokens.Space4.dp))
                if (formatsLoading) {
                    // Formats are on their way; the video section above shows the loading line.
                } else if (audios.isEmpty() && !formatError.isNullOrBlank()) {
                    // The actual engine error and Retry sit in the video section above.
                } else if (audios.isEmpty()) {
                    Text("No audio-only formats, the best audio is used", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    audios.forEach { option ->
                        FormatRow(
                            option = option,
                            selected = mode == Mode.AUDIO && selected?.id == option.id,
                            onClick = { onPickFormat(option, Mode.AUDIO) }
                        )
                    }
                }
                Spacer(Modifier.height(Tokens.Space16.dp))
                Text("Subtitles", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = subtitleLangs.isEmpty(),
                        onClick = { onSubtitleLangs(emptySet()) },
                        label = { Text("Off") },
                        modifier = Modifier.padding(end = Tokens.Space8.dp)
                    )
                    FilterChip(
                        selected = subtitleLangs.contains("auto"),
                        onClick = {
                            val next = subtitleLangs.toMutableSet()
                            if (next.contains("auto")) next.remove("auto") else next.add("auto")
                            onSubtitleLangs(next)
                        },
                        label = { Text("Auto") }
                    )
                }
                if (preview.subtitleLangs.isNotEmpty()) {
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        preview.subtitleLangs.forEach { lang ->
                            FilterChip(
                                selected = subtitleLangs.contains(lang),
                                onClick = {
                                    val next = subtitleLangs.toMutableSet()
                                    if (next.contains(lang)) next.remove(lang) else next.add(lang)
                                    onSubtitleLangs(next)
                                },
                                label = { Text(lang) },
                                modifier = Modifier.padding(end = Tokens.Space8.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Tokens.Space24.dp))
            }
        }
    }
}

@Composable
private fun FormatRow(option: FormatOption, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = Tokens.Space4.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(Tokens.Space4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (option.sizeBytes > 0L) {
                Text(
                    text = Files.human(option.sizeBytes),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }
    }
}
