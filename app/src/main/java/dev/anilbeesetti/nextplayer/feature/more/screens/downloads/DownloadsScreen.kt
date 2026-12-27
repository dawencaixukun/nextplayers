package dev.anilbeesetti.nextplayer.feature.more.screens.downloads

import android.content.Context
import android.text.format.Formatter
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.data.download.OfflineAccountUsage
import dev.anilbeesetti.nextplayer.core.data.download.OfflineDirectoryUsage
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_DONE
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_FAILED
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_PAUSED
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_PENDING
import dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_RUNNING
import dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons

@Composable
fun DownloadsScreen(viewModel: DownloadsViewModel, onNavigateUp: () -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DownloadsScreenContent(
        state = state,
        onNavigateUp = onNavigateUp,
        onClearAll = { viewModel.clearOffline() },
        onClearAccount = { accountId -> viewModel.clearOffline(accountId = accountId) },
        onClearDirectory = { accountId, directory ->
            viewModel.clearOffline(
                accountId = accountId,
                directory = directory,
            )
        },
        onPause = viewModel::pause,
        onResume = viewModel::resume,
        onCancel = viewModel::cancel,
    )
}

@Composable
internal fun DownloadsScreenContent(
    state: DownloadsUiState,
    onNavigateUp: () -> Unit,
    onClearAll: () -> Unit,
    onClearAccount: (Long) -> Unit,
    onClearDirectory: (Long, String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(R.string.downloads_title),
                fontWeight = FontWeight.Bold,
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_up),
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
            item(key = "usage-summary") {
                UsageSummary(
                    totalBytes = state.usage.totalBytes,
                    canClear = state.usage.totalFiles > 0,
                    hasUnfinishedTasks = state.tasks.any { task ->
                        task.status != DOWNLOAD_STATUS_DONE
                    },
                    onClearAll = onClearAll,
                )
            }
            if (state.usage.accounts.isEmpty()) {
                item(key = "usage-empty") {
                    Text(
                        text = stringResource(R.string.downloads_offline_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(all = 8.dp),
                    )
                }
            } else {
                state.usage.accounts.forEach { account ->
                    item(key = "account-${account.accountId}") {
                        val fallbackName = stringResource(
                            R.string.downloads_account_fallback,
                            account.accountId,
                        )
                        AccountUsageRow(
                            name = state.accountNames[account.accountId]
                                ?.takeIf { it.isNotBlank() }
                                ?: fallbackName,
                            account = account,
                            onClear = { onClearAccount(account.accountId) },
                        )
                    }
                    items(
                        items = account.directories,
                        key = { directory ->
                            "directory-${account.accountId}-${directory.directory}"
                        },
                    ) { directory ->
                        DirectoryUsageRow(
                            directory = directory,
                            onClear = {
                                onClearDirectory(
                                    account.accountId,
                                    directory.directory,
                                )
                            },
                        )
                    }
                }
            }
            item(key = "tasks-title") {
                Text(
                    text = stringResource(R.string.downloads_tasks_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (state.tasks.isEmpty()) {
                item(key = "tasks-empty") {
                    Text(
                        text = stringResource(R.string.downloads_tasks_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(all = 8.dp),
                    )
                }
            }
            items(
                items = state.tasks,
                key = { task -> task.taskId },
            ) { task ->
                DownloadRow(
                    task = task,
                    onPause = { onPause(task.taskId) },
                    onResume = { onResume(task.taskId) },
                    onCancel = { onCancel(task.taskId) },
                )
            }
        }
    }
}

@Composable
private fun UsageSummary(
    totalBytes: Long,
    canClear: Boolean,
    hasUnfinishedTasks: Boolean,
    onClearAll: () -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(
                    R.string.downloads_offline_usage,
                    formatBytes(
                        context,
                        totalBytes,
                    ),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onClearAll,
                enabled = canClear,
            ) {
                Text(text = stringResource(R.string.downloads_clear_all))
            }
        }
        if (canClear && hasUnfinishedTasks) {
            Text(
                text = stringResource(R.string.downloads_clear_all_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun AccountUsageRow(name: String, account: OfflineAccountUsage, onClear: () -> Unit) {
    val context = LocalContext.current
    val summary = formatBytes(
        context,
        account.bytes,
    ) + " · " + fileCountText(account.fileCount)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onClear) {
            Text(text = stringResource(R.string.downloads_clear))
        }
    }
}

@Composable
private fun DirectoryUsageRow(directory: OfflineDirectoryUsage, onClear: () -> Unit) {
    val context = LocalContext.current
    val label = if (directory.directory == "/") {
        stringResource(R.string.downloads_directory_root)
    } else {
        directory.directory
    }
    val summary = formatBytes(
        context,
        directory.bytes,
    ) + " · " +
        fileCountText(directory.fileCount)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onClear) {
            Text(text = stringResource(R.string.downloads_clear))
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
                    DOWNLOAD_STATUS_DONE -> stringResource(R.string.downloads_status_done)

                    DOWNLOAD_STATUS_RUNNING -> stringResource(R.string.downloads_status_running)

                    DOWNLOAD_STATUS_FAILED ->
                        task.error ?: stringResource(R.string.downloads_status_failed)

                    DOWNLOAD_STATUS_PENDING -> stringResource(R.string.downloads_status_pending)

                    else -> stringResource(R.string.downloads_status_paused)
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (task.status == DOWNLOAD_STATUS_RUNNING || task.status == DOWNLOAD_STATUS_FAILED ||
                task.status == DOWNLOAD_STATUS_PAUSED
            ) {
                TextButton(onClick = onPause) {
                    Text(text = stringResource(R.string.downloads_pause))
                }
            }
            if (task.status == DOWNLOAD_STATUS_PAUSED || task.status == DOWNLOAD_STATUS_FAILED) {
                Button(onClick = onResume) {
                    Text(text = stringResource(R.string.downloads_resume))
                }
            }
            TextButton(onClick = onCancel) {
                Text(text = stringResource(R.string.cancel))
            }
        }
        if (task.status == DOWNLOAD_STATUS_RUNNING && task.totalBytes > 0) {
            LinearProgressIndicator(
                progress = { (task.downloadedBytes * 100f / task.totalBytes) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun fileCountText(count: Int): String = pluralStringResource(
    R.plurals.downloads_file_count,
    count,
    count,
)

private fun formatBytes(context: Context, bytes: Long): String = Formatter.formatShortFileSize(
    context,
    bytes,
)
