package com.suhub.app.ui

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.suhub.app.Prefs
import com.suhub.app.R
import com.suhub.app.Tokens
import com.suhub.app.browser.AdBlocker
import com.suhub.app.browser.BrowserBack
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserHandoff
import com.suhub.app.browser.BrowserStore
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.MediaDetector
import kotlinx.coroutines.delay

@Composable
fun BrowserScreen(controller: BrowserController) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var address by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val active = controller.activeTab()
    val version = controller.dataVersion
    val pendingLink by BrowserHandoff.pending.collectAsState()
    val detectedList by MediaDetector.resources.collectAsState()
    val detectedSite = BrowserUrl.hostOf(active?.url)
    val detectedCount = detectedList.count { it.siteHost == detectedSite }
    val mediaBadge = maxOf(detectedCount, active?.media?.size ?: 0)

    LaunchedEffect(pendingLink, controller.tabs.size) {
        val link = pendingLink
        if (link != null && controller.tabs.isNotEmpty()) {
            controller.newTab(false, link)
            BrowserHandoff.clear()
        }
    }

    LaunchedEffect(controller.notice) {
        if (controller.notice != null) {
            delay(2200)
            controller.notice = null
        }
    }

    LaunchedEffect(editing) {
        if (editing) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {
            }
        }
    }

    BackHandler {
        if (controller.pickerOn) {
            controller.cancelElementPicker()
        } else if (controller.guardPromptForActive() != null) {
            controller.blockGuardPrompt(false)
        } else if (editing) {
            editing = false
            focusManager.clearFocus()
        } else if (overlay.isNotEmpty()) {
            overlay = ""
        } else {
            controller.activeTab()?.let { controller.back(it) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .padding(horizontal = Tokens.Space4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { controller.activeTab()?.let { controller.back(it) } },
                    enabled = active != null && !active.showHome && (active.url != null || active.canGoBack)
                ) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(Tokens.Icon24.dp))
                }
                IconButton(
                    onClick = { controller.activeTab()?.let { controller.forward(it) } },
                    enabled = active != null && BrowserBack.forwardAllowed(active.showHome, active.url != null, active.canGoForward)
                ) {
                    Icon(Icons.Filled.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(Tokens.Icon24.dp))
                }

                if (editing) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester),
                            placeholder = { Text("Search or URL", maxLines = 1, fontSize = 14.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
                            shape = RoundedCornerShape(Tokens.Radius28.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = {
                                val tab = controller.activeTab()
                                if (tab != null && address.isNotBlank()) controller.navigateInput(tab, address)
                                editing = false
                                focusManager.clearFocus()
                            })
                        )
                    }
                } else {
                    val pageUrl = if (active?.showHome == true) null else active?.url
                    val host = BrowserUrl.hostOf(pageUrl)
                    val shieldOn = pageUrl != null && host.isNotEmpty() &&
                        AdBlocker.blockingOnFor(context, host)
                    Surface(
                        shape = RoundedCornerShape(Tokens.Radius28.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(Tokens.Radius28.dp))
                            .clickable {
                                address = pageUrl ?: ""
                                editing = true
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Tokens.Space12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_globe_24),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(Tokens.Space8.dp))
                            Text(
                                text = if (pageUrl == null) "Search or URL" else BrowserUrl.displayUrl(pageUrl),
                                color = if (pageUrl == null) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (pageUrl != null) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { overlay = "adblock" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(
                                            if (shieldOn) R.drawable.ic_shield_24 else R.drawable.ic_shield_off_24
                                        ),
                                        contentDescription = if (shieldOn) "Shield on" else "Shield off",
                                        tint = if (shieldOn) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(Tokens.Radius12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { overlay = "tabs" },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = controller.tabs.size.toString(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Box(
                            modifier = Modifier.size(Tokens.Icon24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Menu", modifier = Modifier.size(Tokens.Icon24.dp))
                            if (mediaBadge > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .padding(horizontal = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (mediaBadge > 99) "99+" else mediaBadge.toString(),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (active?.loading == true) "Stop" else "Reload") },
                            onClick = {
                                menuOpen = false
                                active?.let { if (it.loading) controller.stop(it) else controller.reload(it) }
                            },
                            enabled = active?.url != null
                        )
                        DropdownMenuItem(text = { Text("New tab") }, onClick = {
                            menuOpen = false
                            controller.newTab(false)
                        })
                        DropdownMenuItem(
                            text = { Text("New private tab") },
                            onClick = {
                                menuOpen = false
                                controller.newTab(true)
                            },
                            enabled = controller.tabs.size < BrowserStore.MAX_TABS
                        )
                        DropdownMenuItem(text = { Text("Tabs") }, onClick = {
                            menuOpen = false
                            overlay = "tabs"
                        })
                        DropdownMenuItem(text = { Text("Bookmarks") }, onClick = {
                            menuOpen = false
                            overlay = "bookmarks"
                        })
                        DropdownMenuItem(text = { Text("History") }, onClick = {
                            menuOpen = false
                            overlay = "history"
                        })
                        val canBookmark = active?.url != null
                        val bookmarked = canBookmark && BrowserStore.isBookmarked(context, active?.url ?: "")
                        DropdownMenuItem(
                            text = { Text(if (bookmarked) "Remove bookmark" else "Add bookmark") },
                            onClick = {
                                menuOpen = false
                                controller.toggleBookmark()
                            },
                            enabled = canBookmark
                        )
                        DropdownMenuItem(
                            text = { Text("Reader mode") },
                            onClick = {
                                menuOpen = false
                                active?.let {
                                    controller.requestReader(it)
                                    overlay = "reader"
                                }
                            },
                            enabled = active?.url != null
                        )
                        DropdownMenuItem(
                            text = { Text("Save page offline") },
                            onClick = {
                                menuOpen = false
                                active?.let { controller.requestSaveOffline(it) }
                            },
                            enabled = active?.url != null
                        )
                        DropdownMenuItem(
                            text = { Text(if (Prefs.desktopMode(context)) "Desktop mode: On" else "Desktop mode: Off") },
                            onClick = {
                                menuOpen = false
                                controller.setDesktopMode(!Prefs.desktopMode(context))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (Prefs.browserDetect(context)) "Auto-detect media: On" else "Auto-detect media: Off") },
                            onClick = {
                                menuOpen = false
                                controller.setMediaAutoDetect(!Prefs.browserDetect(context))
                            }
                        )
                        DropdownMenuItem(text = { Text("Detected media") }, onClick = {
                            menuOpen = false
                            overlay = "detected"
                        })
                        DropdownMenuItem(text = { Text("Media on this page") }, onClick = {
                            menuOpen = false
                            overlay = "media"
                        })
                        DropdownMenuItem(text = { Text("Network requests") }, onClick = {
                            menuOpen = false
                            overlay = "network"
                        })
                        DropdownMenuItem(text = { Text("Browser settings") }, onClick = {
                            menuOpen = false
                            overlay = "browser_settings"
                        })
                        DropdownMenuItem(text = { Text("Saved pages") }, onClick = {
                            menuOpen = false
                            overlay = "offline"
                        })
                        DropdownMenuItem(text = { Text("Cookies") }, onClick = {
                            menuOpen = false
                            overlay = "cookies"
                        })
                        DropdownMenuItem(text = { Text("Ad blocker") }, onClick = {
                            menuOpen = false
                            overlay = "adblock"
                        })
                        DropdownMenuItem(
                            text = { Text("Pick element to hide") },
                            onClick = {
                                menuOpen = false
                                active?.let { controller.startElementPicker(it) }
                            },
                            enabled = active?.url != null && !active.showHome
                        )
                        DropdownMenuItem(text = { Text("Site info") }, onClick = {
                            menuOpen = false
                            overlay = "sites"
                        })
                        DropdownMenuItem(text = { Text("Close tab") }, onClick = {
                            menuOpen = false
                            active?.let { controller.closeTab(it.id) }
                        })
                    }
                }
            }

            controller.notice?.let { text ->
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = Tokens.Space20.dp, vertical = Tokens.Space4.dp)
                )
            }

            if (controller.pickerOn) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Tokens.Space20.dp, vertical = Tokens.Space4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tap an element to hide it", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { controller.cancelElementPicker() },
                        contentPadding = PaddingValues(horizontal = Tokens.Space8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) { Text("Cancel", fontSize = 12.sp) }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).also { frame ->
                            frame.post { controller.attach(frame) }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                if (active == null || active.url == null || active.showHome) {
                    StartPage(controller, version)
                }
                if (overlay == "tabs") {
                    TabsOverlay(controller) { overlay = "" }
                }
                if (overlay == "bookmarks") {
                    BookmarksOverlay(controller) { overlay = "" }
                }
                if (overlay == "history") {
                    HistoryOverlay(controller) { overlay = "" }
                }
                if (overlay == "media") {
                    active?.let { MediaOverlay(it, controller) { overlay = "" } }
                }
                if (overlay == "reader") {
                    ReaderOverlay(controller.readerPage) { overlay = "" }
                }
                if (overlay == "offline") {
                    OfflineOverlay(controller) { overlay = "" }
                }
                if (overlay == "cookies") {
                    CookieOverlay(controller) { overlay = "" }
                }
                if (overlay == "sites") {
                    SitePermsOverlay(controller) { overlay = "" }
                }
                if (overlay == "adblock") {
                    AdBlockerDashboard(controller) { overlay = "" }
                }
                if (overlay == "browser_settings") {
                    BrowserSettingsOverlay(controller) { overlay = "" }
                }
                if (overlay == "detected") {
                    MediaResourcesOverlay(controller) { overlay = "" }
                }
                if (overlay == "network") {
                    NetworkRequestsOverlay(controller) { overlay = "" }
                }
            }
        }

        controller.guardPromptForActive()?.let { prompt ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                GuardDialog(
                    prompt = prompt,
                    onOpenCurrent = { remember -> controller.allowGuardPrompt(openInCurrent = true, remember = remember) },
                    onOpenNewTab = { remember -> controller.allowGuardPrompt(openInCurrent = false, remember = remember) },
                    onBlock = { remember -> controller.blockGuardPrompt(remember) }
                )
            }
        }
    }
}
