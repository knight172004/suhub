package com.suhub.app.browser

import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.suhub.app.Prefs
import java.io.ByteArrayInputStream
import java.util.Locale

/** What the WebView client needs from the controller. */
interface BrowserHost {
    val appContext: android.content.Context
    val hostRules: Set<String>
    fun pageUrlOf(tab: BrowserTab): String
    fun setPageUrl(tab: BrowserTab, url: String)
    fun guardNavigation(tab: BrowserTab, toUrl: String, hasGesture: Boolean): Boolean
    fun guardPageStart(tab: BrowserTab, url: String): Boolean
    fun maybeDownload(tab: BrowserTab, url: String, userAgent: String, gesture: Boolean): Boolean
    fun guardPromptOpen(tab: BrowserTab): Boolean
    fun onPageStartedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean)
    fun onPageFinishedUi(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean)
    fun onVisited(tab: BrowserTab, url: String, canBack: Boolean, canForward: Boolean)
    fun onBlockedRequest(tab: BrowserTab)
    fun blockAd(tab: BrowserTab?, url: String, pageUrl: String, isMainFrame: Boolean, accept: String?): AdBlocker.AdBlockHit?
    fun onMediaFound(tab: BrowserTab, item: MediaItem, pageUrl: String)
    fun injectPageScripts(web: WebView, tab: BrowserTab)
    fun fileLink(tab: BrowserTab, url: String, userAgent: String, disposition: String?, mime: String?, length: Long)
    fun userAgentFor(tab: BrowserTab): String
    fun applySiteSettings(web: WebView?, url: String?)
}

/** Network level blocking, media sniffing, direct file interception and guarded navigation hooks. */
class BrowserClient(private val host: BrowserHost) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        val uri = request?.url ?: return null
        val url = uri.toString()
        if (!BrowserUrl.isHttp(url)) return null
        val tab = hostTab(request)
        val pageUrl = tab?.let { host.pageUrlOf(it) } ?: ""
        val imageRequest = isImageRequest(request, url)
        if (tab != null && !imageRequest) {
            MediaClassifier.itemFor(url, pageUrl)?.let { item -> host.onMediaFound(tab, item, pageUrl) }
            try {
                MediaDetector.onRequest(
                    host.appContext,
                    url,
                    header(request.requestHeaders, "Accept"),
                    pageUrl,
                    tab.title,
                    tab.isPrivate,
                    host.hostRules,
                    host.userAgentFor(tab),
                    request.requestHeaders
                )
            } catch (_: Throwable) {
            }
        }
        val pageHost = BrowserUrl.hostOf(pageUrl)
        if ((Prefs.imagesBlockedAll(host.appContext) ||
                (pageHost.isNotEmpty() && !SitePerms.images(host.appContext, pageHost))) &&
            imageRequest
        ) {
            return empty()
        }
        val accept = header(request.requestHeaders, "Accept")
        val hit = host.blockAd(tab, url, pageUrl, request.isForMainFrame, accept)
        if (hit != null) {
            return neutral(hit.redirect)
        }
        return null
    }

    private fun header(headers: Map<String, String>?, name: String): String? {
        if (headers == null) return null
        for ((k, v) in headers) {
            if (k.equals(name, ignoreCase = true)) return v
        }
        return null
    }

    private fun empty(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private fun neutral(resource: RedirectResource?): WebResourceResponse {
        return when (resource) {
            RedirectResource.GIF_1X1 ->
                WebResourceResponse("image/gif", null, ByteArrayInputStream(GIF_1X1))
            RedirectResource.EMPTY_SCRIPT ->
                WebResourceResponse("application/javascript", null, ByteArrayInputStream(ByteArray(0)))
            RedirectResource.EMPTY_STYLESHEET ->
                WebResourceResponse("text/css", null, ByteArrayInputStream(ByteArray(0)))
            RedirectResource.EMPTY_TEXT ->
                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            null -> empty()
        }
    }

    private fun isImageRequest(request: WebResourceRequest, url: String): Boolean {
        val accept = header(request.requestHeaders, "Accept")?.lowercase(Locale.US) ?: ""
        if (accept.startsWith("image/")) return true
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        if (path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg") ||
            path.endsWith(".gif") || path.endsWith(".webp") || path.endsWith(".bmp") ||
            path.endsWith(".svg") || path.endsWith(".ico") || path.endsWith(".avif")
        ) return true
        val dest = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }?.value
        return dest.equals("image", ignoreCase = true)
    }

    private var activeTab: BrowserTab? = null

    fun bind(tab: BrowserTab): BrowserClient {
        activeTab = tab
        return this
    }

    private fun hostTab(request: WebResourceRequest?): BrowserTab? = activeTab

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return false
        val tab = activeTab
        if (tab != null && host.guardPromptOpen(tab)) return true
        val gesture = request?.hasGesture() == true
        if (url.startsWith("javascript:", ignoreCase = true)) {
            if (tab != null && host.guardNavigation(tab, url, gesture)) return true
            return false
        }
        if (!BrowserUrl.isHttp(url)) return true
        if (tab != null && MediaClassifier.isDirectFile(url, null)) {
            host.fileLink(tab, url, view?.settings?.userAgentString ?: "", null, null, 0L)
            return true
        }
        if (tab != null) {
            if (host.guardNavigation(tab, url, gesture)) return true
            if (host.maybeDownload(tab, url, view?.settings?.userAgentString ?: "", gesture)) return true
            host.setPageUrl(tab, url)
            host.applySiteSettings(view, url)
        }
        return false
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        val tab = activeTab ?: return
        if (url == null || !BrowserUrl.isHttp(url)) return
        // Catch-all guard: a redirect that skipped shouldOverrideUrlLoading is stopped before
        // it changes the page and waits for the user's choice in Ask mode.
        if (host.guardPageStart(tab, url)) {
            try {
                view?.stopLoading()
            } catch (_: Throwable) {
            }
            return
        }
        host.setPageUrl(tab, url)
        host.applySiteSettings(view, url)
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

    companion object {
        private val GIF_1X1: ByteArray by lazy {
            val hex = "47494638396101000100800000000000ffffff21f90401000000002c00000000010001000002024401003b"
            ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }
    }
}
