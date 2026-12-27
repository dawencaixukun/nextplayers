package dev.anilbeesetti.nextplayer.core.plugin

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** One resolved media entry from a plugin endpoint. */
data class PluginItem(
    val path: String,
    val title: String,
    val thumb: String? = null,
    val isDir: Boolean = false,
    val url: String? = null,
    val mimeType: String? = null,
    val headers: String? = null,
    val userAgent: String? = null,
)

/** Result of evaluating one endpoint: items plus optional next-page flag. */
data class EndpointResult(val items: List<PluginItem>, val hasMore: Boolean = false)

/**
 * Executes an endpoints.json declaration against an already-fetched response body.
 * Supports response.type html (Jsoup selectors) and json (JSONPath selectors), plus
 * the v1.1 extension keys: const, json, sample, and omitted selector (item root).
 */
object EndpointEvaluator {

    /** Build the request URL for an endpoint from the template parameters. */
    fun buildUrl(baseUrl: String, request: JSONObject, params: Map<String, String>): String {
        var url = request.optString("url").ifEmpty { "{baseUrl}/" }
        val all = params + mapOf("baseUrl" to baseUrl.trimEnd('/'))
        for ((key, value) in all) {
            // {baseUrl} and {page} are inserted verbatim; every other value is percent-encoded.
            val replacement = if (key == "baseUrl" || key == "page") {
                value
            } else {
                encodeParamValue(value)
            }
            url = url.replace(
                "{$key}",
                replacement,
            )
        }
        return url
    }

