package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.data.openlist.CloudSubtitle
import dev.anilbeesetti.nextplayer.core.database.dao.CloudHistoryDao
import dev.anilbeesetti.nextplayer.core.database.dao.DownloadDao
import dev.anilbeesetti.nextplayer.core.database.entities.CloudHistoryEntity
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_DONE
import dev.anilbeesetti.nextplayer.core.model.Video
import java.util.Date
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Single

@Single(binds = [CloudHistoryRepository::class])
class OpenListCloudHistoryRepository(
    private val dao: CloudHistoryDao,
    private val downloadDao: DownloadDao,
    private val indexRepository: OpenListIndexRepository,
) : CloudHistoryRepository {

    override val history: Flow<List<CloudHistoryItem>> =
        dao.observe(limit = HISTORY_LIMIT).map { rows -> rows.map { it.toItem() } }

    override val continueWatching: Flow<List<CloudHistoryItem>> =
        dao.observeContinueWatching(limit = CONTINUE_LIMIT)
            .map { rows -> rows.map { it.toItem() } }

    override suspend fun record(video: Video) {
        if (video.path.isBlank()) return
        val indexed = indexRepository.entityOf(path = video.path)
        val existing = runCatching { dao.byPath(path = video.path) }.getOrNull()
        dao.upsert(
            CloudHistoryEntity(
                path = video.path,
                name = video.nameWithExtension.ifBlank { indexed?.name.orEmpty() },
                thumb = indexed?.thumb,
                durationMs = video.duration.takeIf { it > 0L } ?: existing?.durationMs ?: 0L,
                size = video.size,
                width = video.width,
                height = video.height,
                // Replaying a video must not wipe the resume point or the URL mapping.
                playbackPosition = existing?.playbackPosition ?: 0,
                lastUrl = existing?.lastUrl,
                lastPlayedAt = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun clear() = dao.clear()

    override suspend fun playbackUrl(identity: String): String? {
        // An offline copy always wins: playing the local file is free and works with no network.
        val downloaded = runCatching {
            downloadDao.byRemoteUriAndStatus(
                identity,
                DOWNLOAD_STATUS_DONE,
            )
        }.getOrNull()
        if (downloaded != null && java.io.File(downloaded.localPath).exists()) {
            return "file://" + downloaded.localPath
        }
        val path = pathOf(identity) ?: return null
        val url = indexRepository.playbackUrl(path = path) ?: return null
        // Remember which row this signed URL belongs to; the player reports positions by URL.
        runCatching {
            dao.updateLastUrl(
                path = path,
                url = url,
            )
        }
        return url
    }

    override suspend fun subtitlesForPath(path: String): List<CloudSubtitle> {
        if (path.isBlank()) return emptyList()
        return indexRepository.subtitlesFor(path = path)
    }

    override suspend fun subtitlesForUrl(url: String): List<CloudSubtitle> {
        if (url.isBlank()) return emptyList()
        val row = runCatching { dao.byUrl(url = url) }.getOrNull() ?: return emptyList()
        return subtitlesForPath(path = row.path)
    }

    override suspend fun positionOf(path: String): Long =
        runCatching { dao.position(path = path) }.getOrNull() ?: 0L

    override suspend fun positions(): Map<String, Long> = runCatching {
        dao.positions()
            .filter { row -> row.position > 0L }
            .associate { row -> row.path to row.position }
    }.getOrDefault(emptyMap())

    override suspend fun savePosition(path: String, position: Long) {
        if (path.isBlank() || position <= 0L) return
        runCatching {
            dao.updatePosition(
                path = path,
                position = position,
            )
        }
    }

    override suspend fun savePositionByUrl(url: String, position: Long): Boolean {
        if (url.isBlank() || position <= 0L) return false
        val row = runCatching { dao.byUrl(url = url) }.getOrNull() ?: return false
        // Finishing a video must clear the resume point, not park it on the last frame.
        val atEnd = row.durationMs > 0L && position >= row.durationMs - END_GUARD_MS
        runCatching {
            dao.updatePosition(
                path = row.path,
                position = if (atEnd) 0L else position,
            )
        }
        return true
    }

    override suspend fun positionForUrl(url: String): Long? {
        if (url.isBlank()) return null
        val row = runCatching { dao.byUrl(url = url) }.getOrNull() ?: return null
        val position = row.playbackPosition
        if (position <= 0L) return null
        if (row.durationMs > 0L && position >= row.durationMs - END_GUARD_MS) {
            // Seeking here lands on the final frame, the player ends instantly and tapping the
            // same video again repeats it: the "last second loop". Start over instead.
            runCatching {
                dao.updatePosition(
                    path = row.path,
                    position = 0L,
                )
            }
            return null
        }
        return position
    }

    override suspend fun durationForUrl(url: String): Long? {
        if (url.isBlank()) return null
        return runCatching { dao.byUrl(url = url) }.getOrNull()
            ?.durationMs?.takeIf { it > 0L }
    }

    override suspend fun saveDurationByUrl(url: String, durationMs: Long): Boolean {
        if (url.isBlank() || durationMs <= 0L) return false
        val row = runCatching { dao.byUrl(url = url) }.getOrNull() ?: return false
        if (row.durationMs == durationMs) return true
        runCatching {
            dao.updateDuration(
                path = row.path,
                durationMs = durationMs,
            )
        }
        // The index feeds the folder rows, so their total hours grow with every play.
        runCatching {
            indexRepository.saveDuration(
                path = row.path,
                durationMs = durationMs,
            )
        }
        return true
    }

    override suspend fun clearPositionByUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val row = runCatching { dao.byUrl(url = url) }.getOrNull() ?: return false
        runCatching {
            dao.updatePosition(
                path = row.path,
                position = 0L,
            )
        }
        return true
    }

    override fun identityOf(path: String): String = CloudHistoryRepository.identity(path = path)

    override fun pathOf(identity: String): String? =
        CloudHistoryRepository.pathOfIdentity(identity = identity)

    private fun CloudHistoryEntity.toItem(): CloudHistoryItem = CloudHistoryItem(
        video = Video(
            id = path.hashCode().toLong(),
            path = path,
            parentPath = path.substringBeforeLast(
                '/',
                missingDelimiterValue = "",
            ),
            duration = durationMs,
            uriString = CloudHistoryRepository.identity(path = path),
            nameWithExtension = name,
            width = width,
            height = height,
            size = size,
            playbackPosition = playbackPosition.takeIf { it > 0L },
            formattedDuration = OpenListIndexRepository.formatDuration(ms = durationMs),
            formattedFileSize = OpenListIndexRepository.formatSize(bytes = size),
            format = name.substringAfterLast(
                delimiter = '.',
                missingDelimiterValue = "",
            ).uppercase().takeIf { it.isNotBlank() },
            lastPlayedAt = if (lastPlayedAt > 0L) Date(lastPlayedAt) else null,
        ),
        thumb = thumb,
    )

    private companion object {
        const val HISTORY_LIMIT = 300
        const val CONTINUE_LIMIT = 12

        /** Anything inside the last seconds counts as "finished", not as a resume point. */
        const val END_GUARD_MS = 5_000L
    }
}
