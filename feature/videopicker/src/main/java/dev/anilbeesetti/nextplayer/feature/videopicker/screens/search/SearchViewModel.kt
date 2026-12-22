package dev.anilbeesetti.nextplayer.feature.videopicker.screens.search

import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.CloudHistoryRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListIndexRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListVideoRow
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.data.repository.SearchHistoryRepository
import dev.anilbeesetti.nextplayer.core.domain.GetPopularFoldersUseCase
import dev.anilbeesetti.nextplayer.core.domain.SearchMediaUseCase
import dev.anilbeesetti.nextplayer.core.domain.SearchResults
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Folder
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class SearchViewModel(
    private val searchMediaUseCase: SearchMediaUseCase,
    private val openListIndexRepository: OpenListIndexRepository,
    private val cloudHistoryRepository: CloudHistoryRepository,
    private val getPopularFoldersUseCase: GetPopularFoldersUseCase,
    private val searchHistoryRepository: SearchHistoryRepository,
    private val preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<SearchUiState, SearchUiEvent>() {

    data class Output(
        val navigateUp: () -> Unit,
        val playVideo: (Uri) -> Unit,
        val openFolder: (String) -> Unit,
    )

    private val stateInternal = MutableStateFlow(value = SearchUiState())
    override val state: StateFlow<SearchUiState> = stateInternal.asStateFlow()

    private val searchQuery = MutableStateFlow(value = "")

    /** Latest preferences snapshot; search filters local hits when local videos are hidden. */
    private var latestPreferences = ApplicationPreferences()

    /** uriString -> cloud path for videos that need a fresh signed playback URL. */
    private var cloudPathsByUri: Map<String, String> = emptyMap()

    /** uriString -> cloud row, so a search hit is recorded in cloud history like any other. */
    private var cloudVideosByUri: Map<String, Video> = emptyMap()

    init {
        collectSearchHistory()
        collectPopularFolders()
        collectPreferences()
        collectSearchResults()
    }

    private fun collectSearchHistory() {
        viewModelScope.launch {
            searchHistoryRepository.searchHistory.collect { history ->
                stateInternal.update { it.copy(searchHistory = history) }
            }
        }
    }

    private fun collectPopularFolders() {
        viewModelScope.launch {
            getPopularFoldersUseCase(limit = 5).collect { folders ->
                stateInternal.update { it.copy(popularFolders = folders) }
            }
        }
    }

    private fun collectPreferences() {
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { prefs ->
                latestPreferences = prefs
                stateInternal.update { it.copy(preferences = prefs) }
            }
        }
    }

    @OptIn(
        FlowPreview::class,
        ExperimentalCoroutinesApi::class,
    )
    private fun collectSearchResults() {
        viewModelScope.launch {
            searchQuery
                .debounce(timeoutMillis = SEARCH_DEBOUNCE_MS)
                .flatMapLatest { query ->
                    val term = query.trim()
                    if (term.isBlank()) {
                        flowOf(SearchBundle())
                    } else {
                        combine(
                            flow = searchMediaUseCase(term),
                            flow2 = flow { emit(openListIndexRepository.search(term)) },
                        ) { local, cloud ->
                            SearchBundle(
                                local = local,
                                cloud = cloud,
                            )
                        }
                    }
                }
                .collect { bundle ->
                    applyResults(bundle = bundle)
                }
        }
    }

    /** One search answer: local library and OpenList rows. */
    private data class SearchBundle(
        val local: SearchResults = SearchResults(),
        val cloud: List<OpenListVideoRow> = emptyList(),
    )

    private fun applyResults(bundle: SearchBundle) {
        // Cloud-only mode hides the local library on the home page; keep search consistent.
        val showLocal = latestPreferences.showLocalVideos
        cloudPathsByUri = bundle.cloud.associate { row -> row.video.uriString to row.video.path }
        cloudVideosByUri = bundle.cloud.associate { row -> row.video.uriString to row.video }
        stateInternal.update {
            it.copy(
                searchResults = SearchResults(
                    folders = if (showLocal) bundle.local.folders else emptyList(),
                    videos =
                        bundle.cloud.map { row ->
                            row.video
                        } + bundle.local.videos.takeIf { showLocal }.orEmpty(),
                ),
                cloudThumbs = bundle.cloud.mapNotNull { row ->
                    row.thumb?.let { thumb -> row.video.path to thumb }
                }.toMap(),
                cloudPaths = cloudPathsByUri,
                isSearching = false,
            )
        }
    }

    /** Cloud hits carry a placeholder URL; swap it for a freshly signed one before playing. */
    private fun playVideo(uri: Uri) {
        val uriString = uri.toString()
        val cloudPath = cloudPathsByUri[uriString]
        if (cloudPath == null) {
            output.playVideo(uri)
            return
        }
        viewModelScope.launch {
            // Record before resolving: the history row must exist for playbackUrl to attach the
            // signed URL, which is how the player finds the row again to save/resume position.
            cloudVideosByUri[uri.toString()]?.let { video ->
                runCatching { cloudHistoryRepository.record(video = video) }
            }
            val resolved = runCatching {
                cloudHistoryRepository.playbackUrl(
                    identity = cloudHistoryRepository.identityOf(path = cloudPath),
                )
            }.getOrNull()
            output.playVideo((resolved ?: uriString).toUri())
        }
    }

    /**
     * Renames one cloud search hit (extension preserved) and swaps that card in place.
     *
     * The feed is not re-queried: the index row is already updated by [renameFile], so patching
     * the visible list keeps the scroll position and avoids a flash of empty results.
     */
    private fun renameCloud(uri: Uri, newName: String) {
        val path = cloudPathsByUri[uri.toString()] ?: return
        viewModelScope.launch {
            val updated = runCatching {
                openListIndexRepository.renameFile(
                    path = path,
                    newBaseName = newName,
                )
            }.getOrNull() ?: return@launch
            cloudPathsByUri = cloudPathsByUri - uri.toString() +
                (updated.video.uriString to updated.video.path)
            cloudVideosByUri = cloudVideosByUri - uri.toString() +
                (updated.video.uriString to updated.video)
            stateInternal.update { current ->
                val thumbs = current.cloudThumbs - path
                current.copy(
                    searchResults = current.searchResults.copy(
                        videos = current.searchResults.videos.map { video ->
                            if (video.uriString == uri.toString()) updated.video else video
                        },
                    ),
                    cloudPaths = cloudPathsByUri,
                    cloudThumbs = updated.thumb?.let { thumb ->
                        thumbs + (updated.video.path to thumb)
                    } ?: thumbs,
                )
            }
        }
    }

    /** Server-side delete for one cloud hit, then drop the card from the result list. */
    private fun deleteCloud(uri: Uri) {
        val path = cloudPathsByUri[uri.toString()] ?: return
        viewModelScope.launch {
            runCatching { openListIndexRepository.deleteCloudVideos(listOf(path)) }
            cloudPathsByUri = cloudPathsByUri - uri.toString()
            cloudVideosByUri = cloudVideosByUri - uri.toString()
            stateInternal.update { current ->
                current.copy(
                    searchResults = current.searchResults.copy(
                        videos = current.searchResults.videos
                            .filter { it.uriString != uri.toString() },
                    ),
                    cloudPaths = cloudPathsByUri,
                )
            }
        }
    }

    override fun onAction(action: SearchUiEvent) {
        when (action) {
            is SearchUiEvent.NavigateUp -> output.navigateUp()

            is SearchUiEvent.PlayVideo -> playVideo(action.uri)

            is SearchUiEvent.OpenFolder -> output.openFolder(action.path)

            is SearchUiEvent.RenameCloud -> renameCloud(
                uri = action.uri,
                newName = action.newName,
            )

            is SearchUiEvent.DeleteCloud -> deleteCloud(uri = action.uri)

            is SearchUiEvent.OnQueryChange -> onQueryChange(action.query)

            is SearchUiEvent.OnSearch -> onSearch(action.query)

            is SearchUiEvent.OnHistoryItemClick -> onHistoryItemClick(action.query)

            is SearchUiEvent.OnRemoveHistoryItem -> removeHistoryItem(action.query)

            is SearchUiEvent.OnClearHistory -> clearHistory()
        }
    }

    private fun onQueryChange(query: String) {
        stateInternal.update {
            it.copy(
                query = query,
                isSearching = query.isNotBlank(),
            )
        }
        searchQuery.value = query
    }

    private fun onSearch(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch { searchHistoryRepository.addSearchQuery(query = query) }
    }

    private fun onHistoryItemClick(query: String) {
        stateInternal.update {
            it.copy(
                query = query,
                isSearching = true,
            )
        }
        searchQuery.value = query
        onSearch(query = query)
    }

    private fun removeHistoryItem(query: String) {
        viewModelScope.launch { searchHistoryRepository.removeSearchQuery(query = query) }
    }

    private fun clearHistory() {
        viewModelScope.launch { searchHistoryRepository.clearHistory() }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 300L
    }
}

@Stable
data class SearchUiState(
    val query: String = "",
    val searchHistory: List<String> = emptyList(),
    val popularFolders: List<Folder> = emptyList(),
    val searchResults: SearchResults = SearchResults(),
    val cloudThumbs: Map<String, String> = emptyMap(),
    /** uriString -> cloud path, so the UI knows which hits can be renamed in place. */
    val cloudPaths: Map<String, String> = emptyMap(),
    val isSearching: Boolean = false,
    val preferences: ApplicationPreferences = ApplicationPreferences(),
)

sealed interface SearchUiEvent {
    data object NavigateUp : SearchUiEvent
    data class PlayVideo(val uri: Uri) : SearchUiEvent
    data class OpenFolder(val path: String) : SearchUiEvent
    data class RenameCloud(val uri: Uri, val newName: String) : SearchUiEvent
    data class DeleteCloud(val uri: Uri) : SearchUiEvent

    data class OnQueryChange(val query: String) : SearchUiEvent
    data class OnSearch(val query: String) : SearchUiEvent
    data class OnHistoryItemClick(val query: String) : SearchUiEvent
    data class OnRemoveHistoryItem(val query: String) : SearchUiEvent
    data object OnClearHistory : SearchUiEvent
}
