package dev.anilbeesetti.nextplayer.feature.more.screens.more

import androidx.lifecycle.viewModelScope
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
class MoreViewModel(
    mediaRepository: MediaRepository,
    private val cloudHistoryRepository: CloudHistoryRepository,
    preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<MoreUiState, MoreAction>() {

    private val stateInternal = MutableStateFlow(value = MoreUiState())
    override val state: StateFlow<MoreUiState> = stateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            // Cloud plays are stored per cloud path (a signed URL is useless afterwards), so the
            // preview has to read both tables or it shows only the local library.
            combine(
                mediaRepository.observePlaybackHistory(),
                cloudHistoryRepository.history,
            ) { local, cloud ->
                val cloudVideos = cloud.map { item -> item.video }
                cloudVideos + local
            }
                .catch { error ->
                    stateInternal.update { it.copy(history = DataState.Error(value = error)) }
                }
                .collect { history ->
                    val merged = history
                        .sortedByDescending { video -> video.lastPlayedAt?.time ?: 0L }
                        .distinctBy { video -> video.path }
                    stateInternal.update { it.copy(history = DataState.Success(value = merged)) }
                }
        }
        viewModelScope.launch {
            cloudHistoryRepository.history.collect { cloud ->
                stateInternal.update { current ->
                    current.copy(
                        cloudThumbs = cloud.mapNotNull { item ->
                            item.thumb?.let { thumb -> item.video.path to thumb }
                        }.toMap(),
                    )
                }
            }
        }
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { preferences ->
                stateInternal.update { it.copy(preferences = preferences) }
            }
        }
    }

    override fun onAction(action: MoreAction) {
        when (action) {
            is MoreAction.OpenHistory -> output.openHistory()
            is MoreAction.PlayVideo -> playVideo(uri = action.uri)
            is MoreAction.OpenSettings -> output.openSettings()
            is MoreAction.OpenPlaylists -> output.openPlaylists()
            is MoreAction.OpenDownloads -> output.openDownloads()
        }
    }

    /** Cloud rows carry an openlist:// identity; the player needs a fresh signed URL. */
    private fun playVideo(uri: String) {
        if (!uri.startsWith(CloudHistoryRepository.SCHEME + "://")) {
            output.playVideo(uri)
            return
        }
        viewModelScope.launch {
            val url = runCatching { cloudHistoryRepository.playbackUrl(identity = uri) }
                .getOrNull()
            if (!url.isNullOrBlank()) output.playVideo(url)
        }
    }

    data class Output(
        val openHistory: () -> Unit,
        val playVideo: (String) -> Unit,
        val openSettings: () -> Unit,
        /** Playlists lost their own tab, so they are listed from here. */
        val openPlaylists: () -> Unit,
        val openDownloads: () -> Unit,
    )
}

data class MoreUiState(
    val history: DataState<List<Video>> = DataState.Loading,
    /** cloud path -> thumbnail, so the cloud rows of the preview keep their poster. */
    val cloudThumbs: Map<String, String> = emptyMap(),
    val preferences: ApplicationPreferences = ApplicationPreferences(),
)

sealed interface MoreAction {
    data object OpenHistory : MoreAction
    data class PlayVideo(val uri: String) : MoreAction
    data object OpenSettings : MoreAction
    data object OpenPlaylists : MoreAction
    data object OpenDownloads : MoreAction
}
