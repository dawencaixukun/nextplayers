package dev.anilbeesetti.nextplayer.feature.videopicker.composables

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.anilbeesetti.nextplayer.core.domain.MediaHolder
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Folder
import dev.anilbeesetti.nextplayer.core.model.MediaLayoutMode
import dev.anilbeesetti.nextplayer.core.model.MediaViewMode
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.extensions.plus
import dev.anilbeesetti.nextplayer.feature.videopicker.state.ContinueRow
import dev.anilbeesetti.nextplayer.feature.videopicker.state.FeedRow
import dev.anilbeesetti.nextplayer.feature.videopicker.state.SelectionManager

private const val LOAD_MORE_THRESHOLD = 8

private fun shouldLoadMore(lastVisible: Int, itemCount: Int): Boolean =
    itemCount > 0 && lastVisible >= itemCount - LOAD_MORE_THRESHOLD

private fun columnsFor(widthDp: androidx.compose.ui.unit.Dp): Int =
    // 180dp per card: two full-width columns on a phone, so the poster is not a stamp.
    (widthDp / 180.dp).toInt().coerceIn(
        minimumValue = 2,
        maximumValue = 3,
    )

private val feedPadding = PaddingValues(
    horizontal = 8.dp,
    vertical = 8.dp,
)

/**
 * The home feed: cloud videos first, then local folders, then local videos.
 *
 * Every layout the quick-settings dialog offers is honoured here — list, grid and the staggered
 * waterfall — and cloud rows use the very same cards, field switches and sort order as the local
 * library. Folder rows only appear below the root so drill-down keeps working.
 */
