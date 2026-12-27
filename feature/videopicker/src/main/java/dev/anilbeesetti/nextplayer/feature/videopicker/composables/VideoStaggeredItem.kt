package dev.anilbeesetti.nextplayer.feature.videopicker.composables

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons

private const val MIN_COVER_RATIO = 0.5f
private const val MAX_COVER_RATIO = 2.4f
private const val UNIFORM_COVER_RATIO = 16f / 9f

/** Clamps extreme source ratios so one outlier cannot break the staggered rhythm. */
fun coverAspectRatio(width: Int, height: Int, rotation: Int = 0): Float {
    if (width <= 0 || height <= 0) return UNIFORM_COVER_RATIO
    val swap = rotation % 180 != 0
    val w = if (swap) height else width
    val h = if (swap) width else height
    return (w.toFloat() / h.toFloat()).coerceIn(
        MIN_COVER_RATIO,
        MAX_COVER_RATIO,
    )
}

private fun qualityLabel(video: Video): String {
    // Short side is the real quality indicator: a 1080x1920 portrait clip is 1080P, not 2K.
    val ratio = if (video.width > 0 && video.height > 0) {
        minOf(
            video.width,
            video.height,
        )
    } else {
        video.height
    }
    val quality = when {
        ratio >= 2160 -> "4K"
        ratio >= 1440 -> "1440P"
        ratio >= 1080 -> "1080P"
        ratio >= 720 -> "720P"
        ratio > 0 -> ratio.toString() + "P"
        else -> video.format?.take(4)?.uppercase().orEmpty()
    }
    return if (quality.isBlank()) "" else quality
}

/**
 * One video card.
 *
 * [preferences] drives the same field switches the list/grid items honour (thumbnail, duration,
 * resolution, size, extension, path, played progress), so the cloud waterfall and the local
 * library respond to the quick-settings dialog identically. [uniform] forces a fixed 16:9 cover
 * for the grid layout while the staggered layout keeps each clip's real aspect ratio.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoStaggeredItem(
    video: Video,
    thumbModel: Any?,
    rotation: Int = 0,
    progress: Float? = null,
    metaText: String? = null,
    selected: Boolean = false,
    isRecentlyPlayed: Boolean = false,
    preferences: ApplicationPreferences? = null,
    uniform: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val shape = MaterialTheme.shapes.medium
    val showThumbnail = preferences?.showThumbnailField ?: true
    val showDuration = preferences?.showDurationField ?: true
    val showResolution = preferences?.showResolutionField ?: true
    val showSize = preferences?.showSizeField ?: true
    val showExtension = preferences?.showExtensionField ?: false
    val showPath = preferences?.showPathField ?: false
    val showProgress = preferences?.showPlayedProgress ?: true
    val title = if (showExtension) video.nameWithExtension else video.displayName

    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(
                if (selected) {
                    Modifier.border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = shape,
                    )
                } else {
                    Modifier
                },
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(
                    if (uniform) {
                        UNIFORM_COVER_RATIO
                    } else {
                        coverAspectRatio(
                            video.width,
                            video.height,
                            rotation,
                        )
                    },
                )
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)),
        ) {
            Icon(
                imageVector = NextIcons.Video,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.surfaceColorAtElevation(100.dp),
                modifier = Modifier.align(Alignment.Center).fillMaxSize(0.35f),
            )
            var thumbBlocked by remember { mutableStateOf(false) }
            if (thumbModel != null && showThumbnail) {
                AsyncImage(
                    model = ImageRequest.Builder(context = context)
                        .data(thumbModel)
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
            if (selected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                )
            }
            val quality = qualityLabel(video)
            if (quality.isNotBlank() && showResolution) {
                InfoChip(
                    text = quality,
                    modifier = Modifier.padding(6.dp).align(Alignment.TopStart),
                    backgroundColor = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White,
                    shape = MaterialTheme.shapes.extraSmall,
                )
            }
            if (video.formattedDuration.isNotBlank() && showDuration) {
                InfoChip(
                    text = video.formattedDuration,
                    modifier = Modifier.padding(6.dp).align(Alignment.BottomEnd),
                    backgroundColor = Color.Black.copy(alpha = 0.6f),
                    contentColor = Color.White,
                    shape = CircleShape,
                )
            }
            if (progress != null && progress > 0f && showProgress) {
                Box(
                    modifier = Modifier
                        .height(2.dp)
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                ) {
                    Box(
                        Modifier.fillMaxSize().background(
                            MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(
                                fraction = progress.coerceIn(
                                    0f,
                                    1f,
                                ),
                            )
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        Text(
            text = title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
            color = if (isRecentlyPlayed) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(
                start = 8.dp,
                end = 8.dp,
                top = 6.dp,
            ),
        )
        val meta = metaText ?: listOfNotNull(
            video.formattedFileSize.takeIf { showSize && it.isNotBlank() },
            video.format?.takeIf { it.isNotBlank() },
        ).joinToString(separator = " · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = 8.dp,
                    end = 8.dp,
                    top = 2.dp,
                ),
            )
        }
        if (showPath && video.parentPath.isNotBlank()) {
            Text(
                text = video.parentPath,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = 8.dp,
                    end = 8.dp,
                    top = 2.dp,
                ),
            )
        }
        Row(Modifier.height(8.dp)) {}
    }
}
