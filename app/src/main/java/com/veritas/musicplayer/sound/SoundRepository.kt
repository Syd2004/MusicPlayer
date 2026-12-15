package com.veritas.musicplayer.sound

import com.veritas.musicplayer.common.NameCheck
import com.veritas.musicplayer.common.NameRules
import com.veritas.musicplayer.data.EqPresetDao
import com.veritas.musicplayer.data.EqPresetEntity
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.SoundSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

sealed interface SavePresetResult {
    data class Saved(val id: Long) : SavePresetResult
    data object NameEmpty : SavePresetResult
    data object NameTooLong : SavePresetResult
    data object NameTaken : SavePresetResult
}

class SoundRepository(
    private val settingsStore: SettingsStore,
    private val presetDao: EqPresetDao,
) {
    val settings: Flow<SoundSettings> =
        settingsStore.settings.map { it.sound }.distinctUntilChanged()

    /** Built-ins first, then saved presets by name. Rows with unparseable gains are skipped. */
    val presets: Flow<List<EqPreset>> = presetDao.observeAll().map { rows ->
        val saved = rows.mapNotNull { r ->
            val gains = parseBandGains(r.bandGains) ?: return@mapNotNull null
            EqPreset(r.id, r.name, r.preampDb.coerceIn(-12f, 12f), gains, builtIn = false)
        }
        BuiltInPresets.all.map { EqPreset(null, it.name, it.preampDb, it.bandGainsDb, builtIn = true) } + saved
    }

    /** Whole-value write; the ViewModel's draft is the source of truth. */
    suspend fun set(s: SoundSettings) = settingsStore.updateSoundSettings(s)

    // Takes the curve explicitly so a save right after a drag can't read a stale stored value.
    suspend fun savePreset(rawName: String, from: SoundSettings): SavePresetResult {
        val name = when (val c = NameRules.check(rawName, presets.first().map { it.name })) {
            is NameCheck.Ok -> c.name
            NameCheck.Empty -> return SavePresetResult.NameEmpty
            NameCheck.TooLong -> return SavePresetResult.NameTooLong
            NameCheck.Taken -> return SavePresetResult.NameTaken
        }
        val id = presetDao.insert(
            EqPresetEntity(name = name, preampDb = from.preampDb, bandGains = formatBandGains(from.bandGainsDb))
        )
        return SavePresetResult.Saved(id)
    }

    suspend fun deletePreset(id: Long) = presetDao.deleteById(id)
}