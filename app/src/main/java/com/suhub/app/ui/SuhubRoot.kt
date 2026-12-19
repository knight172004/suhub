package com.suhub.app.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.AppLock
import com.suhub.app.BackNav
import com.suhub.app.BrowserQueue
import com.suhub.app.Lane
import com.suhub.app.Queues
import com.suhub.app.NotifPermission
import com.suhub.app.Playback
import com.suhub.app.Prefs
import com.suhub.app.Queue
import com.suhub.app.TaskStatus
import com.suhub.app.ShareHandoff
import com.suhub.app.browser.BrowserHandoff
import com.suhub.app.R
import com.suhub.app.Tokens

private data class TabItem(val label: String, val icon: ImageVector)

private data class PlayRequest(
    val items: List<PlayerItem>,
    val index: Int,
    val requestId: Long
)

@Composable
fun SuhubRoot() {
    val context = LocalContext.current
    val browserController = remember { com.suhub.app.browser.BrowserController(context) }
    androidx.compose.runtime.DisposableEffect(browserController) {
        onDispose { browserController.dispose() }
    }
    var themeMode by remember { mutableStateOf(Prefs.themeMode(context)) }
    val locked by AppLock.locked.collectAsState()
    var tabIndex by rememberSaveable { mutableStateOf(0) }
    var tabHistory by remember { mutableStateOf<List<Int>>(emptyList()) }
    var play by remember { mutableStateOf<PlayRequest?>(null) }
    val nowPlaying by Playback.nowPlaying.collectAsState()
    val queueState by Queue.state.collectAsState()
    val browserQueueState by BrowserQueue.state.collectAsState()
    // The badge counts both download systems; each keeps its own queue.
    val activeDownloads = (queueState.tasks + browserQueueState.tasks)
        .count { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }
    var downloadsLane by rememberSaveable { mutableStateOf(Lane.APP.id) }
    val downloadBanner by com.suhub.app.browser.DownloadFeed.banner.collectAsState()
    LaunchedEffect(downloadBanner?.taskId) {
        // A browser download opens the browser lane so its row is visible in Downloads.
        if (downloadBanner != null) downloadsLane = Lane.BROWSER.id
    }
    val shared by ShareHandoff.pending.collectAsState()
    val viewUrl by ShareHandoff.view.collectAsState()
    fun switchTab(next: Int) {
        if (next == tabIndex) return
        tabHistory = BackNav.pushTab(tabHistory, tabIndex)
        tabIndex = next
    }
    LaunchedEffect(shared) {
        if (shared != null) switchTab(0)
    }
    LaunchedEffect(viewUrl) {
        val url = viewUrl
        if (url != null) {
            BrowserHandoff.request(url)
            switchTab(2)
            ShareHandoff.clearView()
        }
    }
    val libraryIcon = ImageVector.vectorResource(R.drawable.ic_library_24)
    val tabs = listOf(
        TabItem("Home", Icons.Filled.Home),
        TabItem("Downloads", Icons.Filled.List),
        TabItem("Browser", Icons.Filled.Search),
        TabItem("Library", libraryIcon),
        TabItem("Tools", Icons.Filled.Build)
    )

    val motionOn = com.suhub.app.Motion.allowed(
        Prefs.reduceMotion(context),
        com.suhub.app.Motion.systemAnimations(context)
    )
    val rootBackEnabled = !locked && play == null && (tabIndex != 0 || tabHistory.isNotEmpty())
    BackHandler(enabled = rootBackEnabled) {
        when (BackNav.decide(false, false, tabIndex, tabHistory)) {
            BackNav.Action.BACK_TAB -> {
                val (rest, previous) = BackNav.popTab(tabHistory)
                tabHistory = rest
                if (previous != null) tabIndex = previous
            }
            BackNav.Action.GO_HOME -> tabIndex = 0
            else -> Unit
        }
    }
    if (locked) {
        BackHandler(enabled = true) { }
    }
    SuhubTheme(mode = themeMode, motion = motionOn) {
        NotificationAsk()
        if (locked) {
            AppLockScreen()
        }
        if (!locked) Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    Column {
                        val now = nowPlaying
                        if (now != null && play == null) {
                            MiniPlayerStrip(
                                title = now.title,
                                isPlaying = now.isPlaying,
                                onOpen = {
                                    play = PlayRequest(now.items, now.index, Playback.sessionId)
                                },
                                onToggle = { Playback.toggle() },
                                onStop = { Playback.stop(context) }
                            )
                        }
                        // In the browser tab its own editable toolbar is the only bottom bar.
                        if (tabIndex != 2) {
                            SuhubBottomBar(tabs = tabs, selected = tabIndex, badgeCount = activeDownloads, onSelect = { switchTab(it) })
                        }
                    }
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    val playNow: (List<PlayerItem>, Int) -> Unit = { items, index ->
                        play = PlayRequest(items, index, System.nanoTime())
                    }
                    val openUrl: (String) -> Unit = { url ->
                        BrowserHandoff.request(url)
                        switchTab(2)
                    }
                    val openTool: (String) -> Unit = { id ->
                        ToolsHandoff.open(id)
                        switchTab(4)
                    }
                    val playOne: (com.suhub.app.Task) -> Unit = { task ->
                        play = PlayRequest(listOf(task.toPlayerItem()), 0, System.nanoTime())
                    }
                    val render: @Composable (Int) -> Unit = { index ->
                    when (index) {
                        0 -> HomeScreen(
                            onOpenBrowser = { switchTab(2) },
                            onOpenBrowserUrl = openUrl,
                            onOpenTool = openTool,
                            onPlayFile = playOne
                        )
                        1 -> DownloadsScreen(
                            onPlay = playNow,
                            onOpenBrowser = { switchTab(2) },
                            lane = Lane.of(downloadsLane),
                            onLaneChange = { downloadsLane = it.id }
                        )
                        2 -> BrowserScreen(browserController) { index ->
                            if (index == 1) downloadsLane = Lane.BROWSER.id
                            switchTab(index)
                        }
                        3 -> LibraryScreen(
                            onPlay = playNow,
                            onGoHome = { switchTab(0) },
                            onOpenBrowserUrl = openUrl,
                            onOpenTool = openTool,
                            onPlayFile = playOne
                        )
                        else -> ToolsScreen(
                            themeMode = themeMode,
                            onThemeModeChange = {
                                themeMode = it
                                Prefs.setThemeMode(context, it)
                            },
                            onOpenBrowser = { url ->
                                BrowserHandoff.request(url)
                                switchTab(2)
                            }
                        )
                    }
                    }
                    if (motionOn) {
                        Crossfade(targetState = tabIndex, animationSpec = tween(220), label = "main_tabs") { index ->
                            render(index)
                        }
                    } else {
                        render(tabIndex)
                    }
                }
            }
            val current = play
            if (current != null) {
                PlayerScreen(
                    items = current.items,
                    startIndex = current.index,
                    requestId = current.requestId,
                    onClose = { play = null }
                )
            }
        }
    }
}

