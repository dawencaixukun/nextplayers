package dev.anilbeesetti.nextplayer.core.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One cloud (OpenList) video the user has actually played, keyed by its stable cloud path.
 *
 * The player is handed a short-lived signed URL, so recording history under that URL would
 * produce one row per play with a meaningless name ("download"). This table keeps the real
 * path/name pair and is what the history screen reads back.
 */
@Entity(tableName = "cloud_history")
data class CloudHistoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "path")
    val path: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "thumb")
    val thumb: String? = null,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0,
    @ColumnInfo(name = "size")
    val size: Long = 0,
    @ColumnInfo(name = "width")
    val width: Int = 0,
    @ColumnInfo(name = "height")
    val height: Int = 0,
    @ColumnInfo(name = "playback_position")
    val playbackPosition: Long = 0,
    /** Last signed URL handed to the player, so a resume can find this row again. */
    @ColumnInfo(name = "last_url")
    val lastUrl: String? = null,
    @ColumnInfo(name = "last_played_at")
    val lastPlayedAt: Long = 0,
)
