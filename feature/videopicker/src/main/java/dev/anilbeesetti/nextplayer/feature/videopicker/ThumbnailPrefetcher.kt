package dev.anilbeesetti.nextplayer.feature.videopicker

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import org.koin.core.annotation.Factory

/**
 * Warms the Coil disk cache with video thumbnails so the grid does not pay the
 * frame-extraction cost while the user is already scrolling.
 */
@Factory
class ThumbnailPrefetcher(private val context: Context) {

    private val prefetched = mutableSetOf<String>()

    fun prefetch(uris: List<String>) {
        if (uris.isEmpty()) return
        val imageLoader = SingletonImageLoader.get(context)
        uris.forEach { uri ->
            // Only local media; remote urls would pull video bytes over the network.
            val isLocal = uri.startsWith("content://") || uri.startsWith("file://")
            if (!isLocal || !prefetched.add(uri)) return@forEach
            val request = ImageRequest.Builder(context)
                .data(uri)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build()
            imageLoader.enqueue(request = request)
        }
    }
}
