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
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.suhub.app.Prefs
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

    var activeId by mutableStateOf("")
    var dataVersion by mutableStateOf(0)
    var notice by mutableStateOf<String?>(null)

    private var container: FrameLayout? = null
    private var attached = false
    private var disposed = false

    val tabs: List<BrowserTab> get() = tabList

    override val appContext: Context get() = app
    override val hostRules: Set<String> get() = hosts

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
        onMain {
            val updated = MediaClassifier.addMedia(tab.media, item)
            if (updated.size != tab.media.size) tab.media = updated
        }
    }

    override fun injectPageScripts(web: WebView, tab: BrowserTab) {
        val page = pageUrls[tab.id] ?: tab.url ?: ""
        val shieldOn = Prefs.isShieldOn(app, BrowserUrl.hostOf(page))
        try {
            web.evaluateJavascript(BrowserScripts.pageScript(shieldOn), null)
        } catch (_: Throwable) {
        }
    }

    private fun onBridgeMedia(tab: BrowserTab, raw: String) {
        val url = raw.trim()
        if (!BrowserUrl.isHttp(url)) return
        val page = pageUrls[tab.id] ?: ""
        val item = MediaClassifier.itemFor(url, page) ?: return
        onMediaFound(tab, item, page)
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
            userAgent.ifBllank { uaOf(tab) },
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
