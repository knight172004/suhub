package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Test

class FragmentsTest {

    @Test
    fun defaultIsFourAndRangeIsTwoToThirty() {
        assertEquals(4, Fragments.DEFAULT)
        assertEquals(2, Fragments.MIN)
        assertEquals(30, Fragments.MAX)
        assertEquals(30, Fragments.choices.last())
    }

    @Test
    fun normalizeClampsTheMultiplier() {
        assertEquals(2, Fragments.normalize(0))
        assertEquals(2, Fragments.normalize(-3))
        assertEquals(2, Fragments.normalize(2))
        assertEquals(7, Fragments.normalize(7))
        assertEquals(16, Fragments.normalize(16))
        assertEquals(30, Fragments.normalize(30))
        assertEquals(30, Fragments.normalize(64))
    }

    @Test
    fun labelCarriesTheMultiplier() {
        assertEquals("2x", Fragments.label(2))
        assertEquals("30x", Fragments.label(30))
        assertEquals("2x", Fragments.label(1))
    }
}
