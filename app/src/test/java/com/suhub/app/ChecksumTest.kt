package com.suhub.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ChecksumTest {
    private val sha256Hex = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    private val md5Hex = "d41d8cd98f00b204e9800998ecf8427e"

    private fun b64OfHex(hex: String): String {
        val bytes = ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        return Base64.getEncoder().encodeToString(bytes)
    }

    @Test
    fun hexIsLowercaseAndPadded() {
        assertEquals("00ff10", Checksum.hex(byteArrayOf(0, -1, 16)))
    }

    @Test
    fun cleanHexAcceptsOnlyHexOfTheRightLength() {
        assertEquals(sha256Hex, Checksum.cleanHex(sha256Hex.uppercase(), 64))
        assertEquals("", Checksum.cleanHex("abc", 64))
        assertEquals("", Checksum.cleanHex("z".repeat(32), 32))
        assertEquals("", Checksum.cleanHex(null, 32))
    }

    @Test
    fun contentMd5IsBase64OfSixteenBytes() {
        assertEquals(SourceHash(Checksum.MD5, md5Hex), Checksum.fromContentMd5(b64OfHex(md5Hex)))
        assertNull(Checksum.fromContentMd5("not base64!!"))
        assertNull(Checksum.fromContentMd5(null))
    }

    @Test
    fun digestHeadersGiveSha256OrMd5() {
        assertEquals(
            SourceHash(Checksum.SHA256, sha256Hex),
            Checksum.fromDigestHeader("SHA-256=" + b64OfHex(sha256Hex))
        )
        assertEquals(
            SourceHash(Checksum.SHA256, sha256Hex),
            Checksum.fromDigestHeader("sha-256=:" + b64OfHex(sha256Hex) + ":")
        )
        assertEquals(
            SourceHash(Checksum.MD5, md5Hex),
            Checksum.fromDigestHeader("crc32c=abcd, md5=" + b64OfHex(md5Hex))
        )
        assertNull(Checksum.fromDigestHeader("crc32c=abcd"))
        assertNull(Checksum.fromDigestHeader("sha-256=" + b64OfHex(md5Hex)))
        assertNull(Checksum.fromDigestHeader(""))
    }

    @Test
    fun headersPreferContentMd5ThenDigest() {
        val md5 = b64OfHex(md5Hex)
        val sha = b64OfHex(sha256Hex)
        assertEquals(Checksum.MD5, Checksum.fromHeaders(md5, null, null, null)?.algo)
        assertEquals(Checksum.SHA256, Checksum.fromHeaders(null, "sha-256=:$sha:", null, null)?.algo)
        assertEquals(Checksum.MD5, Checksum.fromHeaders(null, null, null, "md5=$md5")?.algo)
        assertNull(Checksum.fromHeaders(null, null, null, null))
    }

    @Test
    fun formatHashPrefersSha256() {
        assertEquals(SourceHash(Checksum.SHA256, sha256Hex), Checksum.formatHash(sha256Hex, md5Hex))
        assertEquals(SourceHash(Checksum.MD5, md5Hex), Checksum.formatHash("", md5Hex))
        assertNull(Checksum.formatHash("", ""))
        assertNull(Checksum.formatHash("nope", "nope"))
    }

    @Test
    fun encodeAndDecodeRoundTrip() {
        val hash = SourceHash(Checksum.SHA256, sha256Hex)
        assertEquals(hash, Checksum.decode(Checksum.encode(hash)))
        assertEquals(SourceHash(Checksum.MD5, md5Hex), Checksum.decode("md5:" + md5Hex))
        assertNull(Checksum.decode("sha256:abc"))
        assertNull(Checksum.decode(""))
        assertNull(Checksum.decode(null))
    }

    @Test
    fun matchesIgnoresCase() {
        val hash = SourceHash(Checksum.SHA256, sha256Hex)
        assertTrue(Checksum.matches(hash, sha256Hex.uppercase()))
        assertFalse(Checksum.matches(hash, md5Hex))
    }

    @Test
    fun formatParserKeepsHashesItFinds() {
        val json = """{"formats":[
          {"format_id":"18","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":360,"sha256":"$sha256Hex"},
          {"format_id":"22","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":720,"hashes":{"md5":"$md5Hex"}},
          {"format_id":"137","ext":"mp4","vcodec":"avc1","acodec":"none","height":1080}
        ]}"""
        val options = MediaFormats.parse(JSONObject(json))
        assertEquals(sha256Hex, options.first { it.id == "18" }.sha256)
        assertEquals(md5Hex, options.first { it.id == "22" }.md5)
        assertEquals("", options.first { it.id == "137" }.sha256)
        assertEquals("", options.first { it.id == "137" }.md5)
    }
}
