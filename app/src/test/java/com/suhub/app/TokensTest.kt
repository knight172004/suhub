package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokensTest {

    @Test
    fun spacingScaleIsOrderedAndFixed() {
        assertEquals(listOf(4, 8, 12, 16, 20, 24), Tokens.spacing)
        assertEquals(Tokens.spacing.sorted(), Tokens.spacing)
        assertEquals(Tokens.spacing.distinct(), Tokens.spacing)
    }

    @Test
    fun radiiAndIconsAreOrdered() {
        assertEquals(listOf(12, 16, 20, 28), Tokens.radii)
        assertEquals(listOf(20, 24), Tokens.icons)
        assertTrue(Tokens.radii == Tokens.radii.sorted())
        assertTrue(Tokens.icons == Tokens.icons.sorted())
    }

    @Test
    fun fixedHeightsAreSane() {
        assertEquals(56, Tokens.Row)
        assertEquals(76, Tokens.ListItem)
        assertEquals(52, Tokens.Button)
        assertEquals(64, Tokens.NavBar)
        assertTrue(Tokens.ListItem > Tokens.Row)
        assertTrue(Tokens.Button >= 48)
        assertTrue(Tokens.NavBar >= Tokens.Row)
    }
}
