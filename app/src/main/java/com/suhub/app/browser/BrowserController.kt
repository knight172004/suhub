package com.suhub.app.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebResourceRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.suhub.app.Prefs
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

data class GuardPrompt(
    val tabId: String,
    val kind: GuardKind,
    val originalUrl: String,
    val destUrl: String,
    val originalHost: String,
    val destHost: String,
    val source: NavSource,
    val automatic: Boolean
)

data class ClosedTabs(
    val tabs: List<SessionTab>,
    val privateFlags: List<Boolean>,
    val indexes: List<Int>,
    val selected: String?
)

private class PendingNav(val url: String, val source: NavSource, val time: Long)

private class TabGuard {
    var lastTapUrl: String = ""
    var lastTapAt: Long = 0L
    var lastPopupUrl: String = ""
    var lastPopupAt: Long = 0L
    var approvedUrl: String = ""
    var approvedWildcard: Boolean = false
    var approvedAt: Long = 0L
    val pending = ArrayList<PendingNav>()
    val chain = ArrayDeque<ChainHop>()
}

/** Owns the WebViews, tabs, history, bookmarks, shield and media sniffing for the Browser tab. */
@SuppressLint("SetJavaScriptEnabled")
class BrowserController(private val context: Context) : BrowserHost {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val tabList = mutableStateListOf<BrowserTab>()
    private val views = HashMap<String, WebView>()
    private val pageUrls = ConcurrentHashMap<String, String>()
    private val hosts: Set<String> by lazy { loadHostlist() }
    private val defaultUa: String by lazy {
        try {
            WebSettings.getDefaultUserAgent(app)
        } catch (_: Throwable) {
            ""
        }
    }
    var activeId by mutableStateOf("")
    var dataVersion by mutableStateOf(0)
    var notice by mutableStateOf<String?>(null)
    var readerPage by mutableStateOf<ReaderPage?>(null)
    private val prompts = androidx.compose.runtime.mutableStateMapOf<String, GuardPrompt>()
    fun guardPromptForActive(): GuardPrompt? = prompts[activeId] ?: prompts.values.firstOrNull()
    var pickerOn by mutableStateOf(false)
    var pageImages by mutableStateOf<List<String>>(emptyList())
    var imagesLoading by mutableStateOf(false)
    var lastClosed by mutableStateOf<ClosedTabs?>(null)
    private val closedStack = ArrayDeque<ClosedTabs>()
    private val sessionWriter = Executors.newSingleThreadExecutor()
    @Volatile
    private var lastSavedSession: BrowserSession? = null
    private var capturingShot = false
    private val guardStates = HashMap<String, TabGuard>()
    private val tempViews = HashSet<WebView>()
    private val backGuard = BackGuard()
    private var container: FrameLayout? = null
    private var attached = false
    private var disposed = false
    val tabs: List<BrowserTab> get() = tabList
    override val appContext: Context get() = app
    override val hostRules: Set<String> get() = hosts

    init {
        try {
            Thread {
                try {
                    AdBlocker.warm(app)
                } catch (_: Throwable) {
                }
            }.start()
        } catch (_: Throwable) {
        }
    }

    fun activeTab(): BrowserTab? = tabList.firstOrNull { it.id == activeId } ?: tabList.firstOrNull()

    fun defaultUserAgent(): String = defaultUa

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private fun loadHostlist(): Set<String> {
        val sb = StringBuilder()
        for (i in 1..5) {
            try {
                app.assets.open("blocklist.$i").bufferedReader().use { sb.append(it.readText().trim()) }
            } catch (_: Throwable) {
            }
        }
        return Blocker.decodeBundled(sb.toString())
    }

    fun attach(frame: FrameLayout) {
        if (disposed) return
        attached = true
        container = frame
        if (tabList.isEmpty()) {
            val restored = BrowserStore.session(app)
            if (restored.tabs.isNotEmpty()) {
                // Restore every tab's state, but only build a WebView for the one on screen.
                restored.tabs.take(BrowserStore.MAX_TABS).forEach { saved ->
                    val tab = BrowserTab(UUID.randomUUID().toString(), false, saved.url)
                    tab.title = saved.title
                    tab.history.addAll(saved.history.ifEmpty { listOf(saved.url) })
                    tab.historyIndex = if (saved.historyIndex in tab.history.indices) saved.historyIndex else tab.history.size - 1
                    tab.needsReload = true
                    pageUrls[tab.id] = saved.url
                    tabList.add(tab)
                }
                val sel = restored.selected.coerceIn(0, tabList.size - 1)
                activeId = tabList[sel].id
            } else {
                val tab = BrowserTab(UUID.randomUUID().toString(), false, null)
                tabList.add(tab)
                activeId = tab.id
            }
        }
        views.forEach { (_, web) ->
            val parent = web.parent as? ViewGroup
            if (parent !== frame) {
                parent?.removeView(web)
                frame.addView(
                    web,
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                )
            }
        }
        ensureActiveView()
        syncVisibility()
        applyCookieMode()
    }

    fun dispose() {
        if (disposed) return
        try {
            saveSessionNow()
        } catch (_: Throwable) {
        }
        disposed = true
        tempViews.toList().forEach { destroyTempView(it) }
        tempViews.clear()
        views.values.toList().forEach { destroyView(it) }
        views.clear()
        pageUrls.clear()
        tabList.clear()
        guardStates.clear()
        prompts.clear()
        pickerOn = false
        container = null
        attached = false
        try {
            sessionWriter.shutdown()
        } catch (_: Throwable) {
        }
        try {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().flush()
        } catch (_: Throwable) {
        }
    }

    @Suppress("DEPRECATION")
    private fun applySettings(web: WebView?, url: String?) {
        if (web == null) return
        val host = BrowserUrl.hostOf(url)
        val settings = web.settings
        settings.javaScriptEnabled = SitePerms.javaScript(app, host)
        settings.blockNetworkImage = !SitePerms.images(app, host) || Prefs.imagesBlockedAll(app)
        settings.setGeolocationEnabled(true)
        settings.domStorageEnabled = true
        settings.databaseEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.allowFileAccessFromFileURLs = false
        settings.allowUniversalAccessFromFileURLs = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(true)
        settings.mediaPlaybackRequiresUserGesture = false
        val desktop = Prefs.desktopMode(app)
        settings.userAgentString = UserAgentChoice.resolve(desktop, Prefs.customUserAgent(app), defaultUa)
        settings.useWideViewPort = desktop
        settings.loadWithOverviewMode = desktop
        settings.textZoom = Prefs.pageTextZoom(app)
    }

    override fun applySiteSettings(web: WebView?, url: String?) {
        applySettings(web, url)
    }