/** Android 13+ asks once for notification permission, with the reason, and the app works either way. */
@Composable
private fun NotificationAsk() {
    val context = LocalContext.current
    var ask by remember { mutableStateOf(NotifPermission.shouldAsk(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    if (!ask) return
    AlertDialog(
        onDismissRequest = {
            Prefs.setNotifAsked(context)
            ask = false
        },
        title = { Text("Download notifications") },
        text = {
            Text("Suhub shows download progress and finished files in the notification shade. Without it downloads still run, you just will not see progress there.")
        },
        confirmButton = {
            TextButton(onClick = {
                Prefs.setNotifAsked(context)
                ask = false
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text("Allow") }
        },
        dismissButton = {
            TextButton(onClick = {
                Prefs.setNotifAsked(context)
                ask = false
            }) { Text("Not now") }
        }
    )
}

@Composable
private fun MiniPlayerStrip(
    title: String,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onStop: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Tokens.Space16.dp, end = Tokens.Space16.dp, bottom = Tokens.Space8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(Tokens.Radius20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Tokens.Row.dp)
                    .clickable(onClick = onOpen)
                    .padding(start = Tokens.Space16.dp, end = Tokens.Space4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onToggle) {
                    if (isPlaying) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pause_24),
                            contentDescription = "Pause",
                            modifier = Modifier.size(Tokens.Icon24.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play",
                            modifier = Modifier.size(Tokens.Icon24.dp)
                        )
                    }
                }
                IconButton(onClick = onStop) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Stop playback",
                        modifier = Modifier.size(Tokens.Icon24.dp)
                    )
                }
            }
        }
    }
}

/** A floating pill bar detached from the bottom edge, with the active tab highlighted. */
@Composable
private fun SuhubBottomBar(tabs: List<TabItem>, selected: Int, badgeCount: Int, onSelect: (Int) -> Unit) {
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
                    .padding(horizontal = Tokens.Space8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, tab ->
                    val active = index == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(vertical = Tokens.Space8.dp)
                            .clip(RoundedCornerShape(Tokens.Radius20.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            )
                            .selectable(selected = active, onClick = { onSelect(index) }),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (active) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(Tokens.Icon24.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                                color = if (active) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                        if (index == 1 && badgeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = Tokens.Space4.dp, end = Tokens.Space8.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
