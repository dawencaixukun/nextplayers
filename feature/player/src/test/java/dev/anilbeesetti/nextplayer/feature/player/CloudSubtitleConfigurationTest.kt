package dev.anilbeesetti.nextplayer.feature.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import dev.anilbeesetti.nextplayer.core.data.openlist.CloudSubtitle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class CloudSubtitleConfigurationTest {

    @Test
    fun firstMatchIsDefaultAndEachFormatGetsItsMimeType() = runTest {
        val configs = RuntimeEnvironment.getApplication().toCloudSubtitleConfigurations(
            subtitles = listOf(
                CloudSubtitle(
                    name = "Movie.ass",
                    url = "https://cdn.example/Movie.ass?sign=1",
                ),
                CloudSubtitle(
                    name = "Movie.srt",
                    url = "https://cdn.example/Movie.srt?sign=2",
                ),
            ),
            subtitleEncoding = "",
        )

        assertEquals(
            2,
            configs.size,
        )
        assertEquals(
            "Movie.ass",
            configs[0].label,
        )
        assertEquals(
            MimeTypes.TEXT_SSA,
            configs[0].mimeType,
        )
        assertEquals(
            Uri.parse("https://cdn.example/Movie.ass?sign=1"),
            configs[0].uri,
        )
        assertEquals(
            C.SELECTION_FLAG_DEFAULT,
            configs[0].selectionFlags,
        )
        assertEquals(
            "Movie.srt",
            configs[1].label,
        )
        assertEquals(
            MimeTypes.APPLICATION_SUBRIP,
            configs[1].mimeType,
        )
        assertEquals(
            0,
            configs[1].selectionFlags,
        )
    }
}
