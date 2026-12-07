package dev.anilbeesetti.nextplayer.core.plugin

import java.io.File
import java.net.HttpURLConnection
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
    private val defaultHeaders: Map<String, String> = run {
        val headers = endpoints.optJSONObject("home")
            ?.optJSONObject("request")
            ?.optJSONObject("headers") ?: JSONObject()
        val names = headers.names() ?: return@run emptyMap()
        (0 until names.length()).map { index ->
            val key = names.getString(index)
            key to headers.optString(key)
        }.toMap()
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
        val url = fields["url"].orEmpty()
        if (url.isEmpty()) return null
        val headers = mutableMapOf<String, String>()
        (fields["headers"] as? JSONObject)?.let { obj ->
            for (name in obj.keys()) headers[name] = obj.optString(name)
        }
        return PluginStream(
            url = url,
            mimeType = fields["mimeType"],
            headers = headers,
            userAgent = fields["userAgent"],
        )
    }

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
            result.hasMore,
        )
    }

    private fun fetchFields(name: String, params: Map<String, String>): Map<String, String?> {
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
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = request.optString(
            "method",
            "GET",
        )
        connection.connectTimeout = 30_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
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
            if (code !in 200..299) {
                throw IllegalStateException(name + ": HTTP " + code)
            }
            return connection.inputStream.buffered().readBytes().decodeToString()
        } finally {
            connection.disconnect()
        }
    }

    companion object {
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
