package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.database.entities.NetworkIndexEntity

/** Source id of the first configured root; every other source is a mirror of it. */
internal const val PRIMARY_SOURCE_ID = 1L

/** One index row that mirrors a file another row already represents. */
internal data class DuplicateRow(val sourceId: Long, val path: String, val primaryPath: String)

/**
 * Decides which rows are copies of a file another row already represents.
 *
 * Rule one, inside one source: a whole-server root ("/") lists every mounted drive, so a
 * resource that is backed up to several drives shows up once per drive under the same name.
 * Same normalised name *and* same byte size is the same file - a name alone is not enough
 * because "01.mp4" exists in hundreds of unrelated shows.
 *
 * Rule two, across sources: root #2 onward is configured as a mirror of root #1, so there a
 * name match is enough. Copies synced by a different tool can gain a few metadata bytes, so
 * the size must not disqualify them.
 *
 * The earliest source wins, then the lexicographically smallest path, which keeps the pick
 * stable across rescans and devices.
 */
internal fun decideDuplicates(rows: List<NetworkIndexEntity>): List<DuplicateRow> {
    val ordered = rows.sortedWith(
        compareBy(
            { it.sourceId },
            { it.path },
        ),
    )
    val duplicates = ArrayList<DuplicateRow>()
    val hidden = HashSet<String>()

    fun identity(row: NetworkIndexEntity): String = row.sourceId.toString() + '|' + row.path

    // Exact copies inside one source: same name, same size, first path wins.
    val exactCopies = HashMap<String, String>()
    ordered.forEach { row ->
        if (row.size <= 0L) return@forEach
        val key = row.sourceId.toString() + '|' + row.duplicateKey() + '|' + row.size
        val first = exactCopies.getOrPut(key) { row.path }
        if (first == row.path) return@forEach
        duplicates += DuplicateRow(
            row.sourceId,
            row.path,
            first,
        )
        hidden += identity(row)
    }

    // Mirrored backup sources still lose to the primary root by name alone.
    val primaryByKey = HashMap<String, String>()
    ordered.forEach { row ->
        if (row.sourceId != PRIMARY_SOURCE_ID || identity(row) in hidden) return@forEach
        primaryByKey.putIfAbsent(
            row.duplicateKey(),
            row.path,
        )
    }
    ordered.forEach { row ->
        if (row.sourceId == PRIMARY_SOURCE_ID || identity(row) in hidden) return@forEach
        val primaryPath = primaryByKey[row.duplicateKey()] ?: return@forEach
        duplicates += DuplicateRow(
            row.sourceId,
            row.path,
            primaryPath,
        )
    }
    return duplicates
}

/**
 * Cross-drive identity of a file name.
 *
 * The same resource is stored as "Sexlyle .mp4" on OneDrive and "sexlyle.mp4" on Google, so
 * casing, spacing, punctuation and zero padding are normalised away before comparing.
 */
internal fun NetworkIndexEntity.duplicateKey(): String = naturalKey(
    name.substringBeforeLast('.')
        .filterNot { character ->
            character.isWhitespace() || character in DUPLICATE_IGNORED_CHARS
        },
)

/** Lower-cases and left-pads every digit run so "ep2" sorts before "ep10". */
internal fun naturalKey(raw: String): String {
    val lower = raw.lowercase()
    val sb = StringBuilder(lower.length + 8)
    var i = 0
    while (i < lower.length) {
        if (lower[i].isDigit()) {
            var j = i
            while (j < lower.length && lower[j].isDigit()) j++
            sb.append(
                lower.substring(
                    i,
                    j,
                ).padStart(
                    8,
                    '0',
                ),
            )
            i = j
        } else {
            sb.append(lower[i])
            i++
        }
    }
    return sb.toString()
}

/** Punctuation and spacing ignored when matching a mirrored copy across two drives. */
private val DUPLICATE_IGNORED_CHARS = setOf(
    '_',
    '-',
    '.',
    '·',
    '(',
    ')',
    '[',
    ']',
    '（',
    '）',
    '【',
    '】',
    '・',
    '～',
    '~',
)
