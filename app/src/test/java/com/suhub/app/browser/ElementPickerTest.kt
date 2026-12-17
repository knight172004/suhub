package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElementPickerTest {

    @Test
    fun buildsSiteScopedCosmeticRule() {
        assertEquals("www.example.com##.banner > a", ElementPicker.ruleFor("WWW.Example.com.", ".banner > a"))
        assertEquals("news.example##div.ad", ElementPicker.ruleFor("news.example", "div.ad"))
    }

    @Test
    fun rejectsInvalidHostsAndSelectors() {
        assertNull(ElementPicker.ruleFor("", ".ad"))
        assertNull(ElementPicker.ruleFor("localhost", ".ad"))
        assertNull(ElementPicker.ruleFor("site.com", ""))
        assertNull(ElementPicker.ruleFor("site.com", "div\n.ad"))
        assertNull(ElementPicker.ruleFor("site.com", "div{display:none}"))
        assertNull(ElementPicker.ruleFor("site.com", "##+js(noop)"))
        assertTrue(ElementPicker.validSelector("#ad-box"))
        assertTrue(ElementPicker.validSelector("div.banner:nth-of-type(2)"))
        assertFalse(ElementPicker.validSelector("div{color:red}"))
    }

    @Test
    fun readsSelectorFromBridgeJson() {
        val raw = "{\"selector\":\"#ad-box\"}"
        assertEquals("#ad-box", ElementPicker.selectorFromJson(raw))
        assertNull(ElementPicker.selectorFromJson("not json"))
        assertNull(ElementPicker.selectorFromJson("{\"selector\":\"a{}}\""))
        assertNull(ElementPicker.selectorFromJson(null))
    }

    @Test
    fun pickerRuleParsesAsCosmeticFilter() {
        val rule = ElementPicker.ruleFor("example.com", "div.sponsored")!!
        val parsed = AdFilter.parseList("custom", rule)
        assertEquals(1, parsed.cosmetic.size)
        assertEquals(listOf("example.com"), parsed.cosmetic.first().includeDomains)
        assertEquals("div.sponsored", parsed.cosmetic.first().selector)
        val engine = FilterEngine(listOf(parsed))
        assertTrue(engine.cosmeticSelectors("example.com").contains("div.sponsored"))
        assertFalse(engine.cosmeticSelectors("other.com").contains("div.sponsored"))
    }
}
