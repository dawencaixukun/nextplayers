package dev.anilbeesetti.nextplayer.feature.more.screens.downloads

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadsProgressTest {

    @Test
    fun `progress is a fraction instead of a percentage`() {
        assertEquals(
            0.25f,
            downloadProgressFraction(downloadedBytes = 25L, totalBytes = 100L),
            0f,
        )
        assertEquals(
            1f,
            downloadProgressFraction(downloadedBytes = 100L, totalBytes = 100L),
            0f,
        )
    }

    @Test
    fun `progress is clamped to the indicator range`() {
        assertEquals(
            0f,
            downloadProgressFraction(downloadedBytes = 10L, totalBytes = 0L),
            0f,
        )
        assertEquals(
            1f,
            downloadProgressFraction(downloadedBytes = 150L, totalBytes = 100L),
            0f,
        )
    }
}
