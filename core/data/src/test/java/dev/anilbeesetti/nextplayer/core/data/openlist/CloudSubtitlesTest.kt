package dev.anilbeesetti.nextplayer.core.data.openlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSubtitlesTest {

    @Test
    fun keepsOnlySameBaseNameSrtAndAssWithAssFirst() {
        val matches = matchCloudSubtitles(
            videoName = "Movie.2020.mkv",
            entries = listOf(
                entry("Movie.2020.srt"),
                entry("Movie.2020.ass"),
                entry("Movie.2020.zh.srt"),
                entry("Movie.2020.vtt"),
                entry("Movie.2020.nfo"),
                entry("Other.srt"),
                entry(
                    name = "Movie.2020.srt",
                    isDir = true,
                ),
            ),
        )

        assertEquals(
            listOf(
                "Movie.2020.ass",
                "Movie.2020.srt",
            ),
            matches.map { it.name },
        )
    }

    @Test
    fun ignoresCaseLikeTheServersDo() {
        val matches = matchCloudSubtitles(
            videoName = "Episode 01.MP4",
            entries = listOf(entry("episode 01.SRT")),
        )

        assertEquals(
            listOf("episode 01.SRT"),
            matches.map { it.name },
        )
    }

    @Test
    fun doesNotMatchPartialOrDifferentNames() {
        assertTrue(
            matchCloudSubtitles(
                videoName = "Movie.mkv",
                entries = listOf(
                    entry("Movie.Extended.srt"),
                    entry("Movie2.srt"),
                    entry("Movie.srt.bak"),
                ),
            ).isEmpty(),
        )
    }

    private fun entry(name: String, isDir: Boolean = false) = OpenListEntry(
        path = "/videos/$name",
        name = name,
        isDir = isDir,
        size = 1_000L,
        modified = 0L,
        thumb = null,
    )
}
