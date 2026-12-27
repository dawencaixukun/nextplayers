package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.common.net.CleartextPolicy
import dev.anilbeesetti.nextplayer.core.data.openlist.CloudSubtitle
import dev.anilbeesetti.nextplayer.core.data.openlist.OpenListApi
import dev.anilbeesetti.nextplayer.core.data.openlist.OpenListEntry
import dev.anilbeesetti.nextplayer.core.data.openlist.matchCloudSubtitles
import dev.anilbeesetti.nextplayer.core.database.dao.CloudHistoryDao
import dev.anilbeesetti.nextplayer.core.database.dao.NetworkIndexDao
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkDirStateEntity
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexEntity
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexStateEntity
import dev.anilbeesetti.nextplayer.core.model.Folder
import dev.anilbeesetti.nextplayer.core.model.OpenListErrorKind
import dev.anilbeesetti.nextplayer.core.model.OpenListFailure
import dev.anilbeesetti.nextplayer.core.model.Video
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

/** Cursor for the flattened list: (groupSeq, nameKey, path). */
data class OpenListCursor(val groupSeq: Int, val nameKey: String, val path: String)

/** One flattened video together with the fields the staggered card needs. */
data class OpenListVideoRow(
    val video: Video,
    val sourceId: Long,
    val thumb: String?,
    val thumbAt: Long,
    val rotation: Int,
    val groupSeq: Int,
    val groupName: String,
)

/** Editable connection fields, as the settings dialog shows them. */
data class OpenListConnection(
    val baseUrl: String,
    val username: String,
    val password: String,
    val token: String,
    /** Directories the library is built from; the first one is the primary copy. */
    val roots: List<String> = emptyList(),
    /** Id of the saved server this came from, or 0 for a not-yet-saved one. */
    val accountId: Long = 0L,
    val accountName: String = "",
) {
    /** Directory listed first; the same file on any other root is treated as its backup. */
    val primaryRoot: String get() = roots.getOrNull(0).orEmpty()

    /** First mirror of [primaryRoot]; the dialog shows it as the optional duplicate. */
    val backupRoot: String get() = roots.getOrNull(1).orEmpty()
}

data class OpenListScanState(
    val isScanning: Boolean = false,
    val scannedDirs: Int = 0,
    /** Directories this run knows about (processed + still queued); 0 when unknown. */
    val totalDirs: Int = 0,
    /** Rough remaining time of the running scan; null until it can be estimated. */
    val etaSeconds: Long? = null,
    /** Directories the last scan could not list; retrying the scan visits them again. */
    val failedDirs: List<String> = emptyList(),
    /** Category of the failure behind [error], when the scan ended on a classified error. */
    val errorKind: OpenListErrorKind? = null,
    val error: String? = null,
)

data class OpenListPage(
    val rows: List<OpenListVideoRow>,
    val next: OpenListCursor?,
    val endReached: Boolean,
)

/**
 * Flattens one or more OpenList roots into [NetworkIndexDao] and serves cursor pages
 * ordered so that every directory's videos stay adjacent.
 *
 * Every read and write is scoped to the account the home feed is showing, so switching gateways
 * is a filter change, never a rebuild: two servers keep two independent indexes side by side.
 */
