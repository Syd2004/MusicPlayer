package com.veritas.musicplayer.ui.sound

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.veritas.musicplayer.settings.ReplayGainMode
import com.veritas.musicplayer.settings.SoundSettings
import com.veritas.musicplayer.sound.EqPreset
import com.veritas.musicplayer.sound.SavePresetResult
import com.veritas.musicplayer.sound.SoundRepository
import com.veritas.musicplayer.sound.matchingPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SoundUiState(
    val settings: SoundSettings,
    val presets: List<EqPreset>,
    val matching: EqPreset?,        // null = "Custom"
)

class SoundViewModel(private val repo: SoundRepository) : ViewModel() {

    private val draft = MutableStateFlow<SoundSettings?>(null)

    val uiState: StateFlow<SoundUiState?> =
        combine(draft.filterNotNull(), repo.presets) { s, presets ->
            SoundUiState(s, presets, matchingPreset(presets, s))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            draft.value = repo.settings.first()
            // First emission is the loaded value; persist only later edits. StateFlow conflates,
            // so a fast drag writes the latest value rather than every tick.
            draft.filterNotNull().drop(1).collect { repo.set(it) }
        }
    }

    private fun edit(f: (SoundSettings) -> SoundSettings) = draft.update { it?.let(f) }

    fun setEqEnabled(on: Boolean) = edit { it.copy(eqEnabled = on) }
    fun setPreamp(db: Float) = edit { it.copy(preampDb = db.coerceIn(-12f, 12f)) }
    fun setBand(i: Int, db: Float) = edit { s ->
        s.copy(bandGainsDb = s.bandGainsDb.toMutableList().also { it[i] = db.coerceIn(-12f, 12f) })
    }
    fun applyPreset(p: EqPreset) = edit { it.copy(preampDb = p.preampDb, bandGainsDb = p.bandGainsDb) }
    fun resetEq() = edit { it.copy(preampDb = 0f, bandGainsDb = List(SoundSettings.BAND_COUNT) { 0f }) }
    fun setReplayGainMode(m: ReplayGainMode) = edit { it.copy(replayGainMode = m) }

    suspend fun savePreset(name: String): SavePresetResult {
        val s = draft.value ?: return SavePresetResult.NameEmpty
        return repo.savePreset(name, s)
    }
    fun deletePreset(id: Long) { viewModelScope.launch { repo.deletePreset(id) } }

    companion object {
        fun factory(repo: SoundRepository) = viewModelFactory { initializer { SoundViewModel(repo) } }
    }
}

// Factory: match whatever StatsViewModel uses. Shape if you have none:
// viewModelFactory { initializer { SoundViewModel(container.soundRepository) } }