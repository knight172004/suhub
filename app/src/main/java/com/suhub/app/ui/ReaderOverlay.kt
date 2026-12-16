package com.suhub.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import com.suhub.app.browser.ReaderPage
import com.suhub.app.browser.UserAgentChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun ReaderOverlay(page: ReaderPage?, onClose: () -> Unit) {
    var scale by remember { mutableStateOf(1f) }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Reader",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { scale = (scale - 0.1f).coerceAtLeast(0.8f) }) { Text("A-") }
                TextButton(onClick = { scale = (scale + 0.1f).coerceAtMost(1.8f) }) { Text("A+") }
                TextButton(onClick = onClose) { Text("Close") }
            }
            Spacer(Modifier.height(Tokens.Space12.dp))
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
                            lineHeight = (24 * scale).sp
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
