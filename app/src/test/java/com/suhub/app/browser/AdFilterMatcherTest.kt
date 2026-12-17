package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdFilterMatcherTest {

    private fun engine(text: String, listId: String = "test"): FilterEngine =
        FilterEngine(listOf(AdFilter.parseList(listId, text)))

    @Test
    fun hostFastPathBlocksHostAndSubdomainsOnly() {
        val e = engine("||doubleclick.net^")
        val hit = e.decide("https://ad.doubleclick.net/x.js", "https://news.com", ResourceType.SCRIPT)
        assertNotNull(hit)
        assertTrue(hit!!.blocked)
        assertEquals("||doubleclick.net^", hit.rule)
        assertEquals("test", hit.listId)
        assertNull(e.decide("https://notdoubleclick.net/x.js", "https://news.com", ResourceType.SCRIPT))
        assertNull(e.decide("https://doubleclick.net.evil.com/x.js", "https://news.com", ResourceType.SCRIPT))
    }

    @Test
    fun pathSubstringAndWildcardRulesMatch() {
        val e = engine("/ads/*\n/banner/")
        assertTrue(e.decide("https://cdn.site.com/ads/banner.js", "https://site.com", ResourceType.SCRIPT)!!.blocked)
        assertTrue(e.decide("https://cdn.site.com/img/banner/1.png", "https://site.com", ResourceType.IMAGE)!!.blocked)
        assertNull(e.decide("https://cdn.site.com/content/app.js", "https://site.com", ResourceType.SCRIPT))
    }

    @Test
    fun regexRuleMatches() {
        val e = engine("/^https?:\\/\\/example\\.com\\/ad[0-9]+\\//")
        assertTrue(e.decide("https://example.com/ad12/x.js", "https://other.com", ResourceType.SCRIPT)!!.blocked)
        assertNull(e.decide("https://example.com/adx/x.js", "https://other.com", ResourceType.SCRIPT))
    }

    @Test
    fun thirdPartyOptionRespectsPageSite() {
        val e = engine("||tracker.net^${'$'}third-party")
        assertTrue(e.decide("https://tracker.net/t.js", "https://news.com", ResourceType.SCRIPT)!!.blocked)
        assertNull(e.decide("https://tracker.net/t.js", "https://tracker.net", ResourceType.SCRIPT))
        assertNull(e.decide("https://cdn.tracker.net/t.js", "https://www.tracker.net", ResourceType.SCRIPT))
    }

    @Test
    fun domainOptionIncludesAndExcludes() {
        val e = engine("||ads.net^${'$'}domain=news.example|~sub.news.example")
        assertTrue(e.decide("https://ads.net/x.js", "https://news.example/page", ResourceType.SCRIPT)!!.blocked)
        assertNull(e.decide("https://ads.net/x.js", "https://other.example/page", ResourceType.SCRIPT))
        assertNull(e.decide("https://ads.net/x.js", "https://sub.news.example/page", ResourceType.SCRIPT))
    }

    @Test
    fun typeOptionsLimitToResourceKinds() {
        val e = engine("||site.com^${'$'}image")
        assertTrue(e.decide("https://site.com/pixel", "https://news.com", ResourceType.IMAGE)!!.blocked)
        assertNull(e.decide("https://site.com/pixel", "https://news.com", ResourceType.XHR))
    }

    @Test
    fun exceptionRuleOverridesBlock() {
        val e = engine("||ads.com^\n@@||ads.com/ok^")
        assertTrue(e.decide("https://ads.com/bad.js", "https://news.com", ResourceType.SCRIPT)!!.blocked)
        val allowed = e.decide("https://ads.com/ok/bad.js", "https://news.com", ResourceType.SCRIPT)
        assertNotNull(allowed)
        assertFalse(allowed!!.blocked)
        assertTrue(allowed.rule.contains("@@"))
    }

    @Test
    fun importantBlockBeatsPlainExceptionAndImportantExceptionBeatsBlock() {
        val e1 = engine("||ads.com^${'$'}important\n@@||ads.com^")
        assertTrue(e1.decide("https://ads.com/x", "https://news.com", ResourceType.SCRIPT)!!.blocked)
        val e2 = engine("||ads.com^${'$'}important\n@@||ads.com^${'$'}important")
        val hit = e2.decide("https://ads.com/x", "https://news.com", ResourceType.SCRIPT)
        assertNotNull(hit)
        assertFalse(hit!!.blocked)
    }

    @Test
    fun documentExceptionAllowlistsWholeSite() {
        val e = engine("@@||news.com^${'$'}document\n||ads.com^")
        val blocked = e.decide("https://ads.com/x.js", "https://news.com/page", ResourceType.SCRIPT)
        assertNotNull(blocked)
        assertFalse(blocked!!.blocked)
        assertTrue(e.decide("https://ads.com/x.js", "https://other.com", ResourceType.SCRIPT)!!.blocked)
    }

    @Test
    fun firstPartyOptionOnlyMatchesSameSite() {
        val e = engine("||cdn.example.com^${'$'}~third-party")
        assertTrue(e.decide("https://cdn.example.com/a.js", "https://www.example.com", ResourceType.SCRIPT)!!.blocked)
        assertNull(e.decide("https://cdn.example.com/a.js", "https://news.com", ResourceType.SCRIPT))
    }

    @Test
    fun cosmeticSelectorsCombineSiteRulesGenericRulesAndExceptions() {
        val e = engine(
            """
            ##.generic-ad
            news.com##.promo
            news.com#@#.generic-ad
            other.com##.only-other
            ##+js(abort-on-property-read, ad)
            """.trimIndent()
        )
        val news = e.cosmeticSelectors("news.com")
        assertTrue(news.contains(".promo"))
        assertFalse(news.contains(".generic-ad"))
        assertFalse(news.contains(".only-other"))
        assertFalse(news.any { it.contains("+js") })
        val other = e.cosmeticSelectors("www.other.com")
        assertTrue(other.contains(".only-other"))
        assertTrue(other.contains(".generic-ad"))
        assertFalse(other.contains(".promo"))
    }

    @Test
    fun countsByListAndTotals() {
        val e = FilterEngine(
            listOf(
                AdFilter.parseList("base", "||a.com^\n/ad/"),
                AdFilter.parseList("easylist", "||b.com^\n##.x\n##+js(noop)")
            )
        )
        assertEquals(3, e.networkCount)
        assertEquals(1, e.cosmeticCount)
        assertEquals(1, e.skippedCount)
        assertEquals(2, e.countsByList()["base"])
        assertEquals(2, e.countsByList()["easylist"])
    }
}
