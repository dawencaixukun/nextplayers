package dev.anilbeesetti.nextplayer.feature.videopicker.screens.mediapicker

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Stable
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.common.extensions.prettyName
import dev.anilbeesetti.nextplayer.core.common.service.system.SystemService
import dev.anilbeesetti.nextplayer.core.common.storagePermission
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStore
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStoreException
import dev.anilbeesetti.nextplayer.core.data.repository.CloudHistoryRepository
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListAccount
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListAccountRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListConnection
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListIndexRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.domain.GetRecentlyPlayedVideoUseCase
import dev.anilbeesetti.nextplayer.core.domain.GetSortedMediaUseCase
import dev.anilbeesetti.nextplayer.core.domain.GetSortedVideosUseCase
import dev.anilbeesetti.nextplayer.core.domain.MediaHolder
import dev.anilbeesetti.nextplayer.core.media.services.MediaOperationsService
import dev.anilbeesetti.nextplayer.core.media.services.TransferEvent
import dev.anilbeesetti.nextplayer.core.media.services.TransferMode
import dev.anilbeesetti.nextplayer.core.media.services.TransferProgress
import dev.anilbeesetti.nextplayer.core.media.services.TransferResult
import dev.anilbeesetti.nextplayer.core.media.sync.MediaSynchronizer
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Folder
import dev.anilbeesetti.nextplayer.core.model.MediaViewMode
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.model.Sort
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.model.findClosestFolder
import dev.anilbeesetti.nextplayer.core.plugin.PluginFeed
import dev.anilbeesetti.nextplayer.core.plugin.PluginItem
import dev.anilbeesetti.nextplayer.core.plugin.PluginPage
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import dev.anilbeesetti.nextplayer.feature.videopicker.state.ContinueRow
import dev.anilbeesetti.nextplayer.feature.videopicker.state.FeedRow
import dev.anilbeesetti.nextplayer.feature.videopicker.state.OpenListFeed
import dev.anilbeesetti.nextplayer.feature.videopicker.state.SelectionItem
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class MediaPickerViewModel(
    private val getSortedMediaUseCase: GetSortedMediaUseCase,
    private val thumbnailPrefetcher:
    dev.anilbeesetti.nextplayer.feature.videopicker.ThumbnailPrefetcher,
    private val getRecentlyPlayedVideoUseCase: GetRecentlyPlayedVideoUseCase,
    private val getSortedVideosUseCase: GetSortedVideosUseCase,
    private val mediaOperationsService: MediaOperationsService,
    private val mediaRepository: MediaRepository,
    private val openListIndexRepository: OpenListIndexRepository,
    private val openListAccountRepository: OpenListAccountRepository,
    private val cloudHistoryRepository: CloudHistoryRepository,
    private val downloadRepository:
    dev.anilbeesetti.nextplayer.core.data.download.DownloadRepository,
    private val playlistRepository: PlaylistRepository,
    private val preferencesRepository: PreferencesRepository,
    private val mediaSynchronizer: MediaSynchronizer,
    private val systemService: SystemService,
    private val context: Context,
    @InjectedParam private val input: Input,
    @InjectedParam internal var output: Output,
) : MviViewModel<MediaPickerUiState, MediaPickerAction>() {

    data class Input(val folderId: String?)

    data class Output(
        val navigateUp: () -> Unit,
        val playVideo: (Uri) -> Unit,
        val playVideos: (List<Uri>) -> Unit,
        val openFolder: (String) -> Unit,
        val openSettings: () -> Unit,
        val openSearch: () -> Unit,
        val playStream: (Uri, Map<String, String>, String?, String?) -> Unit = { uri, _, _, _ ->
            playVideo(uri)
        },
    )

    val folderPath = input.folderId

    private val stateInternal = MutableStateFlow(
        value = MediaPickerUiState(
            folderName = folderPath?.let { File(folderPath).prettyName },
            preferences = preferencesRepository.applicationPreferences.value,
        ),
    )
    override val state: StateFlow<MediaPickerUiState> = stateInternal.asStateFlow()

    private var mediaCollectJob: Job? = null
    private var transferJob: Job? = null

    /** The running cloud scan, kept so the user can cancel a multi-minute walk. */
    private var cloudScanJob: Job? = null
    private val cloudFeed = OpenListFeed(openListIndexRepository)

    /** Active plugin feed, set when the home source is switched to an installed plugin. */
    private var pluginFeed: PluginFeed? = null
    private var pluginPage = 1

    private companion object {
        const val SCAN_INTERVAL_MS = 6 * 60 * 60 * 1000L
    }

    init {
        if (ContextCompat.checkSelfPermission(
                context,
                storagePermission,
            ) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startMediaCollection()
        }
        collectPreferences()
        collectPlaylists()
        refreshPluginSources()
        if (folderPath == null) {
            if (stateInternal.value.preferences.pluginSourceId != null) {
                startPluginFeed()
            } else {
                startCloud()
            }
        }
    }

    override fun onAction(action: MediaPickerAction) {
        when (action) {
            is MediaPickerAction.OnNavigateUpClick -> output.navigateUp()

            is MediaPickerAction.OnPlayVideo -> output.playVideo(action.uri)

            is MediaPickerAction.OnFolderClick -> output.openFolder(action.folderPath)

            is MediaPickerAction.OnSettingsClick -> output.openSettings()

            is MediaPickerAction.OnCloudLoadMore ->
                if (pluginFeed != null) pluginLoadMore() else loadMoreCloud()

            is MediaPickerAction.OnCloudFolderClick ->
                if (pluginFeed !=
                    null
                ) {
                    pluginOpen(action.path)
                } else {
                    openCloudFolder(path = action.path)
                }

            is MediaPickerAction.OnCloudNavigateUp -> if (pluginFeed !=
                null
            ) {
                pluginHome()
            } else {
                navigateCloudUp()
            }

            is MediaPickerAction.OnCloudRefresh ->
                if (pluginFeed != null) pluginHome() else refreshCloud()

            is MediaPickerAction.DownloadSelected -> downloadSelected(action.selectionItems)

            is MediaPickerAction.OnCloudCancelScan -> cancelCloudScan()

            is MediaPickerAction.OnCloudSwitchAccount -> switchCloudAccount(action.accountId)

            is MediaPickerAction.OnCloudVideoClick -> playCloudVideo(action.video)

            is MediaPickerAction.OnCloudConnectionSave -> saveCloudConnection(action)

            is MediaPickerAction.OnCloudRename -> renameCloudFile(
                path = action.path,
                newName = action.newName,
            )

            is MediaPickerAction.OnSearchClick -> output.openSearch()

            is MediaPickerAction.Refresh -> refresh()

            is MediaPickerAction.RenameVideo -> renameVideo(
                action.uri,
                action.to,
            )

            is MediaPickerAction.UpdateMenu -> updateMenu(action.preferences)

            is MediaPickerAction.OnPermissionAccepted -> startMediaCollection()

            is MediaPickerAction.PlaySelectedItems -> playSelectedItems(action.selectionItems)

            is MediaPickerAction.DeleteSelectedItems -> deleteSelectedItems(
                action.selectionItems,
                action.permanently,
            )

            is MediaPickerAction.DeleteCloudVideos -> deleteCloudVideos(paths = action.paths)

            is MediaPickerAction.ShareSelectedItems -> shareSelectedItems(action.selectionItems)

            is MediaPickerAction.ShowMediaInfo -> showMediaInfo(action.video)

            is MediaPickerAction.DismissMediaInfo -> stateInternal.update {
                it.copy(mediaInfo = null)
            }

            is MediaPickerAction.CopySelectedItems -> transferSelectedItems(
                action.selectionItems,
                TransferMode.COPY,
            )

            is MediaPickerAction.MoveSelectedItems -> transferSelectedItems(
                action.selectionItems,
                TransferMode.MOVE,
            )

            is MediaPickerAction.CancelTransfer -> cancelTransfer()

            is MediaPickerAction.ShowAddToPlaylist -> showAddToPlaylist(action.selectionItems)

            is MediaPickerAction.AddSelectionToPlaylist -> addSelectionToPlaylist(action.playlistId)

            is MediaPickerAction.CreatePlaylistWithSelection -> createPlaylistWithSelection(
                action.name,
            )

            is MediaPickerAction.DismissAddToPlaylist -> dismissAddToPlaylist()
        }
    }

    private fun startMediaCollection() {
        mediaSynchronizer.startSync()
        collectMedia()
    }

    private fun collectMedia() {
        mediaCollectJob?.cancel()
        stateInternal.update { currentState ->
            currentState.copy(mediaDataState = DataState.Loading)
        }
        mediaCollectJob = viewModelScope.launch {
            launch {
                getSortedMediaUseCase(folderPath).collect { media ->
                    stateInternal.update {
                        it.copy(mediaDataState = DataState.Success(value = media))
                    }
                    media?.videos?.let { videos ->
                        thumbnailPrefetcher.prefetch(videos.map { it.uriString })
                    }
                }
            }
            launch {
                getRecentlyPlayedVideoUseCase(folderPath).collect { recentlyPlayed ->
                    stateInternal.update { it.copy(recentlyPlayedVideo = recentlyPlayed) }
                }
            }
        }
    }

    private fun startCloud() {
        observeCloud()
        observeAccounts()
        observeContinueWatching()
        viewModelScope.launch {
            // The single server the previous build kept in SharedPreferences becomes the first
            // row of the account table, so the switcher starts populated.
            runCatching { openListAccountRepository.importLegacy() }
            if (openListIndexRepository.connection().baseUrl.isBlank()) {
                // Unbound means empty: rows left over from a previous account would otherwise
                // keep showing another library on a fresh install.
                runCatching { openListIndexRepository.clearIndex() }
                cloudFeed.reset()
                stateInternal.update {
                    it.copy(
                        cloudRows = emptyList(),
                        cloudFolders = emptyList(),
                        cloudVideoCount = 0,
                        cloudScanning = false,
                        cloudEnd = true,
                        cloudError = null,
                    )
                }
                return@launch
            }
            // Older builds stored duplicates without a cross-source match, so repair the index
            // before the first snapshot is taken.
            runCatching { openListIndexRepository.ensureDeduplicated() }
            loadCloudPage()
            runCatching { openListIndexRepository.recoverInterruptedScans() }
            val lastScan = runCatching { openListIndexRepository.lastScanAt() }.getOrDefault(0L)
            val fresh = lastScan > 0L &&
                System.currentTimeMillis() - lastScan < SCAN_INTERVAL_MS
            if (!fresh) {
                runCatching { openListIndexRepository.scan(forceFullScan = false) }
                    .onFailure { error ->
                        stateInternal.update {
                            it.copy(
                                cloudError = error.message
                                    ?: context.getString(R.string.openlist_scan_failed),
                            )
                        }
                    }
            }
            reloadCloudFromTop()
        }
    }

    /**
     * Rebuilds the feed from the first page without ever publishing an empty list: the new rows
     * are fetched first and swapped in one state update, so the grid never collapses or jumps.
     */
    private suspend fun reloadCloudFromTop() {
        val scope = stateInternal.value.cloudFolderPath
        cloudFeed.reset()
        val page = runCatching {
            cloudFeed.next(
                sort = currentSort(),
                scope = scope,
            )
        }
            .getOrElse { error ->
                stateInternal.update {
                    it.copy(
                        cloudLoading = false,
                        cloudError = error.message
                            ?: context.getString(R.string.cloud_page_load_failed),
                    )
                }
                return
            }
        // Folder rows only make sense in the folder browsing modes; VIDEOS stays a flat wall.
        val folders = if (stateInternal.value.preferences.mediaViewMode == MediaViewMode.VIDEOS) {
            emptyList()
        } else {
            runCatching { openListIndexRepository.childFolders(under = scope) }
                .getOrDefault(emptyList())
        }
        stateInternal.update {
            it.copy(
                cloudRows = page.first,
                cloudFolders = folders,
                cloudEnd = page.second,
                cloudLoading = false,
                cloudError = null,
                cloudScrollKey = it.cloudScrollKey + 1,
            )
        }
    }

    /** Drills into one cloud directory; the feed is rescoped and rebuilt from the top. */
    private fun openCloudFolder(path: String) {
        stateInternal.update { it.copy(cloudFolderPath = path.trimEnd('/')) }
        viewModelScope.launch { reloadCloudFromTop() }
    }

    /** Leaves the current cloud directory, stopping at the configured roots. */
    private fun navigateCloudUp() {
        val current = stateInternal.value.cloudFolderPath ?: return
        val parent = current.substringBeforeLast(
            '/',
            missingDelimiterValue = "",
        )
        stateInternal.update { it.copy(cloudFolderPath = parent.ifBlank { null }) }
        viewModelScope.launch {
            val roots = openListIndexRepository.roots().map { root -> root.trimEnd('/') }
            // A root is shown as the unscoped listing, so both "the current folder is a root" and
            // "its parent is a root" must land on that listing, not on the root folder itself.
            val atRoot = roots.any { root -> root == current || root == parent }
            if (parent.isBlank() || atRoot) {
                stateInternal.update { it.copy(cloudFolderPath = null) }
            }
            reloadCloudFromTop()
        }
    }

    private fun currentSort(): Sort {
        val preferences = stateInternal.value.preferences
        return Sort(
            preferences.sortBy,
            preferences.sortOrder,
        )
    }

    /**
     * Keeps the "continue watching" strip current.
     *
     * The player writes the resume position, so the strip has to follow the history table rather
     * than a one-off read at start-up.
     */
    private fun observeContinueWatching() {
        viewModelScope.launch {
            cloudHistoryRepository.continueWatching.collect { items ->
                stateInternal.update { current ->
                    current.copy(
                        continueRows = items.map { item ->
                            ContinueRow(
                                video = item.video,
                                thumb = item.thumb,
                            )
                        },
                    )
                }
            }
        }
    }

    private fun observeAccounts() {
        viewModelScope.launch {
            openListAccountRepository.accounts.collect { accounts ->
                stateInternal.update { it.copy(cloudAccounts = accounts) }
            }
        }
        viewModelScope.launch {
            openListAccountRepository.activeId.collect { id ->
                stateInternal.update { it.copy(activeCloudAccountId = id) }
            }
        }
    }

    /**
     * Points the home feed at another saved server.
     *
     * Nothing is deleted: each server keeps its own index, so switching back is instant and the
     * other gateway's rows are never mixed into the visible list.
     */
    private fun switchCloudAccount(accountId: Long) {
        if (accountId == stateInternal.value.activeCloudAccountId) return
        viewModelScope.launch {
            openListAccountRepository.setActive(accountId)
            cloudFeed.reset()
            stateInternal.update {
                it.copy(
                    cloudRows = emptyList(),
                    cloudFolders = emptyList(),
                    cloudFolderPath = null,
                    cloudVideoCount = 0,
                    cloudEnd = false,
                    cloudError = null,
                    cloudScanning = false,
                    cloudScrollKey = it.cloudScrollKey + 1,
                )
            }
            stateInternal.update {
                it.copy(cloudConnection = openListIndexRepository.connection())
            }
            reloadCloudFromTop()
        }
    }

    private fun observeCloud() {
        viewModelScope.launch {
            openListIndexRepository.observeVideoCount().collect { count ->
                stateInternal.update { it.copy(cloudVideoCount = count) }
                val current = stateInternal.value
                val rendered = current.cloudRows.count { row -> row is FeedRow.Entry }
                if (count > rendered && current.cloudEnd && !current.cloudLoading) {
                    // Keep what is on screen; only the snapshot is dropped, so new rows append.
                    cloudFeed.invalidate()
                    stateInternal.update { it.copy(cloudEnd = false) }
                    loadCloudPage()
                }
            }
        }
        viewModelScope.launch {
            openListIndexRepository.observeScanState().collect { scan ->
                if (scan.error != null) {
                    android.util.Log.w(
                        "NpCloud",
                        "scan error: " + scan.error,
                    )
                }
                stateInternal.update { current ->
                    current.copy(
                        cloudScanning = scan.isScanning,
                        cloudScannedDirs = scan.scannedDirs,
                        cloudError = scan.error ?: current.cloudError,
                    )
                }
            }
        }
    }

    private suspend fun loadCloudPage() {
        val current = stateInternal.value
        if (current.cloudEnd || current.cloudLoading) return
        stateInternal.update { it.copy(cloudLoading = true) }
        val page = runCatching {
            cloudFeed.next(
                sort = currentSort(),
                scope = current.cloudFolderPath,
            )
        }.getOrElse { error ->
            stateInternal.update {
                it.copy(
                    cloudLoading = false,
                    cloudError = error.message
                        ?: context.getString(R.string.cloud_page_load_failed),
                )
            }
            return
        }
        stateInternal.update {
            it.copy(
                cloudRows = it.cloudRows + page.first,
                cloudLoading = false,
                cloudEnd = page.second,
            )
        }
    }

    private fun loadMoreCloud() {
        if (stateInternal.value.cloudLoading) return
        viewModelScope.launch { loadCloudPage() }
    }

    /** Verifies the credentials the setup dialog collected and returns the session token. */
    suspend fun loginCloud(baseUrl: String, username: String, password: String): Result<String> =
        runCatching {
            openListIndexRepository.login(
                baseUrl = baseUrl,
                username = username,
                password = password,
            )
        }.mapCatching { token ->
            require(token.isNotBlank()) { context.getString(R.string.openlist_error_credentials) }
            token
        }

    /** Sub-directories of [path] on the server being set up, read live before anything is indexed. */
    suspend fun browseCloudDirectories(
        baseUrl: String,
        token: String,
        path: String,
    ): Result<List<String>> = runCatching {
        openListIndexRepository.browseDirectories(
            baseUrl = baseUrl,
            username = "",
            password = "",
            token = token,
            path = path,
        ).map { entry -> entry.name }
    }

    private fun cancelCloudScan() {
        cloudScanJob?.cancel()
        cloudScanJob = null
        viewModelScope.launch {
            runCatching { openListIndexRepository.cancelScan() }
            stateInternal.update { it.copy(cloudScanning = false) }
        }
    }

    /** Queues every selected cloud video for offline download; local rows are ignored. */
    private fun downloadSelected(selectionItems: Set<SelectionItem>) {
        val accountId = stateInternal.value.activeCloudAccountId
        if (accountId <= 0L) return
        val cloudUriToVideo = stateInternal.value.cloudRows
            .filterIsInstance<FeedRow.Entry>()
            .associateBy { row -> row.video.uriString }
        viewModelScope.launch {
            var queued = 0
            selectionItems.forEach { item ->
                val videoItem = item as? SelectionItem.Video ?: return@forEach
                val row = cloudUriToVideo[videoItem.uriString] ?: return@forEach
                runCatching {
                    downloadRepository.enqueue(
                        accountId = accountId,
                        remotePath = row.video.path,
                        remoteUri = row.video.uriString,
                        displayName = row.video.displayName,
                    )
                }.onSuccess { queued++ }
            }
            Toast.makeText(
                context,
                context.getString(
                    R.string.cloud_download_queued,
                    queued,
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun refreshCloud() {
        cloudScanJob?.cancel()
        cloudScanJob = viewModelScope.launch {
            runCatching { openListIndexRepository.scan(forceFullScan = true) }
                .onFailure { error ->
                    stateInternal.update {
                        it.copy(
                            cloudError = error.message
                                ?: context.getString(R.string.openlist_scan_failed),
                        )
                    }
                    return@launch
                }
            reloadCloudFromTop()
        }
    }

    /**
     * Renames a cloud file (extension preserved) and swaps that one card in place.
     *
     * The feed is deliberately not reset: clearing the rows made every other card disappear for
     * a frame and left the grid scrolled to the bottom. Only the renamed row changes.
     */
    private fun renameCloudFile(path: String, newName: String) {
        viewModelScope.launch {
            val updated = runCatching {
                openListIndexRepository.renameFile(
                    path = path,
                    newBaseName = newName,
                )
            }.getOrNull()
            if (updated == null) {
                stateInternal.update {
                    it.copy(cloudError = context.getString(R.string.cloud_rename_failed))
                }
                return@launch
            }
            cloudFeed.renamed(
                oldPath = path,
                row = updated,
            )
            stateInternal.update { current ->
                current.copy(
                    cloudRows = current.cloudRows.map { row ->
                        if (row is FeedRow.Entry && row.video.path == path) {
                            FeedRow.Entry(
                                video = updated.video,
                                thumb = updated.thumb,
                                rotation = updated.rotation,
                                groupSeq = updated.groupSeq,
                            )
                        } else {
                            row
                        }
                    },
                    cloudError = null,
                )
            }
        }
    }

    private fun saveCloudConnection(action: MediaPickerAction.OnCloudConnectionSave) {
        viewModelScope.launch {
            // A different server means a different library: the old rows would otherwise survive
            // the rebind and look like data baked into the app.
            val result = runCatching {
                openListIndexRepository.saveConnection(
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
                        cloudError = (error as? SecretStoreException)?.message
                            ?: SecretStore.KEY_UNAVAILABLE_MESSAGE,
                    )
                }
                return@launch
            }
            val rebinding = result.getOrThrow()
            stateInternal.update { it.copy(cloudConnection = openListIndexRepository.connection()) }
            if (rebinding) {
                cloudFeed.reset()
                stateInternal.update {
                    it.copy(
                        cloudRows = emptyList(),
                        cloudFolders = emptyList(),
                        cloudVideoCount = 0,
                        cloudEnd = false,
                        cloudError = null,
                    )
                }
                viewModelScope.launch { runCatching { openListIndexRepository.clearIndex() } }
            }
            refreshCloud()
        }
    }

    /** Re-scans the installed plugin directories; called when the home screen re-enters. */
    fun refreshSourcesNow() {
        refreshPluginSources()
    }

    /** Installed plugins for the home source switcher. */
    private fun refreshPluginSources() {
        val root = File(
            context.filesDir,
            "plugins",
        )
        val sources = root.listFiles()?.filter { it.isDirectory }?.mapNotNull { dir ->
            val manifest = runCatching {
                org.json.JSONObject(
                    File(
                        dir,
                        "manifest.json",
                    ).readText(),
                )
            }.getOrNull() ?: return@mapNotNull null
            val id = manifest.optString("id").ifBlank { null } ?: return@mapNotNull null
            PluginSource(
                id = id,
                name = manifest.optString(
                    "name",
                    dir.name,
                ),
            )
        } ?: emptyList()
        stateInternal.update { it.copy(pluginSources = sources) }
    }

    /** Switches the home feed to the installed plugin [sourceId], or back to OpenList when null. */
    private fun startPluginFeed(
        sourceId: String? = stateInternal.value.preferences.pluginSourceId,
    ) {
        if (sourceId == null) return
        viewModelScope.launch {
            val feed = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(
                        File(
                            context.filesDir,
                            "plugins",
                        ),
                        sourceId,
                    )
                    if (!dir.isDirectory) null else PluginFeed(dir)
                }
            }
            if (feed.getOrNull() == null) {
                val root = File(
                    context.filesDir,
                    "plugins",
                )
                val detail =
                    feed.exceptionOrNull()?.let { it::class.simpleName + ": " + it.message }
                        ?: context.getString(R.string.cloud_plugin_load_unknown)
                stateInternal.update {
                    it.copy(
                        cloudError = context.getString(
                            R.string.cloud_plugin_load_failed,
                            sourceId,
                            detail,
                        ),
                    )
                }
                return@launch
            }
            pluginFeed = feed.getOrNull()
            pluginHome()
        }
    }

    /** Rebuilds the plugin feed from the home/root listing. */
    private fun pluginHome() {
        val feed = pluginFeed ?: return
        pluginPage = 1
        stateInternal.update {
            it.copy(
                cloudFolderPath = null,
                cloudLoading = true,
                cloudError = null,
            )
        }
        viewModelScope.launch {
            val page = withContext(Dispatchers.IO) {
                runCatching { feed.home() }
            }.getOrElse { error ->
                stateInternal.update {
                    it.copy(
                        cloudLoading = false,
                        cloudError = error.message
                            ?: context.getString(R.string.cloud_plugin_load_failed_plain),
                    )
                }
                return@launch
            }
            val (folders, rows) = splitPluginItems(
                page.items,
                feed.meta.id,
            )
            stateInternal.update {
                it.copy(
                    cloudFolders = folders,
                    cloudRows = rows,
                    cloudEnd = true,
                    cloudLoading = false,
                    cloudScrollKey = it.cloudScrollKey + 1,
                )
            }
        }
    }

    /** Lists one plugin category path, resetting the page counter. */
    private fun pluginOpen(path: String) {
        pluginFeed ?: return
        pluginPage = 1
        stateInternal.update {
            it.copy(
                cloudFolderPath = path,
                cloudLoading = true,
                cloudError = null,
            )
        }
        viewModelScope.launch { pluginFetchPage() }
    }

    private fun pluginLoadMore() {
        if (stateInternal.value.cloudLoading || stateInternal.value.cloudEnd) return
        stateInternal.update { it.copy(cloudLoading = true) }
        pluginPage++
        viewModelScope.launch { pluginFetchPage(append = true) }
    }

    private suspend fun pluginFetchPage(append: Boolean = false) {
        val feed = pluginFeed ?: return
        val path = stateInternal.value.cloudFolderPath
        val page = withContext(Dispatchers.IO) {
            runCatching {
                if (path.isNullOrBlank()) {
                    PluginPage(
                        feed.home().items,
                        hasMore = false,
                    )
                } else {
                    feed.browse(
                        path,
                        pluginPage,
                    )
                }
            }
        }.getOrElse { error ->
            stateInternal.update {
                it.copy(
                    cloudLoading = false,
                    cloudError =
                        error.message ?: context.getString(R.string.cloud_load_failed),
                )
            }
            return
        }
        stateInternal.update { current ->
            val (folders, rows) = splitPluginItems(
                page.items,
                feed.meta.id,
            )
            current.copy(
                cloudFolders = if (append) current.cloudFolders + folders else folders,
                cloudRows = if (append) current.cloudRows + rows else rows,
                cloudEnd = !page.hasMore,
                cloudLoading = false,
            )
        }
    }

    /** Splits plugin items into folder cards and video card rows. */
    private fun splitPluginItems(
        items: List<PluginItem>,
        pluginId: String,
    ): Pair<List<Folder>, List<FeedRow.Entry>> {
        val folders = items.filter { it.isDir }.map {
            Folder(
                path = it.path,
                name = it.title,
                dateModified = 0L,
            )
        }
        val rows = items.filter { !it.isDir }.map { item -> item.toRow(pluginId) }
        return folders to rows
    }

    /** Maps a plugin entry onto the shared cloud card model. */
    private fun PluginItem.toRow(pluginId: String): FeedRow.Entry = FeedRow.Entry(
        video = Video(
            id = (pluginId + path).hashCode().toLong(),
            path = "plugin://$pluginId$path",
            uriString = "plugin://$pluginId$path",
            duration = 0L,
            nameWithExtension = title,
            width = 0,
            height = 0,
            size = 0L,
        ),
        thumb = thumb,
        rotation = 0,
        groupSeq = 0,
    )

    private fun playCloudVideo(video: Video) {
        val feed = pluginFeed
        if (feed != null) {
            viewModelScope.launch {
                val source = withContext(Dispatchers.IO) {
                    runCatching {
                        feed.stream(video.path.removePrefix("plugin://" + feed.meta.id))
                    }
                }.getOrNull()
                if (source == null || source.url.isBlank()) {
                    stateInternal.update {
                        it.copy(
                            cloudError = context.getString(
                                R.string.cloud_play_url_resolve_failed,
                                video.displayName,
                            ),
                        )
                    }
                } else {
                    output.playStream(
                        source.url.toUri(),
                        source.headers,
                        source.mimeType,
                        source.userAgent,
                    )
                }
            }
            return
        }
        viewModelScope.launch {
            // Going through the history repository also stores which cloud row this signed URL
            // belongs to, so the player can save and resume the position for it.
            // Record first: the row must exist before playbackUrl can attach the signed URL to it,
            // and that url->path mapping is what lets the player store the resume position.
            runCatching { cloudHistoryRepository.record(video = video) }
            val url = runCatching {
                cloudHistoryRepository.playbackUrl(
                    identity = cloudHistoryRepository.identityOf(path = video.path),
                )
            }.getOrNull()
            if (url.isNullOrBlank()) {
                stateInternal.update {
                    it.copy(
                        cloudError = context.getString(
                            R.string.cloud_play_link_failed,
                            video.displayName,
                        ),
                    )
                }
            } else {
                output.playVideo(url.toUri())
            }
        }
    }

    private fun collectPreferences() {
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { preferences ->
                val previous = stateInternal.value.preferences
                stateInternal.update { currentState ->
                    currentState.copy(preferences = preferences)
                }
                val sortChanged = previous.sortBy != preferences.sortBy ||
                    previous.sortOrder != preferences.sortOrder
                // The folder rows are derived from the browsing mode, so a mode switch has to
                // rebuild the feed; otherwise the folder view would still show a flat video wall.
                val modeChanged = previous.mediaViewMode != preferences.mediaViewMode
                if ((sortChanged || modeChanged) && folderPath == null) {
                    if (pluginFeed != null) pluginHome() else reloadCloudFromTop()
                }
                val previousSource = previous.pluginSourceId
                val newSource = preferences.pluginSourceId
                if (previousSource != newSource && folderPath == null) {
                    // Drop the old source's rows immediately so the stale feed never shows.
                    stateInternal.update {
                        it.copy(
                            cloudRows = emptyList(),
                            cloudFolders = emptyList(),
                            cloudEnd = true,
                        )
                    }
                    if (newSource != null) {
                        startPluginFeed()
                    } else {
                        pluginFeed = null
                        startCloud()
                    }
                }
            }
        }
    }

    private fun collectPlaylists() {
        viewModelScope.launch {
            playlistRepository.observePlaylists().collect { playlists ->
                stateInternal.update {
                    it.copy(
                        playlists = playlists.filter { playlist ->
                            playlist.type == PlaylistType.LOCAL
                        },
                    )
                }
            }
        }
    }

    /** Playlist entries of the pending selection; cloud videos keep their stable identity. */
    private var pendingPlaylistUris: List<String> = emptyList()

    private fun showAddToPlaylist(selectedItems: Set<SelectionItem>) {
        stateInternal.update {
            it.copy(
                addToPlaylistState = AddToPlaylistState(
                    isVisible = true,
                    isSaving = true,
                ),
            )
        }
        viewModelScope.launch {
            try {
                val uris = selectedItems.toPlaylistUris()
                pendingPlaylistUris = uris
                stateInternal.update {
                    it.copy(
                        addToPlaylistState = AddToPlaylistState(
                            isVisible = true,
                            hasVideos = uris.isNotEmpty(),
                            errorRes = if (uris.isEmpty()) {
                                R.string.playlist_selection_empty
                            } else {
                                null
                            },
                        ),
                    )
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Throwable) {
                stateInternal.update {
                    it.copy(
                        addToPlaylistState = AddToPlaylistState(
                            isVisible = true,
                            errorRes = R.string.playlist_selection_read_failed,
                        ),
                    )
                }
            }
        }
    }

    private fun addSelectionToPlaylist(playlistId: Long) {
        savePlaylistSelection {
            playlistRepository.addVideos(
                playlistId = playlistId,
                videoUris = pendingPlaylistUris,
            )
        }
    }

    private fun createPlaylistWithSelection(name: String) {
        savePlaylistSelection {
            playlistRepository.create(
                name = name,
                videoUris = pendingPlaylistUris,
            )
            pendingPlaylistUris.size
        }
    }

    private fun savePlaylistSelection(block: suspend () -> Int) {
        if (pendingPlaylistUris.isEmpty() || stateInternal.value.addToPlaylistState.isSaving) {
            return
        }
        stateInternal.update {
            it.copy(
                addToPlaylistState = it.addToPlaylistState.copy(
                    isSaving = true,
                    errorRes = null,
                ),
            )
        }
        viewModelScope.launch {
            try {
                val addedCount = block()
                pendingPlaylistUris = emptyList()
                stateInternal.update { it.copy(addToPlaylistState = AddToPlaylistState()) }
                showPlaylistItemsAddedToast(addedCount = addedCount)
            } catch (error: kotlinx.coroutines.CancellationException) {
                stateInternal.update {
                    it.copy(addToPlaylistState = it.addToPlaylistState.copy(isSaving = false))
                }
                throw error
            } catch (_: Throwable) {
                stateInternal.update {
                    it.copy(
                        addToPlaylistState = it.addToPlaylistState.copy(
                            isSaving = false,
                            errorRes = R.string.playlist_update_failed,
                        ),
                    )
                }
            }
        }
    }

    private fun dismissAddToPlaylist() {
        if (stateInternal.value.addToPlaylistState.isSaving) return
        pendingPlaylistUris = emptyList()
        stateInternal.update { it.copy(addToPlaylistState = AddToPlaylistState()) }
    }

    private fun showPlaylistItemsAddedToast(addedCount: Int) {
        val message = if (addedCount == 0) {
            systemService.getString(R.string.already_in_playlist)
        } else {
            systemService.getQuantityString(
                R.plurals.added_videos_to_playlist,
                quantity = addedCount,
                addedCount,
            )
        }
        systemService.showToast(
            text = message,
            Toast.LENGTH_SHORT,
        )
    }

    private fun playSelectedItems(selectedItems: Set<SelectionItem>) {
        viewModelScope.launch {
            val videoUris = selectedItems.toVideoUris()
            output.playVideos(videoUris)
        }
    }

    private fun deleteSelectedItems(selectedItems: Set<SelectionItem>, permanently: Boolean) {
        viewModelScope.launch {
            val videoUris = selectedItems.toVideoUris()
            mediaOperationsService.deleteMedia(
                uris = videoUris,
                permanently = permanently,
            )
        }
    }

    /** Server-side delete for cloud cards; only successfully removed paths disappear. */
    private fun deleteCloudVideos(paths: List<String>) {
        viewModelScope.launch {
            runCatching { openListIndexRepository.deleteCloudVideos(paths) }
            reloadCloudFromTop()
        }
    }

    private fun shareSelectedItems(selectedItems: Set<SelectionItem>) {
        viewModelScope.launch {
            val videoUris = selectedItems.toVideoUris()
            mediaOperationsService.shareMedia(uris = videoUris)
        }
    }

    private fun transferSelectedItems(selectedItems: Set<SelectionItem>, mode: TransferMode) {
        transferJob = viewModelScope.launch {
            val activeJob = currentCoroutineContext()[Job]
            val treeUri = systemService.pickFolder() ?: return@launch
            val videoUris = selectedItems.toVideoUris()
            if (videoUris.isEmpty()) return@launch

            stateInternal.update {
                it.copy(
                    transferFlow = TransferFlowState.Processing(
                        mode = mode,
                        progress = TransferProgress(totalFiles = videoUris.size),
                    ),
                )
            }

            mediaOperationsService.transferMedia(
                uris = videoUris,
                folderUri = treeUri,
                mode = mode,
            ).catch { error ->
                if (error is CancellationException) throw error
                showTransferCompleteToast(
                    mode = mode,
                    result = TransferResult(
                        succeeded = 0,
                        failed = videoUris.size,
                    ),
                )
            }.onCompletion {
                if (transferJob === activeJob) {
                    stateInternal.update { it.copy(transferFlow = TransferFlowState.Idle) }
                }
            }.collect { event ->
                when (event) {
                    is TransferEvent.Progress -> stateInternal.update {
                        (it.transferFlow as? TransferFlowState.Processing)?.let { state ->
                            it.copy(transferFlow = state.copy(progress = event.progress))
                        } ?: it
                    }

                    is TransferEvent.Completed -> {
                        stateInternal.update { it.copy(transferFlow = TransferFlowState.Idle) }
                        showTransferCompleteToast(
                            mode = mode,
                            event.result,
                        )
                    }
                }
            }
        }
    }

    private fun showTransferCompleteToast(mode: TransferMode, result: TransferResult) {
        val message = when {
            result.sameFolderSkipped > 0 && result.succeeded == 0 && result.failed == 0 ->
                systemService.getString(R.string.cannot_move_to_same_folder)

            result.failed > 0 -> systemService.getQuantityString(
                pluralsResId = if (mode == TransferMode.MOVE) {
                    R.plurals.move_failed
                } else {
                    R.plurals.copy_failed
                },
                result.failed,
                result.failed,
            )

            result.originalsNotDeleted -> systemService.getQuantityString(
                R.plurals.moved_videos_originals_remain,
                result.succeeded,
                result.succeeded,
            )

            mode == TransferMode.MOVE -> systemService.getQuantityString(
                R.plurals.moved_videos_result,
                result.succeeded,
                result.succeeded,
            )

            else -> systemService.getQuantityString(
                R.plurals.copied_videos_result,
                result.succeeded,
                result.succeeded,
            )
        }
        systemService.showToast(
            text = message,
            Toast.LENGTH_SHORT,
        )
    }

    private fun cancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        stateInternal.update { it.copy(transferFlow = TransferFlowState.Idle) }
    }

    private fun showMediaInfo(video: Video) {
        viewModelScope.launch {
            val mediaInfo = mediaRepository.getMediaInfo(video.uriString)
            if (mediaInfo != null) {
                stateInternal.update { it.copy(mediaInfo = mediaInfo) }
            }
        }
    }

    private fun renameVideo(uri: Uri, to: String) {
        viewModelScope.launch {
            mediaOperationsService.renameMedia(
                uri = uri,
                to = to,
            )
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            stateInternal.update { it.copy(refreshing = true) }
            mediaSynchronizer.refresh()
            stateInternal.update { it.copy(refreshing = false) }
        }
    }

    private fun updateMenu(preferences: ApplicationPreferences) {
        viewModelScope.launch { preferencesRepository.updateApplicationPreferences { preferences } }
    }

    /**
     * One selected video plus its cloud path when it came from the OpenList index.
     *
     * A cloud card carries a short-lived signed URL, so anything that stores a video for later
     * (a playlist) must keep the stable cloud path instead.
     */
    private data class SelectedVideo(val video: Video, val cloudPath: String?)

    private suspend fun Set<SelectionItem>.toSelectedVideos(): List<SelectedVideo> {
        val preferences = stateInternal.value.preferences
        return flatMap { selectionItem ->
            when (selectionItem) {
                // The index is consulted first: it is the only place a cloud card can be resolved
                // from, because the local repository only knows MediaStore URIs.
                is SelectionItem.Video -> {
                    val cloudVideo = openListIndexRepository.videoOf(path = selectionItem.path)
                    if (cloudVideo != null) {
                        listOf(
                            SelectedVideo(
                                video = cloudVideo,
                                cloudPath = selectionItem.path,
                            ),
                        )
                    } else {
                        listOfNotNull(
                            mediaRepository.getVideoByUri(selectionItem.uriString)?.let { video ->
                                SelectedVideo(
                                    video = video,
                                    cloudPath = null,
                                )
                            },
                        )
                    }
                }

                is SelectionItem.Folder -> {
                    val videos = getSortedVideosUseCase(selectionItem.path).first()
                    val filteredVideos = if (preferences.mediaViewMode == MediaViewMode.FOLDERS) {
                        videos.filter { it.parentPath == selectionItem.path }
                    } else {
                        videos
                    }
                    filteredVideos.map { video ->
                        SelectedVideo(
                            video = video,
                            cloudPath = null,
                        )
                    }
                }
            }
        }.distinctBy(selector = { selected -> selected.video.uriString })
    }

    private suspend fun Set<SelectionItem>.toVideos(): List<Video> =
        toSelectedVideos().map { selected -> selected.video }

    private suspend fun Set<SelectionItem>.toVideoUris(): List<Uri> = toVideos().map {
        it.uriString.toUri()
    }

    /** Playlist entries for a selection: a cloud video stores its stable identity, not a URL. */
    private suspend fun Set<SelectionItem>.toPlaylistUris(): List<String> =
        toSelectedVideos().map { selected ->
            selected.cloudPath?.let(cloudHistoryRepository::identityOf) ?: selected.video.uriString
        }
}