@Composable
fun MediaWaterfallView(
    mediaHolder: MediaHolder,
    recentlyPlayedVideo: Video?,
    preferences: ApplicationPreferences,
    selectionManager: SelectionManager,
    contentPadding: PaddingValues = PaddingValues(),
    cloudRows: List<FeedRow> = emptyList(),
    cloudLoading: Boolean = false,
    cloudScanning: Boolean = false,
    /** Directories walked so far; a multi-minute scan must show it is making progress. */
    cloudScannedDirs: Int = 0,
    /** Partly watched cloud videos, shown as a strip above the grid. */
    continueRows: List<ContinueRow> = emptyList(),
    cloudError: String? = null,
    scrollToTopKey: Int = 0,
    thumbOverrides: Map<String, String> = emptyMap(),
    cloudFolders: List<Folder> = emptyList(),
    cloudFolderPath: String? = null,
    modifier: Modifier = Modifier,
    onFolderClick: (String) -> Unit = {},
    onVideoClick: (Uri) -> Unit = {},
    onCloudVideoClick: (Video) -> Unit = {},
    onCloudVideoLongClick: (Video) -> Unit = {},
    onLoadMoreCloud: () -> Unit = {},
    onCloudRefresh: () -> Unit = {},
    onCloudConfigure: () -> Unit = {},
    onCloudCancelScan: () -> Unit = {},
    onContinueClick: (Video) -> Unit = {},
    onCloudFolderClick: (String) -> Unit = {},
    onVideoLongClick: ((Video) -> Unit)? = null,
    /** The host pages its own rows (search hits), so local rows may trigger load-more. */
    localPaging: Boolean = false,
) {
    // Inside a cloud directory the local library is out of scope, otherwise both trees mix.
    val insideCloud = cloudFolderPath != null
    // FOLDERS is a directory browser, so the root shows folders only; FOLDER_TREE and VIDEOS
    // keep the cards below the folder rows. Drilled into a folder, every mode shows its videos.
    val foldersOnly = !insideCloud && preferences.mediaViewMode == MediaViewMode.FOLDERS
    val cloudVideos = remember(
        cloudRows,
        foldersOnly,
    ) {
        if (foldersOnly) emptyList() else cloudRows.filterIsInstance<FeedRow.Entry>()
    }
    // FOLDERS/FOLDER_TREE keep the drill-down rows; VIDEOS shows a flat video wall at the root.
    val folders = if (!insideCloud &&
        preferences.mediaViewMode != MediaViewMode.VIDEOS &&
        preferences.showLocalVideos
    ) {
        mediaHolder.folders
    } else {
        emptyList()
    }
    val localVideos =
        if (insideCloud || !preferences.showLocalVideos) emptyList() else mediaHolder.videos
    val itemCount = cloudFolders.size + cloudVideos.size + folders.size + localVideos.size

    when (preferences.mediaLayoutMode) {
        MediaLayoutMode.LIST -> ListFeed(
            cloudVideos = cloudVideos,
            folders = folders,
            localVideos = localVideos,
            itemCount = itemCount,
            preferences = preferences,
            selectionManager = selectionManager,
            recentlyPlayedVideo = recentlyPlayedVideo,
            contentPadding = contentPadding,
            cloudLoading = cloudLoading,
            cloudScanning = cloudScanning,
            cloudScannedDirs = cloudScannedDirs,
            continueRows = continueRows,
            cloudError = cloudError,
            scrollToTopKey = scrollToTopKey,
            thumbOverrides = thumbOverrides,
            modifier = Modifier.fillMaxSize(),
            onFolderClick = onFolderClick,
            onVideoClick = onVideoClick,
            onCloudVideoClick = onCloudVideoClick,
            onCloudVideoLongClick = onCloudVideoLongClick,
            onLoadMoreCloud = onLoadMoreCloud,
            localPaging = localPaging,
            onCloudRefresh = onCloudRefresh,
            onCloudConfigure = onCloudConfigure,
            onCloudCancelScan = onCloudCancelScan,
            onContinueClick = onContinueClick,
            onVideoLongClick = onVideoLongClick,
            cloudFolders = cloudFolders,
            onCloudFolderClick = onCloudFolderClick,
        )

        MediaLayoutMode.GRID -> GridFeed(
            cloudVideos = cloudVideos,
            folders = folders,
            localVideos = localVideos,
            itemCount = itemCount,
            preferences = preferences,
            selectionManager = selectionManager,
            recentlyPlayedVideo = recentlyPlayedVideo,
            contentPadding = contentPadding,
            cloudLoading = cloudLoading,
            cloudScanning = cloudScanning,
            cloudScannedDirs = cloudScannedDirs,
            continueRows = continueRows,
            cloudError = cloudError,
            scrollToTopKey = scrollToTopKey,
            thumbOverrides = thumbOverrides,
            modifier = Modifier.fillMaxSize(),
            onFolderClick = onFolderClick,
            onVideoClick = onVideoClick,
            onCloudVideoClick = onCloudVideoClick,
            onCloudVideoLongClick = onCloudVideoLongClick,
            onLoadMoreCloud = onLoadMoreCloud,
            localPaging = localPaging,
            onCloudRefresh = onCloudRefresh,
            onCloudConfigure = onCloudConfigure,
            onCloudCancelScan = onCloudCancelScan,
            onContinueClick = onContinueClick,
            onVideoLongClick = onVideoLongClick,
            cloudFolders = cloudFolders,
            onCloudFolderClick = onCloudFolderClick,
        )

        MediaLayoutMode.STAGGERED -> StaggeredFeed(
            cloudVideos = cloudVideos,
            folders = folders,
            localVideos = localVideos,
            itemCount = itemCount,
            preferences = preferences,
            selectionManager = selectionManager,
            recentlyPlayedVideo = recentlyPlayedVideo,
            contentPadding = contentPadding,
            cloudLoading = cloudLoading,
            cloudScanning = cloudScanning,
            cloudScannedDirs = cloudScannedDirs,
            continueRows = continueRows,
            cloudError = cloudError,
            scrollToTopKey = scrollToTopKey,
            thumbOverrides = thumbOverrides,
            modifier = Modifier.fillMaxSize(),
            onFolderClick = onFolderClick,
            onVideoClick = onVideoClick,
            onCloudVideoClick = onCloudVideoClick,
            onCloudVideoLongClick = onCloudVideoLongClick,
            onLoadMoreCloud = onLoadMoreCloud,
            localPaging = localPaging,
            onCloudRefresh = onCloudRefresh,
            onCloudConfigure = onCloudConfigure,
            onCloudCancelScan = onCloudCancelScan,
            onContinueClick = onContinueClick,
            onVideoLongClick = onVideoLongClick,
            cloudFolders = cloudFolders,
            onCloudFolderClick = onCloudFolderClick,
        )
    }
}

