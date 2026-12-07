package dev.anilbeesetti.nextplayer.core.data.openlist

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** One entry returned by OpenList's /api/fs/list or /api/fs/get. */
data class OpenListEntry(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
    val thumb: String?,
    val rawUrl: String? = null,
    val sign: String? = null,
)

class OpenListException(message: String) : Exception(message)

/**
 * Minimal OpenList (AList-compatible) HTTP client.
 *
 * Only what the aggregate browser needs: list a directory page and resolve a playable URL.
 * Uses HttpURLConnection + org.json on purpose: no new dependency in :core:data.
 */
class OpenListApi(
    private val baseUrl: String,
    private val token: String,
    private val timeoutMs: Int = 20_000,
) {

    suspend fun list(
        path: String,
        page: Int,
        perPage: Int,
        refresh: Boolean = false,
    ): Pair<List<OpenListEntry>, Int> {
        val body = JSONObject()
            .put(
                "path",
                path,
            )
            .put(
                "password",
                "",
            )
            .put(
                "page",
                page,
            )
            .put(
                "per_page",
                perPage,
            )
            .put(
                "refresh",
                refresh,
            )
            .toString()
        val root = post(
            "/api/fs/list",
            body,
        )
        val data = root.optJSONObject("data") ?: return emptyList<OpenListEntry>() to 0
        val total = data.optInt(
            "total",
            0,
        )
        val content = data.optJSONArray("content")
        val entries = ArrayList<OpenListEntry>(content?.length() ?: 0)
        if (content != null) {
            for (i in 0 until content.length()) {
                val item = content.optJSONObject(i) ?: continue
                val name = item.optString("name")
                if (name.isBlank()) continue
                entries += OpenListEntry(
                    path = joinPath(
                        path,
                        name,
                    ),
                    name = name,
                    isDir = item.optBoolean(
                        "is_dir",
                        false,
                    ),
                    size = item.optLong(
                        "size",
                        0L,
                    ),
                    modified = parseTime(item.optString("modified")),
                    thumb = item.optString("thumb").takeIf { it.isNotBlank() },
                )
            }
        }
        return entries to total
    }

    /** Resolves the direct download URL (with a fresh signature) for one file. */
    suspend fun resolve(path: String): OpenListEntry {
        val body = JSONObject().put(
            "path",
            path,
        ).put(
            "password",
            "",
        ).toString()
        val root = post(
            "/api/fs/get",
            body,
        )
        val data = root.optJSONObject("data") ?: throw OpenListException("empty data for $path")
        return OpenListEntry(
            path = path,
            name = data.optString("name"),
            isDir = data.optBoolean(
                "is_dir",
                false,
            ),
            size = data.optLong(
                "size",
                0L,
            ),
            modified = parseTime(data.optString("modified")),
            thumb = data.optString("thumb").takeIf { it.isNotBlank() },
            rawUrl = data.optString("raw_url").takeIf { it.isNotBlank() },
            sign = data.optString("sign").takeIf { it.isNotBlank() },
        )
    }

    /** Renames one entry inside its current directory; the extension stays untouched. */
    suspend fun rename(path: String, newName: String) {
        post(
            path = "/api/fs/rename",
            body = JSONObject()
                .put(
                    "path",
                    path,
                )
                .put(
                    "name",
                    newName,
                )
                .toString(),
        )
    }

    /** Deletes one file on the server. The parent directory is implied by the path. */
    suspend fun remove(path: String) {
        val parent = path.substringBeforeLast(
            '/',
            missingDelimiterValue = "/",
        )
        post(
            path = "/api/fs/remove",
            body = JSONObject()
                .put(
                    "dir",
                    parent,
                )
                .put(
                    "names",
                    org.json.JSONArray().put(path.substringAfterLast('/')),
                )
                .toString(),
        )
    }

    /** Exchanges username/password for a bearer token. */
    fun login(username: String, password: String): String {
        val body = JSONObject().put(
            "username",
            username,
        ).put(
            "password",
            password,
        ).toString()
        val root = post(
            "/api/auth/login",
            body,
        )
        return root.optJSONObject("data")?.optString("token").orEmpty()
    }

    private fun post(path: String, body: String): JSONObject {
        val url = URL(baseUrl.trimEnd('/') + path)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty(
                "Content-Type",
                "application/json",
            )
            setRequestProperty(
                "Accept",
                "application/json",
            )
            // OpenList/AList expect the raw JWT in Authorization; "Bearer <jwt>" is rejected.
            if (token.isNotBlank()) {
                setRequestProperty(
                    "Authorization",
                    token,
                )
            }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }
                .orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse {
                throw OpenListException("HTTP " + code + ": " + text.take(160))
            }
            val apiCode = json.optInt(
                "code",
                code,
            )
            if (apiCode != 200) {
                throw OpenListException(
                    "OpenList " + apiCode + ": " +
                        json.optString("message").ifBlank { "unknown error" },
                )
            }
            return json
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun joinPath(parent: String, name: String): String =
            if (parent.endsWith("/")) parent + name else parent + "/" + name

        private fun parseTime(raw: String): Long =
            runCatching { java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
                .getOrElse {
                    runCatching {
                        java.time.LocalDateTime.parse(
                            raw.replace(
                                "Z",
                                "",
                            ),
                        )
                            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }.getOrDefault(0L)
                }

        fun encodePath(path: String): String = path.split("/").joinToString("/") {
            URLEncoder.encode(
                it,
                "UTF-8",
            ).replace(
                "+",
                "%20",
            )
        }
    }
}
