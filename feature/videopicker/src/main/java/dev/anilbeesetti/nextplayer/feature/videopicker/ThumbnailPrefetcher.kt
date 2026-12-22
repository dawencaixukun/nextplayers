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

    /**
     * Downloads cloud poster images into the local disk cache ahead of scrolling.
     * Keyed by cloud path (the same key the cards use), so the signed URL rotating
     * later does not invalidate what is already on disk. Survives app restarts;
     * only clearing app data or uninstalling removes it.
     */
    fun prefetchCloud(thumbs: List<Pair<String, String>>) {
        if (thumbs.isEmpty()) return
        val imageLoader = SingletonImageLoader.get(context)
        thumbs.forEach { (path, url) ->
            if (!url.startsWith("http") || !prefetched.add("thumb:" + path)) return@forEach
            val request = ImageRequest.Builder(context)
                .data(url)
                .diskCacheKey("thumb:" + path)
                .memoryCacheKey("thumb:" + path)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build()
            imageLoader.enqueue(request = request)
        }
    }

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
