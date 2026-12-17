package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCodecTest {

    @Test
    fun keepsTabOrderSelectedTabAndHistory() {
        val session = BrowserSession(
            selected = 1,
            tabs = listOf(
                SessionTab("https://first.test/a", "First", listOf("https://first.test/a"), 0),
                SessionTab(
                    "https://second.test/c",
                    "Second",
                    listOf("https://second.test/a", "https://second.test/b", "https://second.test/c"),
                    2
                )
            )
        )
        val decoded = SessionCodec.decode(SessionCodec.encode(session))
        assertEquals(2, decoded.tabs.size)
        assertEquals(1, decoded.selected)
        assertEquals("https://first.test/a", decoded.tabs[0].url)
        assertEquals("https://second.test/c", decoded.tabs[1].url)
        assertEquals(3, decoded.tabs[1].history.size)
        assertEquals(2, decoded.tabs[1].historyIndex)
        assertEquals("https://second.test/b", decoded.tabs[1].history[1])
    }

    @Test
    fun decodesLegacyOrBrokenTextSafely() {
        assertEquals(0, SessionCodec.decode(null).tabs.size)
        assertEquals(0, SessionCodec.decode("not json").tabs.size)
        assertTrue(SessionCodec.decode("""{"selected":5,"tabs":[{"url":"https://a.test/","title":"A"}]}""").tabs.isNotEmpty())
        assertEquals(0, SessionCodec.decode("""{"selected":5,"tabs":[{"url":"https://a.test/","title":"A"}]}""").selected)
    }
}