@Single
class OpenListIndexRepository(
    private val dao: NetworkIndexDao,
    private val historyDao: CloudHistoryDao,
    private val accounts: OpenListAccountRepository,
) {

    /** Poster URLs are short-lived, so a process-local copy avoids refetching a scrolled page. */
    private val thumbCache = ConcurrentHashMap<String, CachedThumb>()
    private var thumbCacheAccountId: Long = 0L

    private data class CachedThumb(val thumb: String, val fetchedAt: Long)

    private val videoExtensions = setOf(
        "mp4",
        "mkv",
        "avi",
        "mov",
        "flv",
        "webm",
        "wmv",
        "ts",
        "m2ts",
        "m4v",
        "mpg",
        "mpeg",
        "rmvb",
        "rm",
        "3gp",
        "iso",
        "mts",
    )

    /** Videos indexed for the account on screen; re-emits when the user switches gateway. */
    fun observeVideoCount(): Flow<Int> = accounts.activeId.flatMapLatest { accountId ->
        if (accountId <= 0L) flowOf(0) else dao.observeVideoCount(accountId)
    }

    fun observeScanState(): Flow<OpenListScanState> = combine(
        accounts.activeId,
        dao.observeStates(),
        scanProgress,
    ) { accountId, states, progress ->
        val mine = states.filter { state -> state.accountId == accountId }
        // A scan dies with its coroutine scope, so a RUNNING row left behind by a cancelled
        // scan would keep the progress bar alive forever. Treat old rows as abandoned.
        val staleBefore = System.currentTimeMillis() - STALE_SCAN_MS
        val scanning = mine.any { it.status == "RUNNING" && it.lastScanAt >= staleBefore }
        // Only the primary root can block the library. A broken optional backup root must not
        // cover a working primary index with a permanent error banner.
        val newestFailed = mine.filter { state -> state.sourceId == PRIMARY_SOURCE_ID }
            .maxByOrNull { state -> state.lastScanAt }
            ?.takeIf { state -> state.status == "FAILED" }
        // The live numbers of this run are only meaningful for the account that is running.
        val live = progress.takeIf { it.accountId == accountId }
        OpenListScanState(
            isScanning = scanning,
            scannedDirs = if (scanning && live != null) {
                live.scannedDirs
            } else {
                mine.maxOfOrNull { it.scannedDirs } ?: 0
            },
            totalDirs = if (scanning) live?.totalDirs ?: 0 else 0,
            etaSeconds = if (scanning) live?.etaSeconds else null,
            failedDirs = live?.failedDirs.orEmpty(),
            errorKind = if (scanning) null else live?.errorKind,
            error = if (scanning) null else newestFailed?.error,
        )
    }

    suspend fun page(after: OpenListCursor?, limit: Int = 40): OpenListPage =
        withContext(Dispatchers.IO) {
            val accountId = activeAccountId()
            if (accountId <= 0L) {
                return@withContext OpenListPage(
                    emptyList(),
                    null,
                    true,
                )
            }
            val rows = dao.page(
                accountId = accountId,
                lastGroup = after?.groupSeq,
                lastName = after?.nameKey,
                lastPath = after?.path,
                limit = limit,
            )
            val positions = positions()
            val mapped = rows.map { row -> row.toRow(positions) }
            val last = rows.lastOrNull()
            OpenListPage(
                rows = mapped,
                next = last?.let {
                    OpenListCursor(
                        it.groupSeq,
                        it.nameKey,
                        it.path,
                    )
                },
                endReached = rows.size < limit,
            )
        }

    /**
     * All indexed videos of the active account, unsorted.
     *
     * The home feed sorts these with the same [dev.anilbeesetti.nextplayer.core.model.Sort]
     * comparator the local library uses, so every layout/sort option applies to the cloud rows
     * too. The index is small (one row per video), so a single snapshot beats ten SQL orderings.
     */
    suspend fun allRows(): List<OpenListVideoRow> = withContext(Dispatchers.IO) {
        val accountId = activeAccountId()
        if (accountId <= 0L) return@withContext emptyList<OpenListVideoRow>()
        val positions = positions()
        dao.allPrimaryVideos(accountId).map { row -> row.toRow(positions) }
    }

    /** True when OpenList rejected a request because the saved token has expired. */
    private fun Throwable?.isExpiredToken(): Boolean =
        openListErrorKind(this) == OpenListErrorKind.TOKEN_EXPIRED

    /**
     * Refreshes signed poster URLs of [rows] when they are missing or close to expiry.
     *
     * OpenList caches the thumbnail URL returned by /api/fs/list, so rescanning does not renew it
     * and the CDN rejects it after a few hours. A refreshed listing covers a whole directory, and
     * the remaining rows are resolved one by one. New values are written back so the next launch
     * starts from the fresh URL. Rows without any thumbnail are left alone: drivers such as Quark
     * do not expose previews at all, and probing them would add one request per card.
     */
    suspend fun refreshThumbnails(rows: List<OpenListVideoRow>): List<OpenListVideoRow> =
        withContext(Dispatchers.IO) {
            if (rows.isEmpty()) return@withContext rows
            val account = accounts.activeAccount() ?: return@withContext rows
            if (thumbCacheAccountId != account.id) {
                thumbCache.clear()
                thumbCacheAccountId = account.id
            }
            val now = System.currentTimeMillis()
            val pending = rows.filter { row ->
                !row.thumb.isNullOrBlank() &&
                    thumbNeedsRefresh(
                        row,
                        now,
                    )
            }
            if (pending.isEmpty()) return@withContext rows
            val tokenLock = Mutex()
            var tokenRefreshed = false
            var client = api(account)
            suspend fun refreshedClient(): OpenListApi = tokenLock.withLock {
                if (!tokenRefreshed) {
                    client = api(
                        account = account,
                        token = refreshToken(account),
                    )
                    tokenRefreshed = true
                }
                client
            }
            val resolvePermit = Semaphore(6)
            pending.groupBy { row -> row.video.parentPath }.forEach { (parent, group) ->
                if (parent.isNotBlank()) {
                    // One refreshed page usually covers the whole visible directory. Cache every
                    // URL it returns so scrolling through the same folder stays free.
                    var listed = runCatching {
                        client.list(
                            path = parent,
                            page = 1,
                            perPage = PAGE_SIZE,
                            refresh = true,
                        )
                    }
                    if (listed.isFailure && listed.exceptionOrNull().isExpiredToken()) {
                        client = refreshedClient()
                        listed = runCatching {
                            client.list(
                                path = parent,
                                page = 1,
                                perPage = PAGE_SIZE,
                                refresh = true,
                            )
                        }
                    }
                    val page = listed.getOrNull()
                    page?.first?.forEach { entry ->
                        val thumb = entry.thumb
                        if (!thumb.isNullOrBlank()) {
                            thumbCache[entry.path] = CachedThumb(
                                thumb = upsizeGoogleThumb(thumb),
                                fetchedAt = now,
                            )
                        }
                    }
                }
                val missing = group.filter { row -> thumbCache[row.video.path] == null }
                coroutineScope {
                    missing.map { row ->
                        async {
                            var resolved = runCatching {
                                resolvePermit.withPermit {
                                    client.resolve(row.video.path).thumb
                                }
                            }
                            if (resolved.isFailure && resolved.exceptionOrNull().isExpiredToken()) {
                                client = refreshedClient()
                                resolved = runCatching {
                                    resolvePermit.withPermit {
                                        client.resolve(row.video.path).thumb
                                    }
                                }
                            }
                            val thumb = resolved.getOrNull()
                            if (!thumb.isNullOrBlank()) {
                                thumbCache[row.video.path] = CachedThumb(
                                    thumb = upsizeGoogleThumb(thumb),
                                    fetchedAt = now,
                                )
                            }
                        }
                    }.awaitAll()
                }
            }
            val freshAt = System.currentTimeMillis()
            rows.map { row ->
                val cached = thumbCache[row.video.path] ?: return@map row
                if (cached.thumb == row.thumb) return@map row
                runCatching {
                    dao.updateThumb(
                        accountId = account.id,
                        sourceId = row.sourceId,
                        path = row.video.path,
                        thumb = cached.thumb,
                        thumbAt = freshAt,
                    )
                }
                row.copy(
                    thumb = cached.thumb,
                    thumbAt = freshAt,
                )
            }
        }

    private fun thumbNeedsRefresh(row: OpenListVideoRow, now: Long): Boolean {
        val cached = thumbCache[row.video.path]
        if (cached != null && now - cached.fetchedAt < THUMB_REFRESH_INTERVAL_MS) return false
        if (now - row.thumbAt >= THUMB_REFRESH_INTERVAL_MS) return true
        val expiresAt = Regex("[?&]exp=(\\d+)").find(row.thumb.orEmpty())
            ?.groupValues?.getOrNull(1)?.toLongOrNull()
            ?.times(1000L) ?: return false
        return now >= expiresAt - THUMB_EXPIRY_MARGIN_MS
    }

    /**
     * Saved resume positions, keyed by cloud path.
     *
     * A cloud listing carries no playback state, so the progress bar on a home card has to come
     * from the history table. One query per page keeps that cheap.
     */
    private suspend fun positions(): Map<String, Long> = runCatching {
        historyDao.positions()
            .filter { row -> row.position > 0L }
            .associate { row -> row.path to row.position }
    }.getOrDefault(emptyMap())

    /** Id of the server the feed is showing, or 0 when nothing is bound. */
    suspend fun activeAccountId(): Long = accounts.activeAccount()?.id ?: 0L

    /**
     * Configured drive roots of the active account, primary first.
     *
     * A fresh connection has no roots yet, so the whole server is indexed from "/" instead of
     * silently reporting an empty library: binding an account is enough to see its videos.
     */
    suspend fun roots(): List<String> =
        accounts.activeAccount()?.roots?.takeIf { it.isNotEmpty() } ?: listOf("/")

    /**
     * Immediate sub-folders of [under] (or of the configured roots when null).
     *
     * Folders are derived from the indexed file paths instead of a separate directory scan, so
     * browsing the cloud tree costs no extra request and can never disagree with the index. The
     * aggregates mirror the local folder rows so a cloud folder shows the same duration, size and
     * video/folder counts the MediaStore folders do.
     */
    suspend fun childFolders(under: String?): List<Folder> = withContext(Dispatchers.IO) {
        val accountId = activeAccountId()
        if (accountId <= 0L) return@withContext emptyList<Folder>()
        val bases = if (under.isNullOrBlank()) {
            roots().map { it.trimEnd('/') }
        } else {
            listOf(under.trimEnd('/'))
        }
        val covers = runCatching { dao.folderCovers(accountId) }.getOrDefault(emptyList())
            .associate { cover -> cover.parent.trimEnd('/') to cover.thumb }
        val stats = LinkedHashMap<String, FolderStat>()
        dao.allPrimaryVideos(accountId).forEach { row ->
            val parent = row.parent.trimEnd('/')
            val base = bases.firstOrNull { candidate -> parent.startsWith(candidate + "/") }
                ?: return@forEach
            val rest = parent.removePrefix(base + "/")
            if (rest.isEmpty()) return@forEach
            val folderPath = base + "/" + rest.substringBefore('/')
            val stat = stats.getOrPut(folderPath) { FolderStat(parent = base) }
            stat.duration += row.durationMs ?: 0L
            stat.size += row.size
            if (row.modified > stat.modified) stat.modified = row.modified
            if (rest.contains('/')) {
                stat.subFolders.add(
                    folderPath + "/" + rest.substringAfter('/').substringBefore('/'),
                )
            } else {
                stat.videos += 1
            }
        }
        stats.map { (path, stat) ->
            Folder(
                name = path.substringAfterLast('/'),
                path = path,
                dateModified = stat.modified,
                parentPath = stat.parent,
                totalSize = stat.size,
                totalDuration = stat.duration,
                videosCount = stat.videos,
                foldersCount = stat.subFolders.size,
                // The first video inside the folder doubles as its poster, so a cloud folder is
                // not a grey placeholder between real previews. Root rows (e.g. "/google") hold
                // no videos themselves, so fall back to the first poster anywhere below them.
                thumb = covers[path] ?: covers.entries
                    .firstOrNull { (parent, _) -> parent.startsWith(path + "/") }
                    ?.value,
            )
        }.sortedBy { it.name.lowercase() }
    }

    /** Running totals for one derived folder row. */
    private class FolderStat(val parent: String) {
        var videos: Int = 0
        var duration: Long = 0L
        var size: Long = 0L
        var modified: Long = 0L
        val subFolders: MutableSet<String> = LinkedHashSet()
    }

    /**
     * Sub-directories of [path] on a server, read live instead of from the index.
     *
     * The directory picker runs right after login, before anything is indexed, so it cannot use
     * the derived folder rows. "/" is the mount list of an OpenList server, which is exactly the
     * level the user picks a library from.
     */
    suspend fun browseDirectories(
        baseUrl: String,
        username: String,
        password: String,
        token: String,
        path: String,
    ): List<OpenListEntry> = withContext(Dispatchers.IO) {
        val effective = if (token.isNotBlank() || username.isBlank()) {
            token
        } else {
            runCatching {
                OpenListApi(
                    baseUrl,
                    "",
                ).login(
                    username,
                    password,
                )
            }.getOrDefault("")
        }
        val api = OpenListApi(
            baseUrl,
            effective,
        )
        val out = ArrayList<OpenListEntry>()
        var page = 1
        while (true) {
            val (entries, total) = api.list(
                path,
                page,
                PAGE_SIZE,
            )
            out += entries.filter { entry -> entry.isDir }
            if (entries.isEmpty() || page * PAGE_SIZE >= total) break
            page++
        }
        out.sortedBy { entry -> entry.name.lowercase() }
    }

    /** Verifies credentials and returns the token, so the picker can list directories. */
    suspend fun login(baseUrl: String, username: String, password: String): String =
        withContext(Dispatchers.IO) {
            OpenListApi(
                baseUrl.trim(),
                "",
            ).login(
                username.trim(),
                password,
            )
        }

    /** Resolves a fresh, signed playback URL for one indexed path. */
    suspend fun playbackUrl(path: String): String? = withContext(Dispatchers.IO) {
        val account = accounts.activeAccount() ?: return@withContext null
        runCatching { api(account).resolve(path).absolutePlaybackUrl(account) }.getOrNull()
    }

    /**
     * Same-folder subtitles of one cloud video: same base name, .srt or .ass, each resolved to
     * a fresh signed URL.
     *
     * The directory is listed because the index stores videos only. Listing stops on the page
     * that holds the first match, and any failure yields no subtitles: a missing or unreachable
     * subtitle must never keep the video from playing.
     */
    suspend fun subtitlesFor(path: String): List<CloudSubtitle> = withContext(Dispatchers.IO) {
        val account = accounts.activeAccount() ?: return@withContext emptyList()
        val videoName = path.substringAfterLast('/')
        val directory = path.substringBeforeLast(
            delimiter = '/',
            missingDelimiterValue = "",
        ).ifBlank { "/" }
        runCatching {
            val client = api(account)
            val entries = ArrayList<OpenListEntry>()
            var page = 1
            while (page <= SUBTITLE_LIST_MAX_PAGES) {
                val (items, total) = client.list(
                    path = directory,
                    page = page,
                    perPage = PAGE_SIZE,
                )
                entries += items
                if (items.isEmpty() ||
                    entries.size >= total ||
                    matchCloudSubtitles(
                        videoName = videoName,
                        entries = entries,
                    ).isNotEmpty()
                ) {
                    break
                }
                page++
            }
            matchCloudSubtitles(
                videoName = videoName,
                entries = entries,
            ).mapNotNull { entry ->
                val resolved = client.resolve(entry.path)
                resolved.absolutePlaybackUrl(account)?.let { url ->
                    CloudSubtitle(
                        name = entry.name,
                        url = url,
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Turns a resolved entry into a URL the player can open, carrying the server signature. */
    private fun OpenListEntry.absolutePlaybackUrl(account: OpenListAccount): String? {
        val raw = rawUrl ?: return null
        val absolute = if (raw.startsWith("http")) {
            raw
        } else {
            account.baseUrl.trimEnd('/') + raw
        }
        val entrySign = sign
        val result = if (entrySign.isNullOrBlank() || absolute.contains("sign=")) {
            absolute
        } else {
            absolute + (if (absolute.contains('?')) "&" else "?") + "sign=" + entrySign
        }
        CleartextPolicy.requireAllowed(result)
        return result
    }

    /**
     * Remembers the duration the player measured for one indexed file.
     *
     * An OpenList listing has no duration, so a folder row would stay at 0:00 forever without
     * this: every playback teaches the index how long that episode is.
     */
    suspend fun saveDuration(path: String, durationMs: Long) = withContext(Dispatchers.IO) {
        if (path.isBlank() || durationMs <= 0L) return@withContext
        runCatching {
            dao.updateDurationByPath(
                path = path,
                durationMs = durationMs,
            )
        }
    }

    /**
     * Renames one cloud file on the server, keeping its extension, then rewrites the index row so
     * the waterfall shows the new name without a full rescan.
     */
    suspend fun renameFile(path: String, newBaseName: String): OpenListVideoRow? =
        withContext(Dispatchers.IO) {
            val account = accounts.activeAccount() ?: return@withContext null
            val row = dao.getByAnyPath(path) ?: return@withContext null
            val base = newBaseName.trim().substringBeforeLast(".").trim()
            if (base.isEmpty()) return@withContext null
            val extension = row.name.substringAfterLast(
                delimiter = ".",
                missingDelimiterValue = "",
            )
            val newName = if (extension.isEmpty()) base else base + "." + extension
            val positions = positions()
            if (newName == row.name) return@withContext row.toRow(positions)
            api(account).rename(
                path = row.path,
                newName = newName,
            )
            val parent = row.path.substringBeforeLast("/")
            val updated = row.copy(
                path = OpenListApi.joinPath(
                    parent = parent,
                    name = newName,
                ),
                name = newName,
                nameKey = naturalKey(newName),
            )
            dao.deleteByPath(
                accountId = row.accountId,
                sourceId = row.sourceId,
                path = row.path,
            )
            dao.upsertAll(listOf(updated))
            updated.toRow(positions)
        }

    /**
     * Deletes cloud files on the server and drops their index rows. Returns the paths that were
     * removed successfully; failures are reported to the caller by omission.
     */
    suspend fun deleteCloudVideos(paths: List<String>): List<String> = withContext(Dispatchers.IO) {
        val account = accounts.activeAccount() ?: return@withContext emptyList()
        val removed = ArrayList<String>(paths.size)
        paths.forEach { path ->
            val row = dao.getByAnyPath(path) ?: return@forEach
            runCatching { api(account).remove(row.path) }
                .onSuccess {
                    dao.deleteByPath(
                        accountId = row.accountId,
                        sourceId = row.sourceId,
                        path = row.path,
                    )
                    removed += path
                }
        }
        removed
    }

    /** One indexed cloud video by its stable path, with its saved resume point merged in. */
    suspend fun videoOf(path: String): Video? = withContext(Dispatchers.IO) {
        val row = dao.getByAnyPath(path) ?: return@withContext null
        row.toRow(positions()).video
    }

    /** Name search across the active account's index (primary sources only). */
    suspend fun search(query: String, limit: Int = 200): List<OpenListVideoRow> =
        withContext(Dispatchers.IO) {
            val term = query.trim()
            if (term.isBlank()) return@withContext emptyList<OpenListVideoRow>()
            val accountId = activeAccountId()
            if (accountId <= 0L) return@withContext emptyList<OpenListVideoRow>()
            val positions = positions()
            dao.search(
                accountId = accountId,
                query = term,
                limit = limit,
            ).map { row ->
                OpenListVideoRow(
                    video = row.toVideo().let { video ->
                        val position = positions[row.path] ?: return@let video
                        video.copy(playbackPosition = position)
                    },
                    sourceId = row.sourceId,
                    thumb = row.thumb,
                    thumbAt = row.thumbAt,
                    rotation = row.rotation,
                    groupSeq = row.groupSeq,
                    groupName = row.groupName,
                )
            }
        }

    /**
     * Timestamp of the last *successful* primary scan, or 0 when the index was never built.
     *
     * A failed attempt must not count: its timestamp would make the next start think the library
     * is fresh and skip the retry, so one bad scan would pin the error forever.
     */
    suspend fun lastScanAt(): Long = withContext(Dispatchers.IO) {
        val accountId = activeAccountId()
        if (accountId <= 0L) return@withContext 0L
        val states = dao.observeStates().first()
            .filter { state ->
                state.accountId == accountId &&
                    state.sourceId == PRIMARY_SOURCE_ID
            }
        // An interrupted scan leaves PAUSED (process restart) or IDLE (user cancel) behind.
        // As long as it already wrote rows, treating it as fresh avoids re-running a
        // multi-minute scan on every launch; a truly empty index still scans immediately.
        val hasRows = dao.countVideos(
            accountId,
            PRIMARY_SOURCE_ID,
        ) > 0
        states
            .filter { state ->
                state.status == "DONE" || (hasRows && state.status in PARTIAL_SCAN_STATUSES)
            }
            .maxOfOrNull { state -> state.lastScanAt } ?: 0L
    }

    /**
     * A scan cannot survive a process restart, so a RUNNING row found at start-up is stale.
     * When the index already holds videos it is also treated as fresh, otherwise the next entry
     * would kick off another multi-minute full scan for nothing.
     */
    suspend fun recoverInterruptedScans() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.observeStates().first()
            .filter { state -> state.status == "RUNNING" }
            .forEach { state ->
                val hasRows = dao.countVideos(
                    state.accountId,
                    state.sourceId,
                ) > 0
                dao.upsertState(
                    state.copy(
                        status = "PAUSED",
                        lastScanAt = if (hasRows) now else state.lastScanAt,
                    ),
                )
            }
    }

    /** Drops the whole index of one account and its scan state. */
    suspend fun clearIndex() = withContext(Dispatchers.IO) {
        val accountId = activeAccountId()
        if (accountId <= 0L) return@withContext
        dao.clearAccount(accountId)
        dao.clearStates(accountId)
        dao.clearDirStates(accountId)
    }

    /** Drops one account's index, used when its address is repointed at another server. */
    suspend fun clearIndex(accountId: Long) = withContext(Dispatchers.IO) {
        if (accountId <= 0L) return@withContext
        dao.clearAccount(accountId)
        dao.clearStates(accountId)
        dao.clearDirStates(accountId)
    }

    suspend fun entityOf(path: String): NetworkIndexEntity? =
        withContext(Dispatchers.IO) { dao.getByAnyPath(path) }

    /**
     * Breadth-first scan of every configured root of the active account. Writes rows
     * incrementally so the UI can page through partial results, then resolves duplicates
     * (backup source loses).
     */
    suspend fun scan(
        forceFullScan: Boolean = false,
        progress: (scannedDirs: Int, videos: Int) -> Unit = { _, _ -> },
    ) {
        retryJob?.cancel()
        scanInternal(
            forceFullScan,
            progress,
        )
    }

    private suspend fun scanInternal(
        forceFullScan: Boolean,
        progress: (scannedDirs: Int, videos: Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val account = accounts.activeAccount() ?: return@withContext
        val accountId = account.id
        val token = refreshToken(account)
        val now = System.currentTimeMillis()
        val roots = account.roots.takeIf { it.isNotEmpty() } ?: listOf("/")
        // Two entry points (home start, manual refresh) must never scan at the same time:
        // overlapping scans interleave their timestamps and leave rows behind.
        if (!scanGate.tryLock()) {
            return@withContext
        }
        try {
            // A manual rescan recomputes everything; the incremental path is for the timed
            // background scan. A pending failure retry must not double up with a manual run.
            retryJob?.cancel()
            if (forceFullScan) dao.clearDirStates(accountId)
            // In incremental mode untouched directories keep their (older) rows on purpose, so
            // the wholesale stale sweep would erase exactly the data the checkpoints preserved.
            val incremental = !forceFullScan && dao.dirStates(accountId).isNotEmpty()
            // A root removed from the settings must not linger in the feed: drop the rows and
            // the state of every source that is no longer configured.
            dao.deleteSourcesAbove(
                accountId = accountId,
                maxSource = roots.size.toLong(),
            )
            dao.deleteStatesAbove(
                accountId = accountId,
                maxSource = roots.size.toLong(),
            )
            val runStartedAt = System.currentTimeMillis()
            val failedDirs = mutableListOf<String>()
            var processedDirs = 0
            var errorKind: OpenListErrorKind? = null
            publishProgress(
                accountId = accountId,
                scanned = 0,
                total = roots.size,
                failedDirs = failedDirs,
                errorKind = null,
                startedAt = runStartedAt,
            )
            roots.forEachIndexed { sourceIndex, root ->
                val sourceId = sourceIndex + 1L
                val state = NetworkIndexStateEntity(
                    accountId = accountId,
                    sourceId = sourceId,
                    rootPath = root,
                    status = "RUNNING",
                    lastScanAt = now,
                )
                dao.upsertState(state)
                // Every row this scan touches carries this timestamp; older rows are ghosts
                // of files that were renamed or deleted on the server.
                val scanStartedAt = System.currentTimeMillis()
                var rootFailure: Throwable? = null
                runCatching {
                    scanRoot(
                        api = api(
                            account,
                            token,
                        ),
                        accountId = accountId,
                        sourceId = sourceId,
                        root = root,
                        sourceIndex = sourceIndex,
                        scanStartedAt = scanStartedAt,
                        forceFullScan = forceFullScan,
                        progress = progress,
                        onProgress = { doneInRoot, queuedInRoot ->
                            publishProgress(
                                accountId = accountId,
                                scanned = processedDirs + doneInRoot,
                                // Roots that have not started yet count as one directory each, so
                                // the total never drops below what is already on screen.
                                total = processedDirs + doneInRoot + queuedInRoot +
                                    (roots.size - sourceIndex - 1),
                                failedDirs = failedDirs,
                                errorKind = errorKind,
                                startedAt = runStartedAt,
                            )
                        },
                        onDirFailure = { dir, error ->
                            failedDirs += dir
                            // Only a root that cannot be listed fails the run; a broken
                            // subdirectory is listed as a failed directory and retried alone.
                            if (dir == root) {
                                rootFailure = error
                                if (errorKind == null) errorKind = openListErrorKind(error)
                            }
                        },
                    )
                }.onFailure { error ->
                    // A failure only means "empty library" when nothing was indexed at all.
                    // A partly indexed source keeps serving what it has.
                    val indexed = dao.countVideos(
                        accountId,
                        sourceId,
                    )
                    dao.upsertState(
                        state.copy(
                            status = if (indexed > 0) "DONE" else "FAILED",
                            scannedDirs = dirCounter,
                            totalVideos = indexed,
                            error = error.message?.take(300),
                        ),
                    )
                    errorKind = openListErrorKind(error)
                    if (indexed > 0 && !incremental) {
                        dao.deleteStaleVideos(
                            accountId = accountId,
                            sourceId = sourceId,
                            before = scanStartedAt,
                        )
                    }
                    scheduleRetry()
                }.onSuccess {
                    val indexed = dao.countVideos(
                        accountId,
                        sourceId,
                    )
                    val failure = rootFailure
                    if (failure != null && indexed == 0) {
                        // A root that could not be listed at all is a failed scan, not an empty
                        // one: otherwise the screen would report "0 videos" and hide the reason.
                        dao.upsertState(
                            state.copy(
                                status = "FAILED",
                                scannedDirs = dirCounter,
                                totalVideos = 0,
                                error = failure.message?.take(300),
                            ),
                        )
                        scheduleRetry()
                    } else {
                        retryAttempt = 0
                        if (!incremental) {
                            dao.deleteStaleVideos(
                                accountId = accountId,
                                sourceId = sourceId,
                                before = scanStartedAt,
                            )
                        }
                        dao.upsertState(
                            state.copy(
                                status = "DONE",
                                scannedDirs = dirCounter,
                                totalVideos = indexed,
                            ),
                        )
                    }
                }
                processedDirs += dirCounter
            }
            // The run is over: drop the live numbers but keep what failed, so the screen can still
            // list the unreadable directories and offer the retry.
            publishProgress(
                accountId = accountId,
                scanned = processedDirs,
                total = processedDirs,
                failedDirs = failedDirs,
                errorKind = errorKind,
                startedAt = runStartedAt,
            )
        } finally {
            scanGate.unlock()
        }
        // A cancelled or failed scan must still leave consistent marks behind: the rows it
        // touched were written as primary, so the feed would show duplicates until the next
        // completed scan.
        withContext(NonCancellable) {
            runCatching { resolveDuplicates(accountId) }
        }
    }

    /**
     * Stops the visible scan state after the caller cancelled its coroutine.
     *
     * A cancelled scan never reaches its own state write, so the RUNNING row would otherwise keep
     * the progress bar on screen until it aged out.
     */
    suspend fun cancelScan() = withContext(Dispatchers.IO) {
        runCatching { dao.clearRunningStates() }
        scanProgress.update {
            it.copy(
                scannedDirs = 0,
                totalDirs = 0,
                etaSeconds = null,
            )
        }
    }

    private val scanGate = Mutex()

    private var dirCounter = 0

    /** Live numbers of the scan that is running, kept in memory: they die with the process. */
    private data class ScanProgress(
        val accountId: Long = 0L,
        val scannedDirs: Int = 0,
        val totalDirs: Int = 0,
        val etaSeconds: Long? = null,
        val failedDirs: List<String> = emptyList(),
        val errorKind: OpenListErrorKind? = null,
    )

    private val scanProgress = MutableStateFlow(ScanProgress())

    private fun publishProgress(
        accountId: Long,
        scanned: Int,
        total: Int,
        failedDirs: List<String>,
        errorKind: OpenListErrorKind?,
        startedAt: Long,
    ) {
        val knownTotal = maxOf(
            total,
            scanned,
        )
        scanProgress.value = ScanProgress(
            accountId = accountId,
            scannedDirs = scanned,
            totalDirs = knownTotal,
            etaSeconds = estimateRemainingSeconds(
                scanned = scanned,
                total = knownTotal,
                elapsedMs = System.currentTimeMillis() - startedAt,
            ),
            failedDirs = failedDirs.distinct().take(MAX_FAILED_DIRS),
            errorKind = errorKind,
        )
    }

    /** Parent of [dir] in the server's path form; "/" for a top-level directory. */
    private fun parentPath(dir: String): String = dir.substringBeforeLast(
        '/',
        missingDelimiterValue = "",
    ).ifBlank { "/" }

    /** One backoff retry chain per scan; a manual scan cancels the pending attempt. */
    private val retryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var retryJob: Job? = null
    private var retryAttempt = 0

    private fun scheduleRetry() {
        val delayMs = RETRY_DELAYS.getOrNull(retryAttempt) ?: return
        retryAttempt++
        retryJob = retryScope.launch {
            delay(delayMs)
            scanInternal(forceFullScan = false) { _, _ -> }
        }
    }

    private suspend fun scanRoot(
        api: OpenListApi,
        accountId: Long,
        sourceId: Long,
        root: String,
        sourceIndex: Int,
        scanStartedAt: Long,
        forceFullScan: Boolean,
        progress: (Int, Int) -> Unit,
        onProgress: (done: Int, queued: Int) -> Unit,
        onDirFailure: (dir: String, error: Throwable) -> Unit,
    ) {
        // Checkpoint per directory: its "modified" stamp as seen in the parent listing. A child
        // whose stamp is unchanged is skipped entirely, so a static library rescans in seconds.
        val checkpoints = dao.dirStates(accountId)
            .associate { it.path to it.mtime }
            .toMutableMap()
        // Queue entry: path, depth, and the directory's own mtime as its parent listed it.
        val queue = ArrayDeque<Triple<String, Int, Long>>()
        queue.add(
            Triple(
                root,
                0,
                0L,
            ),
        )
        dirCounter = 0
        var skippedDirs = 0
        // Kept rows of skipped directories still own their old group, so new groups must start
        // above the highest one already handed out.
        var groupSeq = maxOf(
            sourceIndex * GROUP_OFFSET,
            (dao.maxGroupSeq(accountId) ?: 0) + 1,
        )
        var videoCount = 0
        while (queue.isNotEmpty() && dirCounter < MAX_DIRS) {
            val (dir, depth, seenMtime) = queue.removeFirst()
            var page = 1
            val group = groupSeq++
            var replaced = false
            var maxEntryMtime = 0L
            val listedDirs = HashSet<String>()
            while (true) {
                // One unreadable directory (an expired drive token, a permission error) must not
                // abort the whole library: skip it and keep indexing the rest of the server.
                val (entries, total) = runCatching {
                    api.list(
                        dir,
                        page,
                        PAGE_SIZE,
                    )
                }.getOrElse { error ->
                    android.util.Log.w(
                        "NpCloud",
                        "skip " + dir + ": " + error.message,
                    )
                    onDirFailure(
                        dir,
                        error,
                    )
                    // The parent's checkpoint was written before its children were walked, so an
                    // unchanged parent would skip this directory on every later incremental scan.
                    // Drop it so the next scan lists the parent again and retries this one.
                    if (dir != root) {
                        dao.deleteDirState(
                            accountId,
                            parentPath(dir),
                        )
                    }
                    break
                }
                if (entries.isEmpty()) break
                if (!replaced) {
                    // The directory is listed fresh, so its previous rows are replaced wholesale.
                    dao.deleteVideosDirectUnder(
                        accountId,
                        dir,
                    )
                    replaced = true
                }
                val videos = ArrayList<NetworkIndexEntity>()
                entries.forEach { entry ->
                    if (entry.modified > maxEntryMtime) maxEntryMtime = entry.modified
                    if (entry.isDir) {
                        listedDirs += entry.path
                        val checkpoint = checkpoints[entry.path]
                        val unchanged = !forceFullScan &&
                            checkpoint != null &&
                            checkpoint == entry.modified &&
                            entry.modified > 0L
                        if (unchanged) skippedDirs++
                        if (depth + 1 <= MAX_DEPTH && !unchanged) {
                            queue.add(
                                Triple(
                                    entry.path,
                                    depth + 1,
                                    entry.modified,
                                ),
                            )
                        }
                    } else if (entry.name.substringAfterLast(
                            '.',
                            "",
                        ).lowercase() in
                        videoExtensions
                    ) {
                        videos += entry.toEntity(
                            accountId = accountId,
                            sourceId = sourceId,
                            groupSeq = group,
                            parent = dir,
                            depth = depth,
                            now = scanStartedAt,
                        )
                    }
                }
                if (videos.isNotEmpty()) {
                    dao.upsertAll(videos)
                    videoCount += videos.size
                }
                if (page * PAGE_SIZE >= total) break
                page++
            }
            if (replaced) {
                // Directories that disappeared from the listing lose their rows and checkpoints.
                checkpoints.keys
                    .filter { child ->
                        child != dir && child.startsWith(dir + "/") &&
                            child.substringBeforeLast('/') == dir && child !in listedDirs
                    }.toList()
                    .forEach { gone ->
                        dao.deleteVideosUnder(
                            accountId,
                            gone,
                        )
                        dao.deleteDirStatesUnder(
                            accountId,
                            gone,
                        )
                        checkpoints.keys.removeAll { it == gone || it.startsWith(gone + "/") }
                    }
                dao.upsertDirState(
                    NetworkDirStateEntity(
                        accountId = accountId,
                        path = dir,
                        mtime = if (dir == root) maxEntryMtime else seenMtime,
                    ),
                )
            }
            dirCounter++
            dao.upsertState(
                NetworkIndexStateEntity(
                    accountId = accountId,
                    sourceId = sourceId,
                    rootPath = root,
                    status = "RUNNING",
                    scannedDirs = dirCounter,
                    totalVideos = videoCount,
                    // Progress updates must keep the scan timestamp, otherwise lastScanAt falls
                    // back to 0 and every app start triggers another full rescan.
                    lastScanAt = scanStartedAt,
                ),
            )
            progress(
                dirCounter,
                videoCount,
            )
            onProgress(
                dirCounter,
                queue.size,
            )
        }
        android.util.Log.i(
            "NpCloud",
            "root " + root + ": dirs=" + dirCounter + " skipped=" + skippedDirs +
                " videos=" + videoCount,
        )
    }

    /**
     * Re-runs duplicate resolution for one account. Cheap and idempotent, so the feed can call it
     * before it takes a snapshot when the index was written by an older build.
     */
    suspend fun ensureDeduplicated() = withContext(Dispatchers.IO) {
        val accountId = activeAccountId()
        if (accountId > 0L) resolveDuplicates(accountId)
    }

    private suspend fun resolveDuplicates(accountId: Long) {
        // Start from a clean slate: a rule change must be able to un-hide a row.
        dao.clearDuplicateMarks(accountId)
        // A whole-server root lists every mounted drive, so the same film is indexed once per
        // backup drive. [decideDuplicates] collapses those copies to the first one.
        decideDuplicates(dao.allVideos(accountId)).forEach { duplicate ->
            dao.markDuplicate(
                accountId = accountId,
                sourceId = duplicate.sourceId,
                path = duplicate.path,
                primaryPath = duplicate.primaryPath,
            )
        }
    }

    /** The editable fields of the account on screen. */
    suspend fun connection(): OpenListConnection = withContext(Dispatchers.IO) {
        val account = accounts.activeAccount()
        OpenListConnection(
            baseUrl = account?.baseUrl.orEmpty(),
            username = account?.username.orEmpty(),
            password = account?.password.orEmpty(),
            token = account?.token.orEmpty(),
            roots = account?.roots.orEmpty(),
            accountId = account?.id ?: 0L,
            accountName = account?.name.orEmpty(),
        )
    }

    /**
     * Saves the connection dialog back into the account table.
     *
     * Editing the address of the existing server keeps its index; pointing at a different server
     * replaces it, because the old rows describe a library that no longer exists.
     */
    suspend fun saveConnection(
        baseUrl: String,
        username: String,
        password: String,
        token: String = "",
        roots: List<String> = emptyList(),
    ): Boolean = withContext(Dispatchers.IO) {
        val existing = accounts.activeAccount()
        val chosen = roots.map(String::trim).filter { it.isNotEmpty() }
        val name = baseUrl.trim()
            .substringAfter("://")
            .trimEnd('/')
            .ifBlank { "OpenList" }
        val rebinding = existing != null && existing.baseUrl != baseUrl.trim()
        val saved = accounts.save(
            OpenListAccount(
                id = existing?.id ?: 0L,
                name = existing?.name?.takeIf { !rebinding } ?: name,
                baseUrl = baseUrl.trim(),
                username = username.trim(),
                password = password,
                token = token.trim(),
                roots = if (chosen.isEmpty()) existing?.roots.orEmpty() else chosen,
            ),
        )
        if (rebinding) clearIndex(saved.id)
        // Adding/removing roots must not leave the previous choice's videos in the feed: drop
        // every row and checkpoint that no longer sits under a configured root.
        if (!rebinding && existing != null && chosen.isNotEmpty() && chosen != existing.roots) {
            val outsideRoots = existing.roots.filter { old ->
                chosen.none { newRoot -> old == newRoot || old.startsWith(newRoot + "/") }
            }
            outsideRoots.forEach { removed ->
                dao.deleteVideosUnder(
                    accountId = saved.id,
                    dir = removed,
                )
                dao.deleteDirStatesUnder(
                    accountId = saved.id,
                    dir = removed,
                )
            }
        }
        rebinding
    }

    /** Logs in when credentials are configured so a stale token never blocks a scan. */
    private suspend fun refreshToken(account: OpenListAccount): String {
        if (account.username.isBlank() || account.password.isBlank()) return account.token
        val fresh = runCatching {
            OpenListApi(
                account.baseUrl,
                "",
            ).login(
                account.username,
                account.password,
            )
        }.getOrNull()
        if (fresh.isNullOrBlank()) return account.token
        accounts.save(account.copy(token = fresh))
        return fresh
    }

    private fun api(account: OpenListAccount, token: String = account.token): OpenListApi =
        OpenListApi(
            account.baseUrl,
            token,
        )

    private fun OpenListEntry.toEntity(
        accountId: Long,
        sourceId: Long,
        groupSeq: Int,
        parent: String,
        depth: Int,
        now: Long,
    ) = NetworkIndexEntity(
        accountId = accountId,
        sourceId = sourceId,
        path = path,
        parent = parent,
        name = name,
        nameKey = naturalKey(name),
        isDir = false,
        size = size,
        modified = modified,
        thumb = thumb?.takeUnless { it.isBlank() }?.let(::upsizeGoogleThumb),
        thumbAt = if (thumb.isNullOrBlank()) 0L else now,
        groupSeq = groupSeq,
        groupName = parent.substringAfterLast('/').ifBlank { parent },
        depth = depth,
        indexedAt = now,
    )

    private fun NetworkIndexEntity.toRow(positions: Map<String, Long>): OpenListVideoRow =
        OpenListVideoRow(
            video = toVideo().let { video ->
                val position = positions[path] ?: return@let video
                video.copy(playbackPosition = position)
            },
            // Rows indexed by an older build still carry the tiny rendition; upgrade them on read so
            // a rescan is not needed to see bigger posters.
            sourceId = sourceId,
            thumb = thumb?.let(::upsizeGoogleThumb),
            thumbAt = thumbAt,
            rotation = rotation,
            groupSeq = groupSeq,
            groupName = groupName,
        )

    private fun NetworkIndexEntity.toVideo(): Video = Video(
        id = path.hashCode().toLong(),
        path = path,
        parentPath = parent,
        duration = durationMs ?: 0L,
        uriString = playbackPlaceholder(
            accountId = accountId,
            path = path,
        ),
        nameWithExtension = name,
        width = width,
        height = height,
        size = size,
        formattedDuration = formatDuration(durationMs ?: 0L),
        formattedFileSize = formatSize(size),
        format = name.substringAfterLast(
            '.',
            "",
        ).uppercase(),
        dateModified = modified,
    )

    /**
     * Stable identity of one cloud file.
     *
     * The placeholder is not playable: it exists so a card has a unique URI, and playback always
     * resolves a signed URL first. The account id keeps two servers with the same path apart.
     */
    private fun playbackPlaceholder(accountId: Long, path: String): String =
        "openlist://" + accountId + OpenListApi.encodePath(path)

    companion object {

        /** A scan that has not written progress for this long is treated as abandoned. */
        private const val STALE_SCAN_MS = 300_000L
        private const val PAGE_SIZE = 500

        /** Upper bound of directory pages read while looking for sibling subtitles. */
        private const val SUBTITLE_LIST_MAX_PAGES = 4
        private const val MAX_DEPTH = 12
        private const val MAX_DIRS = 4000

        /** Failed directories kept for the screen; the list is a hint, not a full report. */
        private const val MAX_FAILED_DIRS = 50
        private const val GROUP_OFFSET = 100_000

        /** Signed preview URLs live for a few hours; refresh a visible card before it dies. */
        private const val THUMB_REFRESH_INTERVAL_MS = 30 * 60 * 1000L
        private const val THUMB_EXPIRY_MARGIN_MS = 5 * 60 * 1000L
        private val PARTIAL_SCAN_STATUSES = setOf(
            "IDLE",
            "RUNNING",
            "PAUSED",
        )
        private val RETRY_DELAYS = longArrayOf(
            60_000L,
            300_000L,
            1_800_000L,
        )

        /**
         * OpenList hands back the smallest preview it can: Google Drive lh3 =s220 and OneDrive
         * mediap width=height=176 are unreadable on a two-column phone grid, so ask for a
         * bigger rendition from the same CDN. No server change, no extra request.
         */
        fun upsizeGoogleThumb(url: String): String = when {
            url.contains("googleusercontent.com") ->
                Regex("=(?:s|w)\\d+(?:-c)?$").replace(
                    url,
                    "=w1280",
                )

            // mediap keeps the source aspect ratio, so a 1280x720 request returns a full-width
            // 16:9 frame instead of a 176px stamp that has to be blown up on screen.
            url.contains("mediap.svc.ms") ->
                url
                    .replace(
                        Regex("width=\\d+"),
                        "width=1280",
                    )
                    .replace(
                        Regex("height=\\d+"),
                        "height=720",
                    )

            else -> url
        }

        /**
         * Rough remaining time of a running scan: the average pace of the directories processed
         * so far applied to the ones still queued. Needs a couple of directories and half a
         * second of history, otherwise the rate is noise; null means "cannot say yet".
         */
        internal fun estimateRemainingSeconds(scanned: Int, total: Int, elapsedMs: Long): Long? {
            if (scanned < 2 || elapsedMs < 500L) return null
            val remaining = total - scanned
            if (remaining <= 0) return null
            val msPerDir = elapsedMs.toDouble() / scanned
            return maxOf(
                1L,
                (remaining * msPerDir / 1000.0).roundToLong(),
            )
        }

        fun formatDuration(ms: Long): String {
            if (ms <= 0) return ""
            val totalSeconds = ms / 1000
            val h = totalSeconds / 3600
            val m = (totalSeconds % 3600) / 60
            val s = totalSeconds % 60
            return if (h >
                0
            ) {
                String.format(
                    "%d:%02d:%02d",
                    h,
                    m,
                    s,
                )
            } else {
                String.format(
                    "%d:%02d",
                    m,
                    s,
                )
            }
        }

        fun formatSize(bytes: Long): String {
            if (bytes <= 0) return ""
            val units = arrayOf(
                "B",
                "KB",
                "MB",
                "GB",
                "TB",
            )
            var value = bytes.toDouble()
            var unit = 0
            while (value >= 1024 && unit < units.lastIndex) {
                value /= 1024
                unit++
            }
            return if (unit == 0) {
                String.format(
                    "%d %s",
                    bytes,
                    units[unit],
                )
            } else {
                String.format(
                    "%.1f %s",
                    value,
                    units[unit],
                )
            }
        }
    }
}

/** Which connection category a thrown failure belongs to, following wrapped causes. */
private fun openListErrorKind(error: Throwable?): OpenListErrorKind {
    var current = error
    while (current != null) {
        if (current is OpenListFailure) return current.kind
        current = current.cause
    }
    return OpenListErrorKind.UNKNOWN
}
