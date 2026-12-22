package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.data.openlist.OpenListEntry
import dev.anilbeesetti.nextplayer.core.data.openlist.OpenListException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenListPlaybackUrlTest {

    @Test
    fun `expired token is refreshed and resolve is retried once`() = runTest {
        val attemptedTokens = mutableListOf<String>()
        var refreshes = 0

        val entry = resolveWithRefreshedToken(
            initialToken = "old-token",
            refreshToken = {
                refreshes++
                "fresh-token"
            },
            resolve = { token ->
                attemptedTokens += token
                if (token == "old-token") {
                    throw OpenListException("HTTP 401 unauthorized")
                }
                entry()
            },
        )

        assertEquals("https://example.com/video.mp4", entry?.rawUrl)
        assertEquals(listOf("old-token", "fresh-token"), attemptedTokens)
        assertEquals(1, refreshes)
    }

    @Test
    fun `non-auth failure does not refresh or retry`() = runTest {
        var refreshes = 0
        var attempts = 0

        val entry = resolveWithRefreshedToken(
            initialToken = "token",
            refreshToken = {
                refreshes++
                "fresh-token"
            },
            resolve = {
                attempts++
                throw OpenListException("HTTP 500 server error")
            },
        )

        assertNull(entry)
        assertEquals(1, attempts)
        assertEquals(0, refreshes)
    }

    @Test
    fun `unchanged refreshed token does not retry`() = runTest {
        var attempts = 0

        val entry = resolveWithRefreshedToken(
            initialToken = "same-token",
            refreshToken = { "same-token" },
            resolve = {
                attempts++
                throw OpenListException("HTTP 401 unauthorized")
            },
        )

        assertNull(entry)
        assertEquals(1, attempts)
    }

    private fun entry() = OpenListEntry(
        path = "/video.mp4",
        name = "video.mp4",
        isDir = false,
        size = 1L,
        modified = 0L,
        thumb = null,
        rawUrl = "https://example.com/video.mp4",
    )
}
