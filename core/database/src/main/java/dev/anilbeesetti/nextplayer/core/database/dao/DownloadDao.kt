package dev.anilbeesetti.nextplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity
import kotlinx.coroutines.flow.Flow

/** Offline download queue, scoped to one OpenList account per task. */
@Dao
interface DownloadDao {

    @Upsert
    suspend fun upsert(task: DownloadTaskEntity)

    @Query("SELECT * FROM download_task ORDER BY created_at DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_task WHERE task_id = :taskId")
    suspend fun byId(taskId: String): DownloadTaskEntity?

    @Query(
        "UPDATE download_task SET status = :status, error = :error, updated_at = :updatedAt WHERE task_id = :taskId",
    )
    suspend fun updateStatus(taskId: String, status: Int, error: String? = null, updatedAt: Long)

    @Query(
        "UPDATE download_task SET downloaded_bytes = :downloaded, total_bytes = :total, " +
            "updated_at = :updatedAt WHERE task_id = :taskId",
    )
    suspend fun updateProgress(taskId: String, downloaded: Long, total: Long, updatedAt: Long)

    @Query("DELETE FROM download_task WHERE task_id = :taskId")
    suspend fun delete(taskId: String)

    /** The completed download of one identity URI, for local-first playback. */
    @Query(
        "SELECT * FROM download_task WHERE remote_uri = :remoteUri AND status = :status LIMIT 1",
    )
    suspend fun byRemoteUriAndStatus(remoteUri: String, status: Int): DownloadTaskEntity?
}
