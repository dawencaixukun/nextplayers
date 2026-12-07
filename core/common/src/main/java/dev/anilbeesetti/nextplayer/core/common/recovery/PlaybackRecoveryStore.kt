package dev.anilbeesetti.nextplayer.core.common.recovery

import android.content.Context

/**
 * Checkpoint of the playback that was running when the process died. Written
 * periodically by [dev.anilbeesetti.nextplayer.feature.player.service.PlayerService],
 * read once by MainActivity after a crash and cleared right after.
 */
object PlaybackRecoveryStore {

    private const val SP = "playback_recovery"
    private const val KEY_URI = "uri"
    private const val KEY_TITLE = "title"
    private const val KEY_POSITION = "position"
    private const val KEY_TS = "ts"
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    data class Recovery(val uri: String, val title: String, val positionMs: Long)

    fun save(context: Context, uri: String, title: String?, positionMs: Long) {
        if (uri.isBlank()) return
        context.getSharedPreferences(
            SP,
            Context.MODE_PRIVATE,
        ).edit()
            .putString(
                KEY_URI,
                uri,
            )
            .putString(
                KEY_TITLE,
                title ?: "",
            )
            .putLong(
                KEY_POSITION,
                positionMs,
            )
            .putLong(
                KEY_TS,
                System.currentTimeMillis(),
            )
            .apply()
    }

    fun load(context: Context): Recovery? {
        val sp = context.getSharedPreferences(
            SP,
            Context.MODE_PRIVATE,
        )
        val uri = sp.getString(
            KEY_URI,
            null,
        ) ?: return null
        val ts = sp.getLong(
            KEY_TS,
            0L,
        )
        if (System.currentTimeMillis() - ts > MAX_AGE_MS) return null
        return Recovery(
            uri = uri,
            title = sp.getString(
                KEY_TITLE,
                "",
            ) ?: "",
            positionMs = sp.getLong(
                KEY_POSITION,
                0L,
            ),
        )
    }

    fun clear(context: Context) {
        context.getSharedPreferences(
            SP,
            Context.MODE_PRIVATE,
        ).edit().clear().apply()
    }
}
