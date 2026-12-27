package dev.anilbeesetti.nextplayer.feature.videopicker.screens.mediapicker

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.common.storagePermission
import dev.anilbeesetti.nextplayer.core.domain.MediaHolder
import dev.anilbeesetti.nextplayer.core.media.services.TransferMode
import dev.anilbeesetti.nextplayer.core.media.services.TransferProgress
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Folder
import dev.anilbeesetti.nextplayer.core.model.MediaLayoutMode
import dev.anilbeesetti.nextplayer.core.model.MediaViewMode
import dev.anilbeesetti.nextplayer.core.model.PlaylistSummary
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelBottomBarVisible
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelFab
import dev.anilbeesetti.nextplayer.core.ui.components.CancelButton
import dev.anilbeesetti.nextplayer.core.ui.components.LocalNavigationBottomPadding
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.NextOutlinedTextField
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.OpenListConnectionDialog
import dev.anilbeesetti.nextplayer.core.ui.components.TextIconToggleButton
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabKey
import dev.anilbeesetti.nextplayer.core.ui.components.rememberRestorableFocusState
import dev.anilbeesetti.nextplayer.core.ui.components.thenIf
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.composables.PermissionMissingView
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.copy
import dev.anilbeesetti.nextplayer.core.ui.preview.DayNightPreview
import dev.anilbeesetti.nextplayer.core.ui.preview.VideoPickerPreviewParameterProvider
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.CenterCircularProgressBar
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.CloudConnectPrompt
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.MediaInfoDialog
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.MediaView
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.MediaWaterfallView
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.NoVideosFound
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.QuickSettingsDialog
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.RenameDialog
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.SelectionAction
import dev.anilbeesetti.nextplayer.feature.videopicker.state.FeedRow
import dev.anilbeesetti.nextplayer.feature.videopicker.state.SelectionItem
import dev.anilbeesetti.nextplayer.feature.videopicker.state.rememberSelectionManager
import dev.anilbeesetti.nextplayer.feature.videopicker.state.toSelectedFolder
import dev.anilbeesetti.nextplayer.feature.videopicker.state.toSelectedVideo
import kotlin.math.roundToInt

