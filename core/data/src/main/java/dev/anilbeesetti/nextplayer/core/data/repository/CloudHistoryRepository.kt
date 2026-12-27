package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.data.openlist.CloudSubtitle
import dev.anilbeesetti.nextplayer.core.model.Video
import kotlinx.coroutines.flow.Flow

/** One cloud video the user played, with the thumbnail the history row should show. */
data class CloudHistoryItem(val video: Video, val thumb: String?)

/**
 * Playback history for cloud (OpenList) videos.
 *
 * A cloud video is played through a short-lived signed URL, so the player's own history row is
 * keyed by that URL and carries no usable title. This repository keeps the stable cloud path
 * instead, which gives a readable title, one row per file and a resolvable playback identity.
 */
interface CloudHistoryRepository {

    val history: Flow<List<CloudHistoryItem>>

    /**
     * Videos the user stopped part-way through, newest first.
     *
     * The home feed shows these as a "continue watching" strip, so a half-watched episode is one
     * tap away instead of buried at the bottom of a 36k-item library.
     */
    val continueWatching: Flow<List<CloudHistoryItem>>

    suspend fun record(video: Video)

    suspend fun clear()

    /** Resolves a fresh playback URL for one identity URI produced by [identityOf]. */
    suspend fun playbackUrl(identity: String): String?

    /**
     * Subtitles stored next to the cloud video at [path]: same folder, same base name, .srt or
     * .ass, each resolved to a fresh signed URL.
     */
    suspend fun subtitlesForPath(path: String): List<CloudSubtitle>

    /** Same as [subtitlesForPath], for the cloud video [url] was resolved from. */
    suspend fun subtitlesForUrl(url: String): List<CloudSubtitle>

    /** Last saved playback position (milliseconds) for one cloud path, or 0. */
    suspend fun positionOf(path: String): Long

    /**
     * Every saved position, keyed by cloud path.
     *
     * The home feed draws a played-progress bar on each cloud card, and one bulk query beats a
     * lookup per visible row.
     */
    suspend fun positions(): Map<String, Long>

    /** Stores the position the user stopped at, keyed by the stable cloud path. */
    suspend fun savePosition(path: String, position: Long)

    /**
     * Stores [position] for the signed URL the player was handed.
     *
     * The player only knows that URL, so the row is located through the URL it was resolved from.
     * Returns false when no cloud row matches, which lets callers fall back to local state.
     */
    suspend fun savePositionByUrl(url: String, position: Long): Boolean

    /** Saved position for a signed playback URL, or null when the URL is not a cloud one. */
    suspend fun positionForUrl(url: String): Long?

    /**
     * Duration the player discovered for this cloud file, or null when it was never measured.
     *
     * Playback seeds the media item with it, so the seek bar has a real range before the stream
     * reports its own duration.
     */
    suspend fun durationForUrl(url: String): Long?

    /**
     * Stores the duration the player discovered for a signed URL, so the end guard can tell
     * "almost finished" from "half way through".
     */
    suspend fun saveDurationByUrl(url: String, durationMs: Long): Boolean

    /**
     * Drops the resume point for a signed URL, so the next open starts from the beginning.
     * Returns false when the URL belongs to no cloud row.
     */
    suspend fun clearPositionByUrl(url: String): Boolean

    fun identityOf(path: String): String

    fun pathOf(identity: String): String?

    companion object {
        const val SCHEME = "openlist"

        fun identity(path: String): String = SCHEME + "://" + path

        fun pathOfIdentity(identity: String): String? {
            if (!identity.startsWith(SCHEME + "://")) return null
            return identity.removePrefix(SCHEME + "://")
        }
    }
}
