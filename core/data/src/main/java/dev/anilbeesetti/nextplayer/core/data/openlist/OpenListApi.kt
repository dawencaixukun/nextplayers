package dev.anilbeesetti.nextplayer.core.data.openlist

import dev.anilbeesetti.nextplayer.core.common.net.CleartextPolicy
import dev.anilbeesetti.nextplayer.core.model.OpenListErrorKind
import dev.anilbeesetti.nextplayer.core.model.OpenListFailure
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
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

/**
 * A failed OpenList call. [kind] says which of the connection problems it is, so the UI can show
 * the matching hint instead of a raw server string.
 */
class OpenListException(
    message: String,
    override val kind: OpenListErrorKind = OpenListErrorKind.UNKNOWN,
    val apiCode: Int = 0,
) : Exception(message),
    OpenListFailure

/** The only endpoint where a rejected request means the credentials themselves are wrong. */
internal const val LOGIN_PATH = "/api/auth/login"

/**
 * The login endpoint rejects the credentials themselves; every other endpoint answers 401/403
 * when the token is expired or no longer accepted. OpenList reports both in the JSON code and in
 * the HTTP status, depending on the version, so both are checked.
 */
internal fun classifyStatusFailure(path: String, httpCode: Int, apiCode: Int): OpenListErrorKind =
    when {
        path == LOGIN_PATH && (apiCode in 400..499 || httpCode in 400..499) ->
            OpenListErrorKind.CREDENTIALS

        apiCode == 401 || apiCode == 403 || httpCode == 401 || httpCode == 403 ->
            OpenListErrorKind.TOKEN_EXPIRED

        else -> OpenListErrorKind.UNKNOWN
    }

/** Maps a failure thrown before any HTTP response arrives to a connection category. */
internal fun classifyTransportFailure(error: Throwable): OpenListErrorKind = when {
    // SSLException extends IOException, so the certificate check has to come first.
    error is SSLException || error is CertificateException -> OpenListErrorKind.CERTIFICATE

    error is IOException -> OpenListErrorKind.NETWORK

    else -> OpenListErrorKind.UNKNOWN
}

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

    init {
        // The server address the user entered is the only OpenList host reachable over http.
        CleartextPolicy.declareBaseUrl(baseUrl)
    }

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

    /**
     * Exchanges username/password for a bearer token.
     *
     * A rejected pair comes back either as a non-200 API code or as a 200 without a token; both
     * mean the same thing to the user, so both raise [OpenListErrorKind.CREDENTIALS].
     */
    fun login(username: String, password: String): String {
        val body = JSONObject().put(
            "username",
            username,
        ).put(
            "password",
            password,
        ).toString()
        val root = post(
            LOGIN_PATH,
            body,
        )
        return root.optJSONObject("data")?.optString("token").orEmpty().ifBlank {
            throw OpenListException(
                message = "OpenList login returned no token",
                kind = OpenListErrorKind.CREDENTIALS,
                apiCode = root.optInt(
                    "code",
                    200,
                ),
            )
        }
    }

    private fun post(path: String, body: String): JSONObject {
        val conn = try {
            val url = URL(baseUrl.trimEnd('/') + path)
            (url.openConnection() as HttpURLConnection).apply {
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
        } catch (error: Exception) {
            // An address that is not a URL fails here, before any connection is made.
            throw transportFailure(error)
        }
        try {
            conn.outputStream.use { stream ->
                stream.write(body.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }
                .orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
                ?: throw OpenListException(
                    message = "HTTP " + code + ": " + text.take(160),
                    kind = classifyStatusFailure(
                        path,
                        code,
                        code,
                    ),
                    apiCode = code,
                )
            val apiCode = json.optInt(
                "code",
                code,
            )
            if (apiCode != 200) {
                throw OpenListException(
                    message = "OpenList " + apiCode + ": " +
                        json.optString("message").ifBlank { "unknown error" },
                    kind = classifyStatusFailure(
                        path,
                        code,
                        apiCode,
                    ),
                    apiCode = apiCode,
                )
            }
            return json
        } catch (error: OpenListException) {
            throw error
        } catch (error: Exception) {
            throw transportFailure(error)
        } finally {
            conn.disconnect()
        }
    }

    private fun transportFailure(error: Throwable): OpenListException = OpenListException(
        message = error.message ?: error.javaClass.simpleName,
        kind = classifyTransportFailure(error),
    )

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
