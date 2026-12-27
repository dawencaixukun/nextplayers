package dev.anilbeesetti.nextplayer.onboarding

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.anilbeesetti.nextplayer.core.ui.R

/**
 * One-sentence guide shown on the first launch after install.
 *
 * A fresh install has no local videos and no cloud account, so the home screen is empty until an
 * OpenList server is connected. This offers the one action that fills it and lands directly on
 * Settings -> OpenList settings, instead of leaving the user to find that page.
 */
@Composable
fun FirstRunDialog(onOpenCloudSettings: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.onboarding_title)) },
        text = { Text(text = stringResource(id = R.string.onboarding_message)) },
        confirmButton = {
            TextButton(onClick = onOpenCloudSettings) {
                Text(text = stringResource(id = R.string.onboarding_open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.onboarding_dismiss))
            }
        },
    )
}
