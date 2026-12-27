package dev.anilbeesetti.nextplayer.settings.screens.plugin

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PluginFilesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun dotIdsAreRejected() {
        assertFalse(PluginFiles.isValidId("."))
        assertFalse(PluginFiles.isValidId(".."))
        assertFalse(PluginFiles.isValidId("a..b"))
        assertFalse(PluginFiles.isValidId(".hidden"))
        assertFalse(PluginFiles.isValidId("trailing."))
        assertFalse(PluginFiles.isValidId(""))
        assertFalse(PluginFiles.isValidId("a/b"))
    }

    @Test
    fun normalIdsAreAccepted() {
        assertTrue(PluginFiles.isValidId("baoliao"))
        assertTrue(PluginFiles.isValidId("com.example.plugin-1_2"))
    }

    @Test
    fun pluginDirRejectsDotDot() {
        val root = temp.newFolder("plugins")
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.pluginDir(
                root,
                "..",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.pluginDir(
                root,
                ".",
            )
        }
    }

    @Test
    fun pluginDirStaysUnderRoot() {
        val root = temp.newFolder("plugins")
        val dir = PluginFiles.pluginDir(
            root,
            "baoliao",
        )
        assertEquals(
            File(
                root,
                "baoliao",
            ).canonicalPath,
            dir.canonicalPath,
        )
    }

    @Test
    fun extractZipRejectsSiblingPrefixEscape() {
        val tmp = temp.newFolder("plugin_import_1")
        val sibling = File(
            tmp.parentFile,
            "plugin_import_1_evil",
        )
        val payload = zipOf("../plugin_import_1_evil/pwn.txt" to "x".toByteArray())
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.extractZip(
                ByteArrayInputStream(payload),
                tmp,
            )
        }
        assertFalse(
            File(
                sibling,
                "pwn.txt",
            ).exists(),
        )
    }

    @Test
    fun extractZipRejectsParentEscape() {
        val tmp = temp.newFolder("plugin_import_2")
        val payload = zipOf("../outside.txt" to "x".toByteArray())
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.extractZip(
                ByteArrayInputStream(payload),
                tmp,
            )
        }
        assertFalse(
            File(
                tmp.parentFile,
                "outside.txt",
            ).exists(),
        )
    }

    @Test
    fun extractZipExtractsNestedEntries() {
        val tmp = temp.newFolder("plugin_import_3")
        val payload = zipOf(
            "manifest.json" to "{}".toByteArray(),
            "assets/icon.png" to byteArrayOf(
                1,
                2,
                3,
            ),
        )
        PluginFiles.extractZip(
            ByteArrayInputStream(payload),
            tmp,
        )
        assertTrue(
            File(
                tmp,
                "manifest.json",
            ).isFile,
        )
        assertEquals(
            3,
            File(
                tmp,
                "assets/icon.png",
            ).length().toInt(),
        )
    }

    @Test
    fun extractZipRejectsTooManyEntries() {
        val tmp = temp.newFolder("plugin_import_4")
        val count = PluginFiles.MAX_ENTRIES + 1
        val entries = Array(count) { index -> "f$index.txt" to "x".toByteArray() }
        val payload = zipOf(*entries)
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.extractZip(
                ByteArrayInputStream(payload),
                tmp,
            )
        }
    }

    @Test
    fun extractZipRejectsZipBomb() {
        val tmp = temp.newFolder("plugin_import_5")
        val big = ByteArray(1024 * 1024)
        val count = (PluginFiles.MAX_TOTAL_BYTES / big.size).toInt() + 1
        val entries = Array(count) { index -> "big$index.bin" to big }
        val payload = zipOf(*entries)
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.extractZip(
                ByteArrayInputStream(payload),
                tmp,
            )
        }
    }

    @Test
    fun extractZipRejectsEmptyZip() {
        val tmp = temp.newFolder("plugin_import_6")
        val payload = zipOf()
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.extractZip(
                ByteArrayInputStream(payload),
                tmp,
            )
        }
    }

    @Test
    fun readZipEntryReturnsManifestAndRejectsOversized() {
        val payload = zipOf("manifest.json" to "{\"id\":\"demo\"}".toByteArray())
        val text = PluginFiles.readZipEntry(
            ByteArrayInputStream(payload),
            "manifest.json",
        )
        assertEquals(
            "{\"id\":\"demo\"}",
            text,
        )
        assertThrows(IllegalArgumentException::class.java) {
            PluginFiles.readZipEntry(
                ByteArrayInputStream(payload),
                "manifest.json",
                4,
            )
        }
    }
}
