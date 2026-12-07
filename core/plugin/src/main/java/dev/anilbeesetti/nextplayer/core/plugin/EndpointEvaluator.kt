package dev.anilbeesetti.nextplayer.core.plugin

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
        val all = params + mapOf("baseUrl" to baseUrl)
        for ((key, value) in all) {
            url = url.replace(
                "{$key}",
                value,
            )
        }
        return url
    }

    /** Evaluates [responseSpec] and returns the fields of the first resolved item. */
    fun firstFields(
        responseSpec: JSONObject,
        body: String,
        params: Map<String, String> = emptyMap(),
    ): Map<String, String?> {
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
        )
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
        return EndpointResult(items)
    }

    private fun mapItem(map: JSONObject, row: Element, params: Map<String, String>): PluginItem? {
        var title = ""
        var path = ""
        var thumb: String? = null
        var url: String? = null
        var isDir = false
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
        )
    }

    private fun mapItemJson(map: JSONObject, row: JSONObject): PluginItem? {
        var title = ""
        var path = ""
        var thumb: String? = null
        var url: String? = null
        var isDir = false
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
        )
    }

    /** Resolve one map spec against an HTML element (text/attr/selector/const/json). */
    private fun resolveField(spec: JSONObject, row: Element): String? {
        spec.optString("const").takeIf { it.isNotEmpty() }?.let { return it }
        spec.optJSONObject("const")?.let { return it.toString() }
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
