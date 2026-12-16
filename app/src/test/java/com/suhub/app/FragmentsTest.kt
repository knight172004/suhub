package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Test

class FragmentsTest {

    @Test
    fun defaultIsFour() {
        assertEquals(4, Fragments.DEFAULT)
        assertEquals(listOf(1, 2, 4, 8), Fragments.choices)
    }

    @Test
    fun normalizeClampsAndRoundsToAChoice() {
        assertEquals(1, Fragments.normalize(0))
        assertEquals(1, Fragments.normalize(-3))
        assertEquals(2, Fragments.normalize(2))
        assertEquals(4, Fragments.normalize(4))
        assertEquals(8, Fragments.normalize(8))
        assertEquals(8, Fragments.normalize(16))
    }

    @Test
    fun labelIsTheNumber() {
        assertEquals("1", Fragments.label(1))
        assertEquals("8", Fragments.label(8))
    }
}
