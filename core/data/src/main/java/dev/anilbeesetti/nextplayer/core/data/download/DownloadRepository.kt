package dev.anilbeesetti.nextplayer.core.data.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.anilbeesetti.nextplayer.core.database.dao.DownloadDao
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_DONE
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_PAUSED
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_PENDING
import dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

/**
 * Offline queue for cloud videos: one row per video in [DownloadDao], one unique WorkManager
 * work per row.
 *
 * Resume is byte-level: the worker sends a Range header against the raw URL, so a killed
 * process continues where it stopped instead of starting the file over.
 */
@Single
class DownloadRepository(private val context: Context, private val dao: DownloadDao) {

    fun observeTasks(): Flow<List<DownloadTaskEntity>> = dao.observeAll()

    suspend fun enqueue(
        accountId: Long,
        remotePath: String,
        remoteUri: String,
        displayName: String,
    ): DownloadTaskEntity = withContext(Dispatchers.IO) {
        val taskId = UUID.randomUUID().toString()
        val safeName = remotePath.trim('/').replace(
            "../",
            "_",
        )
        val task = DownloadTaskEntity(
            taskId = taskId,
            accountId = accountId,
            remotePath = remotePath,
            remoteUri = remoteUri,
            localPath = File(
                File(
                    offlineRoot(),
                    accountId.toString(),
                ),
                safeName,
            )
                .absolutePath,
            status = DOWNLOAD_STATUS_PENDING,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsert(task)
        schedule(taskId)
        task
    }

    /** Queues the worker for a row; also the resume path for a PAUSED/FAILED row. */
    suspend fun resume(taskId: String) = withContext(Dispatchers.IO) {
        dao.updateStatus(
            taskId = taskId,
            status = DOWNLOAD_STATUS_PAUSED,
            error = null,
            updatedAt = System.currentTimeMillis(),
        )
        schedule(taskId)
        Unit
    }

    suspend fun pause(taskId: String) = withContext(Dispatchers.IO) {
        dao.updateStatus(
            taskId = taskId,
            status = DOWNLOAD_STATUS_PAUSED,
            updatedAt = System.currentTimeMillis(),
        )
        WorkManager.getInstance(context).cancelUniqueWork(taskId)
        Unit
    }

    /** Drops a row and the bytes it kept on disk, finished file and .part leftover alike. */
    suspend fun cancel(taskId: String) = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork(taskId)
        dao.byId(taskId)?.let { task ->
            deleteOfflineFile(
                offlineRoot(),
                task.localPath,
            )
        }
        dao.delete(taskId)
        Unit
    }

    /** Bytes of finished downloads that still exist on disk. */
    suspend fun cachedBytes(): Long = withContext(Dispatchers.IO) {
        doneFiles().sumOf { (_, file) -> file.length() }
    }

    /** Stable remote paths whose local file is fully downloaded and present. */
    suspend fun cachedRemotePaths(): Set<String> = withContext(Dispatchers.IO) {
        doneFiles().mapNotNull { (task, _) -> task.remoteUri }.toSet()
    }

    /** Deletes the local files of finished downloads and forgets their rows. */
    suspend fun clearDoneCache(): Int = withContext(Dispatchers.IO) {
        var removed = 0
        doneFiles().forEach { (task, file) ->
            if (file.delete() || !file.exists()) {
                dao.delete(task.taskId)
                removed++
            }
        }
        removed
    }

    /** Bytes the offline folder really takes on disk, broken down by account and directory. */
    suspend fun offlineUsage(): OfflineUsage = withContext(Dispatchers.IO) {
        scanOfflineUsage(offlineRoot())
    }

    /**
     * Clears offline downloads and returns the bytes freed: everything when both arguments are
     * null, one account when only [accountId] is given, one remote directory of that account
     * when [directory] is given too.
     *
     * Rows are cancelled and forgotten before the files go, so a worker that is still winding
     * down cannot write a fresh .part file into a directory that was just emptied.
     */
    suspend fun clearOffline(accountId: Long? = null, directory: String? = null): Long =
        withContext(Dispatchers.IO) {
            dao.observeAll().first()
                .filter { task ->
                    (accountId == null || task.accountId == accountId) &&
                        (directory == null || remoteDirectoryOf(task.remotePath) == directory)
                }
                .forEach { task ->
                    WorkManager.getInstance(context).cancelUniqueWork(task.taskId)
                    dao.delete(task.taskId)
                }
            clearOfflineFiles(
                offlineRoot(),
                accountId,
                directory,
            )
        }

    private suspend fun doneFiles(): List<Pair<DownloadTaskEntity, File>> = dao.observeAll()
        .first()
        .filter { it.status == DOWNLOAD_STATUS_DONE }
        .map { task -> task to File(task.localPath) }
        .filter { (_, file) -> file.isFile }

    private fun offlineRoot(): File = File(
        context.filesDir,
        "offline",
    )

    private fun schedule(taskId: String) {
        val request = OneTimeWorkRequestBuilder<VideoDownloadWorker>()
            .setInputData(workDataOf(VideoDownloadWorker.KEY_TASK_ID to taskId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                java.time.Duration.ofMillis(10_000),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            taskId,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }
}
