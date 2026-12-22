package dev.anilbeesetti.nextplayer.core.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListIndexRepository
import dev.anilbeesetti.nextplayer.core.database.dao.DownloadDao
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_DONE
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_FAILED
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_PAUSED
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_RUNNING
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.mp.KoinPlatformTools

/**
 * Streams one raw URL to files/offline/<account>/<path> with byte-level resume.
 *
 * Uses HttpURLConnection on purpose: no HTTP client is added to the module for something the
 * platform already does. Progress is written back to the row every
 * [PROGRESS_STEP_BYTES] so a killed process resumes from a fresh checkpoint.
 */
class VideoDownloadWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(
        context,
        params,
    ) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val dao = runCatching {
            val koin = KoinPlatformTools.defaultContext().get()
            // Class-literal lookup keeps the compile-time Koin verifier (cross-module
            // definition) out of the way while resolving the same definition at runtime.
            koin.get<DownloadDao>(DownloadDao::class)
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            return Result.failure()
        }
        val task = runCatching { dao.byId(taskId) }
            .getOrElse { error ->
                if (error is CancellationException) throw error
                return Result.failure()
            }
            ?: return Result.failure()

        // A regular WorkManager job can start after the app has moved to the background, where
        // Android may refuse to promote it to a foreground service. That must not kill the app:
        // keep downloading as ordinary background work and let WorkManager reschedule if needed.
        runCatching {
            ensureChannel(applicationContext)
            setForeground(
                ForegroundInfo(
                    NOTIFICATION_ID_BASE + (task.hashCode() and 0xFFFF),
                    notification(
                        applicationContext,
                        displayName(task),
                        task.downloadedBytes,
                        task.totalBytes,
                    ),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                ),
            )
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }
        markStatus(
            dao,
            taskId,
            DOWNLOAD_STATUS_RUNNING,
            error = null,
        )

        val file = File(task.localPath)
        val part = File(file.path + ".part")
        var downloaded = if (part.exists()) task.downloadedBytes else 0L
        var connection: HttpURLConnection? = null
        return try {
            file.parentFile?.mkdirs()
            val indexRepository = KoinPlatformTools.defaultContext().get()
                .get<OpenListIndexRepository>()
            // Resolve through the index repository so an expired token is refreshed and a
            // relative/sign-bearing raw URL is handled exactly like playback.
            val raw = indexRepository.playbackUrl(
                accountId = task.accountId,
                path = task.remotePath,
            )
            if (raw.isNullOrBlank()) {
                throw IllegalStateException("无法获取下载地址（账号或登录状态已失效）")
            }

            val openedConnection = withContext(Dispatchers.IO) {
                val opened = URL(raw).openConnection() as HttpURLConnection
                connection = opened
                opened.connectTimeout = 20_000
                opened.readTimeout = 60_000
                if (downloaded > 0) {
                    opened.setRequestProperty(
                        "Range",
                        "bytes=" + downloaded + "-",
                    )
                }
                opened.connect()
                opened
            }
            if (openedConnection.responseCode !in 200..299) {
                throw IllegalStateException("HTTP " + openedConnection.responseCode)
            }
            val partial = openedConnection.responseCode == 206
            if (!partial) downloaded = 0
            val total = openedConnection.contentLengthLong.takeIf { it > 0 }
                ?.let { if (partial) it + downloaded else it }
                ?: task.totalBytes

            withContext(Dispatchers.IO) {
                openedConnection.inputStream.use { input ->
                    FileOutputStream(
                        part,
                        partial,
                    ).use { out ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var sinceProgress = 0L
                        while (true) {
                            if (isStopped) throw PausedException()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(
                                buffer,
                                0,
                                read,
                            )
                            downloaded += read
                            sinceProgress += read
                            if (sinceProgress >= PROGRESS_STEP_BYTES) {
                                sinceProgress = 0
                                dao.updateProgress(
                                    taskId,
                                    downloaded,
                                    total,
                                    System.currentTimeMillis(),
                                )
                                // A denied notification permission must not fail the download.
                                runCatching {
                                    NotificationManagerCompat.from(applicationContext).notify(
                                        NOTIFICATION_ID_BASE + (task.hashCode() and 0xFFFF),
                                        notification(
                                            applicationContext,
                                            displayName(task),
                                            downloaded,
                                            total,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            file.delete()
            if (!part.renameTo(file)) throw IllegalStateException("无法落盘")
            markStatus(
                dao,
                taskId,
                DOWNLOAD_STATUS_DONE,
                error = null,
            )
            Result.success()
        } catch (e: PausedException) {
            markStatus(
                dao,
                taskId,
                DOWNLOAD_STATUS_PAUSED,
                error = null,
            )
            Result.failure()
        } catch (e: CancellationException) {
            markStatus(
                dao,
                taskId,
                DOWNLOAD_STATUS_PAUSED,
                error = null,
            )
            throw e
        } catch (t: Throwable) {
            if (isStopped) {
                markStatus(
                    dao,
                    taskId,
                    DOWNLOAD_STATUS_PAUSED,
                    error = null,
                )
                Result.failure()
            } else {
                markStatus(
                    dao,
                    taskId,
                    DOWNLOAD_STATUS_FAILED,
                    error = (t.message ?: t.javaClass.simpleName),
                )
                Result.failure()
            }
        } finally {
            connection?.disconnect()
        }
    }

    private class PausedException : RuntimeException()

    private suspend fun markStatus(dao: DownloadDao, taskId: String, status: Int, error: String?) {
        // Status bookkeeping must never turn a handled download failure into an app crash,
        // including when the worker coroutine has already been cancelled for a pause.
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                dao.updateStatus(
                    taskId,
                    status,
                    error,
                    System.currentTimeMillis(),
                )
            }
        }
    }

    private fun displayName(
        task: dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity,
    ): String = task.remotePath.substringAfterLast('/')

    private fun notification(context: Context, title: String, downloaded: Long, total: Long) =
        NotificationCompat.Builder(
            context,
            CHANNEL_ID,
        )
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(
                if (total > 0) "已下载 " + format(downloaded) + " / " + format(total) else "下载中…",
            )
            .setOngoing(true)
            .setProgress(
                100,
                if (total > 0) (downloaded * 100 / total).toInt() else 0,
                total <= 0,
            )
            .build()

    private fun format(bytes: Long): String = if (bytes >= 1_000_000_000) {
        String.format(
            "%.1f GB",
            bytes / 1e9,
        )
    } else if (bytes >= 1_000_000) {
        String.format(
            "%.0f MB",
            bytes / 1e6,
        )
    } else {
        String.format(
            "%.0f KB",
            bytes / 1e3,
        )
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "下载",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID_BASE = 10_000
        const val BUFFER_SIZE = 8 * 1024
        const val PROGRESS_STEP_BYTES = 512 * 1024L
    }
}
