package dev.anilbeesetti.nextplayer.core.model

/**
 * The ways an OpenList connection fails that the user can act on, plus [UNKNOWN].
 *
 * Lives in :core:model so the data layer (which classifies a failure) and the UI layer (which
 * picks the hint text) can name the same categories without :core:ui depending on :core:data.
 */
enum class OpenListErrorKind {
    /** Host unknown, connection refused, timeout: the phone cannot reach the server. */
    NETWORK,

    /** The server answered and rejected the username or password. */
    CREDENTIALS,

    /** TLS handshake or certificate validation failed (self-signed or expired certificate). */
    CERTIFICATE,

    /** The saved token is expired or no longer accepted; signing in again fixes it. */
    TOKEN_EXPIRED,

    /** Anything else: server error, a page that is not OpenList, an unreadable body. */
    UNKNOWN,
}

/** A failure that carries which [OpenListErrorKind] it is. */
interface OpenListFailure {
    val kind: OpenListErrorKind
}
