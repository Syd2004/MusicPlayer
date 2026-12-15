package com.veritas.musicplayer.settings

enum class TransientFocusAction {
    PAUSE,
    IGNORE,
}

enum class DuckableFocusAction {
    DUCK,
    PAUSE,
    IGNORE,
}

enum class PermanentFocusAction {
    PAUSE,
    IGNORE,
}

enum class ReplayGainMode {
    OFF,
    TRACK,
    ALBUM,
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class LibraryViewMode {
    LIST,
    GRID,
}

enum class AppFont {
    BARLOW_CONDENSED,
    SYSTEM,
}

enum class SortTab {
    SONGS,
    ALBUMS,
    ARTISTS,
    GENRES,
    FOLDERS,
    PLAYLISTS,
}

enum class SortField {
    TITLE,
    NAME,
    ARTIST,
    ALBUM,
    ALBUM_ARTIST,
    YEAR,
    DURATION,
    SONG_COUNT,
    DATE_CREATED,
    DATE_MODIFIED,
    TOTAL_LISTEN_TIME,
    PLAYLIST_ORDER,
    ORDER_ADDED,
}

data class SortPreference(
    val field: SortField,
    val ascending: Boolean = true,
) {
    companion object {
        fun defaultFor(tab: SortTab): SortPreference = when (tab) {
            SortTab.SONGS -> SortPreference(SortField.TITLE, ascending = true)
            SortTab.ALBUMS -> SortPreference(SortField.TITLE, ascending = true)
            SortTab.ARTISTS, SortTab.GENRES, SortTab.FOLDERS, SortTab.PLAYLISTS ->
                SortPreference(SortField.NAME, ascending = true)
        }
    }
}

data class FocusSettings(
    val onTransientLoss: TransientFocusAction = TransientFocusAction.PAUSE,
    val onDuckableLoss: DuckableFocusAction = DuckableFocusAction.DUCK,
    val duckVolumePercent: Int = 20,
    val onPermanentLoss: PermanentFocusAction = PermanentFocusAction.IGNORE,
    val resumeAfterInterruption: Boolean = true,
    val pauseOnHeadphonesUnplugged: Boolean = true,
)

data class SoundSettings(
    val eqEnabled: Boolean = false,
    val bandGainsDb: List<Float> = List(BAND_COUNT) { 0f },
    val preampDb: Float = 0f,
    val replayGainMode: ReplayGainMode = ReplayGainMode.TRACK,
    val crossfadeMs: Int = 0,
) {
    companion object {
        const val BAND_COUNT = 10
        val BAND_FREQUENCIES_HZ = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    }
}

data class AppSettings(
    val scanFolders: Set<String> = emptySet(),
    val excludeFolders: Set<String> = emptySet(),
    val rescanAfterAwayMinutes: Int = 30,
    val focus: FocusSettings = FocusSettings(),
    val sound: SoundSettings = SoundSettings(),
    val scheduledExportEnabled: Boolean = true,
    val exportFolder: String? = null,
    val lastExportAtMs: Long = 0L,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.LIST,
    val gridColumnCount: Int = DEFAULT_GRID_COLUMNS,
    val fontChoice: AppFont = AppFont.BARLOW_CONDENSED,
    val tabSorts: Map<SortTab, SortPreference> = SortTab.entries.associateWith(SortPreference::defaultFor),
    val firstRunCompleted: Boolean = false,
) {
    companion object {
        const val MIN_GRID_COLUMNS = 2
        const val MAX_GRID_COLUMNS = 4
        const val DEFAULT_GRID_COLUMNS = 3
    }
}
