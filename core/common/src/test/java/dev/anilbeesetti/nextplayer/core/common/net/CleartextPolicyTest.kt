package dev.anilbeesetti.nextplayer.core.common.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CleartextPolicyTest {

    @After
    fun tearDown() {
        CleartextPolicy.clear()
    }

    @Test
    fun undeclaredHttpIsBlockedWithMessage() {
        assertFalse(CleartextPolicy.isAllowed("http://cdn.example.com/cover.jpg"))
        val error = assertThrows(CleartextBlockedException::class.java) {
            CleartextPolicy.requireAllowed("http://cdn.example.com/cover.jpg")
        }
        assertEquals(
            CleartextPolicy.BLOCKED_MESSAGE,
            error.message,
        )
        assertEquals(
            "cleartext_blocked",
            error.code,
        )
    }

    @Test
    fun declaredHttpBaseUrlAllowsItsOriginOnly() {
        CleartextPolicy.declareBaseUrl("http://192.168.1.10:5244")
        assertTrue(CleartextPolicy.isAllowed("http://192.168.1.10:5244/api/fs/list"))
        assertFalse(CleartextPolicy.isAllowed("http://192.168.1.10:8080/other"))
        assertFalse(CleartextPolicy.isAllowed("http://192.168.1.11:5244/"))
    }

    @Test
    fun declaredHttpBaseUrlDefaultsToPortEightyAndIgnoresHostCase() {
        CleartextPolicy.declareBaseUrl("http://LAN.Example.COM")
        assertTrue(CleartextPolicy.isAllowed("http://lan.example.com/thumb"))
        assertTrue(CleartextPolicy.isAllowed("http://lan.example.com:80/thumb"))
        assertFalse(CleartextPolicy.isAllowed("http://lan.example.com:8080/thumb"))
    }

    @Test
    fun declaredHostAllowsHttpOnAnyPort() {
        CleartextPolicy.declareHost("media.example.com")
        assertTrue(CleartextPolicy.isAllowed("http://media.example.com:8080/cover.jpg"))
        assertTrue(CleartextPolicy.isPluginUrlAllowed("http://media.example.com/cover.jpg"))
        assertFalse(CleartextPolicy.isAllowed("http://other.example.com/cover.jpg"))
    }

    @Test
    fun httpsIsAlwaysAllowed() {
        assertTrue(CleartextPolicy.isAllowed("https://any.example.com/video.mp4"))
    }

    @Test
    fun httpsBaseUrlDoesNotAllowHttpDowngrade() {
        CleartextPolicy.declareBaseUrl("https://secure.example.com")
        assertTrue(CleartextPolicy.isAllowed("https://secure.example.com/api"))
        assertFalse(CleartextPolicy.isAllowed("http://secure.example.com/api"))
        assertFalse(CleartextPolicy.isAllowed("http://secure.example.com:443/api"))
    }

    @Test
    fun loopbackHttpIsAllowedWithoutDeclaration() {
        assertTrue(CleartextPolicy.isAllowed("http://127.0.0.1:5244/x"))
        assertTrue(CleartextPolicy.isAllowed("http://localhost/x"))
        assertTrue(CleartextPolicy.isAllowed("http://[::1]:8080/x"))
        assertFalse(CleartextPolicy.isAllowed("http://127.0.0.1.evil.example/x"))
    }

    @Test
    fun nonHttpSchemesAndMalformedUrlsAreNotTouched() {
        assertTrue(CleartextPolicy.isAllowed("file:///sdcard/movie.mp4"))
        assertTrue(CleartextPolicy.isAllowed("content://media/external/video/1"))
        assertTrue(CleartextPolicy.isAllowed("not a url"))
        assertTrue(CleartextPolicy.isAllowed(""))
    }

    @Test
    fun pluginUrlsRejectNonHttpSchemes() {
        assertFalse(CleartextPolicy.isPluginUrlAllowed("file:///etc/hosts"))
        assertFalse(CleartextPolicy.isPluginUrlAllowed("ftp://example.com/video.mp4"))
        assertFalse(CleartextPolicy.isPluginUrlAllowed("javascript:alert(1)"))
        val error = assertThrows(CleartextBlockedException::class.java) {
            CleartextPolicy.requireAllowedPluginUrl("file:///etc/hosts")
        }
        assertEquals(
            "cleartext_blocked",
            error.code,
        )
    }
}
