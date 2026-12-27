package dev.anilbeesetti.nextplayer.core.data.download

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineUsageTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun groupsBytesByAccountAndDirectoryIncludingPartialFiles() {
        val root = temp.newFolder("offline")
        write(
            root,
            "1/movies/a.mkv",
            100,
        )
        write(
            root,
            "1/movies/b.mkv",
            50,
        )
        write(
            root,
            "1/movies/c.mkv.part",
            25,
        )
        write(
            root,
            "1/series/ep1.mkv",
            400,
        )
        write(
            root,
            "2/movies/d.mkv",
            70,
        )
        // An empty directory holds nothing and must not show up as usage.
        assertTrue(
            File(
                root,
                "2/empty",
            ).mkdirs(),
        )

        val usage = scanOfflineUsage(root)

        assertEquals(
            645L,
            usage.totalBytes,
        )
        assertEquals(
            5,
            usage.totalFiles,
        )
        assertEquals(
            listOf(
                1L,
                2L,
            ),
            usage.accounts.map { it.accountId },
        )
        val first = usage.accounts.first()
        assertEquals(
            575L,
            first.bytes,
        )
        assertEquals(
            listOf(
                "/series",
                "/movies",
            ),
            first.directories.map { it.directory },
        )
        assertEquals(
            OfflineDirectoryUsage(
                directory = "/movies",
                bytes = 175L,
                fileCount = 3,
            ),
            first.directories.last(),
        )
        assertEquals(
            70L,
            usage.accounts.last().bytes,
        )
    }

    @Test
    fun reportsNothingWhenTheOfflineFolderDoesNotExist() {
        val usage = scanOfflineUsage(
            File(
                temp.root,
                "missing",
            ),
        )

        assertEquals(
            OfflineUsage.EMPTY,
            usage,
        )
    }

    @Test
    fun mapsRemotePathsToTheirDirectory() {
        assertEquals(
            "/movies",
            remoteDirectoryOf("/movies/a.mkv"),
        )
        assertEquals(
            "/movies/season1",
            remoteDirectoryOf("movies/season1/a.mkv"),
        )
        assertEquals(
            "/",
            remoteDirectoryOf("/a.mkv"),
        )
        assertEquals(
            "/",
            remoteDirectoryOf(""),
        )
    }

    private fun write(root: File, relativePath: String, bytes: Int): File {
        val file = File(
            root,
            relativePath,
        )
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(bytes))
        return file
    }
}
