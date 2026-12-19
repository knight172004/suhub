package com.suhub.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.suhub.app.Prefs
import com.suhub.app.Queue
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.R
import com.suhub.app.Tokens
import com.suhub.app.browser.AdBlocker
import com.suhub.app.browser.AdRules
import com.suhub.app.browser.AdSiteAction
import com.suhub.app.browser.BrowserController
import com.suhub.app.browser.BrowserHandoff
import com.suhub.app.browser.BrowserLayout
import com.suhub.app.browser.BrowserStore
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.DownloadFeed
import com.suhub.app.browser.MediaDetector
import com.suhub.app.browser.SitePerms
import com.suhub.app.browser.TranslationUrl
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(controller: BrowserController, onOpenTab: (Int) -> Unit = {}) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var address by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var cleanMode by remember { mutableStateOf(false) }
    var oneHanded by remember { mutableStateOf(false) }
    var translateOpen by remember { mutableStateOf(false) }
    var pdfUri by remember { mutableStateOf<String?>(null) }
    var layoutTick by remember { mutableStateOf(0) }
    var refreshView by remember { mutableStateOf<PullRefreshLayout?>(null) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {
            }
            pdfUri = uri.toString()
        }
    }
    val active = controller.activeTab()
    val version = controller.dataVersion
    val queueState by Queue.state.collectAsState()
    val browserQueueState by com.suhub.app.BrowserQueue.state.collectAsState()
    val bannerState by DownloadFeed.banner.collectAsState()
    val bannerTask = bannerState?.let { b ->
        (queueState.tasks + browserQueueState.tasks).firstOrNull { it.id == b.taskId }
    }
    LaunchedEffect(bannerState?.taskId, bannerTask?.status) {
        val b = bannerState ?: return@LaunchedEffect
        val status = bannerTask?.status
        if (status == null) {
            delay(1500)
            DownloadFeed.dismiss(b.taskId)
        } else if (status == TaskStatus.DONE || status == TaskStatus.FAILED ||
            status == TaskStatus.CANCELLED || status == TaskStatus.PAUSED
        ) {
            delay(4500)
            DownloadFeed.dismiss(b.taskId)
        }
    }
    val tabBarPos = remember(version, overlay, layoutTick) { Prefs.tabBarPos(context) }
    val toolbarPos = remember(version, overlay, layoutTick) { Prefs.browserToolbarPos(context) }
    val toolbarItems = remember(version, overlay, layoutTick) { Prefs.browserToolbar(context) }
    val addressPos = remember(version, overlay, layoutTick) { Prefs.addressBarPos(context) }
    val menuOrder = remember(version, overlay, layoutTick) { Prefs.browserMenuOrder(context) }
    val menuHidden = remember(version, overlay, layoutTick) { Prefs.browserMenuHidden(context) }
    val leftEdge = remember(version, overlay, layoutTick) { Prefs.gestureLeftEdge(context) }
    val rightEdge = remember(version, overlay, layoutTick) { Prefs.gestureRightEdge(context) }
    val longPressAction = remember(version, overlay, layoutTick) { Prefs.gestureLongPress(context) }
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

    LaunchedEffect(active?.id, active?.loading, cleanMode) {
        val refresh = refreshView ?: return@LaunchedEffect
        if (active?.loading == false) refresh.isRefreshing = false
    }

    LaunchedEffect(editing) {
        if (editing) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {
            }
        }
    }

    LaunchedEffect(cleanMode) {
        val window = context.findActivity()?.window ?: return@LaunchedEffect
        val insets = WindowCompat.getInsetsController(window, view)
        if (cleanMode) {
            insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = context.findActivity()?.window
            if (window != null) {
                try {
                    WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
                } catch (_: Throwable) {
                }
            }
        }
    }

    BackHandler {
        if (cleanMode) {
            cleanMode = false
        } else if (controller.pickerOn) {
            controller.cancelElementPicker()
        } else if (controller.guardPromptForActive() != null) {
            controller.blockGuardPrompt(false)
        } else if (translateOpen) {
            translateOpen = false
        } else if (editing) {
            editing = false
            focusManager.clearFocus()
        } else if (overlay.isNotEmpty()) {
            overlay = ""
        } else if (pdfUri != null) {
            pdfUri = null
        } else {
            val tab = controller.activeTab()
            if (tab != null && controller.canStepBack(tab)) {
                controller.back(tab)
            } else {
                // Browser has nowhere left to step: Back goes to the app's Home tab, not out of the app.
                onOpenTab(0)
            }
        }
    }

    val runAction: (String) -> Unit = { id ->
        when (id) {
            "back" -> controller.activeTab()?.let { controller.back(it) }
            "forward" -> controller.activeTab()?.let { controller.forward(it) }
            "home" -> controller.goHome()
            "tabs" -> overlay = "tabs"
            "menu" -> menuOpen = true
            "refresh" -> controller.activeTab()?.let { if (it.loading) controller.stop(it) else controller.reload(it) }
            "newtab" -> controller.newTab(false)
            "search" -> {
                address = if (active?.showHome == true) "" else (active?.url ?: "")
                editing = true
            }
            "apps" -> onOpenTab(0)
            "downloads" -> onOpenTab(1)
            "bookmarks" -> overlay = "bookmarks"
            "history" -> overlay = "history"
            "reader" -> active?.let {
                controller.requestReader(it)
                overlay = "reader"
            }
            "translate" -> translateOpen = true
            "settings" -> overlay = "browser_settings"
            "adblock" -> overlay = "adblock"
        }
    }

    val addressBar: @Composable (Modifier) -> Unit = { mod ->
        if (editing) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = mod.focusRequester(focusRequester),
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
                modifier = mod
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
    }

    val menuButton: @Composable () -> Unit = {
        val pageHost = BrowserUrl.hostOf(if (active?.showHome == true) null else active?.url)
        val javaScriptOn = pageHost.isNotEmpty() && SitePerms.javaScript(context, pageHost)
        val siteAdsBlocked = pageHost.isNotEmpty() && AdRules.action(context, pageHost) == AdSiteAction.BLOCK
        val imagesBlockedAll = Prefs.imagesBlockedAll(context)
        val shieldOnSite = pageHost.isNotEmpty() && Prefs.isShieldOn(context, pageHost)
        val canBookmark = active?.url != null
        val bookmarked = canBookmark && BrowserStore.isBookmarked(context, active?.url ?: "")
        val entries = ArrayList<BrowserMenuItem>()
        entries.add(BrowserMenuItem("reload", if (active?.loading == true) "Stop" else "Reload", active?.url != null) {
            active?.let { if (it.loading) controller.stop(it) else controller.reload(it) }
        })
        entries.add(BrowserMenuItem("newtab", "New tab", true) { controller.newTab(false) })
        entries.add(BrowserMenuItem("newprivate", "New private tab", controller.tabs.size < BrowserStore.MAX_TABS) {
            controller.newTab(true)
        })
        entries.add(BrowserMenuItem("tabs", "Tabs", true) { overlay = "tabs" })
        entries.add(BrowserMenuItem("undoclose", "Undo close tab", controller.lastClosed != null) { controller.undoClose() })
        entries.add(BrowserMenuItem("pagevideo", "Download video from page", active?.url != null && !active.showHome) {
            active?.let { controller.downloadPageVideo(it) }
        })
        entries.add(BrowserMenuItem("translate", "Translate page", active?.url != null && !active.showHome) {
            translateOpen = true
        })
        entries.add(BrowserMenuItem("images", "Images on this page", active?.url != null && !active.showHome) {
            active?.let {
                controller.requestPageImages(it)
                overlay = "images"
            }
        })
        entries.add(BrowserMenuItem("screenshot", "Scrolling screenshot", active?.url != null && !active.showHome) {
            active?.let { controller.captureScrollingShot(it) }
        })
        entries.add(BrowserMenuItem("clean", "Clean mode", true) {
            cleanMode = true
            controller.showNotice("Swipe down from the top to show the bars")
        })
        entries.add(BrowserMenuItem("onehand", "One-handed mode", true) { oneHanded = !oneHanded })
        if (pageHost.isNotEmpty()) {
            entries.add(BrowserMenuItem("blockads", if (siteAdsBlocked) "Reset site ad block" else "Block all ads on this site", true) {
                controller.toggleBlockAllAds(pageHost)
            })
            entries.add(BrowserMenuItem("blockscripts", if (javaScriptOn) "Block scripts on this site" else "Allow scripts on this site", true) {
                controller.setSiteJavaScript(pageHost, !javaScriptOn)
            })
        }
        entries.add(BrowserMenuItem("blockimages", if (imagesBlockedAll) "Allow images on all sites" else "Block images on all sites", true) {
            controller.toggleImagesBlockedAll()
        })
        entries.add(BrowserMenuItem("shield", if (shieldOnSite) "Shield off on this site" else "Shield on this site", pageHost.isNotEmpty()) {
            active?.let { controller.toggleShield(it) }
        })
        entries.add(BrowserMenuItem("bookmarks", "Bookmarks", true) { overlay = "bookmarks" })
        entries.add(BrowserMenuItem("history", "History", true) { overlay = "history" })
        entries.add(BrowserMenuItem("bookmark", if (bookmarked) "Remove bookmark" else "Add bookmark", canBookmark) {
            controller.toggleBookmark()
        })
        entries.add(BrowserMenuItem("reader", "Reader mode", active?.url != null) {
            active?.let {
                controller.requestReader(it)
                overlay = "reader"
            }
        })
        entries.add(BrowserMenuItem("offline", "Save page offline", active?.url != null) {
            active?.let { controller.requestSaveOffline(it) }
        })
        entries.add(BrowserMenuItem("desktop", if (Prefs.desktopMode(context)) "Desktop mode: On" else "Desktop mode: Off", true) {
            controller.setDesktopMode(!Prefs.desktopMode(context))
        })
        entries.add(BrowserMenuItem("detect", if (Prefs.browserDetect(context)) "Auto-detect media: On" else "Auto-detect media: Off", true) {
            controller.setMediaAutoDetect(!Prefs.browserDetect(context))
        })
        entries.add(
            BrowserMenuItem(
                "media",
                if (mediaBadge > 0) "Media (" + mediaBadge + ")" else "Media",
                true
            ) { overlay = "media" }
        )
        entries.add(BrowserMenuItem("network", "Network requests", true) { overlay = "network" })
        entries.add(BrowserMenuItem("pdf", "Open PDF file", true) { pdfPicker.launch(arrayOf("application/pdf")) })
        entries.add(BrowserMenuItem("settings", "Browser settings", true) { overlay = "browser_settings" })
        entries.add(BrowserMenuItem("savedpages", "Saved pages", true) { overlay = "offline" })
        entries.add(BrowserMenuItem("cookies", "Cookies", true) { overlay = "cookies" })
        entries.add(BrowserMenuItem("adblock", "Ad blocker", true) { overlay = "adblock" })
        entries.add(BrowserMenuItem("pick", "Pick element to hide", active?.url != null && !active.showHome) {
            active?.let { controller.startElementPicker(it) }
        })
        entries.add(BrowserMenuItem("siteinfo", "Site info", true) { overlay = "sites" })
        entries.add(BrowserMenuItem("customize", "Customize browser", true) {
            layoutTick += 1
            overlay = "customize"
        })
        val ordered = (menuOrder.mapNotNull { id -> entries.firstOrNull { it.id == id } } +
            entries.filter { entry -> menuOrder.none { it == entry.id } })
            .filter { it.enabled && it.id !in menuHidden }
        val sections = listOf(
            "Tabs" to listOf("newtab", "newprivate", "tabs", "undoclose"),
            "Download" to listOf("pagevideo", "media"),
            "Page" to listOf(
                "reload", "bookmark", "translate", "reader", "images", "screenshot", "offline",
                "desktop", "pick", "siteinfo", "blockads", "blockscripts", "blockimages", "shield"
            ),
            "Tools" to listOf(
                "clean", "onehand", "network", "detect", "pdf", "settings", "savedpages",
                "cookies", "adblock", "customize"
            ),
            "History" to listOf("bookmarks", "history")
        )
        val grouped = sections.mapNotNull { (title, ids) ->
            val group = ordered.filter { it.id in ids }
            if (group.isEmpty()) null else title to group
        }
        var menuSection by remember { mutableStateOf("Tabs") }
        val activeSection = if (grouped.any { it.first == menuSection }) menuSection else grouped.firstOrNull()?.first.orEmpty()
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
            if (menuOpen) {
                ModalBottomSheet(
                    onDismissRequest = { menuOpen = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Tokens.Space16.dp)
                                .padding(bottom = Tokens.Space20.dp)
                        ) {
                            Text(
                                text = "Go to app",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = Tokens.Space8.dp),
                                horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
                            ) {
                                listOf("Home" to 0, "Downloads" to 1, "Library" to 3, "Tools" to 4).forEach { (label, index) ->
                                    Surface(
                                        shape = RoundedCornerShape(Tokens.Radius16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.weight(1f).clickable {
                                            menuOpen = false
                                            onOpenTab(index)
                                        }
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = Tokens.Space8.dp, vertical = Tokens.Space8.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(Tokens.Space12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
                            ) {
                                grouped.forEach { (title, _) ->
                                    FilterChip(
                                        selected = title == activeSection,
                                        onClick = { menuSection = title },
                                        label = { Text(title) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(Tokens.Space8.dp))
                            val current = grouped.firstOrNull { it.first == activeSection }?.second.orEmpty()
                            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                                current.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(Tokens.Space8.dp)
                                    ) {
                                        pair.forEach { item ->
                                            OutlinedButton(
                                                onClick = {
                                                    menuOpen = false
                                                    item.action()
                                                },
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(horizontal = Tokens.Space8.dp, vertical = Tokens.Space8.dp)
                                            ) {
                                                Text(
                                                    text = item.label,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                    Spacer(Modifier.height(Tokens.Space4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val topBar: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(Tokens.Row.dp)
                .padding(horizontal = Tokens.Space8.dp)
                .pointerInput(oneHanded) {
                    var dragged = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragged = 0f },
                        onVerticalDrag = { _, amount -> dragged += amount },
                        onDragEnd = {
                            if (!oneHanded && dragged > 40f) oneHanded = true
                            if (oneHanded && dragged < -40f) oneHanded = false
                        }
                    )
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            addressBar(Modifier.weight(1f))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!cleanMode && !oneHanded && addressPos == "top") topBar()
            if (!cleanMode && tabBarPos == "top") TabStrip(controller) { overlay = "tabs" }

            controller.notice?.let { text ->
                if (!cleanMode) {
                    Text(
                        text = text,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = Tokens.Space20.dp, vertical = Tokens.Space4.dp)
                    )
                }
            }

            val banner = bannerState
            val shownTask = bannerTask
            if (!cleanMode && banner != null && shownTask != null) {
                DownloadBar(
                    task = shownTask,
                    title = banner.title,
                    onOpen = { onOpenTab(1) },
                    onDismiss = { DownloadFeed.dismiss(shownTask.id) }
                )
            }

            if (controller.pickerOn && !cleanMode) {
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
                        val refresh = PullRefreshLayout(ctx)
                        val frame = FrameLayout(ctx)
                        refresh.addView(
                            frame,
                            android.view.ViewGroup.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                        refresh.onRefreshAction = {
                            val tab = controller.activeTab()
                            if (tab != null && tab.url != null && !tab.showHome) {
                                refresh.isRefreshing = true
                                controller.reload(tab)
                            } else {
                                refresh.isRefreshing = false
                            }
                        }
                        refreshView = refresh
                        frame.post { controller.attach(frame) }
                        refresh
                    },
                    update = { refresh ->
                        val tab = controller.activeTab()
                        refresh.isEnabled = !cleanMode && tab != null && tab.url != null && !tab.showHome
                    },
                    modifier = Modifier.fillMaxSize()
                )
                if (active == null || active.url == null || active.showHome) {
                    StartPage(controller, version)
                }
                if (leftEdge != "none" && !cleanMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(16.dp)
                            .pointerInput(leftEdge) {
                                var total = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { total = 0f },
                                    onHorizontalDrag = { _, dragAmount -> total += dragAmount },
                                    onDragEnd = { if (total > 48f) runAction(leftEdge) }
                                )
                            }
                    )
                }
                if (rightEdge != "none" && !cleanMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(16.dp)
                            .pointerInput(rightEdge) {
                                var total = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { total = 0f },
                                    onHorizontalDrag = { _, dragAmount -> total += dragAmount },
                                    onDragEnd = { if (total < -48f) runAction(rightEdge) }
                                )
                            }
                    )
                }
                if (overlay == "customize") {
                    BrowserCustomizeOverlay(controller) {
                        overlay = ""
                        layoutTick += 1
                    }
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
                if (overlay == "images") {
                    ImagesOverlay(controller) { overlay = "" }
                }
            }
            if (!cleanMode && addressPos == "bottom") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Tokens.Row.dp)
                        .padding(horizontal = Tokens.Space4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    addressBar(Modifier.weight(1f))
                }
            }
            if (!cleanMode && tabBarPos == "bottom") TabStrip(controller) { overlay = "tabs" }
            if (!cleanMode && toolbarPos == "bottom" && toolbarItems.isNotEmpty()) {
                BrowserBottomToolbar(
                    items = toolbarItems,
                    tabCount = controller.tabs.size,
                    loading = active?.loading == true,
                    menuButton = menuButton,
                    onAction = runAction,
                    onLongPress = { runAction(longPressAction) }
                )
            }
            if (!cleanMode && oneHanded && addressPos == "top") topBar()
        }

        if (cleanMode) {
            // Swipe down from the top edge to bring the browser bars back.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(24.dp)
                    .pointerInput(Unit) {
                        var dragged = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dragged = 0f },
                            onVerticalDrag = { _, amount -> dragged += amount },
                            onDragEnd = { if (dragged > 20f) cleanMode = false }
                        )
                    }
            )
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

    if (translateOpen) {
        val current = Prefs.translateLang(context)
        AlertDialog(
            onDismissRequest = { translateOpen = false },
            title = { Text("Translate page") },
            text = {
                Column {
                    TranslationUrl.languages.forEach { (code, name) ->
                        TextButton(onClick = {
                            translateOpen = false
                            active?.let { controller.translatePage(it, code) }
                        }) {
                            Text((if (code == current) "• " else "") + name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { translateOpen = false }) { Text("Cancel") } }
        )
    }

    val pdf = pdfUri
    if (pdf != null) {
        PdfViewerOverlay(uri = pdf, onClose = { pdfUri = null })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabStrip(controller: BrowserController, onOpenTabs: () -> Unit) {
    val tabs = controller.tabs
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .padding(horizontal = Tokens.Space8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.Space4.dp)
    ) {
        items(tabs, key = { it.id }) { tab ->
            val active = tab.id == controller.activeId
            Surface(
                shape = RoundedCornerShape(Tokens.Radius12.dp),
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .widthIn(max = 140.dp)
                    .clip(RoundedCornerShape(Tokens.Radius12.dp))
                    .combinedClickable(
                        onClick = { controller.selectTab(tab.id) },
                        onLongClick = { onOpenTabs() }
                    )
            ) {
                Text(
                    text = if (tab.isPrivate) "Private · " + (tab.title.ifBlank { tab.url?.let { BrowserUrl.displayUrl(it) } ?: "New tab" })
                    else tab.title.ifBlank { tab.url?.let { BrowserUrl.displayUrl(it) } ?: "New tab" },
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Tokens.Space8.dp, vertical = Tokens.Space4.dp)
                )
            }
        }
        item(key = "new-tab") {
            Surface(
                shape = RoundedCornerShape(Tokens.Radius12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(Tokens.Radius12.dp))
                    .clickable { controller.newTab(false) }
            ) {
                Text(
                    text = "+",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space4.dp)
                )
            }
        }
    }
}

private data class BrowserMenuItem(
    val id: String,
    val label: String,
    val enabled: Boolean,
    val action: () -> Unit
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowserBottomToolbar(
    items: List<String>,
    tabCount: Int,
    loading: Boolean,
    menuButton: @Composable () -> Unit,
    onAction: (String) -> Unit,
    onLongPress: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = Tokens.Space16.dp, end = Tokens.Space16.dp, bottom = Tokens.Space12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(Tokens.Radius28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.NavBar.dp)
                    .combinedClickable(onClick = {}, onLongClick = onLongPress)
                    .padding(horizontal = Tokens.Space8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { id ->
                    when {
                        id == "menu" -> menuButton()
                        id == "tabs" -> IconButton(onClick = { onAction("tabs") }) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(Tokens.Radius12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tabCount.toString(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        id == "forward" && loading -> IconButton(onClick = { onAction("refresh") }) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload",
                                modifier = Modifier.size(Tokens.Icon24.dp)
                            )
                        }
                        else -> IconButton(onClick = { onAction(id) }) {
                            ToolbarActionIcon(id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarActionIcon(id: String) {
    val desc = BrowserLayout.toolbarLabel(id)
    val size = Modifier.size(Tokens.Icon24.dp)
    when (id) {
        "apps" -> Icon(Icons.Filled.Menu, contentDescription = desc, modifier = size)
        "home" -> Icon(Icons.Filled.Home, contentDescription = desc, modifier = size)
        "tabs" -> Icon(Icons.Filled.List, contentDescription = desc, modifier = size)
        "search" -> Icon(Icons.Filled.Search, contentDescription = desc, modifier = size)
        "menu" -> Icon(Icons.Filled.MoreVert, contentDescription = desc, modifier = size)
        "back" -> Icon(Icons.Filled.ArrowBack, contentDescription = desc, modifier = size)
        "forward" -> Icon(Icons.Filled.ArrowForward, contentDescription = desc, modifier = size)
        "newtab" -> Icon(Icons.Filled.Add, contentDescription = desc, modifier = size)
        "refresh" -> Icon(Icons.Filled.Refresh, contentDescription = desc, modifier = size)
        "bookmarks" -> Icon(Icons.Filled.Star, contentDescription = desc, modifier = size)
        "history" -> Icon(Icons.Filled.DateRange, contentDescription = desc, modifier = size)
        "reader" -> Icon(Icons.Filled.Edit, contentDescription = desc, modifier = size)
        "translate" -> Icon(Icons.Filled.Send, contentDescription = desc, modifier = size)
        "settings" -> Icon(Icons.Filled.Settings, contentDescription = desc, modifier = size)
        "downloads" -> Icon(
            painter = painterResource(R.drawable.ic_stat_download),
            contentDescription = desc,
            modifier = size
        )
        "adblock" -> Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_shield_24),
            contentDescription = desc,
            modifier = size
        )
        else -> Icon(Icons.Filled.MoreVert, contentDescription = desc, modifier = size)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun DownloadBar(task: Task, title: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val statusText = when (task.status) {
        TaskStatus.QUEUED -> "Waiting"
        TaskStatus.PAUSED -> "Paused"
        TaskStatus.RUNNING -> "Downloading " + com.suhub.app.Format.percent(task.progress)
        TaskStatus.DONE -> "Downloaded"
        TaskStatus.FAILED -> "Failed"
        TaskStatus.CANCELLED -> "Cancelled"
    }
    Surface(
        shape = RoundedCornerShape(Tokens.Radius16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.Space12.dp, vertical = Tokens.Space4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(start = Tokens.Space12.dp, end = Tokens.Space4.dp, top = Tokens.Space8.dp, bottom = Tokens.Space8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusText,
                        color = if (task.status == TaskStatus.DONE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        modifier = Modifier.size(Tokens.Icon20.dp)
                    )
                }
            }
            if (task.status == TaskStatus.RUNNING) {
                SmoothProgress(
                    progress = task.progress,
                    modifier = Modifier.padding(end = Tokens.Space8.dp),
                    thickness = 4
                )
            }
        }
    }
}
