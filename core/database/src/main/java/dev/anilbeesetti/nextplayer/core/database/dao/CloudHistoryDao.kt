package dev.anilbeesetti.nextplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.anilbeesetti.nextplayer.core.database.entities.CloudHistoryEntity
import kotlinx.coroutines.flow.Flow

/** Resume position of one cloud path, used to draw the played-progress bar on feed cards. */
data class CloudPosition(val path: String, val position: Long)

@Dao
interface CloudHistoryDao {

    @Upsert
    suspend fun upsert(entry: CloudHistoryEntity)

    @Query("SELECT * FROM cloud_history ORDER BY last_played_at DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<CloudHistoryEntity>>

    /**
     * Partly watched rows only.
     *
     * A finished video is stored with position 0 by [updatePosition]'s end guard, so a positive
     * position is enough to mean "resume here".
     */
    @Query(
        "SELECT * FROM cloud_history WHERE playback_position > 0 " +
            "ORDER BY last_played_at DESC LIMIT :limit",
    )
    fun observeContinueWatching(limit: Int): Flow<List<CloudHistoryEntity>>

    @Query("DELETE FROM cloud_history")
    suspend fun clear()

    @Query("DELETE FROM cloud_history WHERE path = :path")
    suspend fun delete(path: String)

    @Query("SELECT * FROM cloud_history WHERE path = :path")
    suspend fun byPath(path: String): CloudHistoryEntity?

    @Query("SELECT playback_position FROM cloud_history WHERE path = :path")
    suspend fun position(path: String): Long?

    @Query("UPDATE cloud_history SET playback_position = :position WHERE path = :path")
    suspend fun updatePosition(path: String, position: Long)

    @Query("UPDATE cloud_history SET duration_ms = :durationMs WHERE path = :path")
    suspend fun updateDuration(path: String, durationMs: Long)

    @Query("UPDATE cloud_history SET last_url = :url WHERE path = :path")
    suspend fun updateLastUrl(path: String, url: String)

    @Query("SELECT * FROM cloud_history WHERE last_url = :url LIMIT 1")
    suspend fun byUrl(url: String): CloudHistoryEntity?

    /** Every cloud path the user has watched part of, in one query for the whole feed. */
    @Query("SELECT path AS path, playback_position AS position FROM cloud_history")
    suspend fun positions(): List<CloudPosition>
}
