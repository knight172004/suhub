package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentChoiceTest {

    private val defaultUa =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

    @Test
    fun defaultIsUsedWithNoCustomString() {
        assertEquals(defaultUa, UserAgentChoice.resolve(desktop = false, custom = "", defaultUa = defaultUa))
    }

    @Test
    fun blankCustomStringFallsBackToDefault() {
        assertEquals(defaultUa, UserAgentChoice.resolve(desktop = false, custom = "   ", defaultUa = defaultUa))
    }

    @Test
    fun customStringIsTrimmedAndUsed() {
        assertEquals(
            "MyBrowser/1.0",
            UserAgentChoice.resolve(desktop = false, custom = "  MyBrowser/1.0  ", defaultUa = defaultUa)
        )
    }

    @Test
    fun desktopModeWinsOverCustomAndDefault() {
        assertEquals(
            UserAgentChoice.DESKTOP,
            UserAgentChoice.resolve(desktop = true, custom = "MyBrowser/1.0", defaultUa = defaultUa)
        )
    }

    @Test
    fun desktopAgentIsNotMobile() {
        assertTrue(UserAgentChoice.DESKTOP.contains("Mozilla/5.0"))
        assertFalse(UserAgentChoice.DESKTOP.contains("Mobile"))
    }
}
