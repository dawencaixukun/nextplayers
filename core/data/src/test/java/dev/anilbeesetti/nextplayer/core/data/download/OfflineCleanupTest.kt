package dev.anilbeesetti.nextplayer.core.data.download

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineCleanupTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun clearsEverythingIncludingOrphansAndPartialFiles() {
        val root = temp.newFolder("offline")
        write(
            root,
            "1/movies/a.mkv",
            100,
        )
        write(
            root,
            "1/movies/b.mkv.part",
            30,
        )
        write(
            root,
            "2/series/ep1.mkv",
            40,
        )
        write(
            root,
            "stray.tmp",
            10,
        )

        val freed = clearOfflineFiles(root)

        assertEquals(
            180L,
            freed,
        )
        assertTrue(root.isDirectory)
        assertEquals(
            emptyList<String>(),
            root.list()?.toList().orEmpty(),
        )
    }

    @Test
    fun clearsOneAccountAndLeavesTheOtherAlone() {
        val root = temp.newFolder("offline")
        write(
            root,
            "1/movies/a.mkv",
            100,
        )
        write(
            root,
            "2/movies/d.mkv",
            70,
        )

        val freed = clearOfflineFiles(
            root,
            accountId = 1L,
        )

        assertEquals(
            100L,
            freed,
        )
        assertFalse(
            File(
                root,
                "1",
            ).exists(),
        )
        assertTrue(
            File(
                root,
                "2/movies/d.mkv",
            ).isFile,
        )
    }

    @Test
    fun clearsOneDirectoryAndPrunesItsEmptyParents() {
        val root = temp.newFolder("offline")
        write(
            root,
            "1/movies/season1/a.mkv",
            100,
        )
        write(
            root,
            "1/movies/season2/b.mkv",
            60,
        )
        write(
            root,
            "1/series/c.mkv",
            20,
        )

        val freed = clearOfflineFiles(
            root,
            accountId = 1L,
            directory = "/movies/season1",
        )

        assertEquals(
            100L,
            freed,
        )
        assertFalse(
            File(
                root,
                "1/movies/season1",
            ).exists(),
        )
        assertTrue(
            File(
                root,
                "1/movies/season2/b.mkv",
            ).isFile,
        )
        assertTrue(
            File(
                root,
                "1/series/c.mkv",
            ).isFile,
        )
    }

    @Test
    fun prunesParentsThatBecomeEmpty() {
        val root = temp.newFolder("offline")
        write(
            root,
            "1/docs/only/a.mkv",
            10,
        )
        write(
            root,
            "1/movies/b.mkv",
            20,
        )

        val freed = clearOfflineFiles(
            root,
            accountId = 1L,
            directory = "/docs/only",
        )

        assertEquals(
            10L,
            freed,
        )
        assertFalse(
            File(
                root,
                "1/docs",
            ).exists(),
        )
        assertTrue(
            File(
                root,
                "1/movies/b.mkv",
            ).isFile,
        )
    }

    @Test
    fun clearsTheAccountRootWhenDirectoryIsSlash() {
        val root = temp.newFolder("offline")
        write(
            root,
            "1/a.mkv",
            10,
        )
        write(
            root,
            "1/movies/b.mkv",
            20,
        )

        val freed = clearOfflineFiles(
            root,
            accountId = 1L,
            directory = "/",
        )

        assertEquals(
            30L,
            freed,
        )
        assertFalse(
            File(
                root,
                "1",
            ).exists(),
        )
    }

    @Test
    fun refusesPathsThatEscapeTheAccountFolder() {
        val root = temp.newFolder("offline")
        write(
            root,
            "1/a.mkv",
            10,
        )
        write(
            root,
            "2/b.mkv",
            20,
        )

        val freed = clearOfflineFiles(
            root,
            accountId = 1L,
            directory = "../2",
        )

        assertEquals(
            0L,
            freed,
        )
        assertTrue(
            File(
                root,
                "2/b.mkv",
            ).isFile,
        )
        assertEquals(
            0L,
            clearOfflineFiles(
                root,
                directory = "/movies",
            ),
        )
        assertTrue(
            File(
                root,
                "1/a.mkv",
            ).isFile,
        )
    }

    @Test
    fun deletesAFinishedFileWithItsPartialLeftover() {
        val root = temp.newFolder("offline")
        val file = write(
            root,
            "1/movies/a.mkv",
            100,
        )
        val part = write(
            root,
            "1/movies/a.mkv.part",
            40,
        )

        val freed = deleteOfflineFile(
            root,
            file.absolutePath,
        )

        assertEquals(
            140L,
            freed,
        )
        assertFalse(file.exists())
        assertFalse(part.exists())
        assertFalse(
            File(
                root,
                "1",
            ).exists(),
        )
    }

    @Test
    fun refusesToDeleteFilesOutsideTheOfflineFolder() {
        val root = temp.newFolder("offline")
        root.mkdirs()
        val outside = File(
            temp.root,
            "outside.mkv",
        )
        outside.writeBytes(ByteArray(10))

        assertEquals(
            0L,
            deleteOfflineFile(
                root,
                outside.absolutePath,
            ),
        )
        assertTrue(outside.isFile)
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
