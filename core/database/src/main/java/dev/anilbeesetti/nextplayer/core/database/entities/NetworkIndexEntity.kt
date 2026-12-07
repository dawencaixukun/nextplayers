package dev.anilbeesetti.nextplayer.core.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * Flattened index of one remote (OpenList) source.
 *
 * [groupSeq] keeps every directory's videos contiguous (nearest-neighbour ordering),
 * [nameKey] is the natural-sort key used inside a group so that "ep2" sorts before "ep10".
 * [accountId] scopes the row to one saved server, so the home feed can show a single gateway.
 */
@Entity(
    tableName = "network_index",
    primaryKeys = ["account_id", "source_id", "path"],
    indices = [
        Index(value = ["account_id", "group_seq", "name_key", "path"]),
        Index(value = ["account_id", "parent"]),
        Index(value = ["account_id", "is_dir", "is_primary"]),
    ],
)
data class NetworkIndexEntity(
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    @ColumnInfo(name = "path")
    val path: String,
    @ColumnInfo(name = "parent")
    val parent: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "name_key")
    val nameKey: String,
    @ColumnInfo(name = "is_dir")
    val isDir: Boolean,
    @ColumnInfo(name = "size")
    val size: Long = 0,
    @ColumnInfo(name = "modified")
    val modified: Long = 0,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long? = null,
    @ColumnInfo(name = "width")
    val width: Int = 0,
    @ColumnInfo(name = "height")
    val height: Int = 0,
    @ColumnInfo(name = "rotation")
    val rotation: Int = 0,
    @ColumnInfo(name = "thumb")
    val thumb: String? = null,
    @ColumnInfo(name = "thumb_at")
    val thumbAt: Long = 0,
    @ColumnInfo(name = "group_seq")
    val groupSeq: Int = 0,
    @ColumnInfo(name = "group_name")
    val groupName: String = "",
    @ColumnInfo(name = "depth")
    val depth: Int = 0,
    /** false when the same media also exists in a higher-priority source (backup source). */
    @ColumnInfo(name = "is_primary")
    val isPrimary: Boolean = true,
    @ColumnInfo(name = "duplicate_of")
    val duplicateOf: String? = null,
    @ColumnInfo(name = "indexed_at")
    val indexedAt: Long = 0,
)

/** One row per configured OpenList source root (e.g. /onedrive/yellow). */
@Entity(
    tableName = "network_index_state",
    primaryKeys = ["account_id", "source_id"],
)
data class NetworkIndexStateEntity(
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    @ColumnInfo(name = "root_path")
    val rootPath: String,
    /** IDLE | RUNNING | DONE | PAUSED | FAILED */
    @ColumnInfo(name = "status")
    val status: String = "IDLE",
    @ColumnInfo(name = "scanned_dirs")
    val scannedDirs: Int = 0,
    @ColumnInfo(name = "total_videos")
    val totalVideos: Int = 0,
    @ColumnInfo(name = "cursor_path")
    val cursorPath: String? = null,
    @ColumnInfo(name = "last_scan_at")
    val lastScanAt: Long = 0,
    @ColumnInfo(name = "error")
    val error: String? = null,
)
