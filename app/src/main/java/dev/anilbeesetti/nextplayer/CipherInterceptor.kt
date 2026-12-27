package dev.anilbeesetti.nextplayer

import android.util.Base64
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import dev.anilbeesetti.nextplayer.core.common.net.CleartextPolicy
import java.io.File
import java.net.URL
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * Decrypts plugin images that are encrypted at rest by the site
 * (AES-128-CBC over the raw bytes, base64-encoded). The key/iv/host mapping
 * comes from each installed plugin's manifest.json:
 * `imageCipherKey`, `imageCipherIv`, `imageCipherHosts`.
 */
class CipherInterceptor(private val filesDir: File) : Interceptor {

    private val ciphers: Map<String, Pair<String, String>> by lazy { load(filesDir) }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val data = chain.request.data
        if (data is String) {
            val host = runCatching { URL(data).host }.getOrNull()
            val cipher = host?.let { ciphers[it] }
            if (cipher != null) {
                // A cached copy may already be plain (the interceptor ran before the
                // result was cached); fall back to the original data instead of failing.
                val plain = runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        decrypt(
                            fetch(data),
                            cipher.first,
                            cipher.second,
                        )
                    }
                }.onFailure {
                    android.util.Log.d(
                        "NpCipher",
                        "decrypt fail: " + it,
                    )
                }.getOrNull()
                    ?: return chain.proceed()
                return chain.withRequest(chain.request.newBuilder().data(plain).build()).proceed()
            }
        }
        return chain.proceed()
    }

    private fun fetch(url: String): ByteArray {
        CleartextPolicy.requireAllowed(url)
        val conn = URL(url).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 30_000
        conn.readTimeout = 30_000
        return conn.inputStream.use { it.readBytes() }.also { conn.disconnect() }
    }

    private fun decrypt(data: ByteArray, key: String, iv: String): ByteArray {
        // The served payload is the raw AES ciphertext; some CDNs wrap it in base64.
        return try {
            aes(
                data,
                key,
                iv,
            )
        } catch (e: BadPaddingException) {
            aes(
                Base64.decode(
                    data,
                    Base64.DEFAULT,
                ),
                key,
                iv,
            )
        }
    }

    private fun aes(data: ByteArray, key: String, iv: String): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(
                key.toByteArray(Charsets.UTF_8),
                "AES",
            ),
            IvParameterSpec(iv.toByteArray(Charsets.UTF_8)),
        )
        return cipher.doFinal(data)
    }

    private fun load(filesDir: File): Map<String, Pair<String, String>> =
        filesDir.resolve("plugins").listFiles()
            ?.flatMap { dir ->
                val manifest =
                    dir.resolve("manifest.json").takeIf(File::exists) ?: return@flatMap emptyList()
                val json = runCatching { JSONObject(manifest.readText()) }.getOrNull()
                    ?: return@flatMap emptyList()
                val key = json.optString("imageCipherKey").takeIf { it.isNotEmpty() }
                    ?: return@flatMap emptyList()
                val iv = json.optString("imageCipherIv").takeIf { it.isNotEmpty() } ?: key
                val hosts = json.optJSONArray("imageCipherHosts") ?: return@flatMap emptyList()
                CleartextPolicy.declareBaseUrl(json.optString("baseUrl"))
                (0 until hosts.length()).map { index ->
                    val host = hosts.optString(index)
                    CleartextPolicy.declareHost(host)
                    host to (key to iv)
                }
            }
            ?.toMap()
            ?: emptyMap()
}