@Composable
private fun ListFeed(
    cloudVideos: List<FeedRow.Entry>,
    folders: List<Folder>,
    localVideos: List<Video>,
    itemCount: Int,
    preferences: ApplicationPreferences,
    selectionManager: SelectionManager,
    recentlyPlayedVideo: Video?,
    contentPadding: PaddingValues,
    cloudLoading: Boolean,
    cloudScanning: Boolean,
    cloudScannedDirs: Int,
    continueRows: List<ContinueRow>,
    cloudError: String?,
    scrollToTopKey: Int,
    thumbOverrides: Map<String, String>,
    modifier: Modifier,
    onFolderClick: (String) -> Unit,
    onVideoClick: (Uri) -> Unit,
    onCloudVideoClick: (Video) -> Unit,
    onCloudVideoLongClick: (Video) -> Unit,
    onLoadMoreCloud: () -> Unit,
    onCloudRefresh: () -> Unit,
    onCloudConfigure: () -> Unit,
    onCloudCancelScan: () -> Unit,
    onContinueClick: (Video) -> Unit,
    onVideoLongClick: ((Video) -> Unit)?,
    cloudFolders: List<Folder>,
    localPaging: Boolean,
    onCloudFolderClick: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    LaunchedEffect(
        listState,
        itemCount,
    ) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                // Only a cloud row can page the cloud feed. A local-only library would
                // otherwise ask for the next cloud page on every scroll frame.
                if ((cloudVideos.isNotEmpty() || cloudFolders.isNotEmpty() || localPaging) &&
                    shouldLoadMore(
                        last,
                        itemCount,
                    )
                ) {
                    onLoadMoreCloud()
                }
            }
    }
    LaunchedEffect(scrollToTopKey) {
        if (scrollToTopKey > 0) listState.scrollToItem(index = 0)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding + feedPadding,
        verticalArrangement = Arrangement.spacedBy(space = 4.dp),
    ) {
        if (cloudScanning) {
            item(key = "scan-progress") {
                ScanProgressBar(
                    scannedDirs = cloudScannedDirs,
                    onCancel = onCloudCancelScan,
                )
            }
        }
        items(
            count = cloudFolders.size,
            key = { index -> "cloud-folder-" + cloudFolders[index].path },
        ) { index ->
            FolderRow(
                folder = cloudFolders[index],
                index = index,
                lastIndex = cloudFolders.lastIndex,
                preferences = preferences,
                selectionManager = selectionManager,
                haptic = haptic,
                onOpen = onCloudFolderClick,
            )
        }
        items(
            count = cloudVideos.size,
            key = { index ->
                "cloud-" + cloudVideos[index].key
            },
        ) { index ->
            val row = cloudVideos[index]
            VideoListItem(
                video = row.video,
                isRecentlyPlayedVideo = false,
                preferences = preferences,
                thumbModel = row.thumb,
                isFirstItem = index == 0,
                isLastItem = index == cloudVideos.lastIndex,
                selected = selectionManager.isVideoSelected(video = row.video),
                onClick = {
                    if (selectionManager.isInSelectionMode) {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        selectionManager.toggleVideoSelection(video = row.video)
                    } else {
                        onCloudVideoClick(row.video)
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    selectionManager.toggleVideoSelection(video = row.video)
                },
            )
        }
        items(
            count = folders.size,
            key = { index -> "folder-" + folders[index].path },
        ) { index ->
            FolderRow(
                folder = folders[index],
                index = index,
                lastIndex = folders.lastIndex,
                preferences = preferences,
                selectionManager = selectionManager,
                haptic = haptic,
                onOpen = onFolderClick,
            )
        }
        items(
            count = localVideos.size,
            key = { index -> "video-" + localVideos[index].uriString },
        ) { index ->
            val video = localVideos[index]
            VideoListItem(
                video = video,
                isRecentlyPlayedVideo = video.path == recentlyPlayedVideo?.path,
                preferences = preferences,
                thumbModel = thumbOverrides[video.path] ?: video.uriString,
                selected = selectionManager.isVideoSelected(video = video),
                isFirstItem = index == 0,
                isLastItem = index == localVideos.lastIndex,
                onClick = {
                    if (selectionManager.isInSelectionMode) {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        selectionManager.toggleVideoSelection(video = video)
                    } else {
                        onVideoClick(video.uriString.toUri())
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (onVideoLongClick != null) {
                        onVideoLongClick(video)
                    } else {
                        selectionManager.toggleVideoSelection(video = video)
                    }
                },
            )
        }
        item(key = "cloud-status") {
            CloudStatus(
                loading = cloudLoading,
                error = cloudError,
                onRefresh = onCloudRefresh,
                onConfigure = onCloudConfigure,
            )
        }
    }
}

@Composable
private fun GridFeed(
    cloudVideos: List<FeedRow.Entry>,
    folders: List<Folder>,
    localVideos: List<Video>,
    itemCount: Int,
    preferences: ApplicationPreferences,
    selectionManager: SelectionManager,
    recentlyPlayedVideo: Video?,
    contentPadding: PaddingValues,
    cloudLoading: Boolean,
    cloudScanning: Boolean,
    cloudScannedDirs: Int,
    continueRows: List<ContinueRow>,
    cloudError: String?,
    scrollToTopKey: Int,
    thumbOverrides: Map<String, String>,
    modifier: Modifier,
    onFolderClick: (String) -> Unit,
    onVideoClick: (Uri) -> Unit,
    onCloudVideoClick: (Video) -> Unit,
    onCloudVideoLongClick: (Video) -> Unit,
    onLoadMoreCloud: () -> Unit,
    onCloudRefresh: () -> Unit,
    onCloudConfigure: () -> Unit,
    onCloudCancelScan: () -> Unit,
    onContinueClick: (Video) -> Unit,
    onVideoLongClick: ((Video) -> Unit)?,
    cloudFolders: List<Folder>,
    localPaging: Boolean,
    onCloudFolderClick: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val gridState = rememberLazyGridState()

    LaunchedEffect(
        gridState,
        itemCount,
    ) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                // Only a cloud row can page the cloud feed. A local-only library would
                // otherwise ask for the next cloud page on every scroll frame.
                if ((cloudVideos.isNotEmpty() || cloudFolders.isNotEmpty() || localPaging) &&
                    shouldLoadMore(
                        last,
                        itemCount,
                    )
                ) {
                    onLoadMoreCloud()
                }
            }
    }
    LaunchedEffect(scrollToTopKey) {
        if (scrollToTopKey > 0) gridState.scrollToItem(index = 0)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columnsFor(maxWidth)),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + feedPadding,
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            verticalArrangement = Arrangement.spacedBy(space = 8.dp),
        ) {
            if (cloudScanning) {
                item(
                    key = "scan-progress",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    ScanProgressBar(
                        scannedDirs = cloudScannedDirs,
                        onCancel = onCloudCancelScan,
                    )
                }
            }
            items(
                count = cloudFolders.size,
                key = { index -> "cloud-folder-" + cloudFolders[index].path },
                span = { GridItemSpan(maxLineSpan) },
            ) { index ->
                FolderRow(
                    folder = cloudFolders[index],
                    index = index,
                    lastIndex = cloudFolders.lastIndex,
                    preferences = preferences,
                    selectionManager = selectionManager,
                    haptic = haptic,
                    onOpen = onCloudFolderClick,
                )
            }
            items(
                count = cloudVideos.size,
                key = { index -> "cloud-" + cloudVideos[index].key },
            ) { index ->
                val row = cloudVideos[index]
                VideoStaggeredItem(
                    video = row.video,
                    thumbModel = row.thumb,
                    rotation = row.rotation,
                    // A cloud listing has no playback state of its own; the index repository
                    // merges the saved resume point into the row, so the same progress bar the
                    // local cards draw works here too.
                    progress = row.video.playedPercentage,
                    selected = selectionManager.isVideoSelected(video = row.video),
                    preferences = preferences,
                    uniform = true,
                    onClick = {
                        if (selectionManager.isInSelectionMode) {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            selectionManager.toggleVideoSelection(video = row.video)
                        } else {
                            onCloudVideoClick(row.video)
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectionManager.toggleVideoSelection(video = row.video)
                    },
                )
            }
            items(
                count = folders.size,
                key = { index -> "folder-" + folders[index].path },
                span = { GridItemSpan(maxLineSpan) },
            ) { index ->
                FolderRow(
                    folder = folders[index],
                    index = index,
                    lastIndex = folders.lastIndex,
                    preferences = preferences,
                    selectionManager = selectionManager,
                    haptic = haptic,
                    onOpen = onFolderClick,
                )
            }
            items(
                count = localVideos.size,
                key = { index -> "video-" + localVideos[index].uriString },
            ) { index ->
                val video = localVideos[index]
                VideoStaggeredItem(
                    video = video,
                    thumbModel = thumbOverrides[video.path] ?: video.uriString,
                    progress = video.playedPercentage,
                    selected = selectionManager.isVideoSelected(video = video),
                    isRecentlyPlayed = video.path == recentlyPlayedVideo?.path,
                    preferences = preferences,
                    uniform = true,
                    onClick = {
                        if (selectionManager.isInSelectionMode) {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            selectionManager.toggleVideoSelection(video = video)
                        } else {
                            onVideoClick(video.uriString.toUri())
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (onVideoLongClick != null) {
                            onVideoLongClick(video)
                        } else {
                            selectionManager.toggleVideoSelection(video = video)
                        }
                    },
                )
            }
            item(
                key = "cloud-status",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                CloudStatus(
                    loading = cloudLoading,
                    error = cloudError,
                    onRefresh = onCloudRefresh,
                    onConfigure = onCloudConfigure,
                )
            }
        }
    }
}

