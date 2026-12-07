package dev.anilbeesetti.nextplayer.feature.videopicker.state

import dev.anilbeesetti.nextplayer.core.data.repository.OpenListIndexRepository
import dev.anilbeesetti.nextplayer.core.data.repository.OpenListVideoRow
import dev.anilbeesetti.nextplayer.core.model.Sort
import dev.anilbeesetti.nextplayer.core.model.Video
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One row of the flattened feed: either a directory header or one video card. */
sealed interface FeedRow {
    val key: String

    data class Header(val name: String, val count: Int, val groupSeq: Int) : FeedRow {
        override val key: String get() = "header-" + groupSeq
    }

    data class Entry(val video: Video, val thumb: String?, val rotation: Int, val groupSeq: Int) :
        FeedRow {
        override val key: String get() = video.path
    }
}

/**
 * Paging over the flattened OpenList index with the same sort the local library uses.
 *
 * The whole index is snapshotted once and sorted in memory, so switching title/date/size order
 * (or ascending/descending) is just a re-sort, not a new query per sort key. A seen-set makes the
 * feed idempotent: a growing index or a renamed file can never produce a duplicated card.
 */
class OpenListFeed(private val repository: OpenListIndexRepository) {

    private val mutex = Mutex()
    private var snapshot: List<OpenListVideoRow>? = null
    private var index = 0
    private val seen = LinkedHashSet<String>()

    /** Drops the snapshot and every seen path: the next page starts a brand-new feed. */
    fun reset() {
        snapshot = null
        index = 0
        seen.clear()
    }

    /** Drops only the snapshot: already delivered paths stay filtered out. */
    fun invalidate() {
        snapshot = null
        index = 0
    }

    /** Keeps the seen-set consistent after the server accepted a rename. */
    fun renamed(oldPath: String, row: OpenListVideoRow) {
        if (seen.remove(oldPath)) seen.add(row.video.path)
    }

    /**
     * Next page of cards.
     *
     * [scope] limits the feed to one cloud directory (null = the whole index), which is what the
     * folder browsing modes drill through.
     */
    suspend fun next(
        sort: Sort,
        scope: String? = null,
        limit: Int = PAGE_SIZE,
    ): Pair<List<FeedRow>, Boolean> = mutex.withLock {
        val videoComparator = sort.videoComparator()
        val rowComparator = Comparator<OpenListVideoRow> { first, second ->
            videoComparator.compare(
                first.video,
                second.video,
            )
        }
        val rows = snapshot ?: repository.allRows()
            .filter { row -> scope == null || row.video.parentPath.trimEnd('/') == scope }
            .sortedWith(rowComparator)
            .also { snapshot = it }
        val selected = ArrayList<OpenListVideoRow>(limit)
        while (index < rows.size && selected.size < limit) {
            val row = rows[index++]
            if (!seen.add(row.video.path)) continue
            selected += row
        }
        val refreshed = runCatching { repository.refreshThumbnails(selected) }
            .getOrElse { selected }
        val out = refreshed.map { row ->
            FeedRow.Entry(
                video = row.video,
                thumb = row.thumb,
                rotation = row.rotation,
                groupSeq = row.groupSeq,
            )
        }
        out to (index >= rows.size)
    }

    private companion object {
        const val PAGE_SIZE = 40
    }
}
