package dev.anilbeesetti.nextplayer.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import dev.anilbeesetti.nextplayer.feature.player.utils.PlayerApi
import dev.anilbeesetti.nextplayer.feature.videopicker.navigation.mediaPickerEntry
import dev.anilbeesetti.nextplayer.feature.videopicker.navigation.navigateToMediaPickerScreen
import dev.anilbeesetti.nextplayer.feature.videopicker.navigation.navigateToSearch
import dev.anilbeesetti.nextplayer.feature.videopicker.navigation.searchEntry
import dev.anilbeesetti.nextplayer.settings.navigation.navigateToSettings

fun EntryProviderScope<NavKey>.mediaNavGraph(context: Context, backStack: NavBackStack<NavKey>) {
    mediaPickerEntry(
        onNavigateUp = { backStack.removeLastIfNotRoot() },
        onPlayVideo = { uri -> context.startPlayback(uri = uri) },
        onPlayVideos = { uris -> context.startPlayback(uris = uris) },
        onFolderClick = backStack::navigateToMediaPickerScreen,
        onSettingsClick = backStack::navigateToSettings,
        onSearchClick = backStack::navigateToSearch,
        onPlayStream = { uri, headers, mimeType, userAgent ->
            context.startPlayback(
                uri = uri,
                headers = headers,
                mimeType = mimeType,
                userAgent = userAgent,
            )
        },
    )

    searchEntry(
        onNavigateUp = { backStack.removeLastIfNotRoot() },
        onPlayVideo = { uri -> context.startPlayback(uri = uri) },
        onFolderClick = backStack::navigateToMediaPickerScreen,
        onPlayStream = { uri, headers, mimeType, userAgent ->
            context.startPlayback(
                uri = uri,
                headers = headers,
                mimeType = mimeType,
                userAgent = userAgent,
            )
        },
    )
}

internal fun Context.startPlayback(
    uri: Uri,
    grantReadPermission: Boolean = false,
    headers: Map<String, String> = emptyMap(),
    mimeType: String? = null,
    userAgent: String? = null,
) {
    startPlayback(
        uri = uri,
        playlist = null,
        grantReadPermission = grantReadPermission,
        headers = headers,
        mimeType = mimeType,
        userAgent = userAgent,
    )
}

internal fun Context.startPlayback(
    uris: List<Uri>,
    startUri: Uri? = null,
    grantReadPermission: Boolean = false,
) {
    val uri = startUri?.takeIf(predicate = uris::contains) ?: uris.firstOrNull() ?: return
    startPlayback(
        uri = uri,
        playlist = uris,
        grantReadPermission = grantReadPermission,
    )
}

private fun Context.startPlayback(
    uri: Uri,
    playlist: List<Uri>?,
    grantReadPermission: Boolean,
    headers: Map<String, String> = emptyMap(),
    mimeType: String? = null,
    userAgent: String? = null,
) {
    if (grantReadPermission) {
        (playlist ?: listOf(element = uri)).forEach {
            grantUriPermission(
                packageName,
                it,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
    val intent = Intent(
        this,
        PlayerActivity::class.java,
    ).apply {
        action = Intent.ACTION_VIEW
        // setData() and setType() clear each other, so both must be applied together.
        if (mimeType.isNullOrBlank()) {
            data = uri
        } else {
            setDataAndType(
                uri,
                mimeType,
            )
        }
        playlist?.let {
            putExtra(
                "video_list_is_explicit",
                true,
            )
            putParcelableArrayListExtra(
                PlayerApi.API_PLAYLIST,
                ArrayList(it),
            )
        }
        val playbackHeaders = LinkedHashMap<String, String>()
        headers.forEach { (name, value) ->
            if (userAgent == null || !name.equals(
                    "User-Agent",
                    ignoreCase = true,
                )
            ) {
                playbackHeaders[name] = value
            }
        }
        if (!userAgent.isNullOrBlank()) playbackHeaders["User-Agent"] = userAgent
        if (playbackHeaders.isNotEmpty()) {
            val pairs = ArrayList<String>(playbackHeaders.size * 2)
            playbackHeaders.forEach { (name, value) ->
                pairs.add(name)
                pairs.add(value)
            }
            putExtra(
                "headers",
                pairs.toTypedArray(),
            )
        }
        if (grantReadPermission) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(intent)
}