@Composable
fun MediaPickerScreen(viewModel: MediaPickerViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle(
        minActiveState = Lifecycle.State.RESUMED,
    )

    // Re-entering the home screen (e.g. back from settings) re-scans installed plugins
    // so deleted or newly imported plugins update the source chips.
    LaunchedEffect(Unit) {
        viewModel.refreshSourcesNow()
    }

    MediaPickerScreenContent(
        state = state,
        onAction = viewModel::onAction,
        onLoginCloud = viewModel::loginCloud,
        onBrowseCloud = viewModel::browseCloudDirectories,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalPermissionsApi::class,
)
@Composable
internal fun MediaPickerScreenContent(
    state: MediaPickerUiState,
    onAction: (MediaPickerAction) -> Unit = {},
    onLoginCloud: suspend (baseUrl: String, username: String, password: String) -> Result<String> =
        { _, _, _ -> Result.failure(IllegalStateException("no login handler")) },
    onBrowseCloud: suspend (baseUrl: String, token: String, path: String) -> Result<List<String>> =
        { _, _, _ -> Result.success(emptyList()) },
) {
    val selectionManager = rememberSelectionManager()
    val context = LocalContext.current
    val isTv = remember { context.isTelevision }
    val focusState = rememberRestorableFocusState()
    val hasMedia = (state.mediaDataState as? DataState.Success)?.value
        ?.let { it.folders.isNotEmpty() || it.videos.isNotEmpty() } == true
    val navigationBottomPadding = LocalNavigationBottomPadding.current

    // Re-enter the content region so its previously focused item is restored.
    val topBarDownModifier = if (isTv && hasMedia) {
        Modifier.focusProperties { down = focusState.requester }
    } else {
        Modifier
    }
    val permissionState = rememberPermissionState(permission = storagePermission)
    var wasPermissionGranted by remember { mutableStateOf(permissionState.status.isGranted) }

    LaunchedEffect(permissionState.status.isGranted) {
        val isPermissionGranted = permissionState.status.isGranted
        if (isPermissionGranted && !wasPermissionGranted) {
            onAction(MediaPickerAction.OnPermissionAccepted)
        }
        wasPermissionGranted = isPermissionGranted
    }
    val lazyGridState = rememberLazyGridState()

    val selectVideoFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri -> uri?.let { onAction(MediaPickerAction.OnPlayVideo(uri = it)) } },
    )

    var showQuickSettingsDialog by rememberSaveable { mutableStateOf(value = false) }
    var showCloudConnectionDialog by rememberSaveable { mutableStateOf(value = false) }
    var showAccountSwitcher by rememberSaveable { mutableStateOf(value = false) }
    var renameCloudFor by remember { mutableStateOf<Video?>(null) }
    var showRenameActionFor: Video? by rememberSaveable { mutableStateOf(value = null) }
    var showDeleteVideosConfirmation by rememberSaveable { mutableStateOf(value = false) }

    val mediaHolder = (state.mediaDataState as? DataState.Success)?.value

    BindTopLevelBottomBarVisible(
        visible =
            state.folderName != null || !selectionManager.isInSelectionMode,
    )

    // Cloud cards live in their own list, so a selection made on the home feed has to be looked
    // up there. Cloud rows only support rename and add-to-playlist: a delete/copy/move would have
    // to run against the signed URL, which is not the file.
    val cloudVideosByUri = remember(state.cloudRows) {
        state.cloudRows.filterIsInstance<FeedRow.Entry>()
            .associateBy { row -> row.video.uriString }
    }
    val hasCloudSelection = selectionManager.selectionItems.any { item ->
        item is SelectionItem.Video && cloudVideosByUri.containsKey(item.uriString)
    }

    val onFabClick = {
        val selectedItem = state.recentlyPlayedVideo?.toSelectedVideo()
            ?: mediaHolder?.folders?.firstOrNull()?.toSelectedFolder()
            ?: mediaHolder?.videos?.firstOrNull()?.toSelectedVideo()

        when (selectedItem) {
            is SelectionItem.Video -> onAction(
                MediaPickerAction.OnPlayVideo(selectedItem.uriString.toUri()),
            )

            is SelectionItem.Folder -> onAction(
                MediaPickerAction.PlaySelectedItems(selectionItems = setOf(element = selectedItem)),
            )

            null -> selectVideoFileLauncher.launch(input = "video/*")
        }
    }

    if (state.folderName == null && state.cloudFolderPath == null) {
        BindTopLevelFab(
            key = TopLevelFabKey.MEDIA,
            icon = NextIcons.Play,
            onClick = onFabClick,
        )
    }

    val selectedItemsSize = selectionManager.selectionItems.size
    val totalItemsSize =
        (state.mediaDataState as? DataState.Success)?.value?.run { folders.size + videos.size } ?: 0

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = {
                    val titleText = (
                        state.folderName
                            ?: state.cloudFolderPath?.substringAfterLast('/')
                            ?: stringResource(R.string.app_name)
                        ).takeIf { !selectionManager.isInSelectionMode } ?: ""
                    Text(
                        text = titleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold.takeIf { state.folderName == null },
                    )
                },
                navigationIcon = {
                    if (selectionManager.isInSelectionMode) {
                        Row(
                            modifier = Modifier
                                .clip(shape = CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .clickable { selectionManager.exitSelectionMode() }
                                .padding(8.dp)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Close,
                                contentDescription = stringResource(id = R.string.navigate_up),
                            )
                            Text(
                                text = stringResource(
                                    R.string.m_n_selected,
                                    selectedItemsSize,
                                    totalItemsSize,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    } else if (state.folderName != null) {
                        FilledTonalIconButton(
                            onClick = { onAction(MediaPickerAction.OnNavigateUpClick) },
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            Icon(
                                imageVector = NextIcons.ArrowBack,
                                contentDescription = stringResource(id = R.string.navigate_up),
                            )
                        }
                    } else if (state.cloudFolderPath != null) {
                        FilledTonalIconButton(
                            onClick = { onAction(MediaPickerAction.OnCloudNavigateUp) },
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            Icon(
                                imageVector = NextIcons.ArrowBack,
                                contentDescription = stringResource(id = R.string.navigate_up),
                            )
                        }
                    }
                },
                actions = {
                    if (selectionManager.isInSelectionMode) {
                        FilledTonalIconButton(
                            onClick = {
                                if (selectedItemsSize != totalItemsSize) {
                                    val folder = (state.mediaDataState as? DataState.Success)?.value
                                    if (folder != null) {
                                        folder.folders.forEach {
                                            selectionManager.selectFolder(folder = it)
                                        }
                                        folder.videos.forEach {
                                            selectionManager.selectVideo(video = it)
                                        }
                                    }
                                } else {
                                    selectionManager.clearSelection()
                                }
                            },
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            Icon(
                                imageVector = if (selectedItemsSize != totalItemsSize) {
                                    NextIcons.SelectAll
                                } else {
                                    NextIcons.DeselectAll
                                },
                                contentDescription = if (selectedItemsSize != totalItemsSize) {
                                    stringResource(R.string.select_all)
                                } else {
                                    stringResource(R.string.deselect_all)
                                },
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { onAction(MediaPickerAction.OnSearchClick) },
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            Icon(
                                imageVector = NextIcons.Search,
                                contentDescription = stringResource(id = R.string.search),
                            )
                        }
                        IconButton(
                            onClick = { showQuickSettingsDialog = true },
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            Icon(
                                imageVector = NextIcons.DashBoard,
                                contentDescription = stringResource(id = R.string.menu),
                            )
                        }
                        IconButton(
                            onClick = { onAction(MediaPickerAction.OnSettingsClick) },
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            Icon(
                                imageVector = NextIcons.Settings,
                                contentDescription = stringResource(id = R.string.settings),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            SelectionActionsSheet(
                show =
                    selectionManager.isInSelectionMode &&
                        selectionManager.selectionItems.isNotEmpty(),
                contentFocusRequester = focusState.requester,
                showRenameAction = selectionManager.isSingleVideoSelected,
                showInfoAction = selectionManager.isSingleVideoSelected && !hasCloudSelection,
                showTransferActions = !hasCloudSelection,
                showDeleteAction = selectionManager.isSingleVideoSelected,
                showDownloadAction = hasCloudSelection,
                onDownloadAction = {
                    onAction(MediaPickerAction.DownloadSelected(selectionManager.selectionItems))
                    selectionManager.exitSelectionMode()
                },
                onRenameAction = {
                    val selectedVideo =
                        selectionManager.selectionItems.firstOrNull()
                            ?: return@SelectionActionsSheet
                    // A cloud card is not in the local holder, so resolve it from the cloud rows
                    // and let the server-side rename path handle it.
                    cloudVideosByUri[selectedVideo.id]?.let { row ->
                        selectionManager.exitSelectionMode()
                        renameCloudFor = row.video
                        return@SelectionActionsSheet
                    }
                    val video = (state.mediaDataState as? DataState.Success)?.value?.videos
                        ?.find { it.uriString == selectedVideo.id } ?: return@SelectionActionsSheet
                    showRenameActionFor = video
                },
                onInfoAction = {
                    val selectedVideo =
                        selectionManager.selectionItems.firstOrNull()
                            ?: return@SelectionActionsSheet
                    val video = (state.mediaDataState as? DataState.Success)?.value?.videos
                        ?.find { it.uriString == selectedVideo.id } ?: return@SelectionActionsSheet
                    onAction(MediaPickerAction.ShowMediaInfo(video = video))
                    selectionManager.exitSelectionMode()
                },
                onCopyAction = {
                    onAction(MediaPickerAction.CopySelectedItems(selectionManager.selectionItems))
                    selectionManager.exitSelectionMode()
                },
                onMoveAction = {
                    onAction(MediaPickerAction.MoveSelectedItems(selectionManager.selectionItems))
                    selectionManager.exitSelectionMode()
                },
                onDeleteAction = {
                    val hasCloud = selectionManager.selectionItems.any { it.id in cloudVideosByUri }
                    if (hasCloud) {
                        onAction(
                            MediaPickerAction.DeleteCloudVideos(
                                paths = selectionManager.selectionItems
                                    .filter { it.id in cloudVideosByUri }
                                    .mapNotNull { cloudVideosByUri[it.id]?.video?.path },
                            ),
                        )
                        selectionManager.exitSelectionMode()
                    } else {
                        showDeleteVideosConfirmation = true
                    }
                },
            )
        },
        floatingActionButton = {
            if (state.folderName != null && !selectionManager.isInSelectionMode) {
                FloatingActionButton(
                    onClick = onFabClick,
                    modifier = Modifier
                        .tvFocusRing(shape = MaterialTheme.shapes.large)
                        .focusProperties { if (isTv && hasMedia) up = focusState.requester },
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(
                        imageVector = NextIcons.Play,
                        contentDescription = stringResource(R.string.play),
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { scaffoldPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(scaffoldPadding.copy(bottom = 0.dp))
                .clip(
                    shape = RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                    ),
                )
                .background(MaterialTheme.colorScheme.background),
        ) {
            if (!permissionState.status.isGranted) {
                PermissionMissingView(
                    isGranted = permissionState.status.isGranted,
                    showRationale = permissionState.status.shouldShowRationale,
                    permission = permissionState.permission,
                    launchPermissionRequest = { permissionState.launchPermissionRequest() },
                ) {}
                return@Scaffold
            }
            when (state.mediaDataState) {
                is DataState.Error -> {
                }

                is DataState.Loading -> {
                    CenterCircularProgressBar()
                }

                is DataState.Success -> {
                    val successContent: @Composable () -> Unit = {
                        Column {
                            val updatedScaffoldPadding = scaffoldPadding.copy(
                                top = 0.dp,
                                start = 0.dp,
                                bottom =
                                    scaffoldPadding.calculateBottomPadding() +
                                        navigationBottomPadding,
                            )
                            val holder = state.mediaDataState.value
                                ?: MediaHolder(
                                    videos = emptyList(),
                                    folders = emptyList(),
                                )
                            val isFeed = state.folderName == null
                            val hasLocal = holder.folders.isNotEmpty() || holder.videos.isNotEmpty()
                            val hasCloud = state.cloudRows.isNotEmpty() ||
                                state.cloudFolders.isNotEmpty() || state.cloudScanning ||
                                state.cloudLoading || state.cloudError != null ||
                                state.cloudVideoCount > 0
                            if (isFeed && state.pluginSources.isNotEmpty()) {
                                SourceSwitcherRow(
                                    sources = state.pluginSources,
                                    selectedId = state.preferences.pluginSourceId,
                                    onSelect = { id ->
                                        onAction(
                                            MediaPickerAction.UpdateMenu(
                                                preferences = state.preferences.copy(
                                                    pluginSourceId = id,
                                                ),
                                            ),
                                        )
                                    },
                                )
                            }
                            if (!hasLocal && !hasCloud) {
                                // No local library and no bound account: this is a first run, not an
                                // empty folder, so offer the one action that fills the screen.
                                if (isFeed && state.cloudConnection.baseUrl.isBlank()) {
                                    CloudConnectPrompt(
                                        contentPadding = updatedScaffoldPadding,
                                        onConnect = { showCloudConnectionDialog = true },
                                    )
                                } else {
                                    NoVideosFound(contentPadding = updatedScaffoldPadding)
                                }
                            } else if (isFeed) {
                                Crossfade(
                                    targetState = state.preferences.pluginSourceId,
                                    animationSpec = tween(durationMillis = 300),
                                    label = "sourceFeed",
                                ) { _ ->
                                    MediaWaterfallView(
                                        mediaHolder = holder,
                                        recentlyPlayedVideo = state.recentlyPlayedVideo,
                                        preferences = state.preferences,
                                        selectionManager = selectionManager,
                                        contentPadding = updatedScaffoldPadding,
                                        cloudRows = state.cloudRows,
                                        cloudLoading = state.cloudLoading,
                                        cloudScanning = state.cloudScanning,
                                        cloudScannedDirs = state.cloudScannedDirs,
                                        continueRows = state.continueRows,
                                        cloudError = state.cloudError,
                                        scrollToTopKey = state.cloudScrollKey,
                                        cloudFolders = state.cloudFolders,
                                        cloudFolderPath = state.cloudFolderPath,
                                        onFolderClick = {
                                            onAction(
                                                MediaPickerAction.OnFolderClick(folderPath = it),
                                            )
                                        },
                                        onVideoClick = {
                                            onAction(MediaPickerAction.OnPlayVideo(uri = it))
                                        },
                                        onCloudVideoClick = {
                                            onAction(
                                                MediaPickerAction.OnCloudVideoClick(video = it),
                                            )
                                        },
                                        onCloudVideoLongClick = {
                                            selectionManager.selectVideo(it)
                                        },
                                        onLoadMoreCloud = {
                                            onAction(MediaPickerAction.OnCloudLoadMore)
                                        },
                                        onCloudRefresh = {
                                            onAction(MediaPickerAction.OnCloudRefresh)
                                        },
                                        onCloudConfigure = { showCloudConnectionDialog = true },
                                        onCloudCancelScan = {
                                            onAction(MediaPickerAction.OnCloudCancelScan)
                                        },
                                        onContinueClick = {
                                            onAction(
                                                MediaPickerAction.OnCloudVideoClick(video = it),
                                            )
                                        },
                                        onCloudFolderClick = {
                                            onAction(
                                                MediaPickerAction.OnCloudFolderClick(path = it),
                                            )
                                        },
                                    )
                                }
                            } else {
                                MediaView(
                                    recentlyPlayedVideo = state.recentlyPlayedVideo,
                                    recentlyPlayedFolder = state.recentlyPlayedFolder,
                                    mediaHolder = holder,
                                    preferences = state.preferences,
                                    onFolderClick = {
                                        onAction(MediaPickerAction.OnFolderClick(folderPath = it))
                                    },
                                    onVideoClick = {
                                        onAction(MediaPickerAction.OnPlayVideo(uri = it))
                                    },
                                    selectionManager = selectionManager,
                                    lazyGridState = lazyGridState,
                                    focusState = focusState,
                                    contentPadding = updatedScaffoldPadding,
                                )
                            }
                        }
                    }
                    if (isTv) {
                        successContent()
                    } else {
                        PullToRefreshBox(
                            isRefreshing = state.refreshing,
                            onRefresh = { onAction(MediaPickerAction.Refresh) },
                        ) { successContent() }
                    }
                }
            }
        }
    }

    BackHandler(enabled = selectionManager.isInSelectionMode) {
        selectionManager.exitSelectionMode()
    }

    BackHandler(enabled = !selectionManager.isInSelectionMode && state.cloudFolderPath != null) {
        onAction(MediaPickerAction.OnCloudNavigateUp)
    }

    renameCloudFor?.let { video ->
        RenameDialog(
            name = video.nameWithExtension.substringBeforeLast('.'),
            onDismiss = { renameCloudFor = null },
            onDone = { newName ->
                renameCloudFor = null
                onAction(
                    MediaPickerAction.OnCloudRename(
                        path = video.path,
                        newName = newName,
                    ),
                )
            },
        )
    }

    if (showCloudConnectionDialog) {
        OpenListConnectionDialog(
            initialBaseUrl = state.cloudConnection.baseUrl,
            initialUsername = state.cloudConnection.username,
            initialPassword = state.cloudConnection.password,
            initialToken = state.cloudConnection.token,
            initialRoots = state.cloudConnection.roots,
            onDismiss = { showCloudConnectionDialog = false },
            onLogin = onLoginCloud,
            onBrowse = onBrowseCloud,
            onSave = { baseUrl, username, password, token, roots ->
                showCloudConnectionDialog = false
                onAction(
                    MediaPickerAction.OnCloudConnectionSave(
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

    if (showQuickSettingsDialog) {
        QuickSettingsDialog(
            applicationPreferences = state.preferences,
            onDismiss = { showQuickSettingsDialog = false },
            updatePreferences = { onAction(MediaPickerAction.UpdateMenu(preferences = it)) },
        )
    }

    showRenameActionFor?.let { video ->
        RenameDialog(
            name = video.displayName,
            onDismiss = { showRenameActionFor = null },
            onDone = {
                onAction(
                    MediaPickerAction.RenameVideo(
                        video.uriString.toUri(),
                        to = it,
                    ),
                )
                selectionManager.exitSelectionMode()
                showRenameActionFor = null
            },
        )
    }

    state.mediaInfo?.let { mediaInfo ->
        MediaInfoDialog(
            mediaInfo = mediaInfo,
            onDismiss = { onAction(MediaPickerAction.DismissMediaInfo) },
        )
    }

    if (showDeleteVideosConfirmation) {
        DeleteConfirmationDialog(
            selectionItems = selectionManager.selectionItems,
            onConfirm = { permanently ->
                onAction(
                    MediaPickerAction.DeleteSelectedItems(
                        selectionManager.selectionItems,
                        permanently = permanently,
                    ),
                )
                selectionManager.exitSelectionMode()
                showDeleteVideosConfirmation = false
            },
            onCancel = { showDeleteVideosConfirmation = false },
        )
    }

    (state.transferFlow as? TransferFlowState.Processing)?.let { transfer ->
        TransferProgressDialog(
            mode = transfer.mode,
            progress = transfer.progress,
            onCancel = { onAction(MediaPickerAction.CancelTransfer) },
        )
    }

    if (state.addToPlaylistState.isVisible) {
        PlaylistTargetDialog(
            playlists = state.playlists,
            state = state.addToPlaylistState,
            onDismissRequest = { onAction(MediaPickerAction.DismissAddToPlaylist) },
            onPlaylistSelected = {
                onAction(MediaPickerAction.AddSelectionToPlaylist(playlistId = it))
                selectionManager.exitSelectionMode()
            },
            onCreatePlaylist = {
                onAction(MediaPickerAction.CreatePlaylistWithSelection(name = it))
                selectionManager.exitSelectionMode()
            },
        )
    }
}

@Composable
private fun TransferProgressDialog(
    mode: TransferMode,
    progress: TransferProgress,
    onCancel: () -> Unit,
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(dismissOnClickOutside = false),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 24.dp,
                        vertical = 24.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(
                    text = when (mode) {
                        TransferMode.COPY -> stringResource(R.string.copying_videos_in_progress)
                        TransferMode.MOVE -> stringResource(R.string.moving_videos_in_progress)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )

                ProgressSection(
                    label = progress.currentName.orEmpty(),
                    fraction = progress.currentFraction,
                )

                if (progress.totalFiles > 1) {
                    ProgressSection(
                        label = stringResource(
                            R.string.transfer_file_progress,
                            progress.currentIndex + 1,
                            progress.totalFiles,
                        ),
                        fraction = progress.overallFraction,
                    )
                }

                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.align(Alignment.End),
                ) { Text(text = stringResource(R.string.cancel)) }
            }
        }
    }
}

/**
 * A labelled progress bar. A null [fraction] renders an indeterminate bar with no percentage.
 */
@Composable
private fun ProgressSection(label: String, fraction: Float?) {
    val animatedFraction by animateFloatAsState(
        targetValue = fraction ?: 0f,
        label = "progress",
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(weight = 1f),
            )
            if (fraction != null) {
                Text(
                    text = "${(fraction * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val barModifier = Modifier
            .fillMaxWidth()
            .clip(shape = CircleShape)
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { animatedFraction },
                modifier = barModifier,
            )
        } else {
            LinearProgressIndicator(modifier = barModifier)
        }
    }
}

@Composable
private fun DeleteConfirmationDialog(
    modifier: Modifier = Modifier,
    selectionItems: Set<SelectionItem>,
    onConfirm: (Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val selectedVideos = selectionItems.filterIsInstance<SelectionItem.Video>()
    val selectedFolders = selectionItems.filterIsInstance<SelectionItem.Folder>()
    NextDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                text = when {
                    selectedVideos.isEmpty() -> when (selectedFolders.size) {
                        1 -> stringResource(R.string.delete_one_folder)

                        else -> stringResource(
                            R.string.delete_folders,
                            selectedFolders.size,
                        )
                    }

                    selectedFolders.isEmpty() -> when (selectedVideos.size) {
                        1 -> stringResource(R.string.delete_one_video)

                        else -> stringResource(
                            R.string.delete_videos,
                            selectedVideos.size,
                        )
                    }

                    else -> stringResource(
                        R.string.delete_items,
                        selectedFolders.size + selectedVideos.size,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(true) },
                modifier = modifier,
            ) {
                Text(text = stringResource(id = R.string.delete))
            }
        },
        dismissButton = { CancelButton(onClick = onCancel) },
        modifier = modifier,
        content = {
            Text(
                text = if ((selectedFolders.size + selectedVideos.size) == 1) {
                    stringResource(R.string.delete_item_info)
                } else {
                    stringResource(R.string.delete_items_info)
                },
                style = MaterialTheme.typography.titleSmall,
            )
        },
    )
}

@Composable
private fun PlaylistTargetDialog(
    playlists: List<PlaylistSummary>,
    state: AddToPlaylistState,
    onDismissRequest: () -> Unit,
    onPlaylistSelected: (Long) -> Unit,
    onCreatePlaylist: (String) -> Unit,
) {
    var showCreateDialog by rememberSaveable { mutableStateOf(value = false) }

    if (showCreateDialog) {
        var name by rememberSaveable { mutableStateOf(value = "") }
        val trimmedName = name.trim()
        NextDialog(
            onDismissRequest = {
                if (!state.isSaving) showCreateDialog = false
            },
            title = { Text(text = stringResource(R.string.create_new_playlist)) },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NextOutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(text = stringResource(R.string.playlist_name)) },
                        enabled = !state.isSaving,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorRes?.let { errorRes ->
                        Text(
                            text = stringResource(id = errorRes),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onCreatePlaylist(trimmedName) },
                    enabled = !state.isSaving && state.hasVideos && trimmedName.isNotEmpty(),
                    modifier = Modifier.tvFocusRing(),
                ) { Text(text = stringResource(R.string.create)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { if (!state.isSaving) showCreateDialog = false },
                    enabled = !state.isSaving,
                    modifier = Modifier.tvFocusRing(),
                ) { Text(text = stringResource(R.string.cancel)) }
            },
        )
        return
    }

    NextDialog(
        onDismissRequest = {
            if (!state.isSaving) onDismissRequest()
        },
        title = { Text(text = stringResource(R.string.choose_playlist)) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { showCreateDialog = true },
                    enabled = !state.isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusRing(),
                ) {
                    Icon(
                        NextIcons.Add,
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.create_new_playlist),
                        modifier = Modifier.weight(weight = 1f),
                    )
                }
                Text(
                    text = stringResource(R.string.existing_playlists),
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    if (playlists.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.no_playlists),
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    items(
                        items = playlists,
                        key = PlaylistSummary::id,
                    ) { playlist ->
                        TextButton(
                            onClick = { onPlaylistSelected(playlist.id) },
                            enabled = !state.isSaving && state.hasVideos,
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusRing(),
                        ) {
                            Icon(
                                imageVector = NextIcons.Playlist,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.size(8.dp))
                            Column(
                                modifier = Modifier.weight(weight = 1f),
                                horizontalAlignment = Alignment.Start,
                            ) {
                                Text(
                                    text = playlist.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.playlist_video_count,
                                        playlist.itemCount,
                                        playlist.itemCount,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                state.errorRes?.let { errorRes ->
                    Text(
                        text = stringResource(id = errorRes),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (state.isSaving) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                enabled = !state.isSaving,
                modifier = Modifier.tvFocusRing(),
            ) { Text(text = stringResource(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionActionsSheet(
    modifier: Modifier = Modifier,
    show: Boolean,
    contentFocusRequester: FocusRequester,
    showRenameAction: Boolean,
    showInfoAction: Boolean,
    /** False for a cloud selection: those actions only make sense on a real local file. */
    showTransferActions: Boolean,
    showDownloadAction: Boolean,
    onDownloadAction: () -> Unit,
    onRenameAction: () -> Unit,
    onCopyAction: () -> Unit,
    onMoveAction: () -> Unit,
    onInfoAction: () -> Unit,
    onDeleteAction: () -> Unit,
    showDeleteAction: Boolean,
) {
    val context = LocalContext.current
    val isTv = remember { context.isTelevision }
    val firstActionFocusRequester = remember { FocusRequester() }
    AnimatedVisibility(
        modifier = modifier.windowInsetsPadding(
            WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
        ),
        visible = show,
        enter = slideInVertically { it },
        exit = slideOutVertically { it },
    ) {
        val shape = MaterialTheme.shapes.largeIncreased.copy(
            bottomStart = ZeroCornerSize,
            bottomEnd = ZeroCornerSize,
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .fillMaxWidth()
                    .background(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = shape,
                    )
                    .clip(shape = shape)
                    .horizontalScroll(state = rememberScrollState())
                    .thenIf(condition = isTv) {
                        focusRestorer(fallback = firstActionFocusRequester).focusGroup()
                            .focusProperties { up = contentFocusRequester }
                    }
                    .navigationBarsPadding()
                    .padding(
                        horizontal = 8.dp,
                        vertical = 12.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (showDownloadAction) {
                    SelectionAction(
                        isTv = isTv,
                        imageVector = NextIcons.Download,
                        title = stringResource(R.string.action_download),
                        onClick = onDownloadAction,
                    )
                }
                if (showRenameAction) {
                    SelectionAction(
                        isTv = isTv,
                        imageVector = NextIcons.Edit,
                        title = stringResource(R.string.rename),
                        onClick = onRenameAction,
                    )
                }
                if (showTransferActions) {
                    SelectionAction(
                        isTv = isTv,
                        imageVector = NextIcons.Copy,
                        title = stringResource(R.string.copy),
                        onClick = onCopyAction,
                    )
                    SelectionAction(
                        isTv = isTv,
                        imageVector = NextIcons.Move,
                        title = stringResource(R.string.move),
                        onClick = onMoveAction,
                    )
                }
                if (showInfoAction) {
                    SelectionAction(
                        isTv = isTv,
                        imageVector = NextIcons.Info,
                        title = stringResource(id = R.string.info),
                        onClick = onInfoAction,
                    )
                }
                if (showDeleteAction) {
                    SelectionAction(
                        isTv = isTv,
                        imageVector = NextIcons.Delete,
                        title = stringResource(id = R.string.delete),
                        onClick = onDeleteAction,
                    )
                }
            }
        }
    }
}

@PreviewScreenSizes
@PreviewLightDark
@Composable
private fun MediaPickerScreenPreview(
    @PreviewParameter(VideoPickerPreviewParameterProvider::class)
    videos: List<Video>,
) {
    NextPlayerTheme {
        MediaPickerScreenContent(
            state = MediaPickerUiState(
                folderName = null,
                mediaDataState = DataState.Success(
                    value = MediaHolder(
                        folders = listOf(
                            Folder(
                                name = "Folder 1",
                                path = "/root/folder1",
                                dateModified = System.currentTimeMillis(),
                            ),
                            Folder(
                                name = "Folder 2",
                                path = "/root/folder2",
                                dateModified = System.currentTimeMillis(),
                            ),
                        ),
                        videos = videos,
                    ),
                ),
                preferences = ApplicationPreferences().copy(
                    mediaViewMode = MediaViewMode.FOLDER_TREE,
                    mediaLayoutMode = MediaLayoutMode.GRID,
                ),
            ),
        )
    }
}

@Preview
@Composable
private fun ButtonPreview() {
    Surface {
        TextIconToggleButton(
            text = "Title",
            icon = NextIcons.Title,
            onClick = {},
        )
    }
}

@DayNightPreview
@Composable
private fun MediaPickerNoVideosFoundPreview() {
    NextPlayerTheme {
        Surface {
            MediaPickerScreenContent(
                state = MediaPickerUiState(
                    folderName = null,
                    mediaDataState = DataState.Success(value = null),
                    preferences = ApplicationPreferences(),
                ),
            )
        }
    }
}

@DayNightPreview
@Composable
private fun MediaPickerLoadingPreview() {
    NextPlayerTheme {
        Surface {
            MediaPickerScreenContent(
                state = MediaPickerUiState(
                    folderName = null,
                    mediaDataState = DataState.Loading,
                    preferences = ApplicationPreferences(),
                ),
            )
        }
    }
}

@Composable
private fun SourceSwitcherRow(
    sources: List<PluginSource>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(
                horizontal = 16.dp,
                vertical = 4.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedId == null,
            onClick = { onSelect(null) },
            label = { Text(text = stringResource(id = R.string.source_openlist)) },
        )
        sources.forEach { source ->
            FilterChip(
                selected = selectedId == source.id,
                onClick = { onSelect(source.id) },
                label = { Text(text = source.name) },
            )
        }
    }
}
