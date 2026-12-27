package dev.anilbeesetti.nextplayer.settings.screens.plugin

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Filesystem helpers for installing plugins.
 *
 * Both the plugin id and every zip entry name come from an untrusted archive, so each path is
 * checked against the plugins directory before anything is written or deleted, and extraction is
 * capped so a zip bomb cannot fill the cache directory.
 */
object PluginFiles {

    /** Maximum number of file entries one plugin zip may contain. */
    const val MAX_ENTRIES = 512

    /** Maximum total uncompressed bytes one plugin zip may expand to. */
    const val MAX_TOTAL_BYTES = 64L * 1024 * 1024

    /** Maximum size of the manifest.json read before extraction. */
    const val MAX_MANIFEST_BYTES = 1 shl 20

    private val ID_PATTERN = Regex("[a-zA-Z0-9_-]+(\\.[a-zA-Z0-9_-]+)*")

    /** True when [id] is a single safe path segment sequence: no leading, trailing or doubled dots. */
    fun isValidId(id: String): Boolean = ID_PATTERN.matches(id)

    /** Directory of one plugin under [root]; throws when [id] is invalid or escapes [root]. */
    fun pluginDir(root: File, id: String): File {
        require(isValidId(id)) { "invalid plugin id: " + id }
        val dir = File(
            root,
            id,
        )
        require(dir.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
            "plugin id escapes plugins directory: " + id
        }
        return dir
    }

    /** Extracts [input] into [target], rejecting escaping entries and oversized archives. */
    fun extractZip(input: InputStream, target: File) {
        val targetPath = target.canonicalFile.toPath()
        var entries = 0
        var total = 0L
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries++
                    require(entries <= MAX_ENTRIES) { "zip has too many entries" }
                    val out = File(
                        target,
                        entry.name,
                    )
                    val outPath = out.canonicalFile.toPath()
                    require(outPath.startsWith(targetPath)) { "bad entry path: " + entry.name }
                    out.parentFile?.mkdirs()
                    out.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= MAX_TOTAL_BYTES) {
                                "zip expands beyond " + MAX_TOTAL_BYTES + " bytes"
                            }
                            output.write(
                                buffer,
                                0,
                                read,
                            )
                        }
                    }
                }
                entry = zip.nextEntry
            }
        }
        require(entries > 0) { "empty zip" }
    }

    /**
     * Reads one text entry from a zip stream without buffering the whole entry, so a huge or
     * missing manifest fails cleanly. Returns null when no entry named [name] exists.
     */
    fun readZipEntry(
        input: InputStream,
        name: String,
        maxBytes: Int = MAX_MANIFEST_BYTES,
    ): String? {
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == name) {
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    val out = ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= maxBytes) { "zip entry too large: " + name }
                        out.write(
                            buffer,
                            0,
                            read,
                        )
                    }
                    return out.toByteArray().decodeToString()
                }
                entry = zip.nextEntry
            }
        }
        return null
    }
}