@Composable
private fun StaggeredFeed(
    cloudVideos: List<FeedRow.Entry>,
    folders: List<Folder>,
    localVideos: List<Video>,
    itemCount: Int,
    preferences: ApplicationPreferences,
    selectionManager: SelectionManager,
    recentlyPlayedVideo: Video?,
    contentPadding: PaddingValues,
    cloudLoading: Boolean,
    cloudScanning: Boolean,
    cloudScannedDirs: Int,
    continueRows: List<ContinueRow>,
    cloudError: String?,
    scrollToTopKey: Int,
    thumbOverrides: Map<String, String>,
    modifier: Modifier,
    onFolderClick: (String) -> Unit,
    onVideoClick: (Uri) -> Unit,
    onCloudVideoClick: (Video) -> Unit,
    onCloudVideoLongClick: (Video) -> Unit,
    onLoadMoreCloud: () -> Unit,
    onCloudRefresh: () -> Unit,
    onCloudConfigure: () -> Unit,
    onCloudCancelScan: () -> Unit,
    onContinueClick: (Video) -> Unit,
    onVideoLongClick: ((Video) -> Unit)?,
    cloudFolders: List<Folder>,
    localPaging: Boolean,
    onCloudFolderClick: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val gridState = rememberLazyStaggeredGridState()

    LaunchedEffect(
        gridState,
        itemCount,
    ) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                // Only a cloud row can page the cloud feed. A local-only library would
                // otherwise ask for the next cloud page on every scroll frame.
                if ((cloudVideos.isNotEmpty() || cloudFolders.isNotEmpty() || localPaging) &&
                    shouldLoadMore(
                        last,
                        itemCount,
                    )
                ) {
                    onLoadMoreCloud()
                }
            }
    }
    LaunchedEffect(scrollToTopKey) {
        if (scrollToTopKey > 0) gridState.scrollToItem(index = 0)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(columnsFor(maxWidth)),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + feedPadding,
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            verticalItemSpacing = 8.dp,
        ) {
            if (cloudScanning) {
                item(
                    key = "scan-progress",
                    span = StaggeredGridItemSpan.FullLine,
                ) {
                    ScanProgressBar(
                        scannedDirs = cloudScannedDirs,
                        onCancel = onCloudCancelScan,
                    )
                }
            }
            items(
                count = cloudFolders.size,
                key = { index -> "cloud-folder-" + cloudFolders[index].path },
                span = { StaggeredGridItemSpan.FullLine },
            ) { index ->
                FolderRow(
                    folder = cloudFolders[index],
                    index = index,
                    lastIndex = cloudFolders.lastIndex,
                    preferences = preferences,
                    selectionManager = selectionManager,
                    haptic = haptic,
                    onOpen = onCloudFolderClick,
                )
            }
            items(
                count = cloudVideos.size,
                key = { index -> "cloud-" + cloudVideos[index].key },
            ) { index ->
                val row = cloudVideos[index]
                VideoStaggeredItem(
                    video = row.video,
                    thumbModel = row.thumb,
                    rotation = row.rotation,
                    progress = row.video.playedPercentage,
                    selected = selectionManager.isVideoSelected(video = row.video),
                    preferences = preferences,
                    onClick = {
                        if (selectionManager.isInSelectionMode) {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            selectionManager.toggleVideoSelection(video = row.video)
                        } else {
                            onCloudVideoClick(row.video)
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectionManager.toggleVideoSelection(video = row.video)
                    },
                )
            }
            items(
                count = folders.size,
                key = { index -> "folder-" + folders[index].path },
            ) { index ->
                FolderRow(
                    folder = folders[index],
                    index = index,
                    lastIndex = folders.lastIndex,
                    preferences = preferences,
                    selectionManager = selectionManager,
                    haptic = haptic,
                    onOpen = onFolderClick,
                )
            }
            items(
                count = localVideos.size,
                key = { index -> "video-" + localVideos[index].uriString },
            ) { index ->
                val video = localVideos[index]
                VideoStaggeredItem(
                    video = video,
                    thumbModel = thumbOverrides[video.path] ?: video.uriString,
                    progress = video.playedPercentage,
                    selected = selectionManager.isVideoSelected(video = video),
                    isRecentlyPlayed = video.path == recentlyPlayedVideo?.path,
                    preferences = preferences,
                    onClick = {
                        if (selectionManager.isInSelectionMode) {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            selectionManager.toggleVideoSelection(video = video)
                        } else {
                            onVideoClick(video.uriString.toUri())
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (onVideoLongClick != null) {
                            onVideoLongClick(video)
                        } else {
                            selectionManager.toggleVideoSelection(video = video)
                        }
                    },
                )
            }
            item(
                key = "cloud-status",
                span = StaggeredGridItemSpan.FullLine,
            ) {
                CloudStatus(
                    loading = cloudLoading,
                    error = cloudError,
                    onRefresh = onCloudRefresh,
                    onConfigure = onCloudConfigure,
                )
            }
        }
    }
}

