package com.suhub.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.AudioEq
import com.suhub.app.PlayerGesture
import com.suhub.app.Tokens

@Composable
fun SubtitleSyncDialog(
    initialMs: Long,
    onDismiss: () -> Unit,
    onChange: (Long) -> Unit
) {
    var offset by remember { mutableStateOf(initialMs) }
    fun apply(value: Long) {
        val clean = value.coerceIn(-5000L, 5000L)
        offset = clean
        onChange(clean)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Subtitle delay") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = PlayerGesture.offsetLabel(offset),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                Slider(
                    value = offset.toFloat(),
                    onValueChange = { apply(it.toLong()) },
                    valueRange = -5000f..5000f,
                    steps = 99
                )
                Text(
                    text = "Negative shows subtitles earlier, positive later.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(Tokens.Space8.dp))
                Row(Modifier.fillMaxWidth()) {
                    TextButton(onClick = { apply(offset - 500L) }) { Text("-0.5s") }
                    TextButton(onClick = { apply(0L) }) { Text("Reset") }
                    TextButton(onClick = { apply(offset + 500L) }) { Text("+0.5s") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun EqualizerDialog(onDismiss: () -> Unit) {
    val state by AudioEq.state.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Equalizer") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (!state.available) {
                    Text(
                        text = "Equalizer is not available for this audio session.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enable", modifier = Modifier.weight(1f))
                        Switch(
                            checked = state.enabled,
                            onCheckedChange = { AudioEq.setEnabled(it) }
                        )
                    }
                    if (state.presets.isNotEmpty()) {
                        Spacer(Modifier.height(Tokens.Space8.dp))
                        Text("Preset", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = Tokens.Space4.dp)
                        ) {
                            state.presets.forEachIndexed { index, name ->
                                val active = state.preset == index
                                Text(
                                    text = name,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .clickable { AudioEq.setPreset(index) }
                                        .padding(horizontal = Tokens.Space8.dp, vertical = Tokens.Space8.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(Tokens.Space8.dp))
                    state.bands.forEachIndexed { index, band ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(band.label, fontSize = 12.sp, modifier = Modifier.padding(end = Tokens.Space8.dp))
                            Slider(
                                value = band.level.toFloat(),
                                onValueChange = { AudioEq.setBandLevel(index, it.toInt()) },
                                valueRange = state.minLevel.toFloat()..state.maxLevel.toFloat(),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
