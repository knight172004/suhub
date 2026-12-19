package com.suhub.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * In-app PDF viewer built on Android's PdfRenderer: swipe between pages, pinch to zoom,
 * pan when zoomed, and jump with the page slider.
 */
@Composable
fun PdfViewerOverlay(uri: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var pageCount by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf("") }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var descriptor by remember { mutableStateOf<ParcelFileDescriptor?>(null) }

    DisposableEffect(uri) {
        try {
            val fd = context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")
            if (fd == null) {
                error = "Could not open the file"
            } else {
                descriptor = fd
                val pdf = PdfRenderer(fd)
                renderer = pdf
                pageCount = pdf.pageCount
                if (pageCount == 0) error = "This PDF has no pages"
            }
        } catch (t: Throwable) {
            error = "Could not open the PDF: " + (t.message ?: "unknown error")
        }
        onDispose {
            try {
                renderer?.close()
            } catch (_: Throwable) {
            }
            try {
                descriptor?.close()
            } catch (_: Throwable) {
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.height(Tokens.Space16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Tokens.Space20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PDF",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onClose) { Text("Close") }
            }
            val pdf = renderer
            when {
                error.isNotEmpty() -> {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(Tokens.Space20.dp)
                    )
                }
                pdf == null || pageCount == 0 -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SuhubLoading() }
                }
                else -> {
                    val pager = rememberPagerState(pageCount = { pageCount })
                    val scope = rememberCoroutineScope()
                    Text(
                        text = "Page " + (pager.currentPage + 1) + " of " + pageCount,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = Tokens.Space20.dp, vertical = Tokens.Space4.dp)
                    )
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) { index ->
                        ZoomablePage(pdf, index)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Tokens.Space12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Tokens.Space4.dp)
                    ) {
                        TextButton(
                            onClick = {
                                scope.launch { pager.scrollToPage((pager.currentPage - 1).coerceAtLeast(0)) }
                            },
                            enabled = pager.currentPage > 0
                        ) { Text("Prev") }
                        Slider(
                            value = pager.currentPage.toFloat(),
                            onValueChange = { value ->
                                scope.launch { pager.scrollToPage(value.roundToInt().coerceIn(0, pageCount - 1)) }
                            },
                            valueRange = 0f..(pageCount - 1).coerceAtLeast(1).toFloat(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                scope.launch { pager.scrollToPage((pager.currentPage + 1).coerceAtMost(pageCount - 1)) }
                            },
                            enabled = pager.currentPage < pageCount - 1
                        ) { Text("Next") }
                    }
                    Spacer(Modifier.height(Tokens.Space8.dp))
                }
            }
        }
    }
}

@Composable
private fun ZoomablePage(renderer: PdfRenderer, index: Int) {
    val bitmap by produceState<Bitmap?>(initialValue = null, renderer, index) {
        value = withContext(Dispatchers.IO) {
            try {
                synchronized(renderer) {
                    val page = renderer.openPage(index)
                    val width = 1080
                    val height = (width.toFloat() * page.height / page.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bmp
                }
            } catch (_: Throwable) {
                null
            }
        }
    }
    var scale by remember(index) { mutableStateOf(1f) }
    var offset by remember(index) { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (scale * zoomChange).coerceIn(1f, 4f)
        scale = next
        offset = if (next > 1f) offset + panChange else Offset.Zero
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .transformable(transform),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp == null) {
            SuhubLoading()
        } else {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "PDF page " + (index + 1),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }
    }
    LaunchedEffect(index) {
        scale = 1f
        offset = Offset.Zero
    }
}
