package com.veritas.musicplayer.sound

import com.veritas.musicplayer.settings.ReplayGainMode
import junit.framework.TestCase.assertEquals
import org.junit.Test

class ReplayGainTest {
    private val tags = ReplayGainTags(trackGainDb = -8f, trackPeak = 0.5f, albumGainDb = -5f, albumPeak = 0.9f)
    private fun db(m: ReplayGainMode, t: ReplayGainTags?) = replayGainDb(m, t)

    @Test
    fun off_and_null_tags_give_zero() {
        assertEquals(0f, db(ReplayGainMode.OFF, tags), 0f)
        assertEquals(0f, db(ReplayGainMode.TRACK, null), 0f)
        assertEquals(0f, db(ReplayGainMode.TRACK, ReplayGainTags(null, null, null, null)), 0f)
    }
    @Test fun attenuation_is_not_capped() = assertEquals(-8f, db(ReplayGainMode.TRACK, tags), 1e-4f)
    @Test fun boost_is_capped_by_peak() {
        val t = ReplayGainTags(+6f, 0.9f, null, null)           // cap = -20*log10(0.9) = 0.915 dB
        assertEquals(0.915f, db(ReplayGainMode.TRACK, t), 0.001f)
    }
    @Test fun album_mode_uses_album_then_falls_back_to_track() {
        assertEquals(-5f, db(ReplayGainMode.ALBUM, tags), 1e-4f)
        assertEquals(-8f, db(ReplayGainMode.ALBUM, tags.copy(albumGainDb = null)), 1e-4f)
    }
    @Test fun missing_peak_means_no_cap() =
        assertEquals(6f, db(ReplayGainMode.TRACK, ReplayGainTags(6f, null, null, null)), 1e-4f)
}