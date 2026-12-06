package dev.anilbeesetti.nextplayer.settings.screens.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.OpenListConnectionDialog
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons

/**
 * Cloud storage settings.
 *
 * The home top bar can only ever configure the server that is on screen; this page is where a
 * second gateway is added, renamed by switching, or removed. Every saved server keeps its own
 * index, so switching here changes the filter, never the data.
 */
@Composable
fun CloudSettingsScreen(viewModel: CloudSettingsViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CloudSettingsScreenContent(
        state = state,
        onAction = viewModel::onAction,
        onLogin = viewModel::login,
        onBrowse = viewModel::browse,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun CloudSettingsScreenContent(
    state: CloudSettingsUiState,
    onAction: (CloudSettingsAction) -> Unit,
    onLogin: suspend (baseUrl: String, username: String, password: String) -> Result<String> =
        { _, _, _ -> Result.failure(IllegalStateException("no login handler")) },
    onBrowse: suspend (baseUrl: String, token: String, path: String) -> Result<List<String>> =
        { _, _, _ -> Result.success(emptyList()) },
) {
    Scaffold(
        topBar = {
            NextTopAppBar(
                title = { Text(text = stringResource(id = R.string.cloud_storage)) },
                navigationIcon = {
                    FilledTonalIconButton(onClick = { onAction(CloudSettingsAction.NavigateUp) }) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(id = R.string.navigate_up),
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .padding(paddingValues = innerPadding)
                .padding(horizontal = 16.dp)
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            state.accounts.forEachIndexed { index, account ->
                ClickablePreferenceItem(
                    title = if (account.id == state.activeId) {
                        "✓ " + account.name
                    } else {
                        account.name
                    },
                    description = account.baseUrl +
                        " · " + account.roots.size + " 个目录",
                    icon = NextIcons.Cloud,
                    onClick = { onAction(CloudSettingsAction.SwitchAccount(account.id)) },
                    isFirstItem = index == 0,
                    isLastItem = index == state.accounts.lastIndex,
                )
            }

            if (state.accounts.isEmpty()) {
                Text(
                    text = "还没有连接任何云盘。添加一个 OpenList 服务器后，登录即可勾选要索引的目录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state.accounts.isNotEmpty()) {
                Text(
                    text = "列出这些目录",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.connection.roots.isEmpty()) {
                    Text(
                        text = "还没有指定目录：正在列出整台服务器，多个网盘上的同一部影片会重复出现。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                state.connection.roots.forEachIndexed { index, root ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = (if (index == 0) "① " else "    ") + root,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.connection.roots.size > 1) {
                            TextButton(
                                onClick = {
                                    onAction(CloudSettingsAction.RemoveRoot(root))
                                },
                            ) {
                                Text("移除")
                            }
                        }
                    }
                }
                FilledTonalButton(onClick = { onAction(CloudSettingsAction.PickDirectories) }) {
                    Text("选择目录")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onAction(CloudSettingsAction.AddAccount) }) {
                    Text("添加服务器")
                }
                if (state.accounts.isNotEmpty()) {
                    FilledTonalButton(
                        enabled = !state.scanning,
                        onClick = { onAction(CloudSettingsAction.Rescan) },
                    ) { Text("重新扫描") }
                }
            }

            Text(
                text = when {
                    state.scanning && state.scannedDirs > 0 ->
                        "正在扫描 · 已扫 " + state.scannedDirs + " 个目录"

                    state.scanning -> "正在扫描…"

                    else -> "已索引 " + state.videoCount + " 个视频"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (state.scanning) {
                TextButton(onClick = { onAction(CloudSettingsAction.CancelScan) }) {
                    Text("取消扫描")
                }
            }

            state.error?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (state.showDialog) {
        OpenListConnectionDialog(
            initialBaseUrl = state.connection.baseUrl,
            initialUsername = state.connection.username,
            initialPassword = state.connection.password,
            initialToken = state.connection.token,
            initialRoots = state.connection.roots,
            startInDirectories = state.pickDirectoriesOnly,
            onDismiss = { onAction(CloudSettingsAction.DismissDialog) },
            onLogin = onLogin,
            onBrowse = onBrowse,
            onSave = { baseUrl, username, password, token, roots ->
                onAction(
                    CloudSettingsAction.SaveAccount(
                        baseUrl = baseUrl,
                        username = username,
                        password = password,
                        token = token,
                        roots = roots,
                    ),
                )
            },
        )
    }
}
