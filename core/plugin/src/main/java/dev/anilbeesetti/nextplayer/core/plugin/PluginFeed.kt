package dev.anilbeesetti.nextplayer.core.plugin

import dev.anilbeesetti.nextplayer.core.common.net.CleartextPolicy
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import org.json.JSONObject

/** Resolved playback source of a stream endpoint row. */
data class PluginStream(
    val url: String,
    val mimeType: String?,
    val headers: Map<String, String>,
    val userAgent: String?,
)

data class PluginPage(val items: List<PluginItem>, val hasMore: Boolean)

private const val DEFAULT_UA =
    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"

/**
 * One installed plugin: manifest + endpoints.json, resolved over plain HTTP.
 * All network calls run synchronously; callers must be off the main thread.
 */
class PluginFeed(private val dir: File) {

    val meta: PluginMeta = PluginMeta.fromJson(
        JSONObject(
            File(
                dir,
                "manifest.json",
            ).readText(),
        ),
    )
    private val endpoints = JSONObject(
        File(
            dir,
            "endpoints.json",
        ).readText(),
    )
    init {
        // The plugin's own base URL is the only origin it may reach over http.
        CleartextPolicy.declareBaseUrl(meta.baseUrl)
    }

    fun home(): PluginPage = callEndpoint(
        "home",
        emptyMap(),
    )

    fun browse(path: String, page: Int): PluginPage = callEndpoint(
        "browse",
        mapOf(
            "path" to path,
            "page" to page.toString(),
        ),
    )

    fun search(query: String, page: Int): PluginPage = callEndpoint(
        "search",
        mapOf(
            "query" to query,
            "page" to page.toString(),
        ),
    )

    /** Resolves the playback URL of one entry; null when the plugin has no stream endpoint. */
    fun stream(path: String): PluginStream? {
        if (!endpoints.has("stream")) return null
        val fields = fetchFields(
            "stream",
            mapOf("path" to path),
        )
        val url = fields["url"] as? String ?: ""
        if (url.isEmpty()) return null
        CleartextPolicy.requireAllowed(url)
        val headers = sanitizeHeaders(fields["headers"] as? JSONObject)
        val explicitUserAgent = (fields["userAgent"] as? String)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && isValidHeaderValue(it) }
        val headerUserAgent = headers.entries
            .firstOrNull { entry ->
                entry.key.equals(
                    "User-Agent",
                    ignoreCase = true,
                )
            }
            ?.value
        val mimeType = (fields["mimeType"] as? String)
            ?.trim()
            ?.takeIf { MIME_TYPE.matches(it) }
        return PluginStream(
            url = url,
            mimeType = mimeType,
            headers = headers,
            userAgent = explicitUserAgent ?: headerUserAgent,
        )
    }

    /** Keeps only headers the player may set, dropping connection-managed and malformed entries. */
    private fun sanitizeHeaders(raw: JSONObject?): Map<String, String> {
        if (raw == null) return emptyMap()
        val headers = LinkedHashMap<String, String>()
        for (name in raw.keys()) {
            if (name.lowercase() in FORBIDDEN_HEADERS) continue
            if (!isValidHeaderName(name)) continue
            val value = raw.optString(name)
            if (!isValidHeaderValue(value)) continue
            headers[name] = value
        }
        return headers
    }

    private fun isValidHeaderName(name: String): Boolean =
        name.isNotEmpty() && name.all { it in TOKEN_CHARS }

    private fun isValidHeaderValue(value: String): Boolean =
        value.none { it < ' ' || it == '\u007f' }

    private fun callEndpoint(name: String, params: Map<String, String>): PluginPage {
        val endpoint =
            endpoints.optJSONObject(name)
                ?: throw IllegalStateException("endpoint missing: " + name)
        val request = endpoint.optJSONObject("request") ?: JSONObject()
        val url = EndpointEvaluator.buildUrl(
            meta.baseUrl,
            request,
            params,
        )
        val body = httpGet(
            url,
            request,
            name,
        )
        val response = endpoint.optJSONObject("response") ?: JSONObject()
        val result = EndpointEvaluator.evaluate(
            response,
            body,
            params + mapOf("baseUrl" to meta.baseUrl),
        )
        return PluginPage(
            result.items,
            // home is a single page; nextPage only applies to browse and search.
            if (name == "home") false else result.hasMore,
        )
    }

    private fun fetchFields(name: String, params: Map<String, String>): Map<String, Any?> {
        val endpoint = endpoints.optJSONObject(name) ?: return emptyMap()
        val request = endpoint.optJSONObject("request") ?: JSONObject()
        val url = EndpointEvaluator.buildUrl(
            meta.baseUrl,
            request,
            params,
        )
        val body = httpGet(
            url,
            request,
            name,
        )
        val response = endpoint.optJSONObject("response") ?: JSONObject()
        return EndpointEvaluator.firstFields(
            response,
            body,
            params + mapOf("baseUrl" to meta.baseUrl),
        )
    }

    private fun httpGet(url: String, request: JSONObject, name: String): String {
        var current = url
        var hops = 0
        while (true) {
            CleartextPolicy.requireAllowed(current)
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.requestMethod = request.optString(
                "method",
                "GET",
            )
            connection.connectTimeout = 30_000
            connection.readTimeout = 30_000
            // Redirects are followed by hand so every hop is checked against the cleartext policy.
            connection.instanceFollowRedirects = false
            val headers = request.optJSONObject("headers") ?: JSONObject()
            for (name2 in headers.keys()) {
                connection.setRequestProperty(
                    name2,
                    headers.optString(name2),
                )
            }
            if (connection.getRequestProperty("User-Agent").isNullOrEmpty()) {
                connection.setRequestProperty(
                    "User-Agent",
                    DEFAULT_UA,
                )
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                    if (location.isNullOrBlank()) {
                        throw IllegalStateException(name + ": HTTP " + code)
                    }
                    hops++
                    if (hops > MAX_REDIRECTS) {
                        throw IllegalStateException(name + ": too many redirects")
                    }
                    current = URI(current).resolve(location).toString()
                    continue
                }
                if (code !in 200..299) {
                    throw IllegalStateException(name + ": HTTP " + code)
                }
                return connection.inputStream.buffered().readBytes().decodeToString()
            } finally {
                connection.disconnect()
            }
        }
    }

    companion object {
        private const val MAX_REDIRECTS = 5

        /** Headers managed by the HTTP stack; a plugin must not set them. */
        private val FORBIDDEN_HEADERS = setOf(
            "host",
            "connection",
            "content-length",
            "transfer-encoding",
            "range",
        )

        private val TOKEN_CHARS: Set<Char> =
            (('a'..'z') + ('A'..'Z') + ('0'..'9') + "!#$%&'*+-.^_`|~".toList()).toSet()

        private val MIME_TYPE =
            Regex("^[A-Za-z0-9][A-Za-z0-9!#$&^_.+-]*/[A-Za-z0-9][A-Za-z0-9!#$&^_.+-]*$")

        /** Loads the plugin installed under [root]/[id], or null when absent. */
        fun load(root: File, id: String): PluginFeed? {
            val dir = File(
                root,
                id,
            )
            if (!dir.isDirectory) return null
            return runCatching { PluginFeed(dir) }.getOrNull()
        }
    }
}
