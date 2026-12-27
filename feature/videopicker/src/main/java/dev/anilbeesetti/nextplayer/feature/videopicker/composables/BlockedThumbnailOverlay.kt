package dev.anilbeesetti.nextplayer.feature.videopicker.composables

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.net.CleartextBlockedException
import dev.anilbeesetti.nextplayer.core.ui.R

/** True when [throwable] is the cleartext policy refusal, possibly wrapped by Coil. */
internal fun isCleartextBlocked(throwable: Throwable?): Boolean {
    var current = throwable
    while (current != null) {
        if (current is CleartextBlockedException) return true
        current = current.cause
    }
    return false
}

/**
 * Overlay for a thumbnail the cleartext policy refused.
 *
 * Without it the card would only show its placeholder icon and the user could not tell why the
 * cover is missing. The text matches the message the player shows for the same refusal.
 */
@Composable
internal fun BlockedThumbnailOverlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(id = R.string.thumbnail_cleartext_blocked),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(6.dp),
        )
    }
}
