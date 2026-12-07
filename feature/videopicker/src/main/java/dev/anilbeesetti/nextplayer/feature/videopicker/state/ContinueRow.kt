package dev.anilbeesetti.nextplayer.feature.videopicker.state

import dev.anilbeesetti.nextplayer.core.model.Video

/**
 * One card of the home "continue watching" strip.
 *
 * Cloud videos are played through short-lived URLs, so the strip carries the stable path through
 * [Video.path] plus the poster the history row remembered.
 */
data class ContinueRow(val video: Video, val thumb: String?)
