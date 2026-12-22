package dev.anilbeesetti.nextplayer.feature.more.screens.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_DONE
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_FAILED
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_RUNNING
import dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onNavigateUp: () -> Unit = {},
    onClearDoneCache: () -> Unit = {},
) {
    val cachedBytes by viewModel.cachedBytes.collectAsStateWithLifecycle(initialValue = 0L)
    val tasks by viewModel.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
    Scaffold(
        topBar = {
            NextTopAppBar(
                title = "下载管理",
                fontWeight = FontWeight.Bold,
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = null,
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "cache-summary") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text =
                            "离线缓存：" +
                                java.util.Locale.US.let {
                                    "%.1f".format(
                                        it,
                                        cachedBytes / 1024f / 1024f,
                                    )
                                } +
                                " MB",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClearDoneCache) { Text("清理已完成") }
                }
            }
            if (tasks.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "暂无下载任务。长按云盘视频即可加入下载。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(all = 16.dp),
                    )
                }
            }
            items(
                items = tasks,
                key = { it.taskId },
            ) { task ->
                DownloadRow(
                    task = task,
                    onPause = { viewModel.pause(task.taskId) },
                    onResume = { viewModel.resume(task.taskId) },
                    onCancel = { viewModel.cancel(task.taskId) },
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    task: DownloadTaskEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.remotePath.substringAfterLast('/'),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val statusText = when (task.status) {
                    DOWNLOAD_STATUS_DONE -> "已完成"
                    DOWNLOAD_STATUS_RUNNING -> "下载中"
                    DOWNLOAD_STATUS_FAILED -> task.error ?: "失败"
                    else -> "已暂停"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (task.status == DOWNLOAD_STATUS_RUNNING || task.status == DOWNLOAD_STATUS_FAILED ||
                task.status == 2
            ) {
                TextButton(onClick = onPause) { Text(text = "暂停") }
            }
            if (task.status == 2 || task.status == DOWNLOAD_STATUS_FAILED) {
                Button(onClick = onResume) { Text(text = "继续") }
            }
            TextButton(onClick = onCancel) { Text(text = "取消") }
        }
        if (task.status == DOWNLOAD_STATUS_RUNNING && task.totalBytes > 0) {
            LinearProgressIndicator(
                progress = {
                    downloadProgressFraction(
                        downloadedBytes = task.downloadedBytes,
                        totalBytes = task.totalBytes,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Material progress indicators take a 0..1 fraction, not a 0..100 percentage. */
internal fun downloadProgressFraction(downloadedBytes: Long, totalBytes: Long): Float =
    if (totalBytes <= 0L) {
        0f
    } else {
        (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(
            minimumValue = 0f,
            maximumValue = 1f,
        )
    }
