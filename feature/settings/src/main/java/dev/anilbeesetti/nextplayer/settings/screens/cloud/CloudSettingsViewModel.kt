package dev.anilbeesetti.nextplayer.settings.screens.cloud

import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStore
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStoreException
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListAccount
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListAccountRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListConnection
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListIndexRepository
import dev.anilbeesetti.nextplayer.core.model.OpenListErrorKind
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@Stable
data class CloudSettingsUiState(
    val accounts: List<OpenListAccount> = emptyList(),
    val activeId: Long = 0L,
    val connection: OpenListConnection = OpenListConnection(
        "",
        "",
        "",
        "",
    ),
    val videoCount: Int = 0,
    val scanning: Boolean = false,
    val scannedDirs: Int = 0,
    /** Directories the running scan knows about; 0 when it cannot be told yet. */
    val totalDirs: Int = 0,
    /** Rough remaining time of the running scan, in seconds. */
    val etaSeconds: Long? = null,
    /** Directories the last scan could not read; retrying the scan visits them again. */
    val failedDirs: List<String> = emptyList(),
    /** Category of the failure behind [error], for the four connection hints. */
    val scanErrorKind: OpenListErrorKind? = null,
    val error: String? = null,
    val showDialog: Boolean = false,
    /** True when the dialog was opened just to change the listed directories. */
    val pickDirectoriesOnly: Boolean = false,
)

sealed interface CloudSettingsAction {
    data object NavigateUp : CloudSettingsAction
    data object AddAccount : CloudSettingsAction
    data class EditAccount(val id: Long) : CloudSettingsAction
    data class DeleteAccount(val id: Long) : CloudSettingsAction
    data class SwitchAccount(val id: Long) : CloudSettingsAction
    data object DismissDialog : CloudSettingsAction
    data object PickDirectories : CloudSettingsAction
    data class RemoveRoot(val path: String) : CloudSettingsAction
    data object Rescan : CloudSettingsAction
    data object CancelScan : CloudSettingsAction
    data object RetryFailedDirs : CloudSettingsAction
    data class SaveAccount(
        val baseUrl: String,
        val username: String,
        val password: String,
        val token: String,
        val roots: List<String>,
    ) : CloudSettingsAction
}