@Stable
data class MediaPickerUiState(
    val folderName: String?,
    val refreshing: Boolean = false,
    val recentlyPlayedVideo: Video? = null,
    val mediaDataState: DataState<MediaHolder?> = DataState.Loading,
    val preferences: ApplicationPreferences = ApplicationPreferences(),
    val mediaInfo: dev.anilbeesetti.nextplayer.core.model.MediaInfo? = null,
    val transferFlow: TransferFlowState = TransferFlowState.Idle,
    val playlists: List<PlaylistSummary> = emptyList(),
    val addToPlaylistState: AddToPlaylistState = AddToPlaylistState(),
    val cloudRows: List<FeedRow> = emptyList(),
    val cloudLoading: Boolean = false,
    val cloudEnd: Boolean = false,
    val cloudScanning: Boolean = false,
    val cloudScannedDirs: Int = 0,
    val cloudVideoCount: Int = 0,
    val cloudError: String? = null,
    /** Bumped whenever the feed is rebuilt from the top; the grid scrolls to the start. */
    val cloudScrollKey: Int = 0,
    /** Cloud directory currently opened on the home screen, or null at the roots. */
    val cloudFolderPath: String? = null,
    /** Immediate cloud sub-folders of [cloudFolderPath]; empty in the flat video mode. */
    val cloudFolders: List<Folder> = emptyList(),
    /** Partly watched cloud videos, newest first; the home strip shows these. */
    val continueRows: List<ContinueRow> = emptyList(),
    /** Every saved server, for the gateway switcher in the home top bar. */
    val cloudAccounts: List<OpenListAccount> = emptyList(),
    /** Id of the server the feed currently reads, or 0 when nothing is bound. */
    val activeCloudAccountId: Long = 0L,
    /** Installed plugins for the source switcher chips. */
    val pluginSources: List<PluginSource> = emptyList(),
    val cloudConnection: OpenListConnection = OpenListConnection(
        "",
        "",
        "",
        "",
    ),
) {
    val recentlyPlayedFolder: Folder?
        get() = recentlyPlayedVideo?.let { video ->
            (mediaDataState as? DataState.Success)?.value?.folders?.findClosestFolder(video.path)
        }
}

