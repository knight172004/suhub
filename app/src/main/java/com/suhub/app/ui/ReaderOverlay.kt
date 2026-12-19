package com.suhub.app.ui

import android.graphics.BitmapFactory
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import com.suhub.app.browser.ReaderPage
import com.suhub.app.browser.UserAgentChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Composable
fun ReaderOverlay(page: ReaderPage?, onClose: () -> Unit) {
    val context = LocalContext.current
    var scale by remember { mutableStateOf(1f) }
    var fontChoice by remember { mutableStateOf(0) }
    var spacing by remember { mutableStateOf(1.5f) }
    var playing by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }
    var rateIndex by remember { mutableStateOf(1) }
    val rates = remember { listOf(0.8f, 1f, 1.25f, 1.5f) }
    val rateLabels = remember { listOf("0.8x", "1x", "1.25x", "1.5x") }
    val engineRef = remember { arrayOfNulls<TextToSpeech>(1) }

    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        try {
            engine = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    try {
                        engine?.language = Locale.getDefault()
                    } catch (_: Throwable) {
                    }
                    ttsReady = true
                }
            }
            engineRef[0] = engine
        } catch (_: Throwable) {
            ttsReady = false
        }
        onDispose {
            try {
                engine?.stop()
                engine?.shutdown()
            } catch (_: Throwable) {
            }
            engineRef[0] = null
        }
    }

    val font = when (fontChoice) {
        1 -> FontFamily.Serif
        2 -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }
    val fontLabel = when (fontChoice) {
        1 -> "Serif"
        2 -> "Mono"
        else -> "Sans"
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space16.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Reader",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = {
                    if (playing) {
                        try {
                            engineRef[0]?.stop()
                        } catch (_: Throwable) {
                        }
                        playing = false
                    }
                    onClose()
                }) { Text("Close") }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { scale = (scale - 0.1f).coerceAtLeast(0.8f) }) { Text("A-") }
                TextButton(onClick = { scale = (scale + 0.1f).coerceAtMost(1.8f) }) { Text("A+") }
                TextButton(onClick = { fontChoice = (fontChoice + 1) % 3 }) { Text("Font: " + fontLabel) }
                TextButton(onClick = {
                    spacing = when {
                        spacing < 1.4f -> 1.5f
                        spacing < 1.7f -> 1.8f
                        else -> 1.3f
                    }
                }) { Text("Spacing: " + String.format(Locale.US, "%.1f", spacing)) }
                TextButton(onClick = {
                    if (!playing && page != null && ttsReady) {
                        val engine = engineRef[0]
                        if (engine != null) {
                            try {
                                engine.setSpeechRate(rates[rateIndex])
                                val text = (if (page.title.isNotBlank()) page.title + ".\n\n" else "") +
                                    page.paragraphs.joinToString("\n\n")
                                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null as android.os.Bundle?, "suhub-reader")
                                playing = true
                            } catch (_: Throwable) {
                                playing = false
                            }
                        }
                    } else {
                        try {
                            engineRef[0]?.stop()
                        } catch (_: Throwable) {
                        }
                        playing = false
                    }
                }) { Text(if (playing) "Stop" else "Read aloud") }
                TextButton(onClick = { rateIndex = (rateIndex + 1) % rates.size }) {
                    Text("Speed: " + rateLabels[rateIndex])
                }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            if (page == null) {
                Text("Extracting…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (page.title.isNotBlank()) {
                        Text(
                            text = page.title,
                            fontSize = (24 * scale).sp,
                            fontFamily = font,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(Tokens.Space12.dp))
                    }
                    page.images.take(4).forEach { url ->
                        RemoteImage(url)
                        Spacer(Modifier.height(Tokens.Space12.dp))
                    }
                    page.paragraphs.forEach { paragraph ->
                        Text(
                            text = paragraph,
                            fontSize = (16 * scale).sp,
                            lineHeight = (16 * scale * spacing).sp,
                            fontFamily = font
                        )
                        Spacer(Modifier.height(Tokens.Space12.dp))
                    }
                    Spacer(Modifier.height(Tokens.Space20.dp))
                }
            }
        }
    }
}

@Composable
private fun RemoteImage(url: String) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, url) {
        value = withContext(Dispatchers.IO) {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 12000
                conn.setRequestProperty("User-Agent", UserAgentChoice.DESKTOP)
                conn.inputStream.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            } catch (_: Throwable) {
                null
            }
        }
    }
    val image = bitmap ?: return
    Image(
        bitmap = image,
        contentDescription = null,
        modifier = Modifier.fillMaxWidth(),
        contentScale = ContentScale.FillWidth
    )
}
