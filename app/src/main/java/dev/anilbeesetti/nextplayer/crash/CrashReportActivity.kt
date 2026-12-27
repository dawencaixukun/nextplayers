package dev.anilbeesetti.nextplayer.crash

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anilbeesetti.nextplayer.core.ui.R

/**
 * Shows the stack of the previous run.
 *
 * Has its own launcher entry on purpose: when the app dies during startup there is no way to reach
 * an in-app screen, and a cable is usually not plugged in. Tapping this icon reads the file the
 * crash handler wrote and offers to share it.
 */
class CrashReportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = CrashGuard.pending(context = this)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CrashReport(
                        report = report,
                        onDismiss = {
                            CrashGuard.dismiss(context = this)
                            finish()
                        },
                    )
                }
            }
        }
    }

    @Composable
    private fun CrashReport(report: String?, onDismiss: () -> Unit) {
        val text = report ?: stringResource(id = R.string.crash_report_empty)
        Column(modifier = Modifier.fillMaxSize().padding(all = 16.dp)) {
            Text(
                text = stringResource(id = R.string.crash_report_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(id = R.string.crash_report_hint),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Text(
                text = text,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                modifier = Modifier
                    .weight(weight = 1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                if (report != null) {
                    TextButton(onClick = { share(report) }) {
                        Text(text = stringResource(id = R.string.share))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(id = R.string.close))
                }
            }
        }
    }

    private fun share(report: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                report,
            )
        }
        startActivity(
            Intent.createChooser(
                intent,
                null,
            ),
        )
    }
}