/** One entry of the home source switcher: an installed plugin. */
@Stable
data class PluginSource(val id: String, val name: String)

@Stable
data class AddToPlaylistState(
    val isVisible: Boolean = false,
    val isSaving: Boolean = false,
    val hasVideos: Boolean = false,
    val errorRes: Int? = null,
)

sealed interface TransferFlowState {
    data object Idle : TransferFlowState
    data class Processing(val mode: TransferMode, val progress: TransferProgress) :
        TransferFlowState
}

sealed interface MediaPickerAction {
    data object OnNavigateUpClick : MediaPickerAction
    data class OnPlayVideo(val uri: Uri) : MediaPickerAction
    data class OnFolderClick(val folderPath: String) : MediaPickerAction
    data object OnSettingsClick : MediaPickerAction
    data object OnCloudLoadMore : MediaPickerAction
    data object OnCloudRefresh : MediaPickerAction
    data object OnCloudCancelScan : MediaPickerAction
    data class OnCloudSwitchAccount(val accountId: Long) : MediaPickerAction
    data class OnCloudVideoClick(val video: Video) : MediaPickerAction
    data class OnCloudFolderClick(val path: String) : MediaPickerAction
    data object OnCloudNavigateUp : MediaPickerAction
    data class OnCloudRename(val path: String, val newName: String) : MediaPickerAction
    data class DownloadSelected(val selectionItems: Set<SelectionItem>) : MediaPickerAction
    data class OnCloudConnectionSave(
        val baseUrl: String,
        val username: String,
        val password: String,
        val token: String,
        val roots: List<String> = emptyList(),
    ) : MediaPickerAction
    data object OnSearchClick : MediaPickerAction
    data object Refresh : MediaPickerAction
    data class RenameVideo(val uri: Uri, val to: String) : MediaPickerAction
    data class UpdateMenu(val preferences: ApplicationPreferences) : MediaPickerAction
    data object OnPermissionAccepted : MediaPickerAction
    data class PlaySelectedItems(val selectionItems: Set<SelectionItem>) : MediaPickerAction
    data class DeleteSelectedItems(
        val selectionItems: Set<SelectionItem>,
        val permanently: Boolean = false,
    ) : MediaPickerAction
    data class DeleteCloudVideos(val paths: List<String>) : MediaPickerAction
    data class ShareSelectedItems(val selectionItems: Set<SelectionItem>) : MediaPickerAction
    data class CopySelectedItems(val selectionItems: Set<SelectionItem>) : MediaPickerAction
    data class MoveSelectedItems(val selectionItems: Set<SelectionItem>) : MediaPickerAction
    data object CancelTransfer : MediaPickerAction
    data class ShowMediaInfo(val video: Video) : MediaPickerAction
    data object DismissMediaInfo : MediaPickerAction
    data class ShowAddToPlaylist(val selectionItems: Set<SelectionItem>) : MediaPickerAction
    data class AddSelectionToPlaylist(val playlistId: Long) : MediaPickerAction
    data class CreatePlaylistWithSelection(val name: String) : MediaPickerAction
    data object DismissAddToPlaylist : MediaPickerAction
}
