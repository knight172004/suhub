package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdFilterParserTest {

    private val list = AdFilter.parseList(
        "test",
        """
        [Adblock Plus 2.0]
        ! a comment
        ||ads.example.com^
        ||tracker.example^${'$'}third-party
        |https://cdn.example.com/ads/
        /banner/*
        /^https?:\/\/example\.com\/ad[0-9]+\//
        @@||example.com/allowed^
        @@||site.com^${'$'}document
        ||example.org^${'$'}script,image
        ||example.net^${'$'}domain=news.example|~sub.news.example
        ||example.info^${'$'}important
        ||example.biz^${'$'}badfilter
        example.com##.ad-box
        example.com#@#.ad-box
        ##.generic-ad
        ##+js(abort-on-property-read, foo)
        """.trimIndent()
    )

    @Test
    fun countsRulesAndSkipsUnsupportedOnes() {
        assertEquals(10, list.network.size)
        assertEquals(3, list.cosmetic.size)
        assertEquals(1, list.scriptlets.size)
        assertEquals(0, list.skippedScriptlets)
        assertEquals(0, list.skippedCosmetic)
        assertEquals(0, list.cspRules)
        assertEquals(0, list.skippedUnsupported)
        assertEquals(1, list.badfilters.size)
        assertEquals(0, list.invalid)
        assertEquals(14, list.ruleCount)
    }

    @Test
    fun parsesHostAnchorAndExceptionRules() {
        val host = list.network.first { it.pattern == "||ads.example.com^" }
        assertNotNull(host.hostKey)
        assertEquals("ads.example.com", host.hostKey)
        assertFalse(host.exception)
        val exception = list.network.first { it.pattern == "||example.com/allowed^" }
        assertTrue(exception.exception)
        assertNull(exception.hostKey)
    }

    @Test
    fun parsesThirdPartyAndTypesAndDomainOptions() {
        val third = list.network.first { it.pattern == "||tracker.example^" }
        assertEquals(true, third.thirdParty)
        val typed = list.network.first { it.pattern == "||example.org^" }
        assertEquals(setOf(ResourceType.SCRIPT, ResourceType.IMAGE), typed.types)
        val domainRule = list.network.first { it.pattern == "||example.net^" }
        assertEquals(listOf("news.example"), domainRule.domainsInclude)
        assertEquals(listOf("sub.news.example"), domainRule.domainsExclude)
        val important = list.network.first { it.pattern == "||example.info^" }
        assertTrue(important.important)
    }

    @Test
    fun parsesDocumentExceptionAndRegexAndWildcard() {
        val doc = list.network.first { it.pattern == "||site.com^" }
        assertTrue(doc.exception)
        assertEquals(setOf(ResourceType.DOCUMENT), doc.types)
        val regex = list.network.first { it.isRegex }
        assertEquals("^https?:\\/\\/example\\.com\\/ad[0-9]+\\/", regex.regexSource)
        val wildcard = list.network.first { it.pattern == "/banner/*" }
        assertNull(wildcard.hostKey)
        assertTrue(wildcard.regexSource!!.contains(".*"))
    }

    @Test
    fun parsesCosmeticAndCosmeticException() {
        val specific = list.cosmetic.first { it.selector == ".ad-box" && !it.exception }
        assertEquals(listOf("example.com"), specific.includeDomains)
        val exception = list.cosmetic.first { it.selector == ".ad-box" && it.exception }
        assertEquals(listOf("example.com"), exception.includeDomains)
        val generic = list.cosmetic.first { it.selector == ".generic-ad" }
        assertTrue(generic.includeDomains.isEmpty())
    }

    @Test
    fun parsesNegatedThirdPartyAsFirstParty() {
        val parsed = AdFilter.parseList("t", "||cdn.example^${'$'}~third-party")
        assertEquals(false, parsed.network.first().thirdParty)
    }

    @Test
    fun validatesCustomRules() {
        assertTrue(AdFilter.checkRule("||ads.example.com^").ok)
        assertTrue(AdFilter.checkRule("example.com##.ad-box").ok)
        assertTrue(AdFilter.checkRule("##.ad-box").ok)
        val scriptlet = AdFilter.checkRule("##+js(noop)")
        assertTrue(scriptlet.ok)
        assertNotNull(scriptlet.note)
        assertTrue(AdFilter.checkRule("||ads.example.com^${'$'}badfilter").ok)
        assertTrue(AdFilter.checkRule("||ads.example.com^${'$'}csp=script-src 'self'").ok)
        assertTrue(AdFilter.checkRule("example.com#?#div:-abp-has(.ad)").ok)
        assertFalse(AdFilter.checkRule("example.com#?#div:has-text(x)").ok)
        assertFalse(AdFilter.checkRule("/[unclosed/").ok)
    }
}