    /**
     * Percent-encodes a template value as UTF-8, keeping `A-Z a-z 0-9 - . _ ~ / :`.
     * Slashes and colons stay readable so {path} works for site paths and absolute URLs;
     * a space becomes `%20` rather than `+`.
     */
    private fun encodeParamValue(value: String): String {
        val out = StringBuilder()
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xFF
            val ch = code.toChar()
            val keep = ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
                ch == '-' || ch == '.' || ch == '_' || ch == '~' || ch == '/' || ch == ':'
            if (keep) {
                out.append(ch)
            } else {
                out.append('%')
                out.append(HEX[code shr 4])
                out.append(HEX[code and 0x0F])
            }
        }
        return out.toString()
    }

    private const val HEX = "0123456789ABCDEF"

    /** Evaluates [responseSpec] and returns the fields of the first resolved item. */
    fun firstFields(
        responseSpec: JSONObject,
        body: String,
        params: Map<String, String> = emptyMap(),
    ): Map<String, Any?> {
        val first = evaluate(
            responseSpec,
            body,
            params,
        ).items.firstOrNull()
        return mapOf(
            "url" to first?.url,
            "path" to first?.path,
            "title" to first?.title,
            "thumb" to first?.thumb,
            "mimeType" to first?.mimeType,
            "headers" to first?.headers?.let(::parseHeadersObject),
            "userAgent" to first?.userAgent,
        )
    }

    /** Parses a raw headers value (JSON object text) into a JSONObject, or null when unreadable. */
    private fun parseHeadersObject(raw: String): JSONObject? {
        if (raw.isBlank()) return null
        return runCatching { JSONTokener(raw).nextValue() as? JSONObject }.getOrNull()
    }

    /** Evaluate [responseSpec] (the response object of an endpoint) over a fetched body. */
    fun evaluate(
        responseSpec: JSONObject,
        body: String,
        params: Map<String, String> = emptyMap(),
    ): EndpointResult = when (
        responseSpec.optString(
            "type",
            "html",
        )
    ) {
        "json" -> evalJson(
            responseSpec,
            body,
        )

        else -> evalHtml(
            responseSpec,
            body,
            params,
        )
    }

    private fun evalHtml(
        spec: JSONObject,
        body: String,
        params: Map<String, String>,
    ): EndpointResult {
        val doc = Jsoup.parse(body)
        val selector = spec.optString("items").takeIf { it.isNotEmpty() }
        val rows: List<Element> =
            if (selector != null) doc.select(selector) else listOf(doc.body())
        val map = spec.optJSONObject("map") ?: JSONObject()
        val items = rows.mapNotNull { row ->
            mapItem(
                map,
                row,
                params,
            )
        }
        val nextSpec = spec.opt("nextPage")
        val hasMore = when (nextSpec) {
            is JSONObject -> doc.select(nextSpec.optString("selector")).firstOrNull() != null
            is Boolean -> nextSpec
            else -> false
        }
        return EndpointResult(
            items,
            hasMore,
        )
    }

    private fun evalJson(spec: JSONObject, body: String): EndpointResult {
        val root = JSONTokener(body).nextValue()
        val itemsExpr = spec.optString("items").takeIf { it.isNotEmpty() }
        val rows = itemsExpr?.let {
            JsonPath.eval(
                root,
                it,
            )
        } ?: listOf(root)
        val map = spec.optJSONObject("map") ?: JSONObject()
        val items = rows.mapNotNull { row ->
            mapItemJson(
                map,
                row as? JSONObject ?: JSONObject(),
            )
        }
        val hasMore = when (val nextSpec = spec.opt("nextPage")) {
            is String -> nextSpec.isNotEmpty() && isTruthy(
                JsonPath.first(
                    root,
                    nextSpec,
                ),
            )

            is JSONObject -> {
                val expr = nextSpec.optString("jsonPath").takeIf { it.isNotEmpty() }
                expr != null && isTruthy(
                    JsonPath.first(
                        root,
                        expr,
                    ),
                )
            }

            is Boolean -> nextSpec

            else -> false
        }
        return EndpointResult(
            items,
            hasMore,
        )
    }

    /** Truthiness of a JSON value as used by JSON nextPage. */
    private fun isTruthy(value: Any?): Boolean = when (value) {
        null, JSONObject.NULL -> false
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        is String -> value.isNotEmpty() && value != "false" && value != "0"
        is JSONArray -> value.length() > 0
        is JSONObject -> value.length() > 0
        else -> false
    }

    private fun mapItem(map: JSONObject, row: Element, params: Map<String, String>): PluginItem? {
        var title = ""
        var path = ""
        var thumb: String? = null
        var url: String? = null
        var isDir = false
        var mimeType: String? = null
        var headers: String? = null
        var userAgent: String? = null
        for (key in map.keys()) {
            if (key == "isDir" && !map.has("isDir")) continue
            val spec = map.optJSONObject(key)
            if (spec == null) {
                if (key == "isDir") isDir = map.opt(key)?.toString()?.toBoolean() ?: false
                continue
            }
            val value = resolveField(
                spec,
                row,
            )
            when (key) {
                "title" -> title = value.orEmpty()
                "path" -> path = value.orEmpty()
                "thumb" -> thumb = value
                "url" -> url = value
                "isDir" -> isDir = value.toBoolean()
                "mimeType" -> mimeType = value
                "headers" -> headers = value
                "userAgent" -> userAgent = value
            }
        }
        if (path.isEmpty() && title.isEmpty() && url.isNullOrEmpty()) return null
        if (!map.has("isDir")) {
            // No explicit flag: a trailing slash or an extension-less last segment reads as a folder.
            val last = path.trimEnd('/').substringAfterLast('/')
            isDir = path.endsWith("/") || !last.contains('.')
        }
        val resolved = resolvePath(
            path,
            params,
        )
        return PluginItem(
            path = resolved,
            title = title,
            thumb = thumb?.let {
                resolvePath(
                    it,
                    params,
                )
            },
            isDir = isDir,
            url = url,
            mimeType = mimeType,
            headers = headers,
            userAgent = userAgent,
        )
    }

    private fun mapItemJson(map: JSONObject, row: JSONObject): PluginItem? {
        var title = ""
        var path = ""
        var thumb: String? = null
        var url: String? = null
        var isDir = false
        var mimeType: String? = null
        var headers: String? = null
        var userAgent: String? = null
        for (key in map.keys()) {
            if (key == "isDir" && !map.has("isDir")) continue
            val spec = map.optJSONObject(key)
            if (spec == null) {
                if (key == "isDir") isDir = map.opt(key)?.toString()?.toBoolean() ?: false
                continue
            }
            val value = resolveFieldJson(
                spec,
                row,
            )
            when (key) {
                "title" -> title = value.orEmpty()
                "path" -> path = value.orEmpty()
                "thumb" -> thumb = value
                "url" -> url = value
                "isDir" -> isDir = value.toBoolean()
                "mimeType" -> mimeType = value
                "headers" -> headers = value
                "userAgent" -> userAgent = value
            }
        }
        if (path.isEmpty() && title.isEmpty() && url.isNullOrEmpty()) return null
        if (!map.has("isDir")) {
            // No explicit flag: a trailing slash or an extension-less last segment reads as a folder.
            val last = path.trimEnd('/').substringAfterLast('/')
            isDir = path.endsWith("/") || !last.contains('.')
        }
        val resolved = resolvePath(
            path,
            emptyMap(),
        )
        return PluginItem(
            path = resolved,
            title = title,
            thumb = thumb?.let {
                resolvePath(
                    it,
                    emptyMap(),
                )
            },
            isDir = isDir,
            url = url,
            mimeType = mimeType,
            headers = headers,
            userAgent = userAgent,
        )
    }

    /** Resolve one map spec against an HTML element (text/attr/selector/const/json). */
    private fun resolveField(spec: JSONObject, row: Element): String? {
        spec.optJSONObject("const")?.let { return it.toString() }
        spec.optJSONArray("const")?.let { return it.toString() }
        spec.optString("const").takeIf { it.isNotEmpty() }?.let { return it }
        var element: Element = row
        spec.optString("selector").takeIf { it.isNotEmpty() }?.let {
            element = row.select(it).firstOrNull() ?: return null
        }
        spec.optString("attr").takeIf { it.isNotEmpty() }?.let { attr ->
            var value = element.attr(attr)
            spec.optString("json").takeIf { it.isNotEmpty() }?.let { expr ->
                value = JsonPath.first(
                    JSONTokener(value).nextValue(),
                    expr,
                )?.toString().orEmpty()
            }
            return applyRegex(
                spec,
                value,
            )
        }
        if (spec.optBoolean(
                "text",
                false,
            )
        ) {
            return applyRegex(
                spec,
                element.text().ifEmpty { element.data() },
            )
        }
        return null
    }

    /** v1.1 extension key: extract the first capture group of a regex from the raw value. */
    private fun applyRegex(spec: JSONObject, raw: String?): String? {
        val expr = spec.optString("regex").takeIf { it.isNotEmpty() } ?: return raw
        if (raw.isNullOrEmpty()) return raw
        return Regex(expr).find(raw)?.groupValues?.getOrNull(1)
    }

    private fun resolveFieldJson(spec: JSONObject, row: JSONObject): String? {
        spec.optJSONObject("const")?.let { return it.toString() }
        spec.optJSONArray("const")?.let { return it.toString() }
        spec.optString("const").takeIf { it.isNotEmpty() }?.let { return it }
        spec.optString("jsonPath").takeIf { it.isNotEmpty() }?.let {
            return JsonPath.first(
                row,
                it,
            )?.toString()
        }
        return null
    }

    /** Make a raw href/imgsrc absolute: root-relative against baseUrl, full URL kept. */
    private fun resolvePath(raw: String, params: Map<String, String>): String = when {
        raw.startsWith("http") -> raw

        raw.isEmpty() -> raw

        else -> {
            val base = params["baseUrl"].orEmpty().trimEnd('/')
            if (raw.startsWith('/')) base + raw else "$base/$raw"
        }
    }
}
