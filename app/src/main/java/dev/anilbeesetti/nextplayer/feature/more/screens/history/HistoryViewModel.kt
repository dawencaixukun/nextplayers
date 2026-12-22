package dev.anilbeesetti.nextplayer.feature.more.screens.history

import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.CloudHistoryItem
import dev.anilbeesetti.nextplayer.core.data.repository.CloudHistoryRepository
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class HistoryViewModel(
    private val mediaRepository: MediaRepository,
    private val cloudHistoryRepository: CloudHistoryRepository,
    private val preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<HistoryUiState, HistoryAction>() {

    data class Output(val navigateUp: () -> Unit, val playVideo: (String) -> Unit)

    private val stateInternal = MutableStateFlow(value = HistoryUiState())
    override val state: StateFlow<HistoryUiState> = stateInternal.asStateFlow()

    private var localHistory: List<Video> = emptyList()
    private var cloudHistory: List<CloudHistoryItem> = emptyList()

    init {
        viewModelScope.launch {
            combine(
                mediaRepository.observePlaybackHistory(),
                cloudHistoryRepository.history,
            ) { local, cloud -> local to cloud }
                .catch { error ->
                    stateInternal.update { it.copy(history = DataState.Error(value = error)) }
                }
                .collect { (local, cloud) ->
                    localHistory = local
                    cloudHistory = cloud
                    stateInternal.update { current ->
                        current.copy(
                            history = DataState.Success(
                                value = mergeHistory(
                                    local,
                                    cloud,
                                    current.preferences,
                                ),
                            ),
                            cloudThumbs = cloud.mapNotNull { item ->
                                item.thumb?.let { thumb -> item.video.path to thumb }
                            }.toMap(),
                        )
                    }
                }
        }
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { preferences ->
                stateInternal.update { current ->
                    val recomputed = if (current.history is DataState.Success) {
                        DataState.Success(
                            value = mergeHistory(
                                localHistory,
                                cloudHistory,
                                preferences,
                            ),
                        )
                    } else {
                        current.history
                    }
                    current.copy(
                        preferences = preferences,
                        history = recomputed,
                    )
                }
            }
        }
    }

    override fun onAction(action: HistoryAction) {
        when (action) {
            is HistoryAction.NavigateUp -> output.navigateUp()

            is HistoryAction.PlayVideo -> playVideo(uri = action.uri)

            is HistoryAction.ClearHistory -> clearHistory()

            is HistoryAction.SetHistoryEnabled -> viewModelScope.launch {
                preferencesRepository.updateApplicationPreferences {
                    it.copy(isHistoryPaused = !action.enabled)
                }
                if (!action.enabled) clearHistory()
            }
        }
    }

    /**
     * Cloud rows carry a stable "openlist://<path>" identity, so the signed URL is resolved only
     * when the user actually taps a history entry.
     */
    private fun playVideo(uri: String) {
        if (CloudHistoryRepository.pathOfIdentity(uri) == null) {
            output.playVideo(uri)
            return
        }
        viewModelScope.launch {
            val url = runCatching { cloudHistoryRepository.playbackUrl(identity = uri) }
                .getOrNull()
            if (!url.isNullOrBlank()) output.playVideo(url)
        }
    }

    private fun clearHistory() {
        viewModelScope.launch {
            mediaRepository.clearPlaybackHistory()
            cloudHistoryRepository.clear()
        }
    }

    /**
     * Streamed cloud URLs are short-lived and end in "download.aspx", so they are dropped from the
     * local list; the cloud rows above replace them with the real file name.
     */
    private fun mergeHistory(
        local: List<Video>,
        cloud: List<CloudHistoryItem>,
        preferences: ApplicationPreferences,
    ): List<Video> {
        val localVideos = local.filterNot { video ->
            video.uriString.startsWith(
                prefix = "http",
                ignoreCase = true,
            )
        }
        val cloudVideos = if (preferences.includeNetworkWatchHistory) {
            cloud.map { item -> item.video }
        } else {
            emptyList()
        }
        return (localVideos + cloudVideos).sortedByDescending { video ->
            video.lastPlayedAt?.time ?: 0L
        }
    }
}

data class HistoryUiState(
    val history: DataState<List<Video>> = DataState.Loading,
    val preferences: ApplicationPreferences = ApplicationPreferences(),
    /** Cloud thumbnails keyed by cloud path; the player's URL is not usable as an image source. */
    val cloudThumbs: Map<String, String> = emptyMap(),
)

sealed interface HistoryAction {
    data object NavigateUp : HistoryAction
    data class PlayVideo(val uri: String) : HistoryAction

    data object ClearHistory : HistoryAction
    data class SetHistoryEnabled(val enabled: Boolean) : HistoryAction
}
