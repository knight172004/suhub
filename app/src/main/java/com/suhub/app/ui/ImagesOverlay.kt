package com.suhub.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.SitePerms
import com.suhub.app.browser.UserAgentChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Image-only mode: lists the page's images in a grid, tap to open, save one or save all. */
@Composable
fun ImagesOverlay(controller: BrowserController, onClose: () -> Unit) {
    val context = LocalContext.current
    val active = controller.activeTab()
    val images = controller.pageImages
    val loading = controller.imagesLoading
    val host = BrowserUrl.hostOf(active?.url)

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space16.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Images", fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                    Text(
                        text = if (loading) "Reading the page…" else images.size.toString() + " images" + (if (host.isNotBlank()) " on " + host else ""),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = {
                        val tab = active ?: return@TextButton
                        controller.saveImages(tab, images)
                    },
                    enabled = images.isNotEmpty()
                ) { Text("Save all") }
                TextButton(onClick = onClose) { Text("Close") }
            }
            if (active != null && images.isEmpty() && !loading) {
                val jsOn = SitePerms.javaScript(context, host)
                Text(
                    text = if (jsOn) "No images found on this page" else "Turn JavaScript on for this site to list images",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = Tokens.Space12.dp)
                )
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Tokens.Space8.dp),
                horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
            ) {
                items(images, key = { it }) { url ->
                    ImageCell(
                        url = url,
                        onOpen = {
                            active?.let { tab ->
                                if (controller.newTab(tab.isPrivate, url) != null) onClose()
                            }
                        },
                        onSave = {
                            active?.let { tab -> controller.saveImages(tab, listOf(url)) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageCell(url: String, onOpen: () -> Unit, onSave: () -> Unit) {
    Card(
        shape = RoundedCornerShape(Tokens.Radius16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(Tokens.Space8.dp)) {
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
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    text = "Loading…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.height(120.dp).padding(top = Tokens.Space12.dp)
                )
            }
            Spacer(Modifier.height(Tokens.Space4.dp))
            Text(
                text = BrowserUrl.displayUrl(url),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onSave) { Text("Save", fontSize = 12.sp) }
            }
        }
    }
}
