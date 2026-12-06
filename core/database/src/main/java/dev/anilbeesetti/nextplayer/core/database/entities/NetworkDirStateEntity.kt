package dev.anilbeesetti.nextplayer.core.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * Checkpoint for incremental scans: the last seen "modified" high-water mark of one remote
 * directory. A scan re-lists a directory (one request), compares the mark and skips the whole
 * subtree when nothing changed, so a mostly-static library rescans in seconds.
 */
@Entity(
    tableName = "network_dir_state",
    primaryKeys = ["account_id", "path"],
    indices = [Index(value = ["account_id"])],
)
data class NetworkDirStateEntity(
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "path")
    val path: String,
    /** Max "modified" over the directory's entries at the last completed listing. */
    @ColumnInfo(name = "mtime")
    val mtime: Long,
)
