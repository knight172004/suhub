package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdFilterExtendedTest {

    @Test
    fun parsesScriptletArgumentsWithEscapes() {
        assertEquals(listOf("set-constant", "foo.bar", "true"), AdFilter.parseScriptletArgs("set-constant, foo.bar, true"))
        assertEquals(listOf("json-prune", "a,b", "c"), AdFilter.parseScriptletArgs("json-prune, a\\,b, c"))
        assertEquals(listOf("hide-if-contains", "Sponsored", "#main"), AdFilter.parseScriptletArgs("hide-if-contains, Sponsored, #main"))
        assertTrue(AdFilter.parseScriptletArgs("").isEmpty())
    }

    @Test
    fun mapsProceduralSelectorsToCssSubset() {
        assertEquals("div:has(.ad)", AdFilter.mapProceduralSelector("div:-abp-has(.ad)"))
        assertEquals("div:has(.ad)", AdFilter.mapProceduralSelector("div:has(.ad)"))
        assertEquals("div.ad", AdFilter.mapProceduralSelector("div.ad"))
        assertNull(AdFilter.mapProceduralSelector("div:has-text(Sponsored)"))
        assertNull(AdFilter.mapProceduralSelector("div:upward(2)"))
        assertNull(AdFilter.mapProceduralSelector("div:xpath(//div)"))
        assertNull(AdFilter.mapProceduralSelector("div:-abp-contains(x)"))
        assertNull(AdFilter.mapProceduralSelector("div:has(.ad"))
    }

    @Test
    fun parsesExtendedCosmeticAndScriptletsAndOptions() {
        val parsed = AdFilter.parseList(
            "ext",
            """
            example.com#?#div:-abp-has(.ad)
            example.com#@?#div:has(.ad)
            example.com#?#div:has-text(Sponsored)
            example.com#${'$'}#.box { display: none !important; }
            example.com#@${'$'}#.box { display: none !important; }
            example.com#${'$'}#.bad { unknown
            example.com##+js(set-constant, foo, true)
            example.com##+js(remove-attr, alt, img)
            ##+js(noop)
            @@||site.test^${'$'}generichide
            ||ads.test^${'$'}redirect=noopjs
            ||ads.test/x.js^${'$'}rewrite=abp-resource:blank-gif
            ||csp.test^${'$'}csp=script-src 'self'
            ||bad.test^${'$'}badfilter
            ||bad.test^${'$'}script
            """.trimIndent()
        )
        assertEquals(2, parsed.cosmetic.count { it.kind == CosmeticKind.PROCEDURAL })
        assertTrue(parsed.cosmetic.any { it.kind == CosmeticKind.PROCEDURAL && it.exception })
        assertEquals(2, parsed.cosmetic.count { it.kind == CosmeticKind.STYLE })
        assertEquals(2, parsed.scriptlets.size)
        assertEquals(1, parsed.skippedScriptlets)
        assertEquals(2, parsed.skippedCosmetic)
        assertEquals(1, parsed.cspRules)
        assertEquals(1, parsed.badfilters.size)
        assertEquals(4, parsed.network.size)
        val gh = parsed.network.first { it.generichide }
        assertTrue(gh.exception)
        val redir = parsed.network.first { it.redirect != null }
        assertEquals(RedirectResource.EMPTY_SCRIPT, redir.redirect)
        assertEquals(RedirectResource.GIF_1X1, parsed.network.filter { it.redirect != null }[1].redirect)
    }

    @Test
    fun generichideDisablesGenericCosmeticOnlyOnMatchingPages() {
        val e = FilterEngine(
            listOf(
                AdFilter.parseList(
                    "test",
                    """
                    ##.generic-ad
                    news.test##.promo
                    @@||news.test^${'$'}generichide
                    """.trimIndent()
                )
            )
        )
        val onNews = e.cosmeticSelectors("news.test", "https://news.test/page")
        assertTrue(onNews.contains(".promo"))
        assertFalse(onNews.contains(".generic-ad"))
        val plain = e.cosmeticSelectors("other.test")
        assertTrue(plain.contains(".generic-ad"))
        val other = e.cosmeticSelectors("other.test", "https://other.test/page")
        assertTrue(other.contains(".generic-ad"))
    }

    @Test
    fun badfilterRemovesMatchingRule() {
        val e = FilterEngine(
            listOf(
                AdFilter.parseList(
                    "test",
                    """
                    ||ads.test^${'$'}script
                    ||ads.test^${'$'}script,badfilter
                    ||ads.test^${'$'}image
                    """.trimIndent()
                )
            )
        )
        assertNull(e.decide("https://ads.test/x.js", "https://page.test", ResourceType.SCRIPT))
        assertNotNull(e.decide("https://ads.test/x.png", "https://page.test", ResourceType.IMAGE))
        assertEquals(1, e.breakdown.badfilterRemoved)
    }

    @Test
    fun redirectRuleReturnsNeutralResponseChoice() {
        val e = FilterEngine(listOf(AdFilter.parseList("test", "||ads.test^${'$'}redirect=noopjs")))
        val hit = e.decide("https://ads.test/x.js", "https://page.test", ResourceType.SCRIPT)
        assertNotNull(hit)
        assertTrue(hit!!.blocked)
        assertEquals(RedirectResource.EMPTY_SCRIPT, hit.redirect)
    }

    @Test
    fun cspRulesAreSkippedAndCountedNotBlocking() {
        val e = FilterEngine(listOf(AdFilter.parseList("test", "||csp.test^${'$'}csp=script-src 'self'")))
        assertNull(e.decide("https://csp.test/x.js", "https://page.test", ResourceType.SCRIPT))
        assertEquals(1, e.breakdown.cspSkipped)
        assertEquals(1, e.skippedCount)
    }

    @Test
    fun styleRulesApplyAndExceptionsRemoveThem() {
        val e = FilterEngine(
            listOf(
                AdFilter.parseList(
                    "test",
                    """
                    #${'$'}#.ad { display: none !important; }
                    news.test#${'$'}#.promo { visibility: hidden !important; }
                    other.test#@${'$'}#.promo { visibility: hidden !important; }
                    """.trimIndent()
                )
            )
        )
        val news = e.styleRulesFor("news.test")
        assertTrue(news.contains(".ad{display: none !important;}"))
        assertTrue(news.contains(".promo{visibility: hidden !important;}"))
        val other = e.styleRulesFor("other.test")
        assertTrue(other.contains(".ad{display: none !important;}"))
        assertFalse(other.contains(".promo{visibility: hidden !important;}"))
    }

    @Test
    fun scriptletsAreSelectedPerHostAndUnknownCounted() {
        val e = FilterEngine(
            listOf(
                AdFilter.parseList(
                    "test",
                    """
                    ##+js(set-constant, foo.bar, true)
                    news.test##+js(remove-attr, alt, img)
                    other.test##+js(remove-attr, title, img)
                    ##+js(unknown-thing, a)
                    """.trimIndent()
                )
            )
        )
        val news = e.scriptletsFor("news.test")
        assertEquals(2, news.size)
        assertEquals(listOf("set-constant", "foo.bar", "true"), news[0])
        assertEquals(1, e.skippedCount)
        val other = e.scriptletsFor("other.test")
        assertTrue(other.any { it[0] == "remove-attr" && it[1] == "title" })
    }

    @Test
    fun proceduralSelectorsReachThePageCss() {
        val e = FilterEngine(listOf(AdFilter.parseList("test", "news.test#?#div:-abp-has(.ad)")))
        val selectors = e.cosmeticSelectors("news.test")
        assertTrue(selectors.contains("div:has(.ad)"))
        assertEquals(1, e.breakdown.cosmeticProcedural)
    }
}
