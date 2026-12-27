package dev.anilbeesetti.nextplayer

import coil3.intercept.Interceptor
import coil3.request.ImageResult
import dev.anilbeesetti.nextplayer.core.common.net.CleartextPolicy

/**
 * Refuses http images from hosts the user never declared.
 *
 * The platform permits cleartext because the OpenList server is entered at runtime, so every
 * request is checked here instead. The API clients and [CipherInterceptor] check their own URLs;
 * this one covers plain Coil fetches such as remote thumbnails.
 */
class CleartextInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val data = chain.request.data
        if (data is String) {
            CleartextPolicy.requireAllowed(data)
        }
        return chain.proceed()
    }
}
