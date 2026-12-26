package com.veritas.musicplayer.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultsAndUpdatesMatchDesignSpec() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.root, "test_settings.preferences_pb") },
        )
        val store = SettingsStore(dataStore)

        val initial = store.settings.first()
        assertEquals(emptySet<String>(), initial.scanFolders)
        assertEquals(30, initial.rescanAfterAwayMinutes)
        assertEquals(TransientFocusAction.PAUSE, initial.focus.onTransientLoss)
        assertEquals(DuckableFocusAction.DUCK, initial.focus.onDuckableLoss)
        assertEquals(20, initial.focus.duckVolumePercent)
        assertEquals(PermanentFocusAction.IGNORE, initial.focus.onPermanentLoss)
        assertTrue(initial.focus.resumeAfterInterruption)
        assertTrue(initial.focus.pauseOnHeadphonesUnplugged)
        assertFalse(initial.sound.eqEnabled)
        assertEquals(List(10) { 0f }, initial.sound.bandGainsDb)
        assertEquals(0f, initial.sound.preampDb)
        assertEquals(ReplayGainMode.TRACK, initial.sound.replayGainMode)
        assertEquals(0, initial.sound.crossfadeMs)
        assertTrue(initial.scheduledExportEnabled)
        assertNull(initial.exportFolder)
        assertEquals(ThemeMode.SYSTEM, initial.themeMode)
        assertEquals(LibraryViewMode.LIST, initial.libraryViewMode)
        assertEquals(AppSettings.DEFAULT_GRID_COLUMNS, initial.gridColumnCount)
        assertEquals(AppFont.BARLOW_CONDENSED, initial.fontChoice)
        assertEquals(SortPreference(SortField.TITLE, ascending = true), initial.tabSorts[SortTab.SONGS])
        assertEquals(SortPreference(SortField.NAME, ascending = true), initial.tabSorts[SortTab.ARTISTS])
        assertFalse(initial.firstRunCompleted)

        store.updateLibraryViewMode(LibraryViewMode.GRID)
        store.updateGridColumnCount(10)
        store.updateFontChoice(AppFont.SYSTEM)
        store.updateTabSort(SortTab.SONGS, SortPreference(SortField.DATE_CREATED, ascending = false))
        store.updateFirstRunCompleted(true)

        store.updateSoundSettings(
            SoundSettings(
                eqEnabled = true,
                bandGainsDb = List(10) { idx -> if (idx == 0) 20f else -20f },
                preampDb = -15f,
                replayGainMode = ReplayGainMode.ALBUM,
                crossfadeMs = 1500,
            ),
        )
        val updated = store.settings.first()
        assertEquals(LibraryViewMode.GRID, updated.libraryViewMode)
        assertEquals(AppSettings.MAX_GRID_COLUMNS, updated.gridColumnCount)
        assertEquals(AppFont.SYSTEM, updated.fontChoice)
        assertEquals(
            SortPreference(SortField.DATE_CREATED, ascending = false),
            updated.tabSorts[SortTab.SONGS],
        )
        assertTrue(updated.sound.eqEnabled)
        assertEquals(12f, updated.sound.bandGainsDb[0])
        assertEquals(-12f, updated.sound.bandGainsDb[1])
        assertEquals(-12f, updated.sound.preampDb)
        assertEquals(ReplayGainMode.ALBUM, updated.sound.replayGainMode)
        assertEquals(1500, updated.sound.crossfadeMs)
        assertTrue(updated.firstRunCompleted)
    }

    @Test
    fun playlistSortDefaultsAndPersistsPerPlaylist() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.root, "test_playlist_sort.preferences_pb") },
        )
        val store = SettingsStore(dataStore)

        assertEquals(
            SortPreference(SortField.PLAYLIST_ORDER, ascending = true),
            store.playlistSort(1L).first(),
        )

        store.updatePlaylistSort(1L, SortPreference(SortField.TITLE, ascending = false))
        assertEquals(
            SortPreference(SortField.TITLE, ascending = false),
            store.playlistSort(1L).first(),
        )
        assertEquals(
            SortPreference(SortField.PLAYLIST_ORDER, ascending = true),
            store.playlistSort(2L).first(),
        )
    }
}
