package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenListDedupeTest {

    @Test
    fun collapsesCopiesOfOneFileInsideOneSource() {
        val duplicates = decideDuplicates(
            listOf(
                row(
                    "/google/yello/废柴少女/ep2.mp4",
                    size = 402_000_000L,
                ),
                row(
                    "/onedrive/yello/废柴少女/ep2.mp4",
                    size = 402_000_000L,
                ),
                row(
                    "/wopan/片/废柴少女/ep2.mp4",
                    size = 402_000_000L,
                ),
            ),
        )

        assertEquals(
            2,
            duplicates.size,
        )
        assertEquals(
            "/google/yello/废柴少女/ep2.mp4",
            duplicates.first().primaryPath,
        )
        assertEquals(
            setOf(
                "/onedrive/yello/废柴少女/ep2.mp4",
                "/wopan/片/废柴少女/ep2.mp4",
            ),
            duplicates.map { it.path }.toSet(),
        )
    }

    @Test
    fun keepsSameNameWithAnotherSizeInsideTheSource() {
        val duplicates = decideDuplicates(
            listOf(
                row(
                    "/a/01.mp4",
                    size = 100L,
                ),
                row(
                    "/b/01.mp4",
                    size = 900L,
                ),
            ),
        )

        assertEquals(
            emptyList<DuplicateRow>(),
            duplicates,
        )
    }

    @Test
    fun keepsSameNameWhenNoSizeIsKnown() {
        val duplicates = decideDuplicates(
            listOf(
                row(
                    "/a/01.mp4",
                    size = 0L,
                ),
                row(
                    "/b/01.mp4",
                    size = 0L,
                ),
            ),
        )

        assertEquals(
            emptyList<DuplicateRow>(),
            duplicates,
        )
    }

    @Test
    fun hidesBackupSourceCopyByNormalisedNameAlone() {
        val duplicates = decideDuplicates(
            listOf(
                row(
                    "/onedrive/yello/Sexlyle .mp4",
                    size = 402_000_000L,
                    sourceId = 1L,
                ),
                row(
                    "/google/yello/sexlyle.mp4",
                    size = 402_000_006L,
                    sourceId = 2L,
                ),
            ),
        )

        assertEquals(
            1,
            duplicates.size,
        )
        assertEquals(
            2L,
            duplicates.single().sourceId,
        )
        assertEquals(
            "/onedrive/yello/Sexlyle .mp4",
            duplicates.single().primaryPath,
        )
    }

    @Test
    fun primarySourceWinsEvenWhenRowsAreUnsorted() {
        val duplicates = decideDuplicates(
            listOf(
                row(
                    "/google/yello/sexlyle.mp4",
                    size = 1L,
                    sourceId = 3L,
                ),
                row(
                    "/onedrive/yello/sexlyle.mp4",
                    size = 2L,
                    sourceId = 1L,
                ),
            ),
        )

        assertEquals(
            1,
            duplicates.size,
        )
        assertEquals(
            3L,
            duplicates.single().sourceId,
        )
        assertEquals(
            "/onedrive/yello/sexlyle.mp4",
            duplicates.single().primaryPath,
        )
    }

    @Test
    fun sameSourceCopyNeverPicksALaterSourceAsWinner() {
        val duplicates = decideDuplicates(
            listOf(
                row(
                    "/b/ep1.mp4",
                    size = 7L,
                    sourceId = 2L,
                ),
                row(
                    "/a/ep1.mp4",
                    size = 7L,
                    sourceId = 1L,
                ),
                row(
                    "/c/ep1.mp4",
                    size = 8L,
                    sourceId = 1L,
                ),
            ),
        )

        assertEquals(
            1,
            duplicates.size,
        )
        assertEquals(
            "/b/ep1.mp4",
            duplicates.single().path,
        )
        assertEquals(
            "/a/ep1.mp4",
            duplicates.single().primaryPath,
        )
    }

    private fun row(path: String, size: Long, sourceId: Long = 1L): NetworkIndexEntity =
        NetworkIndexEntity(
            accountId = 7L,
            sourceId = sourceId,
            path = path,
            parent = path.substringBeforeLast('/'),
            name = path.substringAfterLast('/'),
            nameKey = "",
            isDir = false,
            size = size,
        )
}
