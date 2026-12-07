package dev.anilbeesetti.nextplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkDirStateEntity
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexEntity
import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexStateEntity
import kotlinx.coroutines.flow.Flow

/** Poster of one indexed directory, keyed by the directory path. */
data class FolderCover(val parent: String, val thumb: String)

/**
 * Flattened cloud index.
 *
 * Every row belongs to one OpenList account, so the home feed can show a single gateway at a time.
 * [accountId] is therefore a parameter of every read that reaches the UI, and of every write that
 * a scan performs.
 */
@Dao
interface NetworkIndexDao {

    @Upsert
    suspend fun upsertAll(items: List<NetworkIndexEntity>)

    @Upsert
    suspend fun upsertState(state: NetworkIndexStateEntity)

    @Query("SELECT * FROM network_index_state")
    fun observeStates(): Flow<List<NetworkIndexStateEntity>>

    @Query(
        "SELECT * FROM network_index_state WHERE source_id = :sourceId AND account_id = :accountId",
    )
    suspend fun getState(accountId: Long, sourceId: Long): NetworkIndexStateEntity?

    /**
     * Cursor page ordered by [group_seq], [name_key], [path] so that all videos of one
     * directory stay adjacent and a page never needs OFFSET (indexes keep growing while scanning).
     */
    @Query(
        """
        SELECT * FROM network_index
        WHERE is_dir = 0 AND is_primary = 1 AND account_id = :accountId
          AND (:lastGroup IS NULL
               OR group_seq > :lastGroup
               OR (group_seq = :lastGroup AND name_key > :lastName)
               OR (group_seq = :lastGroup AND name_key = :lastName AND path > :lastPath))
        ORDER BY group_seq, name_key, path
        LIMIT :limit
        """,
    )
    suspend fun page(
        accountId: Long,
        lastGroup: Int?,
        lastName: String?,
        lastPath: String?,
        limit: Int,
    ): List<NetworkIndexEntity>

    @Query(
        "SELECT COUNT(*) FROM network_index " +
            "WHERE is_dir = 0 AND is_primary = 1 AND account_id = :accountId",
    )
    fun observeVideoCount(accountId: Long): Flow<Int>

    /** Name search over the flattened index; primary rows only so backups never double up. */
    @Query(
        """
        SELECT * FROM network_index
        WHERE is_dir = 0 AND is_primary = 1 AND account_id = :accountId
          AND name LIKE '%' || :query || '%'
        ORDER BY name_key, path
        LIMIT :limit
        """,
    )
    suspend fun search(accountId: Long, query: String, limit: Int): List<NetworkIndexEntity>

    /** Stores a duration the player measured; the remote listing never carries one. */
    @Query("UPDATE network_index SET duration_ms = :durationMs WHERE path = :path")
    suspend fun updateDurationByPath(path: String, durationMs: Long)

    /** Replaces an expired signed poster URL with a freshly resolved one. */
    @Query(
        "UPDATE network_index SET thumb = :thumb, thumb_at = :thumbAt " +
            "WHERE account_id = :accountId AND source_id = :sourceId AND path = :path AND is_dir = 0",
    )
    suspend fun updateThumb(
        accountId: Long,
        sourceId: Long,
        path: String,
        thumb: String,
        thumbAt: Long,
    )

    /** Hides one row because another row of the same account already represents the file. */
    @Query(
        "UPDATE network_index SET is_primary = 0, duplicate_of = :primaryPath " +
            "WHERE account_id = :accountId AND source_id = :sourceId AND path = :path",
    )
    suspend fun markDuplicate(accountId: Long, sourceId: Long, path: String, primaryPath: String)

    /**
     * Clears every duplicate mark of one account, so a match pass can be recomputed from scratch
     * when the rule changes. Duplicates can also live inside the first source - a whole-server
     * root lists every mounted drive - so no source may be skipped here.
     */
    @Query(
        "UPDATE network_index SET is_primary = 1, duplicate_of = NULL " +
            "WHERE account_id = :accountId",
    )
    suspend fun clearDuplicateMarks(accountId: Long)

    @Query(
        "DELETE FROM network_index WHERE account_id = :accountId AND source_id = :sourceId " +
            "AND path = :path",
    )
    suspend fun deleteByPath(accountId: Long, sourceId: Long, path: String)

    /** Drops rows a finished scan did not touch, so remote renames/deletes leave no ghosts. */
    @Query(
        "DELETE FROM network_index WHERE account_id = :accountId AND source_id = :sourceId " +
            "AND is_dir = 0 AND indexed_at < :before",
    )
    suspend fun deleteStaleVideos(accountId: Long, sourceId: Long, before: Long)

    @Query("SELECT * FROM network_index WHERE account_id = :accountId AND is_dir = 0")
    suspend fun allVideos(accountId: Long): List<NetworkIndexEntity>

