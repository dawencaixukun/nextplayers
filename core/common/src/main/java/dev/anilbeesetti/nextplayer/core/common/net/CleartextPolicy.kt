package dev.anilbeesetti.nextplayer.core.common.net

import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Raised when a request targets an http host the user never declared, or a non-web scheme. */
class CleartextBlockedException : Exception(CleartextPolicy.BLOCKED_MESSAGE) {
    /** Stable error code from docs/plugin-spec.md §6.2. */
    val code: String = CODE

    companion object {
        const val CODE = "cleartext_blocked"
    }
}

/**
 * Per-request cleartext policy.
 *
 * The platform permits cleartext because the OpenList server address and plugin base URLs are
 * entered at runtime and cannot be listed in a static network security config. Every http request
 * is checked here instead: only the origin (host and port) of an http base URL the user declared,
 * or a bare host declared by a plugin's imageCipherHosts, may be reached over http. An https base
 * URL declares nothing, so a host configured for https cannot silently downgrade to http. Loopback
 * stays reachable for local servers. Everything else is refused with [BLOCKED_MESSAGE]; https is
 * always allowed. Plugin requests additionally reject every scheme other than http/https.
 */
object CleartextPolicy {
    const val BLOCKED_MESSAGE = "此地址未声明允许明文访问（http），已阻止连接"

    private val declaredOrigins = ConcurrentHashMap.newKeySet<String>()

    private val declaredHosts = ConcurrentHashMap.newKeySet<String>()

    private val loopbackHosts = setOf(
        "127.0.0.1",
        "localhost",
        "::1",
    )

    /**
     * Declares the origin of [url] as reachable over http.
     *
     * Only http base URLs declare anything; https and unparseable values are ignored.
     */
    fun declareBaseUrl(url: String?) {
        if (url.isNullOrBlank()) return
        val parsed = runCatching { URL(url.trim()) }.getOrNull() ?: return
        if (parsed.protocol.lowercase() != "http") return
        val host = normalizeHost(parsed.host)
        if (host.isEmpty()) return
        declaredOrigins += originOf(
            host,
            parsed.port,
        )
    }

    /**
     * Declares a bare host name (for example a plugin's imageCipherHosts) as reachable over http
     * on any port. Blank values and values that are not plain hosts are ignored.
     */
    fun declareHost(host: String?) {
        val normalized = normalizeHost(host.orEmpty())
        if (normalized.isEmpty() || normalized.contains('/')) return
        declaredHosts += normalized
    }

    /**
     * True when [url] may be requested: https always, http only for a declared origin or host or a
     * loopback host. Other schemes and unparseable values are left to the caller.
     */
    fun isAllowed(url: String): Boolean {
        val parsed = runCatching { URL(url.trim()) }.getOrNull() ?: return true
        return when (parsed.protocol.lowercase()) {
            "https" -> true
            "http" -> isHttpAllowed(parsed)
            else -> true
        }
    }

    /**
     * True when a plugin request [url] may be requested: only http/https are accepted, and http
     * must be a declared origin or host. Every other scheme is rejected.
     */
    fun isPluginUrlAllowed(url: String): Boolean {
        val parsed = runCatching { URL(url.trim()) }.getOrNull() ?: return false
        return when (parsed.protocol.lowercase()) {
            "https" -> true
            "http" -> isHttpAllowed(parsed)
            else -> false
        }
    }

    /** Throws [CleartextBlockedException] when [url] is cleartext on an undeclared origin. */
    fun requireAllowed(url: String) {
        if (!isAllowed(url)) throw CleartextBlockedException()
    }

    /** Throws [CleartextBlockedException] for undeclared http or any non-http(s) scheme. */
    fun requireAllowedPluginUrl(url: String) {
        if (!isPluginUrlAllowed(url)) throw CleartextBlockedException()
    }

    /** Drops every declaration. Only tests use this; production code declares origins as it loads them. */
    fun clear() {
        declaredOrigins.clear()
        declaredHosts.clear()
    }

    private fun isHttpAllowed(parsed: URL): Boolean {
        val host = normalizeHost(parsed.host)
        if (host in loopbackHosts) return true
        if (declaredHosts.contains(host)) return true
        return declaredOrigins.contains(
            originOf(
                host,
                parsed.port,
            ),
        )
    }

    private fun originOf(host: String, port: Int): String {
        val resolvedPort = if (port == -1) 80 else port
        return host + ":" + resolvedPort
    }

    private fun normalizeHost(host: String): String {
        val trimmed = host.trim().lowercase()
        return trimmed.removeSurrounding(
            "[",
            "]",
        )
    }
}
