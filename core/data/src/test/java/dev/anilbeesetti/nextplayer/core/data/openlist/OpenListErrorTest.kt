package dev.anilbeesetti.nextplayer.core.data.openlist

import dev.anilbeesetti.nextplayer.core.model.OpenListErrorKind
import dev.anilbeesetti.nextplayer.core.model.OpenListFailure
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The four connection hints rely on every failure landing in the right category. */
class OpenListErrorTest {

    @Test
    fun transportFailuresAreNetworkUnlessTheCertificateIsAtFault() {
        assertEquals(
            OpenListErrorKind.NETWORK,
            classifyTransportFailure(UnknownHostException("unknown host")),
        )
        assertEquals(
            OpenListErrorKind.NETWORK,
            classifyTransportFailure(ConnectException("connection refused")),
        )
        assertEquals(
            OpenListErrorKind.NETWORK,
            classifyTransportFailure(SocketTimeoutException("timeout")),
        )
        assertEquals(
            OpenListErrorKind.NETWORK,
            classifyTransportFailure(IOException("broken pipe")),
        )
        assertEquals(
            OpenListErrorKind.CERTIFICATE,
            classifyTransportFailure(SSLHandshakeException("handshake failed")),
        )
        assertEquals(
            OpenListErrorKind.CERTIFICATE,
            classifyTransportFailure(CertificateException("certificate expired")),
        )
        assertEquals(
            OpenListErrorKind.UNKNOWN,
            classifyTransportFailure(IllegalStateException("not a transport failure")),
        )
    }

    @Test
    fun rejectedLoginIsWrongCredentialsNotExpiredToken() {
        assertEquals(
            OpenListErrorKind.CREDENTIALS,
            classifyStatusFailure(
                LOGIN_PATH,
                httpCode = 200,
                apiCode = 400,
            ),
        )
        assertEquals(
            OpenListErrorKind.CREDENTIALS,
            classifyStatusFailure(
                LOGIN_PATH,
                httpCode = 401,
                apiCode = 401,
            ),
        )
    }

    @Test
    fun rejectedTokenOnOtherEndpointsIsTokenExpired() {
        assertEquals(
            OpenListErrorKind.TOKEN_EXPIRED,
            classifyStatusFailure(
                "/api/fs/list",
                httpCode = 200,
                apiCode = 401,
            ),
        )
        assertEquals(
            OpenListErrorKind.TOKEN_EXPIRED,
            classifyStatusFailure(
                "/api/fs/list",
                httpCode = 403,
                apiCode = 403,
            ),
        )
        assertEquals(
            OpenListErrorKind.UNKNOWN,
            classifyStatusFailure(
                "/api/fs/list",
                httpCode = 200,
                apiCode = 500,
            ),
        )
    }

    @Test
    fun exceptionCarriesItsCategoryAndDefaultsToUnknown() {
        val error = OpenListException(
            message = "OpenList 401: token is expired",
            kind = OpenListErrorKind.TOKEN_EXPIRED,
            apiCode = 401,
        )
        assertTrue(error is OpenListFailure)
        assertEquals(
            OpenListErrorKind.TOKEN_EXPIRED,
            error.kind,
        )
        assertEquals(
            OpenListErrorKind.UNKNOWN,
            OpenListException("plain").kind,
        )
    }
}
