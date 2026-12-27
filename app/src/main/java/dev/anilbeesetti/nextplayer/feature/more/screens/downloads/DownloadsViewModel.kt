package dev.anilbeesetti.nextplayer.feature.more.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.download.DownloadRepository
import dev.anilbeesetti.nextplayer.core.data.download.OfflineUsage
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListAccountRepository
import dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

/** What the downloads screen shows: task rows plus the real disk usage of the offline folder. */
data class DownloadsUiState(
    val tasks: List<DownloadTaskEntity> = emptyList(),
    val usage: OfflineUsage = OfflineUsage.EMPTY,
    val accountNames: Map<Long, String> = emptyMap(),
)

@KoinViewModel
class DownloadsViewModel(
    private val downloadRepository: DownloadRepository,
    accountRepository: OpenListAccountRepository,
) : ViewModel() {

    private val tasks: Flow<List<DownloadTaskEntity>> = downloadRepository.observeTasks()

    /** Bumped after a cleanup so the usage is re-measured even when no task row changed. */
    private val refresh = MutableStateFlow(value = 0)

    /**
     * Rescans the offline folder only when rows appear, disappear or change state, not on every
     * progress tick the worker writes back.
     */
    private val usage: Flow<OfflineUsage> = combine(
        tasks.map { list -> list.map { task -> task.taskId to task.status } }
            .distinctUntilChanged(),
        refresh,
    ) { _, _ -> downloadRepository.offlineUsage() }

    val state: StateFlow<DownloadsUiState> = combine(
        tasks,
        accountRepository.accounts,
        usage,
    ) { list, accounts, offlineUsage ->
        DownloadsUiState(
            tasks = list,
            usage = offlineUsage,
            accountNames = accounts.associate { account -> account.id to account.name },
        )
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = DownloadsUiState(),
        )

    fun pause(taskId: String) {
        viewModelScope.launch { downloadRepository.pause(taskId) }
    }

    fun resume(taskId: String) {
        viewModelScope.launch { downloadRepository.resume(taskId) }
    }

    fun cancel(taskId: String) {
        viewModelScope.launch {
            downloadRepository.cancel(taskId)
            refresh.value++
        }
    }

    /**
     * One-click cleanup: everything when both arguments are null, one account when only
     * [accountId] is set, one remote directory of that account when [directory] is set too.
     */
    fun clearOffline(accountId: Long? = null, directory: String? = null) {
        viewModelScope.launch {
            downloadRepository.clearOffline(
                accountId = accountId,
                directory = directory,
            )
            refresh.value++
        }
    }
}
