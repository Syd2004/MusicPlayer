package com.veritas.musicplayer.sound

import com.veritas.musicplayer.common.NameRules
import com.veritas.musicplayer.settings.SoundSettings

data class EqPreset(
    val id: Long?,              // null for built-in presets
    val name: String,
    val preampDb: Float,
    val bandGainsDb: List<Float>,
    val builtIn: Boolean,
)

/** Accepts "1,2,3,..." and "[1,2,3,...]", the same two forms the importer accepts. Null if malformed. */
fun parseBandGains(raw: String): List<Float>? {
    val parts = raw.trim().removePrefix("[").removeSuffix("]").split(',').map { it.trim() }
    if (parts.size != SoundSettings.BAND_COUNT) return null
    val values = parts.map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
    return values.map { it.coerceIn(-12f, 12f) }
}

fun formatBandGains(gains: List<Float>): String = gains.joinToString(",")

fun normalizePresetName(raw: String): String = NameRules.normalize(raw)

/** The preset whose values equal the current settings, if any (for the dropdown label). */
fun matchingPreset(presets: List<EqPreset>, s: SoundSettings): EqPreset? =
    presets.firstOrNull { p ->
        p.preampDb == s.preampDb && p.bandGainsDb.size == s.bandGainsDb.size &&
                p.bandGainsDb.indices.all { p.bandGainsDb[it] == s.bandGainsDb[it] }
    }