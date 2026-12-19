package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectGuardTest {

    private val blocked = setOf("doubleclick.net", "ads.example.net")
    private val now = 5_000_000L

    private fun req(
        from: String = "https://site.com/page",
        to: String = "https://other.com/landing",
        source: NavSource = NavSource.HTTP_REDIRECT,
        gesture: Boolean = false,
        mode: GuardMode = GuardMode.ASK,
        kind: GuardKind = GuardKind.REDIRECT,
        chain: List<ChainHop> = emptyList(),
        rule: GuardRuleAction? = null,
        download: Boolean = false,
        time: Long = now
    ): GuardRequest = GuardRequest(from, to, source, gesture, mode, kind, chain, time, blocked, rule, download)

    @Test
    fun userTapToAnotherSiteIsAllowedEvenInStrict() {
        val d = RedirectGuard.decide(req(to = "https://news.com/story", source = NavSource.USER_TAP, gesture = true, mode = GuardMode.STRICT))
        assertEquals(GuardVerdict.ALLOW, d.verdict)
        assertEquals("user navigation", d.reason)
    }

    @Test
    fun tapHintAloneIsUserNavigation() {
        // WebView reports no gesture but our tap tracker matched the link host
        val d = RedirectGuard.decide(req(to = "https://news.com/story", source = NavSource.USER_TAP, gesture = false, mode = GuardMode.STRICT))
        assertEquals(GuardVerdict.ALLOW, d.verdict)
    }

    @Test
    fun scriptRedirectAsksInAskMode() {
        val d = RedirectGuard.decide(req(source = NavSource.SCRIPT_LOCATION))
        assertEquals(GuardVerdict.ASK, d.verdict)
        assertEquals("suspicious redirect", d.reason)
    }

    @Test
    fun scriptRedirectIsBlockedInStrictMode() {
        val d = RedirectGuard.decide(req(source = NavSource.SCRIPT_LOCATION, mode = GuardMode.STRICT))
        assertEquals(GuardVerdict.BLOCK, d.verdict)
    }

    @Test
    fun metaRefreshCrossSiteAsksOrBlocks() {
        assertEquals(GuardVerdict.ASK, RedirectGuard.decide(req(source = NavSource.META_REFRESH, mode = GuardMode.ASK)).verdict)
        assertEquals(GuardVerdict.BLOCK, RedirectGuard.decide(req(source = NavSource.META_REFRESH, mode = GuardMode.STRICT)).verdict)
    }

    @Test
    fun httpRedirectChainAsksInAskMode() {
        val d = RedirectGuard.decide(req(source = NavSource.HTTP_REDIRECT))
        assertEquals(GuardVerdict.ASK, d.verdict)
    }

    @Test
    fun allowModeLetsScriptRedirectThrough() {
        val d = RedirectGuard.decide(req(source = NavSource.SCRIPT_LOCATION, mode = GuardMode.ALLOW))
        assertEquals(GuardVerdict.ALLOW, d.verdict)
    }

    @Test
    fun automaticSameSiteNavigationAsksAndNeverMovesOnItsOwn() {
        val ask = RedirectGuard.decide(
            req(from = "https://site.com/a", to = "https://www.site.com/b", source = NavSource.SCRIPT_LOCATION, mode = GuardMode.ASK)
        )
        assertEquals(GuardVerdict.ASK, ask.verdict)
        assertTrue(ask.reason.contains("redirect"))
        val strict = RedirectGuard.decide(
            req(from = "https://site.com/a", to = "https://www.site.com/b", source = NavSource.SCRIPT_LOCATION, mode = GuardMode.STRICT)
        )
        assertEquals(GuardVerdict.BLOCK, strict.verdict)
        val allow = RedirectGuard.decide(
            req(from = "https://site.com/a", to = "https://www.site.com/b", source = NavSource.SCRIPT_LOCATION, mode = GuardMode.ALLOW)
        )
        assertEquals(GuardVerdict.ALLOW, allow.verdict)
        val tap = RedirectGuard.decide(
            req(from = "https://site.com/a", to = "https://www.site.com/b", source = NavSource.USER_TAP, gesture = true, mode = GuardMode.STRICT)
        )
        assertEquals(GuardVerdict.ALLOW, tap.verdict)
    }

    @Test
    fun everyAutomaticRedirectAsksEvenToATrustedLookingSameSitePath() {
        val meta = RedirectGuard.decide(
            req(from = "https://site.com/a", to = "https://site.com/b", source = NavSource.META_REFRESH, mode = GuardMode.ASK)
        )
        assertEquals(GuardVerdict.ASK, meta.verdict)
        val http = RedirectGuard.decide(
            req(from = "https://site.com/a", to = "https://site.com/b", source = NavSource.HTTP_REDIRECT, mode = GuardMode.ASK)
        )
        assertEquals(GuardVerdict.ASK, http.verdict)
    }

    @Test
    fun adDestinationIsSuspiciousEvenOnUserTap() {
        val to = "https://ads.example.net/click?x=1"
        assertEquals(GuardVerdict.BLOCK, RedirectGuard.decide(req(to = to, source = NavSource.USER_TAP, gesture = true, mode = GuardMode.STRICT)).verdict)
        assertEquals(GuardVerdict.ASK, RedirectGuard.decide(req(to = to, source = NavSource.USER_TAP, gesture = true, mode = GuardMode.ASK)).verdict)
        assertEquals(GuardVerdict.ALLOW, RedirectGuard.decide(req(to = to, source = NavSource.USER_TAP, gesture = true, mode = GuardMode.ALLOW)).verdict)
    }

    @Test
    fun downloadsAreNeverGuarded() {
        val d = RedirectGuard.decide(
            req(to = "https://cdn.example.net/file.apk", source = NavSource.HTTP_REDIRECT, mode = GuardMode.STRICT, download = true)
        )
        assertEquals(GuardVerdict.ALLOW, d.verdict)
        assertEquals("download link", d.reason)
    }

    @Test
    fun loginAndPaymentFlowsAreAllowed() {
        val login = RedirectGuard.decide(
            req(to = "https://accounts.google.com/o/oauth2/v2/auth?client_id=1", source = NavSource.SCRIPT_LOCATION, mode = GuardMode.STRICT)
        )
        assertEquals(GuardVerdict.ALLOW, login.verdict)
        assertEquals("login or payment", login.reason)
        val pay = RedirectGuard.decide(
            req(from = "https://shop.com/cart", to = "https://checkout.stripe.com/c/pay/cs_1", source = NavSource.SCRIPT_LOCATION, mode = GuardMode.STRICT)
        )
        assertEquals(GuardVerdict.ALLOW, pay.verdict)
        val payPath = RedirectGuard.decide(
            req(from = "https://shop.com/cart", to = "https://pay.shop.com/checkout/step2", source = NavSource.SCRIPT_LOCATION, mode = GuardMode.STRICT)
        )
        assertEquals(GuardVerdict.ALLOW, payPath.verdict)
    }

    @Test
    fun popupAutomaticIsBlockedInStrictAndAsksInAsk() {
        val autoPopup = req(to = "https://promo.com/x", source = NavSource.SCRIPT_WINDOW_OPEN, kind = GuardKind.POPUP)
        assertEquals(GuardVerdict.BLOCK, RedirectGuard.decide(autoPopup.copy(mode = GuardMode.STRICT)).verdict)
        assertEquals(GuardVerdict.ASK, RedirectGuard.decide(autoPopup.copy(mode = GuardMode.ASK)).verdict)
        assertEquals(GuardVerdict.ALLOW, RedirectGuard.decide(autoPopup.copy(mode = GuardMode.ALLOW)).verdict)
    }

    @Test
    fun userInitiatedPopupIsAllowed() {
        val userPopup = req(
            to = "https://accounts.google.com/x",
            source = NavSource.SCRIPT_WINDOW_OPEN,
            gesture = true,
            kind = GuardKind.POPUP,
            mode = GuardMode.ASK
        )
        assertEquals(GuardVerdict.ALLOW, RedirectGuard.decide(userPopup).verdict)
        val plainUserPopup = req(to = "https://docs.example.org/share", source = NavSource.SCRIPT_WINDOW_OPEN, gesture = true, kind = GuardKind.POPUP, mode = GuardMode.STRICT)
        assertEquals(GuardVerdict.ALLOW, RedirectGuard.decide(plainUserPopup).verdict)
    }

    @Test
    fun siteRuleOverridesMode() {
        val blocked = RedirectGuard.decide(req(rule = GuardRuleAction.BLOCK, mode = GuardMode.ALLOW))
        assertEquals(GuardVerdict.BLOCK, blocked.verdict)
        assertEquals("site rule blocks", blocked.reason)
        val allowed = RedirectGuard.decide(req(rule = GuardRuleAction.ALLOW, mode = GuardMode.STRICT, source = NavSource.SCRIPT_LOCATION))
        assertEquals(GuardVerdict.ALLOW, allowed.verdict)
        assertEquals("site rule allows", allowed.reason)
    }

    @Test
    fun javascriptNavigationsAskForScriptAndAllowForTap() {
        val scriptJs = req(to = "javascript:location='https://x.com'", source = NavSource.JAVASCRIPT_URL, mode = GuardMode.ASK)
        assertEquals(GuardVerdict.ASK, RedirectGuard.decide(scriptJs).verdict)
        assertEquals(GuardVerdict.BLOCK, RedirectGuard.decide(scriptJs.copy(mode = GuardMode.STRICT)).verdict)
        assertEquals(GuardVerdict.ALLOW, RedirectGuard.decide(scriptJs.copy(userGesture = true, mode = GuardMode.STRICT)).verdict)
    }

    @Test
    fun chainCheckFlagsTooManyAutomaticHopsOrHosts() {
        val hops = listOf(
            ChainHop("https://a.com/1", NavSource.HTTP_REDIRECT, now - 3000),
            ChainHop("https://b.com/2", NavSource.HTTP_REDIRECT, now - 2000),
            ChainHop("https://c.com/3", NavSource.HTTP_REDIRECT, now - 1000)
        )
        assertTrue(RedirectGuard.chainSuspicious(hops, now))
        assertFalse(RedirectGuard.chainSuspicious(hops.take(2), now))
        // old hops fall outside the window
        val stale = hops.map { it.copy(time = now - 60_000) }
        assertFalse(RedirectGuard.chainSuspicious(stale, now))
        // user taps do not count as automatic hops
        val taps = hops.map { it.copy(source = NavSource.USER_TAP) }
        assertTrue(RedirectGuard.chainSuspicious(taps, now)) // still 3 distinct hosts
        val twoTaps = taps.take(2)
        assertFalse(RedirectGuard.chainSuspicious(twoTaps, now))
    }

    @Test
    fun suspiciousHostsAndTldsAreDetected() {
        assertTrue(RedirectGuard.isSuspiciousHost("doubleclick.net", blocked))
        assertTrue(RedirectGuard.isSuspiciousHost("sub.ads.example.net", blocked))
        assertTrue(RedirectGuard.isSuspiciousHost("promo.xyz", blocked))
        assertTrue(RedirectGuard.isSuspiciousHost("192.168.1.10", blocked))
        assertFalse(RedirectGuard.isSuspiciousHost("example.com", blocked))
    }

    @Test
    fun chainSuspicionTurnsAutomaticRedirectIntoAsk() {
        val chain = listOf(
            ChainHop("https://site.com/out", NavSource.HTTP_REDIRECT, now - 2000),
            ChainHop("https://track.com/r", NavSource.HTTP_REDIRECT, now - 1000),
            ChainHop("https://jump.com/x", NavSource.HTTP_REDIRECT, now - 500)
        )
        val d = RedirectGuard.decide(req(to = "https://final.com/landing", chain = chain, source = NavSource.HTTP_REDIRECT))
        assertEquals(GuardVerdict.ASK, d.verdict)
        assertEquals("suspicious redirect", d.reason)
    }

    @Test
    fun siteBlockRuleBeatsTrustedFlowAndSuspiciousLoginPathIsNotTrusted() {
        val blocked = RedirectGuard.decide(
            req(to = "https://accounts.google.com/x", source = NavSource.SCRIPT_LOCATION, mode = GuardMode.ALLOW, rule = GuardRuleAction.BLOCK)
        )
        assertEquals(GuardVerdict.BLOCK, blocked.verdict)
        val wrongRule = RedirectGuard.decide(
            req(to = "https://evil.xyz/login", source = NavSource.HTTP_REDIRECT, mode = GuardMode.STRICT)
        )
        assertEquals(GuardVerdict.BLOCK, wrongRule.verdict)
        assertFalse(RedirectGuard.isSameSite("https://notgoogle.com/x", "https://google.com/y"))
    }

    @Test
    fun duplicatePopupReportsCollapseInsideWindow() {
        assertTrue(RedirectGuard.GuardDedupe.duplicatePopup("https://a.com/x", 1000L, "https://a.com/x", 1500L))
        assertFalse(RedirectGuard.GuardDedupe.duplicatePopup("https://a.com/x", 1000L, "https://a.com/x", 3000L))
        assertFalse(RedirectGuard.GuardDedupe.duplicatePopup("https://a.com/x", 1000L, "https://a.com/y", 1500L))
        assertFalse(RedirectGuard.GuardDedupe.duplicatePopup("", 0L, "https://a.com/x", 1500L))
    }

    @Test
    fun trustedFlowMatching() {
        assertTrue(RedirectGuard.isTrustedFlow("https://accounts.google.com/ServiceLogin"))
        assertTrue(RedirectGuard.isTrustedFlow("https://mybank.com/login?next=/"))
        assertTrue(RedirectGuard.isTrustedFlow("https://paypal.com/checkoutnow"))
        assertFalse(RedirectGuard.isTrustedFlow("https://paywall.example.com/article"))
    }
}
