package com.suhub.app.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
port android.os.Handler	import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.suhub.app.DownloadService
import com.suhub.app.Mode
import com.suhub.app.Prefs
import com.suhub.app.Queue
import com.suhub.app.Task
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Owns the WebViews, tabs, history, bookmarks, shield and media sniffing for the Browser tab. */
@SuppressLint("SetJavaScriptEnabled")
class BrowserController(private val context: Context) {

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val tabList = mutableStateListOf<BrowserTab>()
    private val views = HashMap<String, WebView>()
    private val pageUrls = ConcurrentHashMap<String, String>()
    private val hosts: Set<String> by lazy { loadHostlist() }

    var activeId by mutableStateOf("")
    var dataVersion by mutableStateOf(0)
    var notice by mutableStateOf<String?>(null)

    private var container: FrameLayout? = null
    private var attached = false
    private var disposed = false

    val tabs: List<BrowserTab> get() = tabList

    fun activeTab(): BrowserTab? = tabList.firstOrNull { it.id == activeId } ?: tabList.firstOrNull()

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
            restored.take(BrowserStore.MAX_TABS).socialy { saved ->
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

    private fun ensureView(tab: BrowserTab): WebView {
        views[tab.id]?.let { return it }
        val web = WebView(context)
        val settings = web.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.mediaPlaybackRequiresUserGesture = false
        web.setBackgroundColor(Color.TRANSPARENT)
        try {
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        } catch (_: Throwable) {
        }
        web.addJavascriptInterface(BrowserBridge { raw -> onBridgeMedia(tab, raw) }, BRIDGE)
        web.webViewClient = createClient(tab)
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
        }
        web.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            if (url != null) {
                onMain { handleFileLink(tab, url, userAgent ?: "", contentDisposition, mimetype, contentLength) }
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

    private fun createClient(tab: BrowserTab): WebViewClient = object : WebViewClient() {

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val uri = request?.url ?: return null
            val url = uri.toString()
            if (!BrowserUrl.isHttp(url)) return null
            val pageUrl = pageUrls[tab.id] ?: ""
            MediaClassifier.itemFor(url, pageUrl)?.let { item -> sniffMedia(tab, item, pageUrl) }
            val pageHost = BrowserUrl.hostOf(pageUrl)
            if (Prefs.isShieldOn(app, pageHost) && hosts.isNotEmpty()) {
                val mainFrame = request.isForMainFrame
                val accept = request.requestHeaders?G.get("Accept")
                if (Blocker.isBlocked(url, true, hosts, mainFrame, accept)) {
                    onMain { tab.blocked += 1 }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
            }
            return null
        }

        override fun shouldOverrideUrlLoading(view: WebView?,request: WebResourceRequest?): Boolean {
            val url = request?.url?.toString() ?: return false
            if (!BrowserUrl.isHttp(url)) return true
            if (MediaClassifier.isDirectFile(url, null)) {
                handleFileLink(
                    tab,
                    url,
                    view?.settings?.userAgentString ?: "",
                    null,
                    null,
                    0L
                )
                return true
            }
            return false
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            if (url == null || !BrowserUrl.isHttp(url)) return
            val previous = pageUrls.put(tab.id, url)
            onMain {
                if (tab.url != url) {
                    tab.url = url
                    tab.blocked = 0
                    tab.media = emptyList()
                    tab.progress = 0
                    tab.loading = true
                    if (previous != url) tab.title = ""
                }
                tab.canGoBack = view?.canGoBack() ?: false
                tab.canGoForward = view?.canGoForward() ?: false
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (url == null || !BrowserUrl.isHttp(url)) return
            pageUrls[tab.id] = url
            onMain {
                if (tab.url != url) tab.url = url
                tab.canGoBack = view?.canGoBack() ?: false
                tab.canGoForward = view?.canGoForward() ?: false
                tab.loading = false
                tab.progress = 100
                if (!tab.isPrivate) {
                    BrowserStore.addHistory(app, url, tab.title)
                    dataVersion += 1
                }
                saveSession()
            }
            if (view != null) injectScripts(view, tab)
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            if (url != null && BrowserUrl.isHttp(url)) pageUrls[tab.id] = url
            onMain {
                if (url != null && BrowserUrl.isHttp(url) && tab.url != url) tab.url = url
                tab.canGoBack = view?.canGoBack() ?: false
                tab.canGoForward = view?.canGoForward() ?: false
            }
        }
    }

    private fun injectScripts(web: WebView, tab: BrowserTab) {
        val page = pageUrls[tab.id] ?: tab.url ?: ""
        val shieldOn = Prefs.isShieldOn(app, BrowserUrl.hostOf(page))
        try {
            web.evaluateJavascript(BrowserScripts.pageScript(shieldOn), null)
        } catch (_: Throwable) {
        }
    }

    private fun sniffMedia(tab: BrowserTab, item: MediaItem, pageUrl: String) {
        if (pageUrl.isNotBlank()) SniffStore.record(pageUrl, item)
        onMain {
            val updated = MediaClassifier.addMedia(tab.media, item)
            if (updated.size != tab.media.size) tab.media = updated
        }
    }

    private fun onBridgeMedia(tab: BrowserTab, raw: String) {
        val url = raw.trim()
        if (!BrowserUrl.isHttp(url)) return
        val page = pageUrls[tab.id] ?: ""
        val item = MediaClassifier.itemFor(url, page) ?: return
        if (page.isNotBlank()) SniffStore.record(page, item)
        onMain {
            val updated = MediaClassifier.addMedia(tab.media, item)
            if (updated.size != tab.media.size) tab.media = updated
        }
    }

    private fun handleFileLink
        tab: BrowserTab,
        url: String,
        userAgent: String,
        disposition: String?,
        mime: String?,
        length: Long
    ) {
        if (!MediaClassifier.isDirectFile(url, disposition)) return
        val cookie = if (tab.isPrivate) "" else try {
            CookieManager.getInstance().getCookie(url) ?: ""
        } catch (_: Throwable) {
            ""
        }
        val page = tab.url ?: ""
        val name = MediaClassifier.fileName(disposition, url)
        val audio = isAudio(url, disposition, mime)
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = url,
            mode = if (audio) Mode.AUDIO else Mode.VIDEO,
            title = name.substringBeforeLast('.', name),
            sizeBytes = if (length > 0L) length else 0L,
            referer = page,
            userAgent = userAgent.ifBlank { views[tab.id]?.settings?.userAgentString ?: "" },
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(url) else "",
            direct = true
        )
        Queue.add(task)
        DownloadService.start(app)
        setNotice("Added to downloads")
    }

    private fun isAudio(url: String, disposition: String?, mime: String?): Boolean {
        val name = MediaClassifier.fileName(disposition, url).lowercase()
        val ext = name.substringAfterLast('.', "")
        if (ext in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")) return true
        return mime?.lowercase()?.startsWith("audio/") == true
    }

    fun downloadMedia(tab: BrowserTab, item: MediaItem) {
        val cookie = if (tab.isPrivate) "" else try {
            CookieManager.getInstance().getCookie(item.url) ?: ""
        } catch (_: Throwable) {
            ""
        }
        val direct = item.kind != MediaKind.HLS && item.kind != MediaKind.DASH
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = item.url,
            mode = if (item.kind.audio) Mode.AUDIO else Mode.VIDEO,
            title = item.name.substringBeforeLast('.', item.name),
            referer = item.pageUrl.ifBlank { tab.url ?: "" },
            userAgent = views[tab.id]?.settings?.userAgentString ?: "",
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(item.url) else "",
            direct = direct
        )
        Queue.add(task)
        DownloadService.start(app)
        setNotice("Added to downloads")
    }

    fun newTab(isPrivate: Boolean, url: String? = null): BrowserTab? {
        if (tabList.size >= BrowserStore.MAX_TABS) {
            setNotice("Eight tabs at most")
            return null
        }
        val tab = BrowserTab(UUID.randomUUID().toString(), isPrivate, url)
        tabList.add(tab)
        activeId = tab.id
        if (url != null && BrowserUrl.isHttp(url)) {
            pageUrls[tab.id] = url
            tab.loading = true
            val web = ensureView(tab)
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
        if (tab != null && tab.url != null && !views.containsKey(tab.id)) {
            val web = ensureView(tab)
            web.loadUrl(tab.url)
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
            val ua = views[tab.id]?.settings?.userAgentString ?: ""
            handleFileLink(tab, url, ua, null, null, 0L)
            return
        }
        pageUrls[tab.id] = url
        tab.url = url
        tab.title = ""
        tab.blocked = 0
        tab.media = emptyList()
        tab.loading = true
        val web = ensureView(tab)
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
        setNotice(if (wasOn) "Shield off for " + host else "Shield on for " + host)
        if (tab.url != null) reload(tab)
    }

    fun toggleBookmark() {
        val tab = activeTab() ?: return
        val url = tab.url ?: return
        if (!BrowserUrl.isHttp(url)) return
        val added = BrowserStore.toggleBookmark(app, url, tab.title)
        dataVersion += 1
        setNotice(if (added) "Bookmark added" else "Bookmark removed")
    }

    fun removeBookmark(url: String) {
        BrowserStore.removeBookmark(app, url)
        dataVersion += 1
        setNotice("Bookmark removed")
    }

    fun removeHistory(url: String) {
        BrowserStore.removeHistory(app, url)
        dataVersion += 1
    }

    fun clearHistory() {
        BrowserStore.clearHistory(app)
        dataVersion += 1
    }

    fun setNotice(text: String) {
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
