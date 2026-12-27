package dev.anilbeesetti.nextplayer.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.anilbeesetti.nextplayer.core.model.OpenListErrorKind
import dev.anilbeesetti.nextplayer.core.model.OpenListFailure
import dev.anilbeesetti.nextplayer.core.ui.R

/** Kind of a failed OpenList call; anything that is not a classified failure is UNKNOWN. */
fun openListErrorKind(error: Throwable?): OpenListErrorKind =
    (error as? OpenListFailure)?.kind ?: OpenListErrorKind.UNKNOWN

/** User-facing hint for a failed OpenList call, one message per actionable category. */
@Composable
fun openListErrorMessage(error: Throwable?): String = openListErrorMessage(
    kind = openListErrorKind(error),
    detail = error?.message,
)

/** User-facing hint when only the category (and optionally the server's text) is at hand. */
@Composable
fun openListErrorMessage(kind: OpenListErrorKind?, detail: String?): String = when (kind) {
    OpenListErrorKind.NETWORK -> stringResource(id = R.string.openlist_error_network)

    OpenListErrorKind.CREDENTIALS -> stringResource(id = R.string.openlist_error_credentials)

    OpenListErrorKind.CERTIFICATE -> stringResource(id = R.string.openlist_error_certificate)

    OpenListErrorKind.TOKEN_EXPIRED -> stringResource(id = R.string.openlist_error_token_expired)

    OpenListErrorKind.UNKNOWN, null -> {
        val text = detail?.takeIf { it.isNotBlank() }
        if (text != null) {
            stringResource(
                id = R.string.openlist_error_unknown,
                text,
            )
        } else {
            stringResource(id = R.string.openlist_error_unknown_generic)
        }
    }
}
