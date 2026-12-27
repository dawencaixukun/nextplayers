package dev.anilbeesetti.nextplayer.core.data.openlist

/** A same-folder subtitle of a cloud video, resolved to a signed playback URL. */
data class CloudSubtitle(val name: String, val url: String)

/** Formats mounted automatically, in the order the player offers them. */
private val CLOUD_SUBTITLE_EXTENSIONS = listOf(
    "ass",
    "srt",
)

/**
 * Picks the entries of one directory that subtitle [videoName]: same base name, .srt or .ass.
 *
 * Case is ignored because the file systems behind OpenList usually do. Files with an extra
 * suffix such as "Movie.zh.srt" are left alone: their base name is a different file and could
 * belong to another release.
 */
fun matchCloudSubtitles(videoName: String, entries: List<OpenListEntry>): List<OpenListEntry> {
    val baseName = videoName.substringBeforeLast(
        delimiter = '.',
        missingDelimiterValue = "",
    ).trim()
    if (baseName.isEmpty()) return emptyList()
    return entries
        .filter { entry ->
            if (entry.isDir) return@filter false
            val extension = entry.name.substringAfterLast(
                '.',
                "",
            ).lowercase()
            if (extension !in CLOUD_SUBTITLE_EXTENSIONS) return@filter false
            entry.name.substringBeforeLast(
                delimiter = '.',
                missingDelimiterValue = "",
            ).trim().equals(
                other = baseName,
                ignoreCase = true,
            )
        }
        .sortedWith(
            compareBy(
                { entry ->
                    CLOUD_SUBTITLE_EXTENSIONS.indexOf(
                        entry.name.substringAfterLast('.').lowercase(),
                    )
                },
                { entry -> entry.name.lowercase() },
            ),
        )
}
