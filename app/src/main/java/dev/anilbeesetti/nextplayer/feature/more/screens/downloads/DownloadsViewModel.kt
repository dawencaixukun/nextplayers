package dev.anilbeesetti.nextplayer.feature.more.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.download.DownloadRepository
import dev.anilbeesetti.nextplayer.core.database.entities.DownloadTaskEntity
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class DownloadsViewModel(private val downloadRepository: DownloadRepository) : ViewModel() {

    val tasks: Flow<List<DownloadTaskEntity>> = downloadRepository.observeTasks()

    /** Bytes of finished downloads present on disk, refreshed with the task list. */
    val cachedBytes: Flow<Long> = tasks.map { list ->
        list
            .filter {
                it.status ==
                    dev.anilbeesetti.nextplayer.core.database.entities.DOWNLOAD_STATUS_DONE
            }
            .sumOf { task -> File(task.localPath).takeIf(File::isFile)?.length() ?: 0L }
    }

    fun pause(taskId: String) {
        viewModelScope.launch { downloadRepository.pause(taskId) }
    }

    fun resume(taskId: String) {
        viewModelScope.launch { downloadRepository.resume(taskId) }
    }

    fun cancel(taskId: String) {
        viewModelScope.launch { downloadRepository.cancel(taskId) }
    }

    fun clearDoneCache() {
        viewModelScope.launch { downloadRepository.clearDoneCache() }
    }
}
