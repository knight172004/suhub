package com.suhub.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private fun settings() = BackupCodec.Settings(
        lightTheme = true,
        searchEngine = "DUCKDUCKGO",
        shieldDisabled = listOf("ads.example.com", "tracker.example.com"),
        speedLimitKbps = 512,
        fragments = 8,
        wifiOnly = true,
        filenameTemplate = "{title}-{quality}.{ext}",
        subtitleLangs = listOf("ar", "en"),
        subtitleEmbed = false,
        audioContainer = "opus",
        scheduleMinutes = 615,
        privateFolder = true
    )

    private fun link(url: String = "https://example.com/v", mode: String = "VIDEO") = BackupCodec.Link(
        url = url,
        mode = mode,
        formatId = "22",
        title = "Example",
        quality = "720p",
        audioContainer = "mp3",
        direct = true,
        referer = "https://example.com/",
        userAgent = "agent",
        cookie = "a=b",
        cookieHost = "example.com"
    )

    @Test
    fun roundTripKeepsSettingsAndLinks() {
        val original = BackupCodec.Data(settings(), listOf(link(), link("https://example.com/a", "AUDIO")))
        val raw = BackupCodec.encode(original.settings, original.links)
        val decoded = BackupCodec.decode(raw)
        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun rejectsInvalidJson() {
        assertNull(BackupCodec.decode("not json"))
        assertNull(BackupCodec.decode(""))
        assertNull(BackupCodec.decode(null))
        assertNull(BackupCodec.decode("[1,2,3]"))
    }

    @Test
    fun rejectsWrongMarkerOrVersion() {
        val root = JSONObject(BackupCodec.encode(settings(), emptyList()))
        root.put("marker", "other")
        assertNull(BackupCodec.decode(root.toString()))
        val wrongVersion = JSONObject(BackupCodec.encode(settings(), emptyList()))
        wrongVersion.put("version", 99)
        assertNull(BackupCodec.decode(wrongVersion.toString()))
        val stringVersion = JSONObject(BackupCodec.encode(settings(), emptyList()))
        stringVersion.put("version", "1")
        assertNull(BackupCodec.decode(stringVersion.toString()))
    }

    @Test
    fun rejectsMissingOrMalformedSettings() {
        val noSettings = JSONObject()
        noSettings.put("marker", BackupCodec.MARKER)
        noSettings.put("version", BackupCodec.VERSION)
        noSettings.put("links", org.json.JSONArray())
        assertNull(BackupCodec.decode(noSettings.toString()))

        val badType = JSONObject(BackupCodec.encode(settings(), emptyList()))
        badType.getJSONObject("settings").put("lightTheme", "yes")
        assertNull(BackupCodec.decode(badType.toString()))

        val missingField = JSONObject(BackupCodec.encode(settings(), emptyList()))
        missingField.getJSONObject("settings").remove("scheduleMinutes")
        assertNull(BackupCodec.decode(missingField.toString()))
    }

    @Test
    fun rejectsMissingLinksArray() {
        val root = JSONObject(BackupCodec.encode(settings(), emptyList()))
        root.remove("links")
        assertNull(BackupCodec.decode(root.toString()))
    }

    @Test
    fun skipsBrokenLinkEntriesButKeepsValidOnes() {
        val root = JSONObject(BackupCodec.encode(settings(), emptyList()))
        val links = org.json.JSONArray()
        links.put(JSONObject().put("mode", "VIDEO"))
        links.put(JSONObject().put("url", "ftp://example.com/file"))
        links.put(JSONObject().put("url", "https://example.com/ok").put("mode", "AUDIO"))
        links.put("not an object")
        root.put("links", links)
        val decoded = BackupCodec.decode(root.toString())
        assertNotNull(decoded)
        assertEquals(1, decoded!!.links.size)
        assertEquals("https://example.com/ok", decoded.links[0].url)
        assertEquals("AUDIO", decoded.links[0].mode)
    }

    @Test
    fun normalizesOutOfRangeValuesWhileDecoding() {
        val s = JSONObject()
        s.put("lightTheme", false)
        s.put("searchEngine", "GOOGLE")
        s.put("shieldDisabled", org.json.JSONArray())
        s.put("speedLimitKbps", -50)
        s.put("fragments", 99)
        s.put("wifiOnly", false)
        s.put("filenameTemplate", "   ")
        s.put("subtitleLangs", org.json.JSONArray())
        s.put("subtitleEmbed", true)
        s.put("audioContainer", "wav")
        s.put("scheduleMinutes", 3000)
        s.put("privateFolder", false)
        val root = JSONObject()
        root.put("marker", BackupCodec.MARKER)
        root.put("version", BackupCodec.VERSION)
        root.put("settings", s)
        root.put("links", org.json.JSONArray())
        val decoded = BackupCodec.decode(root.toString())
        assertNotNull(decoded)
        val d = decoded!!.settings
        assertEquals(0, d.speedLimitKbps)
        assertEquals(30, d.fragments)
        assertEquals(Templates.DEFAULT, d.filenameTemplate)
        assertEquals("mp3", d.audioContainer)
        assertEquals(3000 % 1440, d.scheduleMinutes)
        assertTrue(decoded.links.isEmpty())
    }
}
