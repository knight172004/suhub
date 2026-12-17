package com.suhub.app.browser

import java.util.Locale

enum class GuardMode(val label: String, val detail: String) {
    STRICT("Strict", "Block suspicious ad redirects and pop-ups automatically"),
    ASK("Ask before redirecting", "Ask before automatic redirects and suspicious pop-ups"),
    ALLOW("Allow", "Allow redirects and pop-ups without asking")
}

enum class GuardKind { REDIRECT, POPUP }

enum class GuardRuleAction { ALLOW, BLOCK }

enum class NavSource {
    USER_TAP,
    SCRIPT_WINDOW_OPEN,
    SCRIPT_LOCATION,
    META_REFRESH,
    JAVASCRIPT_URL,
    HTTP_REDIRECT,
    SHOULD_OVERRIDE
}

enum class GuardVerdict { ALLOW, ASK, BLOCK }

data class ChainHop(val url: String, val source: NavSource, val time: Long)

data class GuardRequest(
    val fromUrl: String,
    val toUrl: String,
    val source: NavSource,
    val userGesture: Boolean,
    val mode: GuardMode,
    val kind: GuardKind,
    val chain: List<ChainHop>,
    val now: Long,
    val blockedHosts: Set<String>,
    val rule: GuardRuleAction? = null,
    val isDownload: Boolean = false
)

data class GuardDecision(
    val verdict: GuardVerdict,
    val kind: GuardKind,
    val originalHost: String,
    val destHost: String,
    val reason: String
) {
    val intercepted: Boolean get() = verdict != GuardVerdict.ALLOW
}

/**
 * Pure redirect / pop-up classification: decides whether a navigation or pop-up is normal,
 * automatic, suspicious, or covered by the user's per-site rule.
 */
object RedirectGuard {

