package com.suhub.app.browser

import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.suhub.app.Prefs
import java.io.ByteArrayInputStream

/** What the WebView client needs from the controller. */
interface BrowserHost {
    val appContext: android.content.Context
    val hostRules: Set<String>
    fun pageUrlOf(tab: BrowserTab): String
    fun setPageUrl(tab: BrowserTab, url: String)
    fun onPageStartedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean)
    fun onPageFinishedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean)
    fun onVisited(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean)
    fun onBlockedRequest(tab: BrowserTab)
    fun onMediaFound(tab: BrowserTab, item: MediaItem, pageUrl: String)
    fun injectPageScripts(web: WebView, tab: BrowserTab)
    fun fileLink(tab: BrowserTab, url: String, userAgent: String, disposition: String?, mime: String?, length: Long)
}

/** Network level blocking, media sniffing, direct file interception and navigation hooks. */
class BrowserClient(private val host: BrowserHost) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        val uri = request?.url ?: return null
        val url = uri.toString()
        if (!BrowserUrl.isHttp(url)) return null
        val tab = hostTab(request)
        val pageUrl = tab?.let { host.pageUrlOf(it) } ?: ""
        if (tab != null) {
            MediaClassifier.itemFor(url, pageUrl)?.let { item -> host.onMediaFound(tab, item, pageUrl) }
        }
        val pageHost = BrowserUrl.hostOf(pageUrl)
        val rules = host.hostRules
        if (Prefs.isShieldOn(host.appContext, pageHost) && rules.isNotEmpty()) {
            val accept = request.requestHeaders?.get("Accept")
            if (Blocker.isBlocked(url, true, rules, request.isForMainFrame, accept)) {
                if (tab != null) host.onBlockedRequest(tab)
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
        }
        return null
    }

    private var activeTab: BrowserTab? = null

    fun bind(tab: BrowserTab): BrowserClient {
        activeTab = tab
        return this
    }

    private fun hostTab(request: WebResourceRequest?): BrowserTab? = activeTab

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return false
        if (!BrowserUrl.isHttp(url)) return true
        val tab = activeTab
        if (tab != null && MediaClassifier.isDirectFile(url, null)) {
            host.fileLink(tab, url, view?.settings?.userAgentString ?: "", null, null, 0L)
            return true
        }
        return false
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        val tab = activeTab ?: return
        if (url == null || !BrowserUrl.isHttp(url)) return
        host.setPageUrl(tab, url)
        host.onPageStartedUi(tab, url, view?.canGoBack() ?: false, view?.canGoForward() ?: false)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        val tab = activeTab ?: return
        if (url == null || !BrowserUrl.isHttp(url)) return
        host.setPageUrl(tab, url)
        host.onPageFinishedUi(tab, url, view?.canGoBack() ?: false, view?.canGoForward() ?: false)
        if (view != null) host.injectPageScripts(view, tab)
    }

    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        val tab = activeTab ?: return
        if (url != null && BrowserUrl.isHttp(url)) host.setPageUrl(tab, url)
        host.onVisited(tab, url ?: "", view?.canGoBack() ?: false, view?.canGoForward() ?: false)
    }
}
