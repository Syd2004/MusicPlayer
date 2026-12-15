package com.veritas.musicplayer.sound

import com.veritas.musicplayer.settings.SoundSettings
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNull
import org.junit.Test

class EqPresetTest {
    @Test
    fun parses_both_forms() {
        val expected = listOf(1f, 2f, 3f, 0f, 0f, 0f, 0f, -1f, -2f, -3f)
        assertEquals(expected, parseBandGains("1,2,3,0,0,0,0,-1,-2,-3"))
        assertEquals(expected, parseBandGains("[1, 2, 3, 0, 0, 0, 0, -1, -2, -3]"))
    }
    @Test fun rejects_malformed() {
        assertNull(parseBandGains("1,2,3"))                         // wrong count
        assertNull(parseBandGains("1,2,3,0,0,0,0,-1,-2,x"))         // not a number
        assertNull(parseBandGains("1,2,3,0,0,0,0,-1,-2,NaN"))       // non-finite
        assertNull(parseBandGains(""))
    }
    @Test fun clamps_out_of_range() {
        val g = parseBandGains("20,-20,0,0,0,0,0,0,0,0")!!
        assertEquals(12f, g[0], 0f); assertEquals(-12f, g[1], 0f)
    }
    @Test fun format_round_trips() {
        val g = listOf(1.5f, -2.25f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 12f)
        assertEquals(g, parseBandGains(formatBandGains(g)))
    }
    @Test fun name_normalization() = assertEquals("My Mix", normalizePresetName("  My   Mix "))
    @Test fun matches_builtin_curve() {
        val p = BuiltInPresets.all[1]
        val presets = BuiltInPresets.all.map { EqPreset(null, it.name, it.preampDb, it.bandGainsDb, true) }
        val s = SoundSettings(eqEnabled = true, bandGainsDb = p.bandGainsDb, preampDb = p.preampDb)
        assertEquals("Bass boost", matchingPreset(presets, s)?.name)
    }
}