    private val authPaymentHosts = listOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "accounts.googleusercontent.com",
        "login.microsoftonline.com",
        "login.live.com",
        "login.microsoft.com",
        "appleid.apple.com",
        "paypal.com",
        "paypalobjects.com",
        "checkout.stripe.com",
        "js.stripe.com",
        "checkout.shopify.com",
        "checkout.paddle.com",
        "checkout.razorpay.com",
        "id.atlassian.com",
        "auth0.com",
        "okta.com",
        "onmicrosoft.com"
    )

    private val authPathHints = listOf(
        "/login",
        "/signin",
        "/sign-in",
        "/sign_in",
        "/oauth",
        "/authorize",
        "/auth/",
        "/checkout",
        "/payment",
        "/pay/",
        "/3ds",
        "/acs/",
        "/sso",
        "/account/login"
    )

    private val paidFragments = listOf("amazon.com/ap/signin")

    private val suspiciousTlds = listOf(
        ".xyz", ".top", ".click", ".gq", ".tk", ".ml", ".cf", ".work", ".loan", ".buzz", ".cam", ".surf"
    )

    private val ipLiteral = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")

    const val CHAIN_WINDOW_MS = 12_000L
    const val CHAIN_LIMIT = 3

    fun hostOf(url: String?): String = BrowserUrl.hostOf(url)

    fun isSameSite(a: String?, b: String?): Boolean {
        val ha = hostOf(a)
        val hb = hostOf(b)
        if (ha.isEmpty() || hb.isEmpty()) return false
        return ha == hb || ha.endsWith("." + hb) || hb.endsWith("." + ha)
    }

    fun isTrustedFlow(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = hostOf(url)
        if (host.isEmpty()) return false
        val full = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        for (trusted in authPaymentHosts) {
            if (host == trusted || host.endsWith("." + trusted)) return true
        }
        for (fragment in paidFragments) {
            if (full.contains(fragment)) return true
        }
        val path = pathOf(url).lowercase(Locale.US)
        return authPathHints.any { path.contains(it) }
    }

    private fun pathOf(url: String): String {
        val body = url.substringAfter("://", url)
        val slash = body.indexOf('/')
        return if (slash >= 0) body.substring(slash) else "/"
    }

    /** Consecutive identical pop-up reports (anchor click + window.open + WebView) are one request. */
    object GuardDedupe {
        const val POPUP_WINDOW_MS = 900L

        fun duplicatePopup(lastUrl: String, lastAt: Long, url: String, now: Long, windowMs: Long = POPUP_WINDOW_MS): Boolean =
            lastUrl == url && lastAt > 0L && now >= lastAt && now - lastAt <= windowMs
    }

    fun isSuspiciousHost(host: String, blockedHosts: Set<String>): Boolean {
        val h = host.lowercase(Locale.US).trimEnd('.')
        if (h.isEmpty()) return true
        if (Blocker.isBlockedHost(h, blockedHosts)) return true
        if (suspiciousTlds.any { h.endsWith(it) }) return true
        if (ipLiteral.matches(h)) return true
        return false
    }

    /** True when the recent automatic navigation chain has too many hops or too many distinct hosts. */
    fun chainSuspicious(chain: List<ChainHop>, now: Long): Boolean {
        val recent = chain.filter { it.time <= now && now - it.time <= CHAIN_WINDOW_MS }
        val automatic = recent.count { it.source != NavSource.USER_TAP }
        if (automatic >= CHAIN_LIMIT) return true
        val hosts = recent.map { hostOf(it.url) }.filter { it.isNotEmpty() }.distinct()
        return hosts.size >= 3
    }

    fun decide(req: GuardRequest): GuardDecision {
        val fromHost = hostOf(req.fromUrl)
        val destHost = hostOf(req.toUrl)
        val base = GuardDecision(GuardVerdict.ALLOW, req.kind, fromHost, destHost, "allowed")

        if (req.isDownload) return base.copy(reason = "download link")
        if (req.source == NavSource.JAVASCRIPT_URL) {
            if (req.userGesture) return base.copy(reason = "user javascript link")
            return when (req.mode) {
                GuardMode.ALLOW -> base.copy(reason = "mode allows")
                GuardMode.STRICT -> base.copy(GuardVerdict.BLOCK, reason = "automatic javascript navigation")
                GuardMode.ASK -> base.copy(GuardVerdict.ASK, reason = "automatic javascript navigation")
            }
        }
        if (!BrowserUrl.isHttp(req.toUrl)) return base.copy(reason = "not http")

        if (req.rule == GuardRuleAction.BLOCK) return base.copy(GuardVerdict.BLOCK, reason = "site rule blocks")
        if (req.rule == GuardRuleAction.ALLOW) return base.copy(reason = "site rule allows")

        val sameSite = isSameSite(req.fromUrl, req.toUrl)
        if (req.kind == GuardKind.REDIRECT) {
            if (sameSite) return base.copy(reason = "same site")
            if (isTrustedFlow(req.toUrl) && !isSuspiciousHost(destHost, req.blockedHosts)) {
                return base.copy(reason = "login or payment")
            }
        }

        if (req.kind == GuardKind.POPUP) {
            if (req.mode == GuardMode.ALLOW) return base.copy(reason = "mode allows")
            val suspicious = !sameSite &&
                (isSuspiciousHost(destHost, req.blockedHosts) || chainSuspicious(req.chain, req.now))
            if (req.userGesture && !suspicious) return base.copy(reason = "user pop-up")
            if (req.mode == GuardMode.STRICT) {
                return base.copy(GuardVerdict.BLOCK, reason = if (suspicious) "suspicious pop-up" else "automatic pop-up")
            }
            return base.copy(GuardVerdict.ASK, reason = if (suspicious) "suspicious pop-up" else "automatic pop-up")
        }

        val gestureNavigation = req.source == NavSource.USER_TAP || req.userGesture
        if (gestureNavigation) {
            if (isSuspiciousHost(destHost, req.blockedHosts)) {
                return when (req.mode) {
                    GuardMode.ALLOW -> base.copy(reason = "mode allows")
                    GuardMode.STRICT -> base.copy(GuardVerdict.BLOCK, reason = "ad destination")
                    GuardMode.ASK -> base.copy(GuardVerdict.ASK, reason = "ad destination")
                }
            }
            return base.copy(reason = "user navigation")
        }

        if (req.mode == GuardMode.ALLOW) return base.copy(reason = "mode allows")

        val suspicious = isSuspiciousHost(destHost, req.blockedHosts) ||
            chainSuspicious(req.chain, req.now) ||
            req.source == NavSource.META_REFRESH ||
            req.source == NavSource.SCRIPT_LOCATION ||
            req.source == NavSource.SCRIPT_WINDOW_OPEN ||
            req.source == NavSource.JAVASCRIPT_URL

        if (req.mode == GuardMode.STRICT) {
            return base.copy(GuardVerdict.BLOCK, reason = "automatic redirect")
        }

        // Ask mode: every cross-domain automatic navigation asks.
        return base.copy(GuardVerdict.ASK, reason = if (suspicious) "suspicious redirect" else "automatic redirect")
    }
}
