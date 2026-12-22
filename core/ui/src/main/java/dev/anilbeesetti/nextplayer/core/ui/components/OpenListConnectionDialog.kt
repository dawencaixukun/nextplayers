package dev.anilbeesetti.nextplayer.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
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
    var error by remember { mutableStateOf<String?>(null) }
    var token by remember { mutableStateOf(initialToken) }

    val scope = rememberCoroutineScope()

    var path by remember { mutableStateOf("/") }
    var dirs by remember { mutableStateOf<List<String>>(emptyList()) }
    var picked by remember { mutableStateOf(initialRoots.toSet()) }
    // Scanning the whole server is a deliberate choice, never the accidental
    // result of tapping save before picking anything.
    var wholeServer by remember { mutableStateOf(false) }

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
            onFailure = { throwable -> error = throwable.message ?: "读取目录失败" },
        )
        busy = false
    }

    val title = when (step) {
        Step.CREDENTIALS -> "连接 OpenList"
        Step.DIRECTORIES -> "选择要列出的目录"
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
                            label = { Text("地址（如 https://your-vps）") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("账号") },
                            singleLine = true,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("密码") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                            ),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    Step.DIRECTORIES -> {
                        // Breadcrumb: every level is one tap away, no getting lost.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(state = rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val segments = path.split('/').filter { it.isNotBlank() }
                            TextButton(onClick = { path = "/" }) { Text("根目录") }
                            var accumulated = ""
                            segments.forEach { segment ->
                                accumulated += "/" + segment
                                val target = accumulated
                                Text(text = "›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { path = target }) { Text(segment) }
                            }
                        }
                        Text(
                            text = "勾选要列出的目录，点目录名进入子目录。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (picked.isEmpty()) {
                                "还没选择目录"
                            } else {
                                "已选 " + picked.size + " 个目录"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (picked.isEmpty()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.padding(top = 4.dp),
                        )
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
                                        if (picked.isNotEmpty()) wholeServer = false
                                    },
                                    onOpen = { path = full },
                                )
                            }
                        }
                        if (dirs.isEmpty() && !busy) {
                            Text(
                                text = "这个目录下没有子文件夹，可以勾选它本身作为索引根。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = path in picked,
                                onCheckedChange = { checked ->
                                    picked = if (checked) picked + path else picked - path
                                    if (picked.isNotEmpty()) wholeServer = false
                                },
                            )
                            Text(
                                text = "选择当前目录（" + path + "）",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        picked.sorted().forEach { root ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "✓ " + root,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { picked = picked - root }) {
                                    Text("移除")
                                }
                            }
                        }
                        if (picked.size > 1) {
                            Text(
                                text = "同一部影片在这些目录里各有一份时，只保留排在第一个的目录里的那份。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = wholeServer,
                                onCheckedChange = { checked ->
                                    wholeServer = checked
                                    if (checked) picked = emptySet()
                                },
                            )
                            Column {
                                Text(
                                    text = "列出整台服务器（不选目录）",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "多个网盘各存一份的影片会重复出现。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (error != null) {
                            TextButton(onClick = { step = Step.CREDENTIALS }) {
                                Text("重新登录")
                            }
                        }
                    }
                }

                error?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy &&
                    (step == Step.CREDENTIALS || picked.isNotEmpty() || wholeServer),
                onClick = {
                    when (step) {
                        Step.CREDENTIALS -> scope.launch {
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
                                    error = throwable.message ?: "登录失败"
                                }
                            busy = false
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
                Text(
                    when {
                        step == Step.CREDENTIALS -> "登录"
                        picked.isNotEmpty() -> "保存并扫描（已选 " + picked.size + " 个）"
                        wholeServer -> "列出整台服务器并扫描"
                        else -> "先选择目录"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun DirectoryRow(
    name: String,
    checked: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(
                if (checked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Icon(
            imageVector = NextIcons.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen)
                .padding(
                    horizontal = 10.dp,
                    vertical = 12.dp,
                ),
        )
        Text(
            text = "›",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clickable(onClick = onOpen)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

private enum class Step { CREDENTIALS, DIRECTORIES }

private fun joinPath(parent: String, name: String): String =
    if (parent.endsWith("/")) parent + name else parent + "/" + name