    /** Every primary video, unsorted: the feed applies the user's sort in one pass. */
    @Query(
        "SELECT * FROM network_index WHERE account_id = :accountId AND is_dir = 0 AND is_primary = 1",
    )
    suspend fun allPrimaryVideos(accountId: Long): List<NetworkIndexEntity>

    @Query(
        "SELECT COUNT(*) FROM network_index WHERE account_id = :accountId " +
            "AND source_id = :sourceId AND is_dir = 0",
    )
    suspend fun countVideos(accountId: Long, sourceId: Long): Int

    @Query("DELETE FROM network_index WHERE account_id = :accountId")
    suspend fun clearAccount(accountId: Long)

    @Query("SELECT * FROM network_index WHERE path = :path LIMIT 1")
    suspend fun getByAnyPath(path: String): NetworkIndexEntity?

    /**
     * One poster per indexed directory.
     *
     * The home feed only lists folders at the root, so without this every cloud folder would stay
     * an empty placeholder even though its videos have perfectly good posters. One grouped query
     * covers every folder instead of one lookup per row.
     */
    @Query(
        "SELECT parent AS parent, thumb AS thumb FROM network_index " +
            "WHERE account_id = :accountId AND is_dir = 0 AND is_primary = 1 " +
            "AND thumb IS NOT NULL AND thumb <> '' " +
            "GROUP BY parent",
    )
    suspend fun folderCovers(accountId: Long): List<FolderCover>

    /** Drops rows of a source that is no longer configured (fewer roots than before). */
    @Query("DELETE FROM network_index WHERE account_id = :accountId AND source_id > :maxSource")
    suspend fun deleteSourcesAbove(accountId: Long, maxSource: Long)

    /** Drops the scan state of a source that is no longer configured. */
    @Query(
        "DELETE FROM network_index_state WHERE account_id = :accountId AND source_id > :maxSource",
    )
    suspend fun deleteStatesAbove(accountId: Long, maxSource: Long)

    @Query("DELETE FROM network_index_state WHERE account_id = :accountId")
    suspend fun clearStates(accountId: Long)

    /** Marks every in-flight scan as idle, so a cancelled scan leaves no permanent spinner. */
    @Query("UPDATE network_index_state SET status = 'IDLE' WHERE status = 'RUNNING'")
    suspend fun clearRunningStates()

    @Query("SELECT mtime FROM network_dir_state WHERE account_id = :accountId AND path = :path")
    suspend fun dirMtime(accountId: Long, path: String): Long?

    @Upsert
    suspend fun upsertDirState(item: NetworkDirStateEntity)

    @Query("DELETE FROM network_dir_state WHERE account_id = :accountId")
    suspend fun clearDirStates(accountId: Long)

    /** Every checkpoint of one account, so a scan can compare stamps without per-dir queries. */
    @Query("SELECT * FROM network_dir_state WHERE account_id = :accountId")
    suspend fun dirStates(accountId: Long): List<NetworkDirStateEntity>

    @Query("DELETE FROM network_dir_state WHERE account_id = :accountId AND path = :path")
    suspend fun deleteDirState(accountId: Long, path: String)

    /** Drops the checkpoints of a directory and everything below it. */
    @Query(
        "DELETE FROM network_dir_state WHERE account_id = :accountId " +
            "AND (path = :dir OR (path >= :dir || '/' AND path < :dir || '0'))",
    )
    suspend fun deleteDirStatesUnder(accountId: Long, dir: String)

    /**
     * Drops one directory's indexed videos (any depth, any source of the account). The prefix
     * range [dir/'', dir/'0') matches every path under [dir] without LIKE escaping pitfalls.
     */
    @Query(
        "DELETE FROM network_index WHERE account_id = :accountId AND is_dir = 0 " +
            "AND path >= :dir || '/' AND path < :dir || '0'",
    )
    suspend fun deleteVideosUnder(accountId: Long, dir: String)

    /** Drops only the direct video rows of one directory, keeping skipped subdirectories' rows. */
    @Query(
        "DELETE FROM network_index WHERE account_id = :accountId AND is_dir = 0 " +
            "AND path >= :dir || '/' AND path < :dir || '0' AND path NOT LIKE :dir || '/%/%'",
    )
    suspend fun deleteVideosDirectUnder(accountId: Long, dir: String)

    /** Highest group_seq in flight, so an incremental scan never reuses a group of a kept row. */
    @Query("SELECT MAX(group_seq) FROM network_index WHERE account_id = :accountId")
    suspend fun maxGroupSeq(accountId: Long): Int?

    /**
     * Refreshes the staleness stamp of a skipped subtree in one statement. The prefix range
     * [dir/' ', dir/'0') matches every path under [dir] without LIKE escaping pitfalls.
     */
    @Query(
        """
        UPDATE network_index
        SET group_seq = :group, indexed_at = :now
        WHERE account_id = :accountId AND source_id = :sourceId AND is_dir = 0
          AND path >= :dir || '/' AND path < :dir || '0'
        """,
    )
    suspend fun touchDir(accountId: Long, sourceId: Long, dir: String, group: Int, now: Long)
}
