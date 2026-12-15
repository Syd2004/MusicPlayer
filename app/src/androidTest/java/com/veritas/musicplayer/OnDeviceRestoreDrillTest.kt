package com.veritas.musicplayer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.veritas.musicplayer.data.EqPresetEntity
import com.veritas.musicplayer.data.ListenEntity
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.PlaylistEntity
import com.veritas.musicplayer.data.PlaylistItemEntity
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.library.export.Exporter
import com.veritas.musicplayer.library.export.Importer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

@RunWith(AndroidJUnit4::class)
class OnDeviceRestoreDrillTest {

    private lateinit var context: Context
    private lateinit var db: MusicDatabase
    private lateinit var backupFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.databaseBuilder(context, MusicDatabase::class.java, "drill_test.db")
            .allowMainThreadQueries()
            .build()

        // Place backup file on device external storage
        backupFile = File(context.getExternalFilesDir(null), "music_player_backup.json")
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase("drill_test.db")
        backupFile.delete()
    }

    @Test
    fun executeRestoreDrillOnDevice() = runBlocking {
        // ---------------------------------------------------------------------
        // STEP 1: Seed Initial DB State & Export
        // ---------------------------------------------------------------------
        val s1 = db.songDao().insert(
            SongEntity(
                uuid = "drill-uuid-1",
                path = "/storage/emulated/0/Music/Track1.mp3",
                folder = "/storage/emulated/0/Music",
                fileSize = 4096L, fileModified = 1000L, format = "mp3", durationMs = 200_000L,
                title = "Track 1", searchText = "track 1", sortKey = "track 1", dateAdded = 1000L
            )
        )
        val s2 = db.songDao().insert(
            SongEntity(
                uuid = "drill-uuid-2",
                path = "/storage/emulated/0/Music/Track2.mp3",
                folder = "/storage/emulated/0/Music",
                fileSize = 8192L, fileModified = 1000L, format = "mp3", durationMs = 240_000L,
                title = "Track 2", searchText = "track 2", sortKey = "track 2", dateAdded = 1000L
            )
        )

        db.exportDao().insertListensIgnore(
            listOf(
                ListenEntity(songId = s1, startedAt = 1_700_000_000_000L, updatedAt = 1_700_000_200_000L, tzOffsetMin = 120, localDay = 19685, listenedMs = 200_000L, isPlay = 1),
                ListenEntity(songId = s2, startedAt = 1_700_000_300_000L, updatedAt = 1_700_000_540_000L, tzOffsetMin = 120, localDay = 19685, listenedMs = 240_000L, isPlay = 1)
            )
        )

        val plId = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Gym Mix", createdAt = 1_700_000_000_000L, updatedAt = 1_700_000_000_000L))
        db.playlistDao().insertItems(
            listOf(
                PlaylistItemEntity(playlistId = plId, songId = s1, position = 0, addedAt = 1_700_000_000_000L),
                PlaylistItemEntity(playlistId = plId, songId = s2, position = 1, addedAt = 1_700_000_010_000L)
            )
        )
        db.exportDao().insertEqPreset(EqPresetEntity(name = "Vocal Boost", preampDb = 1.5f, bandGains = "1,1,1,2,3,3,2,1,1,1"))

        // Export data to device storage file
        val exporter = Exporter(db)
        val exportReport = exporter.exportToFile(backupFile)

        // Capture Pre-Wipe Totals
        val expectedSongs = 2
        val expectedListens = exportReport.listens
        val expectedPlaylists = exportReport.playlists
        val expectedEqPresets = exportReport.eqPresets
        val expectedPlaylistItems = 2

        // ---------------------------------------------------------------------
        // STEP 2: Clear Database Completely (Simulating `pm clear`)
        // ---------------------------------------------------------------------
        db.clearAllTables()

        assertEquals(0, db.songDao().countAll())
        assertEquals(0, db.exportDao().allListens().size)
        assertEquals(0, db.exportDao().allPlaylists().size)
        assertEquals(0, db.exportDao().allPlaylistItems().size)

        // ---------------------------------------------------------------------
        // STEP 3: Rescan (Simulating Library Scanner re-populating `song` table)
        // ---------------------------------------------------------------------
        // In actual app flow, LibraryScanner scans storage and inserts SongEntity rows.
        // Paths & UUIDs generated from audio files are identical.
        db.songDao().insert(
            SongEntity(
                uuid = "drill-uuid-1",
                path = "/storage/emulated/0/Music/Track1.mp3",
                folder = "/storage/emulated/0/Music",
                fileSize = 4096L, fileModified = 1000L, format = "mp3", durationMs = 200_000L,
                title = "Track 1", searchText = "track 1", sortKey = "track 1", dateAdded = 1000L
            )
        )
        db.songDao().insert(
            SongEntity(
                uuid = "drill-uuid-2",
                path = "/storage/emulated/0/Music/Track2.mp3",
                folder = "/storage/emulated/0/Music",
                fileSize = 8192L, fileModified = 1000L, format = "mp3", durationMs = 240_000L,
                title = "Track 2", searchText = "track 2", sortKey = "track 2", dateAdded = 1000L
            )
        )
        assertEquals(expectedSongs, db.songDao().countAll())

        // ---------------------------------------------------------------------
        // STEP 4: Import Backup File
        // ---------------------------------------------------------------------
        val importer = Importer(db)
        val importReport = FileInputStream(backupFile).use { input ->
            importer.import(input)
        }

        // ---------------------------------------------------------------------
        // STEP 5: Compare Totals & Verify Zero Data Loss
        // ---------------------------------------------------------------------
        assertEquals(expectedListens, importReport.listensAdded)
        assertEquals(0, importReport.listensSkippedUnmatched)
        assertEquals(0, importReport.unmatchedSongs)
        assertEquals(expectedPlaylists, importReport.playlistsAdded)
        assertEquals(expectedEqPresets, importReport.presetsAdded)

        // DB Totals Verification
        assertEquals(expectedListens, db.exportDao().allListens().size)
        assertEquals(expectedPlaylists, db.exportDao().allPlaylists().size)
        assertEquals(expectedPlaylistItems, db.exportDao().allPlaylistItems().size)
        assertEquals(expectedEqPresets, db.exportDao().allEqPresets().size)
    }
}