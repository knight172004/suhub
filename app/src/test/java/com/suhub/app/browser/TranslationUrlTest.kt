package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationUrlTest {

    @Test
    fun proxyHostReplacesDotsAndKeepsDashesDistinct() {
        assertEquals("www-example-com.translate.goog", TranslationUrl.proxyHost("www.example.com"))
        assertEquals("my--site-com.translate.goog", TranslationUrl.proxyHost("my-site.com"))
    }

    @Test
    fun buildKeepsPathAndQueryAndAddsTranslateParams() {
        val out = TranslationUrl.build("https://example.com/news/page?id=5&lang=en#top", "ar")
        assertEquals(
            "https://example-com.translate.goog/news/page?id=5&lang=en&_x_tr_sl=auto&_x_tr_tl=ar&_x_tr_hl=en",
            out
        )
    }

    @Test
    fun buildUsesRootWhenNoPath() {
        assertEquals(
            "https://example-com.translate.goog/?_x_tr_sl=auto&_x_tr_tl=fr&_x_tr_hl=en",
            TranslationUrl.build("https://example.com", "fr")
        )
    }

    @Test
    fun buildRefusesNonHttpAndEmptyLanguage() {
        assertEquals("", TranslationUrl.build("ftp://example.com", "ar"))
        assertEquals("", TranslationUrl.build("https://example.com", " "))
        assertTrue(TranslationUrl.isValidLanguage("ar"))
        assertTrue(!TranslationUrl.isValidLanguage("zz"))
        assertEquals("Arabic", TranslationUrl.languageLabel("ar"))
    }
}
