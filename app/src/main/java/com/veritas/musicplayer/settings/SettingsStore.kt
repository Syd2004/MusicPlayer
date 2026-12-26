package com.veritas.musicplayer.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "app_settings")

/**
 * Scalar settings store backed by Jetpack DataStore Preferences (Section 5.1.2, 5.8).
 */
class SettingsStore(
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    val settings: Flow<AppSettings> = dataStore.data.map(::mapPreferences)

    suspend fun updateScanFolders(scanFolders: Set<String>, excludeFolders: Set<String>) {
        dataStore.edit { prefs ->
            prefs[Keys.SCAN_FOLDERS] = scanFolders
            prefs[Keys.EXCLUDE_FOLDERS] = excludeFolders
        }
    }

    suspend fun updateRescanAfterAwayMinutes(minutes: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.RESCAN_AFTER_AWAY_MINUTES] = minutes.coerceAtLeast(0)
        }
    }

    suspend fun updateFocusSettings(focus: FocusSettings) {
        dataStore.edit { prefs ->
            prefs[Keys.ON_TRANSIENT_LOSS] = focus.onTransientLoss.name
            prefs[Keys.ON_DUCKABLE_LOSS] = focus.onDuckableLoss.name
            prefs[Keys.DUCK_VOLUME_PERCENT] = focus.duckVolumePercent.coerceIn(0, 100)
            prefs[Keys.ON_PERMANENT_LOSS] = focus.onPermanentLoss.name
            prefs[Keys.RESUME_AFTER_INTERRUPTION] = focus.resumeAfterInterruption
            prefs[Keys.PAUSE_ON_HEADPHONES_UNPLUGGED] = focus.pauseOnHeadphonesUnplugged
        }
    }

    suspend fun updateSoundSettings(sound: SoundSettings) {
        val normalizedBands = List(SoundSettings.BAND_COUNT) { idx ->
            sound.bandGainsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f)
        }
        dataStore.edit { prefs ->
            prefs[Keys.EQ_ENABLED] = sound.eqEnabled
            prefs[Keys.BAND_GAINS_DB] = normalizedBands.joinToString(",")
            prefs[Keys.PREAMP_DB] = sound.preampDb.coerceIn(-12f, 12f)
            prefs[Keys.REPLAY_GAIN_MODE] = sound.replayGainMode.name
            prefs[Keys.CROSSFADE_MS] = sound.crossfadeMs.coerceAtLeast(0)
        }
    }

    suspend fun updateExportSettings(scheduledExportEnabled: Boolean, exportFolder: String?) {
        dataStore.edit { prefs ->
            prefs[Keys.SCHEDULED_EXPORT_ENABLED] = scheduledExportEnabled
            if (exportFolder == null) {
                prefs.remove(Keys.EXPORT_FOLDER)
            } else {
                prefs[Keys.EXPORT_FOLDER] = exportFolder
            }
        }
    }

    suspend fun recordExportTimestamp(timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_EXPORT_AT_MS] = timestampMs
        }
    }

    suspend fun updateThemeMode(themeMode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = themeMode.name
        }
    }

    suspend fun updateLibraryViewMode(viewMode: LibraryViewMode) {
        dataStore.edit { prefs ->
            prefs[Keys.LIBRARY_VIEW_MODE] = viewMode.name
        }
    }

    suspend fun updateGridColumnCount(columns: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.GRID_COLUMN_COUNT] = columns.coerceIn(
                AppSettings.MIN_GRID_COLUMNS,
                AppSettings.MAX_GRID_COLUMNS,
            )
        }
    }

    suspend fun updateFontChoice(font: AppFont) {
        dataStore.edit { prefs ->
            prefs[Keys.FONT_CHOICE] = font.name
        }
    }

    suspend fun updateTabSort(tab: SortTab, preference: SortPreference) {
        dataStore.edit { prefs ->
            prefs[Keys.tabSortKey(tab)] = "${preference.field.name}:${preference.ascending}"
        }
    }

    fun playlistSort(playlistId: Long): Flow<SortPreference> =
        dataStore.data.map { prefs ->
            parseSortPreference(
                prefs[Keys.playlistSortKey(playlistId)],
                SortPreference(SortField.PLAYLIST_ORDER, ascending = true),
            )
        }

    suspend fun updatePlaylistSort(playlistId: Long, preference: SortPreference) {
        dataStore.edit { prefs ->
            prefs[Keys.playlistSortKey(playlistId)] = "${preference.field.name}:${preference.ascending}"
        }
    }

    suspend fun updateFirstRunCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.FIRST_RUN_COMPLETED] = completed
        }
    }

    private fun mapPreferences(prefs: Preferences): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            scanFolders = prefs[Keys.SCAN_FOLDERS] ?: defaults.scanFolders,
            excludeFolders = prefs[Keys.EXCLUDE_FOLDERS] ?: defaults.excludeFolders,
            rescanAfterAwayMinutes = prefs[Keys.RESCAN_AFTER_AWAY_MINUTES] ?: defaults.rescanAfterAwayMinutes,
            focus = FocusSettings(
                onTransientLoss = parseEnum(prefs[Keys.ON_TRANSIENT_LOSS], defaults.focus.onTransientLoss),
                onDuckableLoss = parseEnum(prefs[Keys.ON_DUCKABLE_LOSS], defaults.focus.onDuckableLoss),
                duckVolumePercent = prefs[Keys.DUCK_VOLUME_PERCENT] ?: defaults.focus.duckVolumePercent,
                onPermanentLoss = parseEnum(prefs[Keys.ON_PERMANENT_LOSS], defaults.focus.onPermanentLoss),
                resumeAfterInterruption = prefs[Keys.RESUME_AFTER_INTERRUPTION] ?: defaults.focus.resumeAfterInterruption,
                pauseOnHeadphonesUnplugged = prefs[Keys.PAUSE_ON_HEADPHONES_UNPLUGGED] ?: defaults.focus.pauseOnHeadphonesUnplugged,
            ),
            sound = SoundSettings(
                eqEnabled = prefs[Keys.EQ_ENABLED] ?: defaults.sound.eqEnabled,
                bandGainsDb = parseBandGains(prefs[Keys.BAND_GAINS_DB], defaults.sound.bandGainsDb),
                preampDb = prefs[Keys.PREAMP_DB] ?: defaults.sound.preampDb,
                replayGainMode = parseEnum(prefs[Keys.REPLAY_GAIN_MODE], defaults.sound.replayGainMode),
                crossfadeMs = prefs[Keys.CROSSFADE_MS] ?: defaults.sound.crossfadeMs,
            ),
            scheduledExportEnabled = prefs[Keys.SCHEDULED_EXPORT_ENABLED] ?: defaults.scheduledExportEnabled,
            exportFolder = prefs[Keys.EXPORT_FOLDER],
            lastExportAtMs = prefs[Keys.LAST_EXPORT_AT_MS] ?: defaults.lastExportAtMs,
            themeMode = parseEnum(prefs[Keys.THEME_MODE], defaults.themeMode),
            libraryViewMode = parseEnum(prefs[Keys.LIBRARY_VIEW_MODE], defaults.libraryViewMode),
            gridColumnCount = (prefs[Keys.GRID_COLUMN_COUNT] ?: defaults.gridColumnCount)
                .coerceIn(AppSettings.MIN_GRID_COLUMNS, AppSettings.MAX_GRID_COLUMNS),
            fontChoice = parseEnum(prefs[Keys.FONT_CHOICE], defaults.fontChoice),
            tabSorts = SortTab.entries.associateWith { tab ->
                parseSortPreference(prefs[Keys.tabSortKey(tab)], SortPreference.defaultFor(tab))
            },
            firstRunCompleted = prefs[Keys.FIRST_RUN_COMPLETED] ?: defaults.firstRunCompleted,
        )
    }

    private fun parseSortPreference(raw: String?, fallback: SortPreference): SortPreference {
        if (raw.isNullOrBlank()) return fallback
        val parts = raw.split(':')
        if (parts.size != 2) return fallback
        val field = parseEnum(parts[0], fallback.field)
        val ascending = parts[1].toBooleanStrictOrNull() ?: fallback.ascending
        return SortPreference(field = field, ascending = ascending)
    }

    private fun parseBandGains(raw: String?, fallback: List<Float>): List<Float> {
        if (raw.isNullOrBlank()) return fallback
        val parsed = raw.split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (parsed.size != SoundSettings.BAND_COUNT) return fallback
        return parsed
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw == null) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    private object Keys {
        val SCAN_FOLDERS = stringSetPreferencesKey("scan_folders")
        val EXCLUDE_FOLDERS = stringSetPreferencesKey("exclude_folders")
        val RESCAN_AFTER_AWAY_MINUTES = intPreferencesKey("rescan_after_away_minutes")

        val ON_TRANSIENT_LOSS = stringPreferencesKey("on_transient_loss")
        val ON_DUCKABLE_LOSS = stringPreferencesKey("on_duckable_loss")
        val DUCK_VOLUME_PERCENT = intPreferencesKey("duck_volume_percent")
        val ON_PERMANENT_LOSS = stringPreferencesKey("on_permanent_loss")
        val RESUME_AFTER_INTERRUPTION = booleanPreferencesKey("resume_after_interruption")
        val PAUSE_ON_HEADPHONES_UNPLUGGED = booleanPreferencesKey("pause_on_headphones_unplugged")

        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val BAND_GAINS_DB = stringPreferencesKey("band_gains_db")
        val PREAMP_DB = floatPreferencesKey("preamp_db")
        val REPLAY_GAIN_MODE = stringPreferencesKey("replay_gain_mode")
        val CROSSFADE_MS = intPreferencesKey("crossfade_ms")

        val SCHEDULED_EXPORT_ENABLED = booleanPreferencesKey("scheduled_export_enabled")
        val EXPORT_FOLDER = stringPreferencesKey("export_folder")
        val LAST_EXPORT_AT_MS = longPreferencesKey("last_export_at_ms")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val GRID_COLUMN_COUNT = intPreferencesKey("grid_column_count")
        val FONT_CHOICE = stringPreferencesKey("font_choice")
        val FIRST_RUN_COMPLETED = booleanPreferencesKey("first_run_completed")

        fun tabSortKey(tab: SortTab): Preferences.Key<String> =
            stringPreferencesKey("sort_tab_${tab.name.lowercase()}")

        fun playlistSortKey(playlistId: Long): Preferences.Key<String> =
            stringPreferencesKey("playlist_sort_$playlistId")
    }
}
