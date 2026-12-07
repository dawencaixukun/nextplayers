package dev.anilbeesetti.nextplayer.core.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/** Download states. PAUSED covers both a user pause and a process-killed worker. */
const val DOWNLOAD_STATUS_PENDING = 0
const val DOWNLOAD_STATUS_RUNNING = 1
const val DOWNLOAD_STATUS_PAUSED = 2
const val DOWNLOAD_STATUS_DONE = 3
const val DOWNLOAD_STATUS_FAILED = 4

/** One cloud video queued for offline storage under files/offline/&lt;account&gt;/. */
@Entity(
    tableName = "download_task",
    primaryKeys = ["task_id"],
    indices = [Index(value = ["account_id", "status"])],
)
data class DownloadTaskEntity(
    @ColumnInfo(name = "task_id")
    val taskId: String,
    @ColumnInfo(name = "account_id")
    val accountId: Long,
    /** Remote path inside the OpenList server, e.g. /movies/a.mkv. */
    @ColumnInfo(name = "remote_path")
    val remotePath: String,
    /** The openlist:// identity URI the feed uses for this video. */
    @ColumnInfo(name = "remote_uri")
    val remoteUri: String,
    @ColumnInfo(name = "local_path")
    val localPath: String,
    @ColumnInfo(name = "status")
    val status: Int = DOWNLOAD_STATUS_PENDING,
    @ColumnInfo(name = "downloaded_bytes")
    val downloadedBytes: Long = 0,
    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long = 0,
    @ColumnInfo(name = "error")
    val error: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