@KoinViewModel
class CloudSettingsViewModel(
    private val accountRepository: OpenListAccountRepository,
    private val indexRepository: OpenListIndexRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<CloudSettingsUiState, CloudSettingsAction>() {

    data class Output(val navigateUp: () -> Unit)

    private val stateInternal = MutableStateFlow(value = CloudSettingsUiState())
    override val state: StateFlow<CloudSettingsUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            accountRepository.accounts.collect { accounts ->
                stateInternal.update { it.copy(accounts = accounts) }
            }
        }
        viewModelScope.launch {
            accountRepository.activeId.collect { id ->
                stateInternal.update { it.copy(activeId = id) }
            }
        }
        viewModelScope.launch {
            indexRepository.observeVideoCount().collect { count ->
                stateInternal.update { it.copy(videoCount = count) }
            }
        }
        viewModelScope.launch {
            indexRepository.observeScanState().collect { scan ->
                stateInternal.update {
                    it.copy(
                        scanning = scan.isScanning,
                        scannedDirs = scan.scannedDirs,
                        totalDirs = scan.totalDirs,
                        etaSeconds = scan.etaSeconds,
                        failedDirs = scan.failedDirs,
                        scanErrorKind = scan.errorKind,
                        error = scan.error,
                    )
                }
            }
        }
        viewModelScope.launch {
            stateInternal.update { it.copy(connection = indexRepository.connection()) }
        }
    }

    override fun onAction(action: CloudSettingsAction) {
        when (action) {
            is CloudSettingsAction.NavigateUp -> output.navigateUp()

            is CloudSettingsAction.AddAccount -> openDialog()

            is CloudSettingsAction.EditAccount -> openDialog()

            is CloudSettingsAction.DeleteAccount -> viewModelScope.launch {
                accountRepository.delete(action.id)
                indexRepository.clearIndex()
                stateInternal.update { it.copy(connection = indexRepository.connection()) }
            }

            is CloudSettingsAction.SwitchAccount -> viewModelScope.launch {
                accountRepository.setActive(action.id)
                stateInternal.update { it.copy(connection = indexRepository.connection()) }
            }

            is CloudSettingsAction.DismissDialog ->
                stateInternal.update {
                    it.copy(
                        showDialog = false,
                        pickDirectoriesOnly = false,
                    )
                }

            is CloudSettingsAction.PickDirectories -> openDialog(pickDirectoriesOnly = true)

            is CloudSettingsAction.RemoveRoot -> removeRoot(action.path)

            is CloudSettingsAction.Rescan -> viewModelScope.launch {
                // Incremental: untouched directories (same mtime) keep their rows, so the
                // library is never emptied while the rescan walks the tree.
                runCatching { indexRepository.scan() }
            }

            is CloudSettingsAction.CancelScan -> viewModelScope.launch {
                runCatching { indexRepository.cancelScan() }
                stateInternal.update { it.copy(scanning = false) }
            }

            // The failed directories lost their parent's checkpoint during the failed scan, so
            // an incremental scan lists those parents again and retries exactly those folders.
            is CloudSettingsAction.RetryFailedDirs -> viewModelScope.launch {
                runCatching { indexRepository.scan() }
            }

            is CloudSettingsAction.SaveAccount -> viewModelScope.launch {
                val previousRoots = stateInternal.value.connection.roots
                val result = runCatching {
                    indexRepository.saveConnection(
                        baseUrl = action.baseUrl,
                        username = action.username,
                        password = action.password,
                        token = action.token,
                        roots = action.roots,
                    )
                }
                if (result.isFailure) {
                    val error = result.exceptionOrNull()
                    stateInternal.update {
                        it.copy(
                            showDialog = true,
                            error = (error as? SecretStoreException)?.message
                                ?: SecretStore.KEY_UNAVAILABLE_MESSAGE,
                        )
                    }
                    return@launch
                }
                stateInternal.update {
                    it.copy(
                        showDialog = false,
                        pickDirectoriesOnly = false,
                        error = null,
                        connection = indexRepository.connection(),
                    )
                }
                // A save that did not touch the directory list (and an already indexed library)
                // needs no scan here; the incremental scan would skip everything anyway.
                val rootsChanged = action.roots.isNotEmpty() && action.roots != previousRoots
                if (rootsChanged || stateInternal.value.videoCount == 0) {
                    runCatching { indexRepository.scan() }
                }
            }
        }
    }

    /**
     * Drops one directory from the library and rescans the rest.
     *
     * The remaining roots keep their order, so the primary copy stays the first one. The last
     * root is never removed here: an empty list would mean "the whole server", which is exactly
     * the duplicate-prone setting this screen exists to avoid.
     */
    private fun removeRoot(path: String) {
        viewModelScope.launch {
            val connection = stateInternal.value.connection
            val remaining = connection.roots.filterNot { root -> root == path }
            if (remaining.isEmpty() || remaining.size == connection.roots.size) return@launch
            runCatching {
                indexRepository.saveConnection(
                    baseUrl = connection.baseUrl,
                    username = connection.username,
                    password = connection.password,
                    token = connection.token,
                    roots = remaining,
                )
            }
            stateInternal.update { it.copy(connection = indexRepository.connection()) }
            runCatching { indexRepository.scan() }
        }
    }

    /**
     * Credentials for the setup dialog of the account on screen.
     *
     * The failure is handed on untouched: it carries the connection category (network,
     * credentials, certificate, expired token) the dialog turns into a hint.
     */
    suspend fun login(baseUrl: String, username: String, password: String): Result<String> =
        runCatching {
            indexRepository.login(
                baseUrl = baseUrl,
                username = username,
                password = password,
            )
        }

    suspend fun browse(baseUrl: String, token: String, path: String): Result<List<String>> =
        runCatching {
            indexRepository.browseDirectories(
                baseUrl = baseUrl,
                username = "",
                password = "",
                token = token,
                path = path,
            ).map { entry -> entry.name }
        }

    private fun openDialog(pickDirectoriesOnly: Boolean = false) {
        viewModelScope.launch {
            stateInternal.update {
                it.copy(
                    showDialog = true,
                    pickDirectoriesOnly = pickDirectoriesOnly,
                    connection = indexRepository.connection(),
                )
            }
        }
    }
}
