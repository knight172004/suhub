package com.suhub.app.browser

import android.annotation.SuppressLint
import android.content.Context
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
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.suhub.app.Prefs
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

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
    private var container: FrameLayout? = null
    private var attached = false
    private var disposed = false
    val tabs: List<BrowserTab> get() = tabList
    override val appContext: Context get() = app
    override val hostRules: Set<String> get() = hosts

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
        if (disposed || attached) return
        attached = true
        container = frame
        val restored = BrowserStore.session(app)
        if (restored.isNotEmpty()) {
            restored.take(BrowserStore.MAX_TABS).forEach { saved ->
                val tab = BrowserTab(UUID.randomUUID().toString(), false, saved.url)
                tab.title = saved.title
                tab.loading = true
                pageUrls[tab.id] = saved.url
                tabList.add(tab)
                val web = ensureView(tab)
                web.loadUrl(saved.url)
            }
            activeId = tabList.first().id
        } else {
            val tab = BrowserTab(UUID.randomUUID().toString(), false, null)
            tabList.add(tab)
            activeId = tab.id
        }
        syncVisibility()
        applyCookieMode()
    }

    fun dispose() {
        if (disposed) return
        saveSession()
        disposed = true
        views.values.toList().forEach { destroyView(it) }
        views.clear()
        pageUrls.clear()
        tabList.clear()
        container = null
        attached = false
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
        settings.blockNetworkImage = !SitePerms.images(app, host)
        settings.setGeolocationEnabled(true)
        settings.domStorageEnabled = true
        settings.databaseEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.allowFileAccessFromFileURLs = false
        settings.allowUniversalAccessFromFileURLs = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.mediaPlaybackRequiresUserGesture = false
        val desktop = Prefs.desktopMode(app)
        settings.userAgentString = UserAgentChoice.resolve(desktop, Prefs.customUserAgent(app), defaultUa)
        settings.useWideViewPort = desktop
        settings.loadWithOverviewMode = desktop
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
                onMeta = { raw -> onBridgeMeta(tab, raw) }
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
                        tab.title = title
                        saveSession()
                    }
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean = false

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
        pageUrls[tab.id] = url
    }

    override fun onPageStartedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean) {
        onMain {
            if (tab.url != url) {
                tab.url = url
                tab.blocked = 0
                tab.media = emptyList()
                tab.progress = 0
                tab.loading = true
                tab.title = ""
            }
            tab.canGoBack = canBack
            tab.canGoForward = canForward
        }
    }

    override fun onPageFinishedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean) {
        onMain {
            if (tab.url != url) tab.url = url
            tab.canGoBack = canBack
            tab.canGoForward = canForward
            tab.loading = false
            tab.progress = 100
            if (!tab.isPrivate) {
                BrowserStore.addHistory(app, url, tab.title)
                BrowserStore.addSite(app, BrowserUrl.hostOf(url))
                dataVersion += 1
            }
            saveSession()
        }
    }

    override fun onVisited(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean) {
        onMain {
            if (url.isNotEmpty() && BrowserUrl.isHttp(url) && tab.url != url) tab.url = url
            tab.canGoBack = canBack
            tab.canGoForward = canForward
        }
    }

    override fun onBlockedRequest(tab: BrowserTab) {
        onMain { tab.blocked += 1 }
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
        val shieldOn = Prefs.isShieldOn(app, BrowserUrl.hostOf(page))
        val noise = Prefs.fingerprintNoise(app)
        try {
            web.evaluateJavascript(BrowserScripts.pageScript(shieldOn, noise), null)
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
                if (id == activeId && tab.url != null) web.reload()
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
            if (tab.url != null) views[tab.id]?.reload()
        }
    }

    fun onUserAgentChanged() {
        applyAllViews()
        dataVersion += 1
        showNotice("User agent updated")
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
            showNotice("Eight tabs at most")
            return null
        }
        val tab = BrowserTab(UUID.randomUUID().toString(), isPrivate, url)
        tabList.add(tab)
        activeId = tab.id
        if (url != null && BrowserUrl.isHttp(url)) {
            pageUrls[tab.id] = url
            tab.loading = true
            val web = ensureView(tab)
            applySettings(web, url)
            web.loadUrl(url)
        }
        if (attached) {
            syncVisibility()
            applyCookieMode()
        }
        saveSession()
        return tab
    }

    fun selectTab(id: String) {
        if (tabList.none { it.id == id }) return
        activeId = id
        val tab = activeTab()
        val pendingUrl = tab?.url
        if (tab != null && pendingUrl != null && !views.containsKey(tab.id)) {
            val web = ensureView(tab)
            applySettings(web, pendingUrl)
            web.loadUrl(pendingUrl)
        }
        syncVisibility()
        applyCookieMode()
        saveSession()
    }

    fun closeTab(id: String) {
        val index = tabList.indexOfFirst { it.id == id }
        if (index < 0) return
        tabList.removeAt(index)
        views.remove(id)?.let { destroyView(it) }
        pageUrls.remove(id)
        if (tabList.isEmpty()) {
            val tab = BrowserTab(UUID.randomUUID().toString(), false, null)
            tabList.add(tab)
            activeId = tab.id
        } else if (activeId == id) {
            activeId = tabList[minOf(index, tabList.size - 1)].id
        }
        if (attached) {
            syncVisibility()
            applyCookieMode()
        }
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
        pageUrls[tab.id] = url
        tab.url = url
        tab.title = ""
        tab.blocked = 0
        tab.media = emptyList()
        tab.loading = true
        val web = ensureView(tab)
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

    fun back(tab: BrowserTab): Boolean {
        val web = views[tab.id] ?: return false
        if (!web.canGoBack()) return false
        web.goBack()
        web.post { refreshNav(tab) }
        return true
    }

    fun forward(tab: BrowserTab) {
        val web = views[tab.id] ?: return
        if (!web.canGoForward()) return
        web.goForward()
        web.post { refreshNav(tab) }
    }

    fun reload(tab: BrowserTab) {
        val web = views[tab.id] ?: return
        tab.loading = true
        web.reload()
    }

    fun stop(tab: BrowserTab) {
        val web = views[tab.id] ?: return
        web.stopLoading()
        tab.loading = false
    }

    private fun refreshNav(tab: BrowserTab) {
        val web = views[tab.id] ?: return
        tab.canGoBack = web.canGoBack()
        tab.canGoForward = web.canGoForward()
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
        val showWeb = active != null && active.url != null && attached
        views.forEach { (id, web) ->
            web.visibility = if (showWeb && id == activeId) View.VISIBLE else View.GONE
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

    private fun sessionTabs(): List<SessionTab> =
        tabList.filter { !it.isPrivate && it.url != null && BrowserUrl.isHttp(it.url) }
            .map { SessionTab(it.url ?: "", it.title) }

    private fun saveSession() {
        if (disposed) return
        BrowserStore.saveSession(app, sessionTabs())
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

    companion object {
        private const val BRIDGE = "SuhubBridge"
    }
}
