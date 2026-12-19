package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestAttrsTest {

    @Test
    fun parsesQuotedAndUnquotedAttributes() {
        val attrs = ManifestAttrs.of("METHOD=AES-128,URI=\"https://x/key.bin\",IV=0x01,BANDWIDTH=128000")
        assertEquals("AES-128", attrs["METHOD"])
        assertEquals("https://x/key.bin", attrs["URI"])
        assertEquals("0x01", attrs["IV"])
        assertEquals("128000", attrs["BANDWIDTH"])
    }

    @Test
    fun upperCasesKeysAndKeepsTheFirstValue() {
        val attrs = ManifestAttrs.of("height=\"720\" HEIGHT=\"1080\" codecs=\"avc1.4d401e\"")
        assertEquals("720", attrs["HEIGHT"])
        assertEquals("avc1.4d401e", attrs["CODECS"])
    }

    @Test
    fun emptyAndMalformedInputGivesNoCrash() {
        assertTrue(ManifestAttrs.of("").isEmpty())
        assertTrue(ManifestAttrs.of("nothing here").isEmpty())
        assertEquals("", ManifestAttrs.of("URI=\"\"").get("URI"))
    }
}