/**
 * Scan status row.
 *
 * A full scan of a large library walks hundreds of directories, so an indeterminate line is not
 * enough: the row names the current count and offers a way out instead of leaving the user
 * waiting for a spinner that has no end.
 */
@Composable
private fun ScanProgressBar(scannedDirs: Int, onCancel: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color.Transparent,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (scannedDirs > 0) {
                    stringResource(
                        R.string.cloud_scanning_scanned_dirs,
                        scannedDirs,
                    )
                } else {
                    stringResource(R.string.cloud_scanning)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun FolderRow(
    folder: Folder,
    index: Int,
    lastIndex: Int,
    preferences: ApplicationPreferences,
    selectionManager: SelectionManager,
    haptic: HapticFeedback,
    onOpen: (String) -> Unit,
) {
    FolderItem(
        folder = folder,
        isRecentlyPlayedFolder = false,
        preferences = preferences,
        selected = selectionManager.isFolderSelected(folder = folder),
        isFirstItem = index == 0,
        isLastItem = index == lastIndex,
        onClick = {
            if (selectionManager.isInSelectionMode) {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                selectionManager.toggleFolderSelection(folder = folder)
            } else {
                onOpen(folder.path)
            }
        },
        onLongClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            selectionManager.toggleFolderSelection(folder = folder)
        },
    )
}

/**
 * Cloud status footer.
 *
 * Silent while everything works: an idle library should not end with a permanent
 * rescan / OpenList connection settings row, so the controls only appear when there is something
 * to fix.
 */
@Composable
private fun CloudStatus(
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onConfigure: () -> Unit,
) {
    if (loading) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }
    if (error == null) {
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = stringResource(R.string.cloud_status_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = error,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onRefresh) { Text(stringResource(R.string.cloud_rescan)) }
        TextButton(onClick = onConfigure) {
            Text(stringResource(R.string.cloud_connection_settings))
        }
    }
}

