package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardRulesTest {

    private val now = 9_000_000L

    @Test
    fun encodeAndParseRoundTripKeepsAllFields() {
        val rules = listOf(
            GuardRule("site.com", GuardKind.REDIRECT, GuardRuleAction.BLOCK, true, 0L),
            GuardRule("site.com", GuardKind.POPUP, GuardRuleAction.ALLOW, false, now + 1000L)
        )
        val parsed = GuardRuleBook.parse(GuardRuleBook.encode(rules))
        assertEquals(rules, parsed)
    }

    @Test
    fun parseGarbageIsEmpty() {
        assertTrue(GuardRuleBook.parse("nope").isEmpty())
        assertTrue(GuardRuleBook.parse(null).isEmpty())
        assertTrue(GuardRuleBook.parse("").isEmpty())
        assertTrue(GuardRuleBook.parse("[]").isEmpty())
    }

    @Test
    fun putReplacesSameHostAndKindOnly() {
        var rules = emptyList<GuardRule>()
        rules = GuardRuleBook.put(rules, GuardRule("Site.COM.", GuardKind.REDIRECT, GuardRuleAction.ALLOW, true, 0L))
        rules = GuardRuleBook.put(rules, GuardRule("site.com", GuardKind.REDIRECT, GuardRuleAction.BLOCK, true, 0L))
        rules = GuardRuleBook.put(rules, GuardRule("site.com", GuardKind.POPUP, GuardRuleAction.BLOCK, true, 0L))
        assertEquals(2, rules.size)
        assertEquals(GuardRuleAction.BLOCK, GuardRuleBook.find(rules, "site.com", GuardKind.REDIRECT, now)?.action)
        assertEquals(GuardRuleAction.BLOCK, GuardRuleBook.find(rules, "site.com", GuardKind.POPUP, now)?.action)
    }

    @Test
    fun temporaryRuleExpiresAfterTtl() {
        val rule = GuardRule("site.com", GuardKind.REDIRECT, GuardRuleAction.BLOCK, false, now + GuardRuleBook.TEMP_TTL_MS)
        val rules = listOf(rule)
        assertNotNull(GuardRuleBook.find(rules, "site.com", GuardKind.REDIRECT, now + 1))
        assertNotNull(GuardRuleBook.find(rules, "site.com", GuardKind.REDIRECT, now + GuardRuleBook.TEMP_TTL_MS - 1))
        assertNull(GuardRuleBook.find(rules, "site.com", GuardKind.REDIRECT, now + GuardRuleBook.TEMP_TTL_MS + 1))
        assertEquals(1, GuardRuleBook.active(rules, now + 10).size)
        assertEquals(0, GuardRuleBook.active(rules, now + GuardRuleBook.TEMP_TTL_MS + 10).size)
    }

    @Test
    fun permanentRuleNeverExpires() {
        val rules = listOf(GuardRule("site.com", GuardKind.REDIRECT, GuardRuleAction.ALLOW, true, 0L))
        assertNotNull(GuardRuleBook.find(rules, "site.com", GuardKind.REDIRECT, now + 10_000_000_000L))
    }

    @Test
    fun subdomainMatchesParentRuleAndExactRuleWins() {
        var rules = emptyList<GuardRule>()
        rules = GuardRuleBook.put(rules, GuardRule("example.com", GuardKind.POPUP, GuardRuleAction.BLOCK, true, 0L))
        assertEquals(GuardRuleAction.BLOCK, GuardRuleBook.find(rules, "app.example.com", GuardKind.POPUP, now)?.action)
        assertFalse(GuardRuleBook.matches("example.com", "notexample.com"))
        rules = GuardRuleBook.put(rules, GuardRule("app.example.com", GuardKind.POPUP, GuardRuleAction.ALLOW, true, 0L))
        assertEquals(GuardRuleAction.ALLOW, GuardRuleBook.find(rules, "app.example.com", GuardKind.POPUP, now)?.action)
        assertEquals(GuardRuleAction.BLOCK, GuardRuleBook.find(rules, "other.example.com", GuardKind.POPUP, now)?.action)
    }

    @Test
    fun removeSiteDropsOnlyThatHostsRules() {
        var rules = emptyList<GuardRule>()
        rules = GuardRuleBook.put(rules, GuardRule("site.com", GuardKind.REDIRECT, GuardRuleAction.BLOCK, true, 0L))
        rules = GuardRuleBook.put(rules, GuardRule("site.com", GuardKind.POPUP, GuardRuleAction.ALLOW, true, 0L))
        rules = GuardRuleBook.put(rules, GuardRule("other.com", GuardKind.REDIRECT, GuardRuleAction.ALLOW, true, 0L))
        val left = GuardRuleBook.removeSite(rules, "SITE.com")
        assertEquals(listOf("other.com"), left.map { it.host })
    }

    @Test
    fun kindSeparatesRedirectAndPopupRules() {
        var rules = emptyList<GuardRule>()
        rules = GuardRuleBook.put(rules, GuardRule("site.com", GuardKind.REDIRECT, GuardRuleAction.BLOCK, true, 0L))
        assertNull(GuardRuleBook.find(rules, "site.com", GuardKind.POPUP, now))
        assertNotNull(GuardRuleBook.find(rules, "site.com", GuardKind.REDIRECT, now))
    }
}
