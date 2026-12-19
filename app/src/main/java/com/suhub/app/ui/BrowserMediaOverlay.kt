package com.suhub.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.R
import com.suhub.app.Tokens
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserTab
import com.suhub.app.browser.DetectedResource
import com.suhub.app.browser.MediaClassifier
import com.suhub.app.browser.MediaDetector
import com.suhub.app.browser.MediaItem
import com.suhub.app.browser.MediaKind

/** Resolution, duration and host facts for one media item, when the engine knows them. */
private data class ItemFacts(val resolution: String = "", val durationSec: Long = 0L)

private fun factsFor(item: MediaItem, resources: List<DetectedResource>): ItemFacts {
    val key = MediaClassifier.mediaKey(item.url)
    val res = resources.firstOrNull { it.url == item.url }
        ?: resources.firstOrNull { MediaClassifier.mediaKey(it.url) == key }
        ?: return ItemFacts()
    val fromVariant = res.variants.firstOrNull { it.height > 0 }?.height ?: 0
    val resolution = res.resolution.ifBlank {
        when {
            fromVariant > 0 -> fromVariant.toString() + "p"
            else -> ""
        }
    }
    return ItemFacts(resolution = resolution, durationSec = res.durationSec)
}

private fun durationLabel(seconds: Long): String {
    if (seconds <= 0L) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(java.util.Locale.US, "%d:%02d", m, s)
}

@Composable
fun MediaOverlay(tab: BrowserTab, controller: BrowserController, onClose: () -> Unit) {
    val resources by MediaDetector.resources.collectAsState()
    val variantsOf = remember(resources) {
        resources.associate { r -> r.url to r.variants.map { v -> v.url } }
    }
    val visible = remember(tab.media, variantsOf) {
        MediaClassifier.withoutVariantChildren(tab.media, variantsOf)
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Tokens.Space20.dp)
        ) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Found media",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (visible.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                controller.downloadAllMedia(tab)
                                onClose()
                            }
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = Tokens.Space12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Download all",
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.width(Tokens.Space4.dp))
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        modifier = Modifier.size(Tokens.Icon20.dp)
                    )
                }
            }
            Spacer(Modifier.height(Tokens.Space8.dp))
            if (visible.isEmpty()) {
                Text("Nothing found on this page", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    visible.forEachIndexed { index, item ->
                        MediaRow(
                            item = item,
                            facts = factsFor(item, resources),
                            onDownload = {
                                controller.downloadMedia(tab, item)
                                onClose()
                            }
                        )
                        if (index < visible.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            )
                        }
                    }
                    Spacer(Modifier.height(Tokens.Space12.dp))
                }
            }
        }
    }
}

@Composable
fun MediaRow(item: MediaItem, onDownload: () -> Unit) {
    MediaRow(item, ItemFacts(), onDownload)
}

@Composable
private fun MediaRow(item: MediaItem, facts: ItemFacts, onDownload: () -> Unit) {
    val audio = item.kind == MediaKind.MP3 || item.kind == MediaKind.M4A
    val meta = buildList {
        if (item.host.isNotBlank()) add(item.host)
        if (facts.resolution.isNotBlank()) add(facts.resolution)
        val dur = durationLabel(facts.durationSec)
        if (dur.isNotBlank()) add(dur)
    }.joinToString(" · ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Tokens.Space12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(Tokens.Radius12.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(if (audio) R.drawable.ic_media_audio_24 else R.drawable.ic_media_video_24),
                contentDescription = item.kind.label,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(Tokens.Icon20.dp)
            )
        }
        Spacer(Modifier.width(Tokens.Space12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(Tokens.Space8.dp))
        Button(
            onClick = onDownload,
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = Tokens.Space12.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.height(34.dp)
        ) {
            Text("Download", fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}