/**
 * Home "continue watching" strip.
 *
 * The feed sorts a 36k-item library by title, so a half-watched episode would otherwise be
 * impossible to find again. This row is the one place that ignores the sort order and shows what
 * the user was in the middle of, newest first.
 */
@Composable
private fun ContinueStrip(rows: List<ContinueRow>, onClick: (Video) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = stringResource(R.string.cloud_continue_watching),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(
                start = 4.dp,
                bottom = 6.dp,
            ),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) {
            items(
                count = rows.size,
                key = { index -> rows[index].video.path },
            ) { index ->
                val row = rows[index]
                ContinueCard(
                    row = row,
                    onClick = { onClick(row.video) },
                )
            }
        }
    }
}

@Composable
private fun ContinueCard(row: ContinueRow, onClick: () -> Unit) {
    val progress = row.video.playedPercentage
    Column(
        modifier = Modifier
            .width(160.dp)
            .clip(shape = MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio = 16f / 9f)
                .clip(shape = MaterialTheme.shapes.medium)
                .background(color = MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)),
        ) {
            var thumbBlocked by remember { mutableStateOf(false) }
            if (row.thumb != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context = LocalContext.current)
                        .data(row.thumb)
                        .crossfade(enable = true)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { state ->
                        thumbBlocked = isCleartextBlocked(state.result.throwable)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (thumbBlocked) BlockedThumbnailOverlay()
            if (progress != null) {
                Box(
                    modifier = Modifier
                        .height(3.dp)
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(color = MaterialTheme.colorScheme.secondaryContainer),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = progress)
                            .fillMaxHeight()
                            .background(color = MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        Text(
            text = row.video.displayName,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                top = 4.dp,
                start = 2.dp,
                end = 2.dp,
            ),
        )
    }
}
