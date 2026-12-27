package dev.anilbeesetti.nextplayer.core.data.download

import java.io.File

/** Suffix the download worker appends while a file is still incomplete. */
internal const val OFFLINE_PART_SUFFIX = ".part"

/** Bytes one directory of an account's offline folder takes on disk. */
data class OfflineDirectoryUsage(
    /** Remote directory the files belong to, e.g. /movies; "/" is the account root. */
    val directory: String,
    val bytes: Long,
    val fileCount: Int,
)

/** Bytes one OpenList account's offline folder takes on disk. */
data class OfflineAccountUsage(
    val accountId: Long,
    val bytes: Long,
    val fileCount: Int,
    val directories: List<OfflineDirectoryUsage>,
)

/** What files/offline really holds, broken down by account and directory. */
data class OfflineUsage(
    val totalBytes: Long,
    val totalFiles: Int,
    val accounts: List<OfflineAccountUsage>,
) {
    companion object {
        val EMPTY = OfflineUsage(
            totalBytes = 0L,
            totalFiles = 0,
            accounts = emptyList(),
        )
    }
}

/**
 * Adds up every file under files/offline/&lt;accountId&gt;/&lt;remote path&gt;.
 *
 * The walk reads the disk instead of the download_task table on purpose: a .part file of a
 * paused download, a file whose task row was cancelled and a row whose file is already gone
 * are exactly the leftovers the user needs to see.
 */
internal fun scanOfflineUsage(offlineRoot: File): OfflineUsage {
    if (!offlineRoot.isDirectory) return OfflineUsage.EMPTY
    val accounts = offlineRoot.listFiles().orEmpty()
        .filter { entry -> entry.isDirectory && entry.name.toLongOrNull() != null }
        .map { dir ->
            val directories = dir.walkTopDown()
                .filter { file -> file.isFile }
                .groupBy { file -> remoteDirectoryOf(file.relativeTo(dir).invariantSeparatorsPath) }
                .map { (directory, files) ->
                    OfflineDirectoryUsage(
                        directory = directory,
                        bytes = files.sumOf { file -> file.length() },
                        fileCount = files.size,
                    )
                }
                .sortedWith(
                    compareByDescending<OfflineDirectoryUsage> { it.bytes }
                        .thenBy { it.directory },
                )
            OfflineAccountUsage(
                accountId = dir.name.toLong(),
                bytes = directories.sumOf { it.bytes },
                fileCount = directories.sumOf { it.fileCount },
                directories = directories,
            )
        }
        .filter { account -> account.fileCount > 0 }
        .sortedWith(
            compareByDescending<OfflineAccountUsage> { it.bytes }
                .thenBy { it.accountId },
        )
    return OfflineUsage(
        totalBytes = accounts.sumOf { it.bytes },
        totalFiles = accounts.sumOf { it.fileCount },
        accounts = accounts,
    )
}

/**
 * Deletes what the offline folder holds for one account and/or one remote directory and returns
 * the bytes freed. Both arguments null clears every account; a [directory] of "/" clears the
 * account root. A directory without an account, or a path that resolves outside its account
 * folder, clears nothing.
 */
internal fun clearOfflineFiles(
    offlineRoot: File,
    accountId: Long? = null,
    directory: String? = null,
): Long {
    if (!offlineRoot.isDirectory) return 0L
    val root = offlineRoot.canonicalFile
    if (accountId == null) {
        if (directory != null) return 0L
        return root.listFiles().orEmpty().sumOf { child ->
            deleteTree(
                child,
                root,
            )
        }
    }
    val accountDir = File(
        root,
        accountId.toString(),
    )
    val target = if (directory == null) {
        accountDir
    } else {
        File(
            accountDir,
            directory.trim('/'),
        )
    }
    // The target may be the account folder itself, but never a path that leaves it.
    if (!isInside(
            target,
            accountDir,
        ) || !isStrictlyInside(
            target,
            root,
        )
    ) {
        return 0L
    }
    val freed = deleteTree(
        target,
        root,
    )
    pruneEmptyDirectories(
        target.parentFile,
        accountDir,
    )
    return freed
}

/** Deletes one task's finished file and its .part leftover; returns the bytes freed. */
internal fun deleteOfflineFile(offlineRoot: File, localPath: String): Long {
    if (!offlineRoot.isDirectory) return 0L
    val root = offlineRoot.canonicalFile
    val file = File(localPath)
    val part = File(localPath + OFFLINE_PART_SUFFIX)
    if (!isStrictlyInside(
            file,
            root,
        )
    ) {
        return 0L
    }
    val freed = listOf(
        file,
        part,
    ).filter { it.isFile }.sumOf { it.length() }
    file.delete()
    part.delete()
    pruneEmptyDirectories(
        file.parentFile,
        root,
    )
    return freed
}

/**
 * Directory part of a path with a leading slash: "/movies/a.mkv" -> "/movies", "a.mkv" -> "/".
 * The offline folder mirrors the remote path, so this is also the directory key the usage
 * breakdown groups by.
 */
internal fun remoteDirectoryOf(path: String): String {
    val normalized = "/" + path.trim('/')
    val slash = normalized.lastIndexOf('/')
    return normalized.substring(
        startIndex = 0,
        endIndex = slash,
    ).ifEmpty { "/" }
}

private fun deleteTree(target: File, root: File): Long {
    if (!isStrictlyInside(
            target,
            root,
        )
    ) {
        return 0L
    }
    val files = if (target.isFile) {
        listOf(target)
    } else {
        target.walkTopDown().filter { file -> file.isFile }.toList()
    }
    val freed = files.sumOf { file -> file.length() }
    target.deleteRecursively()
    return freed
}

/** Deletes [dir] and its parents while they stay inside [stop] and hold nothing anymore. */
private fun pruneEmptyDirectories(dir: File?, stop: File) {
    var current = dir
    while (current != null && isStrictlyInside(
            current,
            stop,
        ) && current.isDirectory
    ) {
        if (!current.delete()) return
        current = current.parentFile
    }
}

/** True when [target] resolves to [root] itself or something under it. */
private fun isInside(target: File, root: File): Boolean {
    val rootPath = root.canonicalPath
    val targetPath = target.canonicalPath
    return targetPath == rootPath || targetPath.startsWith(rootPath + File.separator)
}

/** True when [target] resolves to something under [root], never [root] itself. */
private fun isStrictlyInside(target: File, root: File): Boolean {
    val rootPath = root.canonicalPath + File.separator
    return target.canonicalPath.startsWith(rootPath)
}