    private fun ensureView(tab: BrowserTab): WebView {
        views[tab.id]?.let { return it }
        val web = WebView(context)
        applySettings(web, tab.url)
        web.setBackgroundColor(Color.TRANSPARENT)
        try {
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        } catch (_: Throwable) {
        }
        web.addJavascriptInterface(
            BrowserBridge(
                onMedia = { raw -> onBridgeMedia(tab, raw) },
                onReader = { raw -> onBridgeReader(raw) },
                onSnapshot = { raw -> onBridgeSnapshot(tab, raw) },
                onMeta = { raw -> onBridgeMeta(tab, raw) },
                onTap = { raw -> onBridgeTap(tab, raw) },
                onPopup = { raw, gesture -> onBridgePopup(tab, raw, gesture) },
                onMetaRefresh = { raw -> onBridgeMetaRefresh(tab, raw) },
                onPicked = { raw -> onBridgePicked(tab, raw) },
                onImages = { raw -> onBridgeImages(tab, raw) }
            ),
            BRIDGE
        )
        web.webViewClient = BrowserClient(this).bind(tab)
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onMain {
                    tab.progress = newProgress
                    tab.loading = newProgress < 100
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    onMain {
                        val actual = views[tab.id]?.url
                        if (actual == null || !blockedDestination(tab, actual)) {
                            tab.title = title
                            saveSession()
                        }
                    }
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (resultMsg == null) return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val temp = WebView(app)
                tempViews.add(temp)
                var handled = false
                var destroyed = false
                lateinit var timeout: Runnable
                fun destroyTemp() {
                    if (destroyed) return
                    destroyed = true
                    try {
                        main.removeCallbacks(timeout)
                    } catch (_: Throwable) {
                    }
                    destroyTempView(temp)
                }
                fun capture(url: String?) {
                    if (handled || url.isNullOrBlank() || !BrowserUrl.isHttp(url)) return
                    handled = true
                    onMain { handlePopupRequest(tab, url, isUserGesture) }
                    destroyTemp()
                }
                temp.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                        capture(request?.url?.toString())
                        return true
                    }

                    override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(v, url, favicon)
                        capture(url)
                    }
                }
                transport.webView = temp
                resultMsg.sendToTarget()
                timeout = Runnable {
                    if (!handled) handled = true
                    destroyTemp()
                }
                main.postDelayed(timeout, 2500L)
                return true
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                if (origin == null || callback == null) return
                val allowed = SitePerms.location(app, BrowserUrl.hostOf(origin))
                callback.invoke(origin, allowed, false)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val origin = try {
                    request.origin?.toString() ?: ""
                } catch (_: Throwable) {
                    ""
                }
                val allowed = SitePerms.media(app, BrowserUrl.hostOf(origin))
                if (!allowed) {
                    try { request.deny() } catch (_: Throwable) {}
                    return
                }
                val granted = try {
                    request.resources.filter {
                        it == PermissionRequest.RESOURCE_VIDEO_CAPTURE ||
                            it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                    }
                } catch (_: Throwable) {
                    emptyList()
                }
                try {
                    if (granted.isEmpty()) request.deny() else request.grant(granted.toTypedArray())
                } catch (_: Throwable) {
                    try { request.deny() } catch (_: Throwable) {}
                }
            }
        }
        web.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            if (url != null) {
                onMain { fileLink(tab, url, userAgent ?: "", contentDisposition, mimetype, contentLength) }
            }
        })
        views[tab.id] = web
        container?.addView(
            web,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        web.visibility = View.GONE
        return web
    }

    override fun pageUrlOf(tab: BrowserTab): String = pageUrls[tab.id] ?: ""

    override fun setPageUrl(tab: BrowserTab, url: String) {
        if (blockedDestination(tab, url)) return
        pageUrls[tab.id] = url
    }

    private fun blockedDestination(tab: BrowserTab, url: String): Boolean {
        val p = prompts[tab.id] ?: return false
        return p.destUrl == url && p.originalUrl != url
    }

    private fun noteHistory(tab: BrowserTab, url: String) {
        if (!BrowserUrl.isHttp(url)) return
        val existing = tab.history.indexOf(url)
        if (existing >= 0) {
            tab.historyIndex = existing
            return
        }
        while (tab.history.size > tab.historyIndex + 1) tab.history.removeAt(tab.history.size - 1)
        if (tab.history.lastOrNull() != url) tab.history.add(url)
        while (tab.history.size > 100) {
            tab.history.removeAt(0)
            if (tab.historyIndex > 0) tab.historyIndex--
        }
        tab.historyIndex = tab.history.size - 1
    }

    private fun syncFromWeb(tab: BrowserTab) {
        val web = views[tab.id] ?: return
        val u = web.url
        if (!u.isNullOrBlank() && BrowserUrl.isHttp(u) && !blockedDestination(tab, u)) {
            if (tab.url != u) tab.url = u
            pageUrls[tab.id] = u
        }
        val t = web.title
        if (!t.isNullOrBlank() && tab.title != t) tab.title = t
    }

    override fun onPageStartedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean) {
        onMain {
            backGuard.settle()
            if (pickerOn) pickerOn = false
            if (blockedDestination(tab, url)) {
                tab.canGoBack = canBack
                tab.canGoForward = canForward
                return@onMain
            }
            if (tab.url != url) {
                tab.url = url
                tab.showHome = false
                tab.blocked = 0
                tab.blockedRedirects = 0
                tab.blockedPopups = 0
                tab.media = emptyList()
                tab.progress = 0
                tab.loading = true
                tab.title = ""
            }
            // A new page drops the previous tap hint so a redirect after load stays automatic.
            guardStates[tab.id]?.let { g ->
                g.lastTapUrl = ""
                g.lastTapAt = 0L
            }
            noteHistory(tab, url)
            tab.canGoBack = canBack || tab.historyIndex > 0
            tab.canGoForward = canForward || tab.historyIndex < tab.history.size - 1
        }
    }

    override fun onPageFinishedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean) {
        onMain {
            backGuard.settle()
            if (blockedDestination(tab, url)) return@onMain
            if (tab.url != url) tab.url = url
            pageUrls[tab.id] = url
            tab.canGoBack = canBack || tab.historyIndex > 0
            tab.canGoForward = canForward || tab.historyIndex < tab.history.size - 1
            tab.loading = false
            tab.progress = 100
            if (!tab.isPrivate) {
                BrowserStore.addHistory(app, url, tab.title)
                BrowserStore.addSite(app, BrowserUrl.hostOf(url))
                dataVersion += 1
            }
            try {
                MediaDetector.onPageFinished(app, url, tab.title, uaForDetector(tab), tab.isPrivate)
            } catch (_: Throwable) {
            }
            saveSession()
        }
    }

    override fun onVisited(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean) {
        onMain {
            backGuard.settle()
            if (url.isNotEmpty() && BrowserUrl.isHttp(url) && !blockedDestination(tab, url)) {
                if (tab.url != url) tab.url = url
                pageUrls[tab.id] = url
                noteHistory(tab, url)
            }
            tab.canGoBack = canBack || tab.historyIndex > 0
            tab.canGoForward = canForward || tab.historyIndex < tab.history.size - 1
        }
    }

    override fun onBlockedRequest(tab: BrowserTab) {
        onMain { tab.blocked += 1 }
    }

    override fun blockAd(tab: BrowserTab?, url: String, pageUrl: String, isMainFrame: Boolean, accept: String?): AdBlocker.AdBlockHit? {
        val hit = try {
            AdBlocker.check(app, url, pageUrl, isMainFrame, accept)
        } catch (_: Throwable) {
            null
        } ?: return null
        try {
            AdBlocker.recordBlock(app, BrowserUrl.hostOf(pageUrl), url, hit)
        } catch (_: Throwable) {
        }
        if (tab != null) onMain { tab.blocked += 1 }
        return hit
    }

    fun setSiteAdRule(host: String, kind: AdSiteKind, action: AdSiteAction, permanent: Boolean) {
        if (host.isBlank()) return
        AdRules.set(app, host, kind, action, permanent)
        dataVersion += 1
        val what = if (kind == AdSiteKind.THIRD_PARTY) "Third-party" else "Site"
        val how = when (action) {
            AdSiteAction.ALLOW -> "allowed"
            AdSiteAction.BLOCK -> "blocked"
            AdSiteAction.DEFAULT -> "reset to default"
        }
        showNotice(what + " " + how + " for " + host)
        activeTab()?.let { tab ->
            if (BrowserUrl.hostOf(tab.url) == AdSiteRuleBook.normalizeHost(host) && tab.url != null) {
                reload(tab)
            }
        }
    }

    fun resetSiteAdRules(host: String) {
        if (host.isBlank()) return
        AdRules.resetSite(app, host)
        dataVersion += 1
        showNotice("Ad rules reset for " + host)
        activeTab()?.let { tab ->
            if (BrowserUrl.hostOf(tab.url) == AdSiteRuleBook.normalizeHost(host) && tab.url != null) reload(tab)
        }
    }

    fun startElementPicker(tab: BrowserTab) {
        val url = tab.url
        if (url == null || tab.showHome || !BrowserUrl.isHttp(url)) {
            showNotice("Open a site first")
            return
        }
        val host = BrowserUrl.hostOf(url)
        if (!SitePerms.javaScript(app, host)) {
            showNotice("Turn JavaScript on for this site to pick elements")
            return
        }
        val web = views[tab.id]
        if (web == null) {
            showNotice("Page is not ready")
            return
        }
        pickerOn = true
        try {
            web.evaluateJavascript(BrowserScripts.pickerScript(), null)
        } catch (_: Throwable) {
            pickerOn = false
            showNotice("Could not start the picker")
            return
        }
        showNotice("Tap an element to hide it")
    }

    fun cancelElementPicker() {
        pickerOn = false
        views.values.forEach { web ->
            try {
                web.evaluateJavascript(BrowserScripts.stopPickerScript(), null)
            } catch (_: Throwable) {
            }
        }
    }

    private fun onBridgePicked(tab: BrowserTab, raw: String) {
        val selector = ElementPicker.selectorFromJson(raw)
        val page = pageUrls[tab.id] ?: tab.url ?: ""
        val host = BrowserUrl.hostOf(page)
        val rule = if (selector != null) ElementPicker.ruleFor(host, selector) else null
        onMain {
            pickerOn = false
            if (selector == null || rule == null) {
                showNotice("Could not read that element")
                return@onMain
            }
            val added = try {
                AdBlocker.addCustomRule(app, rule)
            } catch (_: Throwable) {
                false
            }
            views[tab.id]?.let { web ->
                try {
                    web.evaluateJavascript(BrowserScripts.hideSelectorScript(selector), null)
                } catch (_: Throwable) {
                }
            }
            showNotice(if (added) "Element hidden on " + host else "Could not save the rule")
            dataVersion += 1
        }
    }

    private fun guardState(tab: BrowserTab): TabGuard = guardStates.getOrPut(tab.id) { TabGuard() }

    private fun recordHop(state: TabGuard, url: String, source: NavSource) {
        val now = System.currentTimeMillis()
        state.chain.addLast(ChainHop(url, source, now))
        while (state.chain.isNotEmpty() && now - state.chain.first().time > 30_000L) state.chain.removeFirst()
        if (state.chain.size > 12) state.chain.removeFirst()
    }

    private fun pendingSource(state: TabGuard, toUrl: String, now: Long): NavSource? {
        val key = BrowserUrl.pageKey(toUrl)
        var found: PendingNav? = null
        val it = state.pending.iterator()
        while (it.hasNext()) {
            val p = it.next()
            if (now - p.time > 10_000L) {
                it.remove()
                continue
            }
            if (found == null && (BrowserUrl.pageKey(p.url) == key || p.url == toUrl)) {
                found = p
                it.remove()
            }
        }
        return found?.source
    }

    private fun classifySource(tab: BrowserTab, toUrl: String, hasGesture: Boolean, now: Long, state: TabGuard): NavSource {
        if (toUrl.startsWith("javascript:", ignoreCase = true)) return NavSource.JAVASCRIPT_URL
        if (hasGesture) return NavSource.USER_TAP
        val pending = pendingSource(state, toUrl, now)
        if (pending != null) return pending
        // Only the exact link the user tapped counts as a tap. A redirect that fires right after
        // a tap (or right after a page loads) stays automatic and goes to the guard.
        if (state.lastTapAt > 0 && now - state.lastTapAt <= 900L && sameNavigation(state.lastTapUrl, toUrl)) {
            return NavSource.USER_TAP
        }
        return NavSource.HTTP_REDIRECT
    }

    private fun sameNavigation(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        val ka = BrowserUrl.pageKey(a)
        val kb = BrowserUrl.pageKey(b)
        return ka.isNotBlank() && ka == kb
    }

    private fun approveNext(tabId: String, url: String, wildcard: Boolean = false) {
        val state = guardStateById(tabId) ?: return
        state.approvedUrl = url
        state.approvedWildcard = wildcard
        state.approvedAt = System.currentTimeMillis()
    }

    private fun takeApproved(tabId: String, url: String): Boolean {
        val state = guardStateById(tabId) ?: return false
        val now = System.currentTimeMillis()
        if (state.approvedAt <= 0L || now - state.approvedAt > 15_000L) return false
        val ok = state.approvedWildcard || sameNavigation(state.approvedUrl, url)
        if (ok) {
            state.approvedWildcard = false
            state.approvedUrl = ""
            state.approvedAt = 0L
        }
        return ok
    }

    private fun guardStateById(tabId: String): TabGuard? =
        if (tabId.isEmpty()) null else guardStates.getOrPut(tabId) { TabGuard() }

    /**
     * Catches a navigation that reached the WebView without passing shouldOverrideUrlLoading
     * (a server redirect, a script location change or a meta refresh). Nothing changes on screen
     * until the guard has decided, and Ask mode waits for the user's answer.
     */
    override fun guardPageStart(tab: BrowserTab, url: String): Boolean {
        if (!BrowserUrl.isHttp(url)) return false
        if (takeApproved(tab.id, url)) return false
        if (prompts.containsKey(tab.id)) return true
        val intercepted = guardNavigation(tab, url, false)
        if (intercepted) {
            val web = views[tab.id]
            val original = tab.url
            if (web != null) {
                try {
                    web.stopLoading()
                } catch (_: Throwable) {
                }
                if (!original.isNullOrBlank() && BrowserUrl.isHttp(original) && original != url) {
                    approveNext(tab.id, original)
                    web.loadUrl(original)
                }
            }
        }
        return intercepted
    }

    override fun guardPromptOpen(tab: BrowserTab): Boolean = prompts.containsKey(tab.id)

    private fun destroyTempView(web: WebView) {
        tempViews.remove(web)
        try {
            web.stopLoading()
            web.removeAllViews()
            web.destroy()
        } catch (_: Throwable) {
        }
    }

    override fun guardNavigation(tab: BrowserTab, toUrl: String, hasGesture: Boolean): Boolean {
        if (approvedOnce.remove(toUrl)) return false
        if (prompts.containsKey(tab.id)) return true
        val from = pageUrls[tab.id] ?: tab.url ?: ""
        val state = guardState(tab)
        val now = System.currentTimeMillis()
        val source = classifySource(tab, toUrl, hasGesture, now, state)
        val originalHost = BrowserUrl.hostOf(from)
        val rule = if (originalHost.isNotEmpty()) {
            GuardRules.decision(app, originalHost, GuardKind.REDIRECT, now)
        } else {
            null
        }
        val request = GuardRequest(
            fromUrl = from,
            toUrl = toUrl,
            source = source,
            userGesture = hasGesture,
            mode = Prefs.guardMode(app),
            kind = GuardKind.REDIRECT,
            chain = state.chain.toList(),
            now = now,
            blockedHosts = hosts,
            rule = rule,
            isDownload = MediaClassifier.isDirectFile(toUrl, null)
        )
        val decision = RedirectGuard.decide(request)
        when (decision.verdict) {
            GuardVerdict.ALLOW -> {
                recordHop(state, toUrl, source)
                approveNext(tab.id, toUrl)
                return false
            }
            GuardVerdict.ASK -> {
                prompts[tab.id] = GuardPrompt(
                    tabId = tab.id,
                    kind = GuardKind.REDIRECT,
                    originalUrl = from,
                    destUrl = toUrl,
                    originalHost = decision.originalHost,
                    destHost = decision.destHost,
                    source = source,
                    automatic = source != NavSource.USER_TAP
                )
                return true
            }
            GuardVerdict.BLOCK -> {
                tab.blockedRedirects += 1
                showNotice("Redirect blocked")
                return true
            }
        }
    }

    private fun onBridgeTap(tab: BrowserTab, raw: String) {
        val url = raw.trim()
        if (url.isEmpty() || url.length > 2048) return
        onMain {
            val state = guardState(tab)
            state.lastTapUrl = url
            state.lastTapAt = System.currentTimeMillis()
        }
    }

    private fun onBridgePopup(tab: BrowserTab, raw: String, gesture: Boolean) {
        val url = raw.trim()
        if (!BrowserUrl.isHttp(url)) return
        onMain { handlePopupRequest(tab, url, gesture) }
    }

    private fun onBridgeMetaRefresh(tab: BrowserTab, raw: String) {
        val url = raw.trim()
        if (!BrowserUrl.isHttp(url)) return
        onMain { handleMetaRefresh(tab, url) }
    }

    private fun handleMetaRefresh(tab: BrowserTab, url: String) {
        if (prompts.containsKey(tab.id)) return
        val from = pageUrls[tab.id] ?: tab.url ?: ""
        val now = System.currentTimeMillis()
        val state = guardState(tab)
        val rule = GuardRules.decision(app, BrowserUrl.hostOf(from), GuardKind.REDIRECT, now)
        val request = GuardRequest(
            fromUrl = from,
            toUrl = url,
            source = NavSource.META_REFRESH,
            userGesture = false,
            mode = Prefs.guardMode(app),
            kind = GuardKind.REDIRECT,
            chain = state.chain.toList(),
            now = now,
            blockedHosts = hosts,
            rule = rule,
            isDownload = MediaClassifier.isDirectFile(url, null)
        )
        val decision = RedirectGuard.decide(request)
        when (decision.verdict) {
            GuardVerdict.ALLOW -> {
                recordHop(state, url, NavSource.META_REFRESH)
                navigateTo(tab, url)
            }
            GuardVerdict.ASK -> {
                prompts[tab.id] = GuardPrompt(
                    tabId = tab.id,
                    kind = GuardKind.REDIRECT,
                    originalUrl = from,
                    destUrl = url,
                    originalHost = decision.originalHost,
                    destHost = decision.destHost,
                    source = NavSource.META_REFRESH,
                    automatic = true
                )
            }
            GuardVerdict.BLOCK -> {
                tab.blockedRedirects += 1
                showNotice("Redirect blocked")
            }
        }
    }

    private fun handlePopupRequest(tab: BrowserTab, url: String, userGesture: Boolean) {
        if (prompts.containsKey(tab.id)) return
        val from = pageUrls[tab.id] ?: tab.url ?: ""
        val now = System.currentTimeMillis()
        val state = guardState(tab)
        if (RedirectGuard.GuardDedupe.duplicatePopup(state.lastPopupUrl, state.lastPopupAt, url, now)) return
        state.lastPopupUrl = url
        state.lastPopupAt = now
        val rule = GuardRules.decision(app, BrowserUrl.hostOf(from), GuardKind.POPUP, now)
        val request = GuardRequest(
            fromUrl = from,
            toUrl = url,
            source = NavSource.SCRIPT_WINDOW_OPEN,
            userGesture = userGesture,
            mode = Prefs.guardMode(app),
            kind = GuardKind.POPUP,
            chain = state.chain.toList(),
            now = now,
            blockedHosts = hosts,
            rule = rule,
            isDownload = false
        )
        val decision = RedirectGuard.decide(request)
        when (decision.verdict) {
            GuardVerdict.ALLOW -> newTab(tab.isPrivate, url)
            GuardVerdict.ASK -> {
                prompts[tab.id] = GuardPrompt(
                    tabId = tab.id,
                    kind = GuardKind.POPUP,
                    originalUrl = from,
                    destUrl = url,
                    originalHost = decision.originalHost,
                    destHost = decision.destHost,
                    source = NavSource.SCRIPT_WINDOW_OPEN,
                    automatic = !userGesture
                )
            }
            GuardVerdict.BLOCK -> {
                tab.blockedPopups += 1
                showNotice("Pop-up blocked")
            }
        }
    }

    fun allowGuardPrompt(openInCurrent: Boolean, remember: Boolean) {
        val p = guardPromptForActive() ?: return
        prompts.remove(p.tabId)
        if (remember) GuardRules.set(app, p.originalHost, p.kind, GuardRuleAction.ALLOW, true)
        val tab = tabList.firstOrNull { it.id == p.tabId } ?: activeTab() ?: return
        if (tab.id != activeId) activeId = tab.id
        recordHop(guardState(tab), p.destUrl, p.source)
        val pending = RedirectPromptFlow.pending(tab.id, p.kind, p.originalUrl, p.destUrl, p.source, p.automatic)
        if (pending == null) {
            loadAccepted(tab, p.destUrl)
        } else if (openInCurrent) {
            val action = RedirectPromptFlow.confirmCurrent(pending)
            if (action is RedirectAction.LoadInCurrent) loadAccepted(tab, action.url)
        } else {
            val action = RedirectPromptFlow.confirmNewTab(pending)
            if (action is RedirectAction.OpenInNewTab) newTab(tab.isPrivate, action.url)
        }
        dataVersion += 1
    }

    private fun loadAccepted(tab: BrowserTab, url: String) {
        if (!BrowserUrl.isHttp(url)) return
        val web = views[tab.id] ?: ensureView(tab)
        approveNext(tab.id, url)
        applySettings(web, url)
        pageUrls[tab.id] = url
        tab.showHome = false
        tab.url = url
        tab.title = ""
        tab.loading = true
        noteHistory(tab, url)
        if (attached) {
            val parent = web.parent as? ViewGroup
            if (parent !== container) {
                parent?.removeView(web)
                container?.addView(
                    web,
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                )
            }
        }
        syncVisibility()
        web.loadUrl(url)
        applyCookieMode()
        saveSession()
    }

    fun blockGuardPrompt(remember: Boolean) {
        val p = guardPromptForActive() ?: return
        prompts.remove(p.tabId)
        if (remember) GuardRules.set(app, p.originalHost, p.kind, GuardRuleAction.BLOCK, true)
        val tab = tabList.firstOrNull { it.id == p.tabId }
        if (tab != null) {
            if (p.kind == GuardKind.POPUP) tab.blockedPopups += 1 else tab.blockedRedirects += 1
            val web = views[tab.id]
            val current = web?.url
            if (web != null && current != null && current != p.originalUrl && BrowserUrl.isHttp(current) &&
                BrowserUrl.isHttp(p.originalUrl)
            ) {
                try {
                    web.stopLoading()
                } catch (_: Throwable) {
                }
                loadAccepted(tab, p.originalUrl)
            }
        }
        showNotice(if (p.kind == GuardKind.POPUP) "Pop-up blocked" else "Redirect blocked")
        dataVersion += 1
    }

    fun setGuardMode(mode: GuardMode) {
        Prefs.setGuardMode(app, mode)
        dataVersion += 1
        showNotice("Redirect protection: " + mode.label)
    }

    fun setSiteGuardRule(host: String, kind: GuardKind, action: GuardRuleAction, permanent: Boolean) {
        if (host.isBlank()) return
        GuardRules.set(app, host, kind, action, permanent)
        dataVersion += 1
        val kindLabel = if (kind == GuardKind.POPUP) "Pop-up" else "Redirect"
        val actionLabel = if (action == GuardRuleAction.BLOCK) "blocked" else "allowed"
        showNotice("$kindLabel $actionLabel for $host")
    }

    fun resetSiteGuardRules(host: String) {
        if (host.isBlank()) return
        GuardRules.resetSite(app, host)
        dataVersion += 1
        showNotice("Rules reset for $host")
    }

    fun resetAllGuardRules() {
        GuardRules.resetAll(app)
        dataVersion += 1
        showNotice("All redirect and pop-up rules reset")
    }

    override fun onMediaFound(tab: BrowserTab, item: MediaItem, pageUrl: String) {
        if (pageUrl.isNotBlank()) SniffStore.record(pageUrl, item)
        try {
            MediaDetector.onPageUrl(app, item.url, pageUrl, tab.title, uaForDetector(tab), tab.isPrivate)
        } catch (_: Throwable) {
        }
        onMain {
            val updated = MediaClassifier.addMedia(tab.media, item)
            if (updated.size != tab.media.size) tab.media = updated
        }
    }

    override fun injectPageScripts(web: WebView, tab: BrowserTab) {
        val page = pageUrls[tab.id] ?: tab.url ?: ""
        val host = BrowserUrl.hostOf(page)
        val shieldOn = try {
            AdBlocker.blockingOnFor(app, host)
        } catch (_: Throwable) {
            Prefs.isShieldOn(app, host)
        }
        val noise = Prefs.fingerprintNoise(app)
        val mode = Prefs.guardMode(app).name
        var css = ""
        var scriptlets = "[]"
        if (shieldOn) {
            try {
                val ready = AdBlocker.engineIfReady(app)
                if (ready != null) {
                    css = AdBlocker.cosmeticCssFrom(ready, host, page)
                    scriptlets = AdBlocker.scriptletsJson(ready, host)
                } else {
                    Thread {
                        try {
                            AdBlocker.warm(app)
                        } catch (_: Throwable) {
                        }
                    }.start()
                }
            } catch (_: Throwable) {
            }
        }
        try {
            web.evaluateJavascript(BrowserScripts.pageScript(shieldOn, noise, mode, css, scriptlets), null)
        } catch (_: Throwable) {
        }
    }

    private fun onBridgeMedia(tab: BrowserTab, raw: String) {
        val url = raw.trim()
        if (!BrowserUrl.isHttp(url)) return
        val page = pageUrls[tab.id] ?: ""
        try {
            MediaDetector.onPageUrl(app, url, page, tab.title, uaForDetector(tab), tab.isPrivate)
        } catch (_: Throwable) {
        }
        val item = MediaClassifier.itemFor(url, page) ?: return
        onMediaFound(tab, item, page)
    }

    private fun onBridgeMeta(tab: BrowserTab, raw: String) {
        val page = pageUrls[tab.id] ?: tab.url ?: ""
        try {
            MediaDetector.onPageMeta(app, page, raw, uaForDetector(tab), tab.isPrivate)
        } catch (_: Throwable) {
        }
    }

    private fun uaForDetector(tab: BrowserTab): String = try {
        UserAgentChoice.resolve(Prefs.desktopMode(app), Prefs.customUserAgent(app), defaultUa)
    } catch (_: Throwable) {
        defaultUa
    }

    override fun userAgentFor(tab: BrowserTab): String = uaForDetector(tab)

    private fun onBridgeReader(raw: String) {
        val page = ReaderExtract.parsePayload(raw)
        onMain {
            readerPage = if (page.paragraphs.isEmpty()) {
                ReaderPage(
                    page.title.ifBlank { "Reader" },
                    listOf("No article text found on this page."),
                    emptyList()
                )
            } else page
        }
    }

    private fun onBridgeSnapshot(tab: BrowserTab, raw: String) {
        val ua = uaOf(tab)
        val fallbackUrl = tab.url ?: ""
        val fallbackTitle = tab.title
        Thread {
            try {
                val obj = JSONObject(raw)
                val base = obj.optString("base", "").ifBlank { fallbackUrl }
                val title = obj.optString("title", "")
                    .ifBlank { fallbackTitle }
                    .ifBlank { BrowserUrl.displayUrl(base) }
                    .ifBlank { "Saved page" }
                val htmlIn = obj.optString("html", "")
                val arr = obj.optJSONArray("images")
                val images = ArrayList<String>()
                if (arr != null) {
                    val n = minOf(arr.length(), 60)
                    for (i in 0 until n) {
                        val u = arr.optString(i, "")
                        images.add(if (BrowserUrl.isHttp(u)) u else "")
                    }
                }
                val html = OfflineSaver.inlineImages(app, base, htmlIn, images, ua)
                if (html.isBlank()) {
                    onMain { showNotice("Could not save page") }
                } else {
                    val saved = OfflineStore.save(app, title, base, html)
                    onMain {
                        showNotice("Saved offline: " + saved.title)
                        dataVersion += 1
                    }
                }
            } catch (_: Throwable) {
                onMain { showNotice("Could not save page") }
            }
        }.start()
    }

    fun requestReader(tab: BrowserTab) {
        readerPage = null
        val web = views[tab.id]
        if (web == null || tab.url == null) {
            readerPage = ReaderPage("Reader", listOf("Nothing to read on this tab."), emptyList())
            return
        }
        if (!SitePerms.javaScript(app, BrowserUrl.hostOf(tab.url))) {
            readerPage = ReaderPage(
                "Reader",
                listOf("Turn JavaScript on for this site to use Reader."),
                emptyList()
            )
            return
        }
        try {
            web.evaluateJavascript(BrowserScripts.readerScript(), null)
        } catch (_: Throwable) {
            readerPage = ReaderPage("Reader", listOf("Reader is not available here."), emptyList())
        }
    }

    fun requestSaveOffline(tab: BrowserTab) {
        val url = tab.url
        if (url == null) {
            showNotice("No page to save")
            return
        }
        if (!SitePerms.javaScript(app, BrowserUrl.hostOf(url))) {
            showNotice("Turn JavaScript on for this site to save offline")
            return
        }
        val web = views[tab.id]
        if (web == null) {
            showNotice("Could not save page")
            return
        }
        showNotice("Saving page…")
        try {
            web.evaluateJavascript(BrowserScripts.snapshotScript(), null)
        } catch (_: Throwable) {
            showNotice("Could not save page")
        }
    }

    fun siteSettingsChanged(host: String) {
        val clean = host.trim().lowercase()
        views.forEach { (id, web) ->
            val tab = tabList.firstOrNull { it.id == id } ?: return@forEach
            val url = pageUrls[id] ?: tab.url
            if (BrowserUrl.hostOf(url) == clean) {
                applySettings(web, url)
                if (id == activeId && tab.url != null) {
                    approveNext(id, "", wildcard = true)
                    web.reload()
                }
            }
        }
        dataVersion += 1
    }

    private fun applyAllViews() {
        views.forEach { (id, web) ->
            val tab = tabList.firstOrNull { it.id == id }
            applySettings(web, pageUrls[id] ?: tab?.url)
        }
        activeTab()?.let { tab ->
            if (tab.url != null) {
                approveNext(tab.id, "", wildcard = true)
                views[tab.id]?.reload()
            }
        }
    }

    fun onUserAgentChanged() {
        applyAllViews()
        dataVersion += 1
        showNotice("User agent updated")
    }

    fun setMediaAutoDetect(value: Boolean) {
        Prefs.setBrowserDetect(app, value)
        dataVersion += 1
        showNotice(if (value) "Media auto-detect on" else "Media auto-detect off")
        activeTab()?.let { tab -> if (tab.url != null) reload(tab) }
    }

    fun setPageTextZoom(percent: Int) {
        Prefs.setPageTextZoom(app, percent)
        val zoom = Prefs.pageTextZoom(app)
        views.values.forEach { web ->
            try {
                web.settings.textZoom = zoom
            } catch (_: Throwable) {
            }
        }
        dataVersion += 1
        showNotice("Page text " + Prefs.pageTextZoom(app) + "%")
    }

    fun setDesktopMode(value: Boolean) {
        Prefs.setDesktopMode(app, value)
        applyAllViews()
        dataVersion += 1
        showNotice(if (value) "Desktop mode on" else "Desktop mode off")
    }

    fun setFingerprintNoise(value: Boolean) {
        Prefs.setFingerprintNoise(app, value)
        dataVersion += 1
        activeTab()?.let { tab -> if (tab.url != null) reload(tab) }
        showNotice(if (value) "Fingerprint noise on" else "Fingerprint noise off")
    }

    fun deleteCookies(host: String) {
        val removed = CookieTools.deleteSite(host)
        dataVersion += 1
        showNotice(if (removed > 0) "Cookies deleted for " + host else "No cookies for " + host)
    }

    fun clearAllCookies() {
        CookieTools.clearAll()
        dataVersion += 1
        showNotice("All cookies cleared")
    }

    private fun uaOf(tab: BrowserTab): String = views[tab.id]?.settings?.userAgentString ?: ""

    private val probeInFlight = java.util.Collections.synchronizedSet(HashSet<String>())
    private val probedNotFile = java.util.Collections.synchronizedSet(HashSet<String>())
    private val approvedOnce = java.util.Collections.synchronizedSet(HashSet<String>())

    private data class ProbeResult(val download: Boolean, val mime: String?, val disposition: String?, val length: Long)

    /**
     * A file link with no extension (a 78 MB octet-stream direct link) looks like a normal
     * navigation to the WebView. For a user tap, check the response before loading it: a file
     * answer goes straight to the queue with the page's headers instead of a blank page.
     */
    override fun maybeDownload(tab: BrowserTab, url: String, userAgent: String, gesture: Boolean): Boolean {
        if (!gesture) return false
        if (MediaClassifier.extensionOf(url).isNotEmpty()) return false
        if (!looksLikeFileUrl(url)) return false
        if (probedNotFile.contains(url)) return false
        if (!probeInFlight.add(url)) return true
        val referer = pageUrls[tab.id] ?: tab.url ?: ""
        Thread {
            val result = try {
                probeResponse(tab, url, userAgent, referer)
            } catch (_: Throwable) {
                null
            }
            onMain {
                probeInFlight.remove(url)
                if (result != null && result.download) {
                    fileLink(tab, url, userAgent, result.disposition, result.mime, result.length)
                } else {
                    if (probedNotFile.size > 200) probedNotFile.clear()
                    probedNotFile.add(url)
                    val web = views[tab.id]
                    if (web != null) {
                        approvedOnce.add(url)
                        approveNext(tab.id, url)
                        tab.showHome = false
                        tab.loading = true
                        web.loadUrl(url)
                    } else {
                        navigateTo(tab, url)
                    }
                }
            }
        }.start()
        return true
    }

    private fun looksLikeFileUrl(url: String): Boolean {
        val u = url.lowercase(Locale.US)
        if (u.contains("download")) return true
        if (u.contains("/dl/") || u.contains("?dl=") || u.contains("&dl=")) return true
        if (u.contains("/get?") || u.contains("/get/")) return true
        if (u.contains("/file") || u.contains("/media") || u.contains("/stream") || u.contains("/video")) return true
        return u.contains("attachment") || u.contains("export")
    }

    private fun probeResponse(tab: BrowserTab, url: String, userAgent: String, referer: String): ProbeResult? {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            conn.setRequestProperty("Range", "bytes=0-0")
            if (userAgent.isNotBlank()) conn.setRequestProperty("User-Agent", userAgent)
            if (referer.isNotBlank()) conn.setRequestProperty("Referer", referer)
            if (!tab.isPrivate) {
                try {
                    val cookie = CookieManager.getInstance().getCookie(url) ?: ""
                    if (cookie.isNotBlank()) conn.setRequestProperty("Cookie", cookie)
                } catch (_: Throwable) {
                }
            }
            val code = conn.responseCode
            if (code != 200 && code != 206) return null
            val mime = conn.contentType?.substringBefore(';')?.trim()
            val disposition = conn.getHeaderField("Content-Disposition")
            var length = conn.contentLengthLong
            val range = conn.getHeaderField("Content-Range")
            if (range != null) {
                val total = range.substringAfterLast('/', "").trim().toLongOrNull()
                if (total != null && total > 0L) length = total
            }
            val lower = mime?.lowercase(Locale.US) ?: ""
            val isFile = MediaClassifier.isDirectFile(url, disposition, mime) ||
                lower == "application/octet-stream" || lower.startsWith("video/") || lower.startsWith("audio/")
            return ProbeResult(isFile, mime, disposition, if (length > 0L) length else 0L)
        } catch (_: Throwable) {
            return null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    override fun fileLink(
        tab: BrowserTab,
        url: String,
        userAgent: String,
        disposition: String?,
        mime: String?,
        length: Long
    ) {
        BrowserDownloads.fileLink(
            app,
            tab,
            url,
            userAgent.ifBlank { uaOf(tab) },
            disposition,
            mime,
            length
        ) { msg -> showNotice(msg) }
    }

    fun downloadMedia(tab: BrowserTab, item: MediaItem) {
        BrowserDownloads.media(app, tab, item, uaOf(tab)) { msg -> showNotice(msg) }
    }

    fun newTab(isPrivate: Boolean, url: String? = null): BrowserTab? {
        if (tabList.size >= BrowserStore.MAX_TABS) {
            showNotice("Tab limit reached (" + BrowserStore.MAX_TABS + ")")
            return null
        }
        val tab = BrowserTab(UUID.randomUUID().toString(), isPrivate, url)
        tab.lastUsed = System.currentTimeMillis()
        tabList.add(tab)
        activeId = tab.id
        if (url != null && BrowserUrl.isHttp(url)) {
            pageUrls[tab.id] = url
            tab.loading = true
            tab.showHome = false
            noteHistory(tab, url)
            val web = ensureView(tab)
            approveNext(tab.id, url)
            applySettings(web, url)
            web.loadUrl(url)
        } else {
            tab.needsReload = false
        }
        if (attached) {
            evictViews(tab.id)
            syncVisibility()
            applyCookieMode()
        }
        saveSession()
        return tab
    }

    private fun markUsed(tab: BrowserTab) {
        tab.lastUsed = System.currentTimeMillis()
    }

    /** Builds the WebView for the active tab when it has one missing or stale, then trims old views. */
    private fun ensureActiveView() {
        val tab = activeTab() ?: return
        markUsed(tab)
        val url = tab.url
        if (url != null && BrowserUrl.isHttp(url) && !tab.showHome) {
            if (!views.containsKey(tab.id) || tab.needsReload) {
                val web = ensureView(tab)
                applySettings(web, url)
                pageUrls[tab.id] = url
                tab.needsReload = false
                val parent = web.parent as? ViewGroup
                if (attached && parent !== container) {
                    parent?.removeView(web)
                    container?.addView(
                        web,
                        FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    )
                }
                tab.loading = true
                approveNext(tab.id, url)
                web.loadUrl(url)
            }
        }
        evictViews(tab.id)
        syncVisibility()
    }

    /** Keeps only a few live WebViews; the rest keep their URL, title and history and reload on return. */
    private fun evictViews(keepId: String) {
        if (views.size <= TabsModel.LIVE_VIEWS) return
        val candidates = views.keys.filter { it != keepId }
            .sortedBy { id -> tabList.firstOrNull { it.id == id }?.lastUsed ?: 0L }
        for (id in candidates) {
            if (views.size <= TabsModel.LIVE_VIEWS) break
            val web = views.remove(id) ?: continue
            destroyView(web)
            tabList.firstOrNull { it.id == id }?.needsReload = true
            prompts.remove(id)
        }
    }

    fun selectTab(id: String) {
        val target = tabList.firstOrNull { it.id == id } ?: return
        if (target.id == activeId) {
            syncVisibility()
            return
        }
        val previous = tabList.firstOrNull { it.id == activeId }
        if (previous != null && views.containsKey(previous.id)) syncFromWeb(previous)
        activeId = id
        markUsed(target)
        if (attached) {
            ensureActiveView()
            applyCookieMode()
        }
        saveSession()
    }

    fun closeTab(id: String) {
        val index = tabList.indexOfFirst { it.id == id }
        if (index < 0) return
        val tab = tabList[index]
        pushClosed(listOf(tab), listOf(index), tab.id)
        removeTabAt(tab, index)
    }

    fun closeOtherTabs(keepId: String) {
        val keep = tabList.firstOrNull { it.id == keepId } ?: return
        val closing = ArrayList<BrowserTab>()
        val indexes = ArrayList<Int>()
        for ((i, t) in tabList.withIndex()) {
            if (t.id != keep.id) {
                closing.add(t)
                indexes.add(i)
            }
        }
        if (closing.isEmpty()) return
        pushClosed(closing, indexes, keepId)
        closing.forEach { removeTabAt(it, tabList.indexOfFirst { x -> x.id == it.id }, createIfEmpty = false) }
        activeId = keep.id
        if (attached) {
            ensureActiveView()
            applyCookieMode()
        }
        saveSession()
    }

    fun closeAllTabs() {
        if (tabList.isEmpty()) return
        val closing = tabList.toList()
        val indexes = closing.indices.toList()
        pushClosed(closing, indexes, activeId)
        closing.forEach { removeTabAt(it, tabList.indexOfFirst { x -> x.id == it.id }, createIfEmpty = false) }
        val tab = BrowserTab(UUID.randomUUID().toString(), false, null)
        tabList.add(tab)
        activeId = tab.id
        if (attached) {
            ensureActiveView()
            applyCookieMode()
        }
        saveSession()
    }

    fun duplicateTab(id: String) {
        val src = tabList.firstOrNull { it.id == id } ?: return
        val url = src.url ?: return
        val copy = newTab(src.isPrivate, url) ?: return
        copy.title = src.title
        copy.history.clear()
        copy.history.addAll(src.history.ifEmpty { listOf(url) })
        copy.historyIndex = if (src.historyIndex in copy.history.indices) src.historyIndex else copy.history.size - 1
        saveSession()
    }

    private fun snapshotTab(tab: BrowserTab): SessionTab? {
        val url = tab.url ?: return if (tab.isStart) SessionTab("", tab.title) else null
        val history = tab.history.toList().ifEmpty { listOf(url) }
        var idx = tab.historyIndex
        if (idx !in history.indices) idx = history.indexOf(url)
        if (idx < 0) idx = history.size - 1
        return SessionTab(url, tab.title, history, idx)
    }

    private fun pushClosed(tabs: List<BrowserTab>, indexes: List<Int>, selected: String?) {
        val snaps = ArrayList<SessionTab>()
        val flags = ArrayList<Boolean>()
        val idxs = ArrayList<Int>()
        for ((i, tab) in tabs.withIndex()) {
            val snap = if (tab.isStart) SessionTab("", tab.title) else snapshotTab(tab) ?: continue
            snaps.add(snap)
            flags.add(tab.isPrivate)
            idxs.add(indexes.getOrElse(i) { 0 })
        }
        if (snaps.isEmpty()) return
        val group = ClosedTabs(snaps, flags, idxs, selected)
        closedStack.addLast(group)
        while (closedStack.size > TabsModel.UNDO_KEEP) closedStack.removeFirst()
        lastClosed = group
    }

    private fun removeTabAt(tab: BrowserTab, index: Int, createIfEmpty: Boolean = true) {
        if (index < 0) return
        val id = tab.id
        tabList.removeAt(index)
        views.remove(id)?.let { destroyView(it) }
        pageUrls.remove(id)
        guardStates.remove(id)
        prompts.remove(id)
        if (tab.id == activeId) {
            if (tabList.isEmpty()) {
                if (createIfEmpty) {
                    val fresh = BrowserTab(UUID.randomUUID().toString(), false, null)
                    tabList.add(fresh)
                    activeId = fresh.id
                } else {
                    activeId = ""
                }
            } else {
                activeId = tabList[minOf(index, tabList.size - 1)].id
            }
        }
        if (attached) {
            ensureActiveView()
            applyCookieMode()
        }
        saveSession()
    }

    /** Brings back the last closed tab or group where it was. */
    fun undoClose() {
        val group = closedStack.removeLastOrNull() ?: return
        if (tabList.size >= BrowserStore.MAX_TABS) {
            showNotice("Tab limit reached")
            return
        }
        var restored: BrowserTab? = null
        for ((i, snap) in group.tabs.withIndex()) {
            if (tabList.size >= BrowserStore.MAX_TABS) break
            val isPrivate = group.privateFlags.getOrElse(i) { false }
            val tab = if (snap.url.isBlank()) {
                BrowserTab(UUID.randomUUID().toString(), isPrivate, null)
            } else {
                BrowserTab(UUID.randomUUID().toString(), isPrivate, snap.url).also { t ->
                    t.title = snap.title
                    t.history.addAll(snap.history.ifEmpty { listOf(snap.url) })
                    t.historyIndex = if (snap.historyIndex in t.history.indices) snap.historyIndex else t.history.size - 1
                    t.needsReload = true
                    pageUrls[t.id] = snap.url
                    t.loading = true
                }
            }
            val at = group.indexes.getOrElse(i) { tabList.size }.coerceIn(0, tabList.size)
            tabList.add(at, tab)
            tab.lastUsed = System.currentTimeMillis()
            if (restored == null) restored = tab
        }
        val target = restored ?: return
        activeId = target.id
        if (attached) {
            ensureActiveView()
            applyCookieMode()
        }
        lastClosed = closedStack.lastOrNull()
        showNotice("Restored " + group.tabs.size + " tab" + (if (group.tabs.size == 1) "" else "s"))
        saveSession()
    }

    fun navigateInput(tab: BrowserTab, raw: String) {
        val target = BrowserUrl.normalizeInput(raw, Prefs.searchEngine(app))
        if (target.isBlank()) return
        navigateTo(tab, target)
    }

    fun navigateTo(tab: BrowserTab, url: String) {
        if (!BrowserUrl.isHttp(url)) return
        if (tab.id != activeId) activeId = tab.id
        if (MediaClassifier.isDirectFile(url, null)) {
            fileLink(tab, url, uaOf(tab), null, null, 0L)
            return
        }
        prompts.remove(tab.id)
        pageUrls[tab.id] = url
        recordHop(guardState(tab), url, NavSource.USER_TAP)
        tab.showHome = false
        tab.url = url
        tab.title = ""
        tab.blocked = 0
        tab.blockedRedirects = 0
        tab.blockedPopups = 0
        tab.media = emptyList()
        tab.loading = true
        noteHistory(tab, url)
        markUsed(tab)
        tab.needsReload = false
        val web = ensureView(tab)
        approveNext(tab.id, url)
        applySettings(web, url)
        syncVisibility()
        web.loadUrl(url)
        applyCookieMode()
        saveSession()
    }

    fun openInActive(url: String) {
        val tab = activeTab() ?: return
        navigateTo(tab, url)
    }

    fun loadHistoryAt(tab: BrowserTab, index: Int) {
        if (index !in tab.history.indices) return
        val url = tab.history[index]
        if (!BrowserUrl.isHttp(url)) return
        tab.historyIndex = index
        if (tab.id != activeId) activeId = tab.id
        pageUrls[tab.id] = url
        tab.showHome = false
        tab.url = url
        tab.title = ""
        tab.loading = true
        markUsed(tab)
        tab.needsReload = false
        val web = ensureView(tab)
        approveNext(tab.id, url)
        applySettings(web, url)
        syncVisibility()
        web.loadUrl(url)
        saveSession()
    }

    fun back(tab: BrowserTab): Boolean {
        if (tab.id != activeId) return true
        if (!backGuard.allow(tab.id, System.currentTimeMillis())) return true
        val web = views[tab.id]
        val hasPage = tab.url != null
        val canGoBack = hasPage && !tab.showHome && (web?.canGoBack() == true || tab.historyIndex > 0)
        return when (BrowserBack.decide(tab.showHome, hasPage, canGoBack)) {
            BackAction.GO_BACK -> {
                if (web != null && web.canGoBack()) {
                    tab.canGoBack = true
                    approveNext(tab.id, "", wildcard = true)
                    web.goBack()
                    web.post { refreshNav(tab) }
                    main.postDelayed({ backGuard.settle() }, 1000L)
                } else if (tab.historyIndex > 0) {
                    loadHistoryAt(tab, tab.historyIndex - 1)
                } else {
                    backGuard.settle()
                    showBrowserHome(tab)
                }
                true
            }
            BackAction.SHOW_HOME -> {
                backGuard.settle()
                showBrowserHome(tab)
                true
            }
            BackAction.STAY -> {
                backGuard.settle()
                true
            }
        }
    }

    /** True when Back can still step back in the active tab or show its browser home. */
    fun canStepBack(tab: BrowserTab): Boolean {
        if (tab.id != activeId) return false
        if (tab.url == null || tab.showHome) return false
        return views[tab.id]?.canGoBack() == true || tab.historyIndex > 0
    }

    /** Shows Suhub's start page over the active tab without closing or reloading it. */
    fun goHome() {
        activeTab()?.let { showBrowserHome(it) }
    }

    private fun showBrowserHome(tab: BrowserTab) {
        if (tab.url == null) return
        tab.showHome = true
        syncVisibility()
        saveSession()
    }

    fun forward(tab: BrowserTab) {
        if (tab.id != activeId) return
        val web = views[tab.id] ?: run { ensureActiveView(); views[tab.id] } ?: return
        val hasPage = tab.url != null
        val canForward = web.canGoForward() || tab.historyIndex < tab.history.size - 1
        if (!BrowserBack.forwardAllowed(tab.showHome, hasPage, canForward)) return
        if (web.canGoForward()) {
            approveNext(tab.id, "", wildcard = true)
            web.goForward()
            web.post { refreshNav(tab) }
        } else if (tab.historyIndex in 0 until tab.history.size - 1) {
            loadHistoryAt(tab, tab.historyIndex + 1)
        }
    }

    fun reload(tab: BrowserTab) {
        val url = tab.url
        val web = views[tab.id] ?: run {
            if (url != null && BrowserUrl.isHttp(url)) ensureActiveView()
            views[tab.id]
        } ?: return
        tab.loading = true
        if (url != null) applySettings(web, url)
        approveNext(tab.id, "", wildcard = true)
        web.reload()
    }

    fun stop(tab: BrowserTab) {
        val web = views[tab.id] ?: return
        web.stopLoading()
        tab.loading = false
    }

    private fun refreshNav(tab: BrowserTab) {
        val web = views[tab.id] ?: return
        tab.canGoBack = web.canGoBack() || tab.historyIndex > 0
        tab.canGoForward = web.canGoForward() || tab.historyIndex < tab.history.size - 1
    }

    fun toggleShield(tab: BrowserTab) {
        val host = BrowserUrl.hostOf(tab.url)
        if (host.isEmpty()) return
        val wasOn = Prefs.isShieldOn(app, host)
        Prefs.setShieldDisabled(app, host, wasOn)
        dataVersion += 1
        showNotice(if (wasOn) "Shield off for " + host else "Shield on for " + host)
        if (tab.url != null) reload(tab)
    }

    fun toggleBookmark() {
        val tab = activeTab() ?: return
        val url = tab.url ?: return
        if (!BrowserUrl.isHttp(url)) return
        val added = BrowserStore.toggleBookmark(app, url, tab.title)
        dataVersion += 1
        showNotice(if (added) "Bookmark added" else "Bookmark removed")
    }

    fun removeBookmark(url: String) {
        BrowserStore.removeBookmark(app, url)
        dataVersion += 1
        showNotice("Bookmark removed")
    }

    fun removeHistory(url: String) {
        BrowserStore.removeHistory(app, url)
        dataVersion += 1
    }

    fun clearHistory() {
        BrowserStore.clearHistory(app)
        dataVersion += 1
    }

    fun showNotice(text: String) {
        notice = text
    }

    private fun syncVisibility() {
        val active = activeTab()
        val showWeb = active != null && active.url != null && !active.showHome && attached
        views.forEach { (id, web) ->
            val visible = showWeb && id == activeId
            web.visibility = if (visible) View.VISIBLE else View.GONE
            // A hidden tab must not keep rendering or running its timers in the background.
            try {
                if (visible) web.onResume() else web.onPause()
            } catch (_: Throwable) {
            }
        }
    }

    private fun applyCookieMode() {
        val private = activeTab()?.isPrivate == true
        try {
            CookieManager.getInstance().setAcceptCookie(!private)
            if (!private) CookieManager.getInstance().flush()
        } catch (_: Throwable) {
        }
    }

    private fun buildSession(): BrowserSession {
        val saved = ArrayList<SessionTab>()
        var selected = 0
        for (tab in tabList) {
            val u = tab.url
            if (tab.isPrivate || u == null || !BrowserUrl.isHttp(u)) continue
            if (tab.id == activeId) selected = saved.size
            val history = tab.history.toList().ifEmpty { listOf(u) }
            var idx = tab.historyIndex
            if (idx !in history.indices) idx = history.indexOf(u)
            if (idx < 0) idx = history.size - 1
            saved.add(SessionTab(u, tab.title, history, idx))
            if (saved.size >= BrowserStore.MAX_TABS) break
        }
        return BrowserSession(saved, selected)
    }

    private fun saveSession() {
        if (disposed) return
        val session = buildSession()
        if (session == lastSavedSession) return
        lastSavedSession = session
        try {
            sessionWriter.execute {
                try {
                    BrowserStore.saveSession(app, session)
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun saveSessionNow() {
        val session = buildSession()
        lastSavedSession = session
        try {
            BrowserStore.saveSession(app, session)
        } catch (_: Throwable) {
        }
    }

    private fun destroyView(web: WebView) {
        try {
            web.stopLoading()
            web.setDownloadListener(null)
            (web.parent as? ViewGroup)?.removeView(web)
            web.removeAllViews()
            web.destroy()
        } catch (_: Throwable) {
        }
    }


    // ---- Page tools: images list, translation, scrolling screenshot ----

    fun requestPageImages(tab: BrowserTab) {
        val url = tab.url
        if (url == null || tab.showHome || !BrowserUrl.isHttp(url)) {
            showNotice("Open a page first")
            return
        }
        if (!SitePerms.javaScript(app, BrowserUrl.hostOf(url))) {
            showNotice("Turn JavaScript on for this site to list images")
            return
        }
        val web = views[tab.id] ?: run { ensureActiveView(); views[tab.id] }
        if (web == null) {
            showNotice("Page is not ready")
            return
        }
        imagesLoading = true
        pageImages = emptyList()
        try {
            web.evaluateJavascript(BrowserScripts.imagesScript(), null)
        } catch (_: Throwable) {
            imagesLoading = false
            showNotice("Could not list images")
        }
    }

    private fun onBridgeImages(tab: BrowserTab, raw: String) {
        val out = ArrayList<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val u = arr.optString(i, "").trim()
                if (BrowserUrl.isHttp(u) && u.length < 2048 && !out.contains(u)) out.add(u)
                if (out.size >= 300) break
            }
        } catch (_: Throwable) {
        }
        onMain {
            if (tab.id == activeId || tabList.none { it.id == activeId }) {
                pageImages = out
            }
            imagesLoading = false
        }
    }

    fun translatePage(tab: BrowserTab, lang: String) {
        val url = tab.url
        if (url == null || !BrowserUrl.isHttp(url)) {
            showNotice("Open a page first")
            return
        }
        val target = TranslationUrl.build(url, lang)
        if (target.isEmpty()) {
            showNotice("Could not translate this page")
            return
        }
        Prefs.setTranslateLang(app, lang)
        navigateTo(tab, target)
        showNotice("Translated to " + TranslationUrl.languageLabel(lang))
    }

    fun captureScrollingShot(tab: BrowserTab) {
        if (capturingShot) return
        val url = tab.url
        if (url == null || !BrowserUrl.isHttp(url) || tab.showHome) {
            showNotice("Open a page first")
            return
        }
        val web = views[tab.id] ?: run { ensureActiveView(); views[tab.id] }
        if (web == null) {
            showNotice("Page is not ready")
            return
        }
        if (web.width <= 0 || web.height <= 0) {
            showNotice("Page is not ready")
            return
        }
        capturingShot = true
        showNotice("Capturing screenshot…")
        try {
            web.evaluateJavascript(BrowserScripts.docHeightScript()) { raw ->
                val docHeight = raw?.trim()?.trim('"')?.toDoubleOrNull()?.toInt() ?: 0
                val viewport = web.height.coerceAtLeast(1)
                val total = ScrollShot.totalHeight(docHeight)
                val offsets = ScrollShot.offsets(docHeight, viewport)
                if (total <= 0 || offsets.isEmpty()) {
                    capturingShot = false
                    showNotice("Could not capture this page")
                    return@evaluateJavascript
                }
                val width = web.width.coerceAtLeast(1)
                val big = try {
                    Bitmap.createBitmap(width, total, Bitmap.Config.ARGB_8888)
                } catch (_: Throwable) {
                    null
                }
                if (big == null) {
                    capturingShot = false
                    showNotice("Not enough memory for a tall screenshot")
                    return@evaluateJavascript
                }
                val canvas = Canvas(big)
                var index = 0
                fun finish() {
                    try {
                        web.evaluateJavascript(BrowserScripts.scrollToScript(0), null)
                    } catch (_: Throwable) {
                    }
                    Thread {
                        val path = ScreenshotSaver.save(app, big, BrowserUrl.hostOf(url).ifBlank { "page" })
                        try {
                            big.recycle()
                        } catch (_: Throwable) {
                        }
                        onMain {
                            capturingShot = false
                            if (path != null) showNotice("Screenshot saved: " + path) else showNotice("Could not save the screenshot")
                        }
                    }.start()
                }
                fun next() {
                    if (disposed || tab.id !in views) {
                        capturingShot = false
                        try {
                            big.recycle()
                        } catch (_: Throwable) {
                        }
                        return
                    }
                    if (index >= offsets.size) {
                        finish()
                        return
                    }
                    val offset = offsets[index]
                    try {
                        web.evaluateJavascript(BrowserScripts.scrollToScript(offset), null)
                    } catch (_: Throwable) {
                    }
                    main.postDelayed({
                        try {
                            val viewH = web.height.coerceAtLeast(1)
                            val rows = ScrollShot.rowsFor(offset, viewH, total)
                            if (rows > 0) {
                                val shot = Bitmap.createBitmap(width, viewH, Bitmap.Config.ARGB_8888)
                                val c = Canvas(shot)
                                web.draw(c)
                                val crop = Bitmap.createBitmap(shot, 0, 0, width, rows.coerceAtMost(viewH))
                                canvas.drawBitmap(crop, 0f, offset.toFloat(), null)
                                crop.recycle()
                                shot.recycle()
                            }
                        } catch (_: Throwable) {
                        }
                        index++
                        showNotice("Capturing " + index + "/" + offsets.size)
                        main.postDelayed({ next() }, 60L)
                    }, 280L)
                }
                next()
            }
        } catch (_: Throwable) {
            capturingShot = false
            showNotice("Could not capture this page")
        }
    }

    // ---- Ad-blocking extras ----

    fun toggleBlockAllAds(host: String) {
        if (host.isBlank()) return
        val current = AdRules.action(app, host)
        val next = if (current == AdSiteAction.BLOCK) AdSiteAction.DEFAULT else AdSiteAction.BLOCK
        setSiteAdRule(host, AdSiteKind.SITE, next, true)
    }

    fun toggleImagesBlockedAll() {
        val next = !Prefs.imagesBlockedAll(app)
        Prefs.setImagesBlockedAll(app, next)
        applyAllViews()
        dataVersion += 1
        showNotice(if (next) "Images blocked on all sites" else "Images allowed again")
    }

    fun setTabBarPos(pos: String) {
        Prefs.setTabBarPos(app, pos)
        dataVersion += 1
    }

    fun setTabViewMode(mode: String) {
        Prefs.setTabViewMode(app, mode)
        dataVersion += 1
    }

    fun setSiteJavaScript(host: String, enabled: Boolean) {
        if (host.isBlank()) return
        SitePerms.setJavaScript(app, host, enabled)
        siteSettingsChanged(host)
        showNotice(if (enabled) "JavaScript on for " + host else "JavaScript off for " + host)
    }

    // ---- Downloads from the page ----

    fun downloadPageVideo(tab: BrowserTab) {
        BrowserDownloads.pageVideo(app, tab, uaOf(tab)) { msg -> showNotice(msg) }
    }

    fun downloadAllMedia(tab: BrowserTab) {
        val variantsOf = MediaDetector.resources.value.associate { r -> r.url to r.variants.map { v -> v.url } }
        val visible = MediaClassifier.withoutVariantChildren(tab.media, variantsOf)
        BrowserDownloads.batch(app, tab, visible, uaOf(tab)) { msg -> showNotice(msg) }
    }

    fun saveImages(tab: BrowserTab, urls: List<String>) {
        BrowserDownloads.images(app, tab, urls, uaOf(tab)) { msg -> showNotice(msg) }
    }

    companion object {
        private const val BRIDGE = "SuhubBridge"
    }
}
