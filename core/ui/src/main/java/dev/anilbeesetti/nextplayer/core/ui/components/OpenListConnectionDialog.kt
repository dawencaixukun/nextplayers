package dev.anilbeesetti.nextplayer.core.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import java.net.URL
import kotlinx.coroutines.launch

/**
 * Two-step OpenList setup.
 *
 * Step one is only the server address and an account: the user never types a directory path.
 * Step two lists the real folders of that server so the library is picked by tapping, which is
 * what "/" returns on an OpenList instance (its mount list).
 *
 * Plain strings in, plain strings out: this composable is shared by the home feed and the
 * settings screen, and neither of those should have to hand it a data-layer type.
 */
@Composable
fun OpenListConnectionDialog(
    initialBaseUrl: String = "",
    initialUsername: String = "",
    initialPassword: String = "",
    initialToken: String = "",
    initialRoots: List<String> = emptyList(),
    /** Opens straight on the folder list when a saved token can still browse the server. */
    startInDirectories: Boolean = false,
    onDismiss: () -> Unit,
    onLogin: suspend (baseUrl: String, username: String, password: String) -> Result<String>,
    onBrowse: suspend (baseUrl: String, token: String, path: String) -> Result<List<String>>,
    onSave: (
        baseUrl: String,
        username: String,
        password: String,
        token: String,
        roots: List<String>,
    ) -> Unit,
) {
    var baseUrl by remember { mutableStateOf(initialBaseUrl) }
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf(initialPassword) }

    var step by remember {
        mutableStateOf(
            if (startInDirectories && initialToken.isNotBlank()) {
                Step.DIRECTORIES
            } else {
                Step.CREDENTIALS
            },
        )
    }
    var busy by remember { mutableStateOf(false) }
    // The throwable is kept, not its text: the hint depends on the failure category.
    var error by remember { mutableStateOf<Throwable?>(null) }
    var token by remember { mutableStateOf(initialToken) }

    val scope = rememberCoroutineScope()

    var path by remember { mutableStateOf("/") }
    var dirs by remember { mutableStateOf<List<String>>(emptyList()) }
    var picked by remember { mutableStateOf(initialRoots.toSet()) }

    // Hosts the user already accepted as http during this dialog. Nothing is persisted, so a new
    // session asks again, while changing only the port or the password of the same host does not.
    var httpConfirmHost by remember { mutableStateOf<String?>(null) }
    val confirmedHttpHosts = remember { mutableStateListOf<String>() }

    // Every time the browsed path changes, ask the server for its sub-directories.
    LaunchedEffect(
        step,
        path,
    ) {
        if (step != Step.DIRECTORIES) return@LaunchedEffect
        busy = true
        error = null
        onBrowse(
            baseUrl,
            token,
            path,
        ).fold(
            onSuccess = { names -> dirs = names },
            onFailure = { throwable -> error = throwable },
        )
        busy = false
    }

    fun startLogin() {
        scope.launch {
            busy = true
            error = null
            onLogin(
                baseUrl,
                username,
                password,
            )
                .onSuccess { fresh ->
                    token = fresh
                    step = Step.DIRECTORIES
                    path = "/"
                }
                .onFailure { throwable ->
                    error = throwable
                }
            busy = false
        }
    }

    val title = when (step) {
        Step.CREDENTIALS -> stringResource(id = R.string.openlist_connect_title)
        Step.DIRECTORIES -> stringResource(id = R.string.openlist_pick_folders_title)
    }

    val confirmLabel = when (step) {
        Step.CREDENTIALS -> stringResource(id = R.string.openlist_sign_in)
        Step.DIRECTORIES -> stringResource(id = R.string.openlist_save_and_scan)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) {
                when (step) {
                    Step.CREDENTIALS -> {
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = {
                                Text(stringResource(id = R.string.openlist_server_address_label))
                            },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = {
                                Text(stringResource(id = R.string.openlist_username_label))
                            },
                            singleLine = true,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = {
                                Text(stringResource(id = R.string.openlist_password_label))
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                            ),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    Step.DIRECTORIES -> {
                        Text(
                            text = stringResource(
                                R.string.openlist_current_folder,
                                path,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (path != "/") {
                            TextButton(onClick = { path = parentOf(path) }) {
                                Text(stringResource(id = R.string.openlist_up_one_level))
                            }
                        }
                        if (busy) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .verticalScroll(state = rememberScrollState()),
                        ) {
                            dirs.forEach { name ->
                                val full = joinPath(
                                    path,
                                    name,
                                )
                                DirectoryRow(
                                    name = name,
                                    checked = full in picked,
                                    onToggle = {
                                        picked =
                                            if (full in picked) picked - full else picked + full
                                    },
                                    onOpen = { path = full },
                                )
                            }
                        }
                        if (dirs.isEmpty() && !busy) {
                            Text(
                                text = stringResource(id = R.string.openlist_no_subfolders),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { picked = picked + path }) {
                            Text(stringResource(id = R.string.openlist_add_current_folder))
                        }
                        if (picked.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.openlist_no_folders_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        picked.sorted().forEach { root ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = root,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { picked = picked - root }) {
                                    Text(stringResource(id = R.string.remove))
                                }
                            }
                        }
                        if (picked.size > 1) {
                            Text(
                                text = stringResource(
                                    id = R.string.openlist_same_video_in_multiple_folders_hint,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (error != null) {
                            TextButton(onClick = { step = Step.CREDENTIALS }) {
                                Text(stringResource(id = R.string.openlist_sign_in_again))
                            }
                        }
                    }
                }

                error?.let { failure ->
                    Text(
                        text = openListErrorMessage(failure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when (step) {
                        Step.CREDENTIALS -> {
                            val host = httpHostOf(baseUrl)
                            if (host != null && host !in confirmedHttpHosts) {
                                httpConfirmHost = host
                            } else {
                                startLogin()
                            }
                        }

                        Step.DIRECTORIES -> {
                            onSave(
                                baseUrl,
                                username,
                                password,
                                token,
                                picked.toList(),
                            )
                        }
                    }
                },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(id = R.string.cancel)) }
        },
    )

    httpConfirmHost?.let { host ->
        AlertDialog(
            onDismissRequest = { httpConfirmHost = null },
            title = { Text(stringResource(id = R.string.openlist_cleartext_title)) },
            text = {
                Text(
                    stringResource(
                        id = R.string.openlist_cleartext_message,
                        host,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmedHttpHosts += host
                        httpConfirmHost = null
                        startLogin()
                    },
                ) { Text(stringResource(id = R.string.openlist_cleartext_keep)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        baseUrl = baseUrl.trim().replaceFirst(
                            Regex("(?i)^http://"),
                            "https://",
                        )
                        httpConfirmHost = null
                    },
                ) { Text(stringResource(id = R.string.openlist_cleartext_use_https)) }
            },
        )
    }
}

@Composable
private fun DirectoryRow(
    name: String,
    checked: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (checked) NextIcons.Check else NextIcons.Folder,
            contentDescription = if (checked) {
                stringResource(id = R.string.openlist_selected)
            } else {
                null
            },
            tint = if (checked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onToggle),
        )
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen)
                .padding(
                    horizontal = 12.dp,
                    vertical = 10.dp,
                ),
        )
    }
}

private enum class Step { CREDENTIALS, DIRECTORIES }

private fun joinPath(parent: String, name: String): String =
    if (parent.endsWith("/")) parent + name else parent + "/" + name

/** Host of [baseUrl] when it uses http, or null for https and malformed input. */
private fun httpHostOf(baseUrl: String): String? {
    val trimmed = baseUrl.trim()
    if (!trimmed.lowercase().startsWith("http://")) return null
    return runCatching { URL(trimmed).host }.getOrNull()?.lowercase()?.takeIf { it.isNotEmpty() }
}

private fun parentOf(path: String): String {
    val trimmed = path.trimEnd('/')
    val cut = trimmed.substringBeforeLast(
        '/',
        missingDelimiterValue = "",
    )
    return cut.ifBlank { "/" }
}
