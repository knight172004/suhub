package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdRuleBookTest {

    private val now = 5_000_000L

    @Test
    fun encodeAndParseRoundTrip() {
        val rules = listOf(
            AdSiteRule("news.com", AdSiteKind.SITE, AdSiteAction.ALLOW, true, 0L),
            AdSiteRule("news.com", AdSiteKind.THIRD_PARTY, AdSiteAction.BLOCK, false, now + 1000L)
        )
        assertEquals(rules, AdSiteRuleBook.parse(AdSiteRuleBook.encode(rules)))
        assertTrue(AdSiteRuleBook.parse("nope").isEmpty())
        assertTrue(AdSiteRuleBook.parse(null).isEmpty())
    }

    @Test
    fun putReplacesSameHostAndKindOnly() {
        var rules = emptyList<AdSiteRule>()
        rules = AdSiteRuleBook.put(rules, AdSiteRule("Site.COM.", AdSiteKind.SITE, AdSiteAction.ALLOW, true, 0L))
        rules = AdSiteRuleBook.put(rules, AdSiteRule("site.com", AdSiteKind.SITE, AdSiteAction.BLOCK, true, 0L))
        rules = AdSiteRuleBook.put(rules, AdSiteRule("site.com", AdSiteKind.THIRD_PARTY, AdSiteAction.ALLOW, true, 0L))
        assertEquals(2, rules.size)
        assertEquals(AdSiteAction.BLOCK, AdSiteRuleBook.find(rules, "site.com", AdSiteKind.SITE, now)?.action)
        assertEquals(AdSiteAction.ALLOW, AdSiteRuleBook.find(rules, "site.com", AdSiteKind.THIRD_PARTY, now)?.action)
    }

    @Test
    fun temporaryRuleExpiresAndPermanentNeverDoes() {
        val temp = AdSiteRule("site.com", AdSiteKind.SITE, AdSiteAction.ALLOW, false, now + AdSiteRuleBook.TEMP_TTL_MS)
        val perm = AdSiteRule("other.com", AdSiteKind.SITE, AdSiteAction.BLOCK, true, 0L)
        val rules = listOf(temp, perm)
        assertNotNull(AdSiteRuleBook.find(rules, "site.com", AdSiteKind.SITE, now + 1))
        assertNotNull(AdSiteRuleBook.find(rules, "site.com", AdSiteKind.SITE, now + AdSiteRuleBook.TEMP_TTL_MS - 1))
        assertNull(AdSiteRuleBook.find(rules, "site.com", AdSiteKind.SITE, now + AdSiteRuleBook.TEMP_TTL_MS + 1))
        assertNotNull(AdSiteRuleBook.find(rules, "other.com", AdSiteKind.SITE, now + 10_000_000_000L))
    }

    @Test
    fun findsMostSpecificMatchingHost() {
        val rules = listOf(
            AdSiteRule("example.com", AdSiteKind.SITE, AdSiteAction.ALLOW, true, 0L),
            AdSiteRule("news.example.com", AdSiteKind.SITE, AdSiteAction.BLOCK, true, 0L)
        )
        assertEquals(AdSiteAction.ALLOW, AdSiteRuleBook.find(rules, "www.example.com", AdSiteKind.SITE, now)?.action)
        assertEquals(AdSiteAction.BLOCK, AdSiteRuleBook.find(rules, "news.example.com", AdSiteKind.SITE, now)?.action)
        assertNull(AdSiteRuleBook.find(rules, "other.org", AdSiteKind.SITE, now))
    }

    @Test
    fun defaultActionClearsTheRuleAndResetSiteClearsAllKinds() {
        var rules = AdSiteRuleBook.put(emptyList(), AdSiteRule("site.com", AdSiteKind.SITE, AdSiteAction.BLOCK, true, 0L))
        rules = AdSiteRuleBook.put(rules, AdSiteRule("site.com", AdSiteKind.THIRD_PARTY, AdSiteAction.ALLOW, true, 0L))
        rules = AdSiteRuleBook.put(rules, AdSiteRule("site.com", AdSiteKind.SITE, AdSiteAction.DEFAULT, true, 0L))
        assertEquals(1, rules.size)
        assertNull(AdSiteRuleBook.find(rules, "site.com", AdSiteKind.SITE, now))
        assertNotNull(AdSiteRuleBook.find(rules, "site.com", AdSiteKind.THIRD_PARTY, now))
        assertTrue(AdSiteRuleBook.removeSite(rules, "site.com").isEmpty())
    }

    @Test
    fun statsCodecCountsAndCaps() {
        var stats = AdStats()
        for (i in 1..60) {
            stats = AdStatsCodec.record(
                stats,
                BlockSample(i.toLong(), if (i <= 40) "site.com" else "other.com", "https://ads.com/$i", "||ads.com^", "test", "SCRIPT")
            )
        }
        assertEquals(60L, stats.total)
        assertEquals(40L, stats.perSite["site.com"])
        assertEquals(20L, stats.perSite["other.com"])
        assertEquals(AdStatsCodec.MAX_RECENT, stats.recent.size)
        assertEquals(60L, stats.recent.first().time)
        val restored = AdStatsCodec.parse(AdStatsCodec.encode(stats))
        assertEquals(stats.total, restored.total)
        assertEquals(stats.perSite["site.com"], restored.perSite["site.com"])
        assertEquals(stats.recent.first().rule, restored.recent.first().rule)
    }

    @Test
    fun typeInferenceMapsRequestKinds() {
        assertEquals(ResourceType.DOCUMENT, AdFilter.inferType("https://a.com/", "text/html", true))
        assertEquals(ResourceType.IMAGE, AdFilter.inferType("https://a.com/p", "image/png", false))
        assertEquals(ResourceType.SCRIPT, AdFilter.inferType("https://a.com/x.js", "*/*", false))
        assertEquals(ResourceType.XHR, AdFilter.inferType("https://a.com/api", "application/json", false))
        assertEquals(ResourceType.MEDIA, AdFilter.inferType("https://a.com/v", "video/mp4", false))
        assertFalse(AdFilter.sameSite("news.com", "ads.other.com"))
    }
}
