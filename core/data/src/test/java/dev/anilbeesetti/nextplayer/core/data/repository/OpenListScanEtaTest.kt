package dev.anilbeesetti.nextplayer.core.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenListScanEtaTest {

    @Test
    fun remainingTimeFollowsThePaceOfProcessedDirectories() {
        // 4 folders in 2 s is 0.5 s each; 6 left therefore take about 3 s.
        assertEquals(
            3L,
            OpenListIndexRepository.estimateRemainingSeconds(
                scanned = 4,
                total = 10,
                elapsedMs = 2_000L,
            ),
        )
    }

    @Test
    fun noEstimateWithoutEnoughHistoryOrRemainingWork() {
        assertNull(
            OpenListIndexRepository.estimateRemainingSeconds(
                scanned = 1,
                total = 10,
                elapsedMs = 2_000L,
            ),
        )
        assertNull(
            OpenListIndexRepository.estimateRemainingSeconds(
                scanned = 4,
                total = 10,
                elapsedMs = 100L,
            ),
        )
        assertNull(
            OpenListIndexRepository.estimateRemainingSeconds(
                scanned = 10,
                total = 10,
                elapsedMs = 2_000L,
            ),
        )
    }

    @Test
    fun estimateNeverDropsBelowOneSecond() {
        assertEquals(
            1L,
            OpenListIndexRepository.estimateRemainingSeconds(
                scanned = 100,
                total = 101,
                elapsedMs = 600L,
            ),
        )
    }
}
