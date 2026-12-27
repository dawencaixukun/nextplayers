package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import dev.anilbeesetti.nextplayer.core.common.net.CleartextPolicy
import dev.anilbeesetti.nextplayer.feature.player.utils.apiHeaders
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.withFfmpegSubtitles
import java.io.IOException

/** Creates independent sources so headers follow an item, including manifests, segments and subtitles. */
@UnstableApi
internal class ApiMediaSourceFactory(
    private val context: Context,
    private val dataSourceFactory: DataSource.Factory,
) : MediaSource.Factory by DefaultMediaSourceFactory(
    context,
).setDataSourceFactory(dataSourceFactory) {
    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val sources = RequestHeadersDataSourceFactory(
            dataSourceFactory,
            mediaItem.apiHeaders,
        )
        return DefaultMediaSourceFactory(
            context,
            FfmpegSubtitleExtractorsFactory(),
        )
            .setDataSourceFactory(sources)
            .withFfmpegSubtitles(sources)
            .createMediaSource(mediaItem)
    }
}

@UnstableApi
internal class RequestHeadersDataSourceFactory(
    private val delegate: DataSource.Factory,
    private val headers: Map<String, String>,
) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        val source = delegate.createDataSource()
        return object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                if (dataSpec.uri.scheme?.lowercase() == "http" &&
                    !CleartextPolicy.isAllowed(dataSpec.uri.toString())
                ) {
                    // Reported as an IO failure so the player shows the blocked message instead of
                    // streaming cleartext from a host the user never declared.
                    throw IOException(CleartextPolicy.BLOCKED_MESSAGE)
                }
                return source.open(
                    if (dataSpec.uri.scheme in listOf(
                            "http",
                            "https",
                        )
                    ) {
                        dataSpec.buildUpon().setHttpRequestHeaders(
                            headers + dataSpec.httpRequestHeaders,
                        ).build()
                    } else {
                        dataSpec
                    },
                )
            }
        }
    }
}
