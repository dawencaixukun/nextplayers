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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.OpenListErrorKind
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.OpenListConnectionDialog
import dev.anilbeesetti.nextplayer.core.ui.components.openListErrorMessage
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
                    description = pluralStringResource(
                        R.plurals.cloud_account_roots_count,
                        account.roots.size,
                        account.baseUrl,
                        account.roots.size,
                    ),
                    icon = NextIcons.Cloud,
                    onClick = { onAction(CloudSettingsAction.SwitchAccount(account.id)) },
                    isFirstItem = index == 0,
                    isLastItem = index == state.accounts.lastIndex,
                )
            }

            if (state.accounts.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.cloud_no_accounts_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state.accounts.isNotEmpty()) {
                Text(
                    text = stringResource(id = R.string.cloud_listed_folders_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.connection.roots.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.cloud_no_folders_warning),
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
                                Text(stringResource(id = R.string.remove))
                            }
                        }
                    }
                }
                FilledTonalButton(onClick = { onAction(CloudSettingsAction.PickDirectories) }) {
                    Text(stringResource(id = R.string.cloud_choose_folders))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onAction(CloudSettingsAction.AddAccount) }) {
                    Text(stringResource(id = R.string.cloud_add_server))
                }
                if (state.accounts.isNotEmpty()) {
                    FilledTonalButton(
                        enabled = !state.scanning,
                        onClick = { onAction(CloudSettingsAction.Rescan) },
                    ) { Text(stringResource(id = R.string.cloud_rescan)) }
                }
            }

            Text(
                text = when {
                    state.scanning && state.totalDirs > 0 ->
                        stringResource(
                            id = R.string.cloud_scanning_progress,
                            state.scannedDirs,
                            state.totalDirs,
                        )

                    state.scanning && state.scannedDirs > 0 ->
                        stringResource(
                            R.string.cloud_scanning_scanned_dirs,
                            state.scannedDirs,
                        )

                    state.scanning -> stringResource(id = R.string.cloud_scanning)

                    else -> pluralStringResource(
                        R.plurals.cloud_indexed_videos_count,
                        state.videoCount,
                        state.videoCount,
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (state.scanning) {
                state.etaSeconds?.let { seconds ->
                    Text(
                        text = etaText(seconds = seconds),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onAction(CloudSettingsAction.CancelScan) }) {
                    Text(stringResource(id = R.string.cloud_cancel_scan))
                }
            }

            if (state.failedDirs.isNotEmpty()) {
                val more = if (state.failedDirs.size > FAILED_DIRS_SHOWN) "…" else ""
                val listed = state.failedDirs.take(FAILED_DIRS_SHOWN).joinToString(", ") + more
                Text(
                    text = stringResource(
                        id = R.string.cloud_scan_failed_dirs,
                        state.failedDirs.size,
                        listed,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                if (!state.scanning) {
                    TextButton(onClick = { onAction(CloudSettingsAction.RetryFailedDirs) }) {
                        Text(stringResource(id = R.string.cloud_retry))
                    }
                }
            }

            if (state.error != null || state.scanErrorKind != null) {
                Text(
                    text = openListErrorMessage(
                        kind = state.scanErrorKind,
                        detail = state.error,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (state.scanErrorKind == OpenListErrorKind.TOKEN_EXPIRED &&
                state.accounts.isNotEmpty()
            ) {
                TextButton(
                    onClick = { onAction(CloudSettingsAction.EditAccount(state.activeId)) },
                ) {
                    Text(stringResource(id = R.string.openlist_sign_in_again))
                }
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

/** Failed directories named in the hint before the list is cut off with an ellipsis. */
private const val FAILED_DIRS_SHOWN = 3

/** Remaining time of the running scan, as minutes and seconds or plain seconds. */
@Composable
private fun etaText(seconds: Long): String = if (seconds >= 60) {
    stringResource(
        id = R.string.cloud_scan_eta_minutes,
        (seconds / 60).toInt(),
        (seconds % 60).toInt(),
    )
} else {
    stringResource(
        id = R.string.cloud_scan_eta_seconds,
        seconds.toInt(),
    )
}
