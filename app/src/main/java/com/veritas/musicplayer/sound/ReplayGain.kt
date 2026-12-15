package com.veritas.musicplayer.sound

import com.veritas.musicplayer.settings.ReplayGainMode
import kotlin.math.log10
import kotlin.math.min

data class ReplayGainTags(
    val trackGainDb: Float?, val trackPeak: Float?,
    val albumGainDb: Float?, val albumPeak: Float?,
)

fun replayGainDb(mode: ReplayGainMode, tags: ReplayGainTags?): Float {
    if (tags == null || mode == ReplayGainMode.OFF) return 0f
    val (gainDb, peak) = when (mode) {
        ReplayGainMode.TRACK -> tags.trackGainDb to tags.trackPeak
        // Album mode falls back to track values when album tags are missing
        ReplayGainMode.ALBUM ->
            if (tags.albumGainDb != null) tags.albumGainDb to tags.albumPeak
            else tags.trackGainDb to tags.trackPeak
        ReplayGainMode.OFF -> return 0f
    }
    if (gainDb == null) return 0f                       // NULL column: no gain (design 5.1.7)
    if (peak == null || peak <= 0f) return gainDb
    return min(gainDb, -20f * log10(peak))              // never push the peak past full scale
}