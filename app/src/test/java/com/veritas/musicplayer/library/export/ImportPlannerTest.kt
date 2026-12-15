package com.veritas.musicplayer.library.export

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ImportPlannerTest {
    private fun file(
        songs: List<ExportSong>, listens: List<ExportListen> = emptyList(),
        playlists: List<ExportPlaylist> = emptyList(), presets: List<ExportEqPreset> = emptyList(),
    ) = ExportFile(EXPORT_FORMAT, 1, 0, songs, listens, playlists, presets)

    private fun listen(song: Int, at: Long = 1000) = ExportListen(song, at, 0, 5000, 0)

    @Test
    fun uuidWinsOverPath_pathIsFallback() {
        val f = file(listOf(ExportSong("u1", "/old/a.mp3"), ExportSong(null, "/m/b.mp3")),
            listOf(listen(0), listen(1)))
        val local = listOf(SongRef(10, "u1", "/new/a.mp3"), SongRef(11, null, "/m/b.mp3"))
        assertEquals(listOf(10L, 11L), ImportPlanner.plan(f, local, emptyList(), emptyList()).listens.map { it.songId })
    }

    @Test fun unmatchedSongsAreSkippedAndCounted() {
        val f = file(listOf(ExportSong("zz", "/gone.mp3")), listOf(listen(0), listen(0, 2000)))
        val plan = ImportPlanner.plan(f, emptyList(), emptyList(), emptyList())
        assertEquals(2, plan.listensSkippedUnmatched); assertEquals(1, plan.unmatchedSongs)
        assertTrue(plan.listens.isEmpty())
    }

    @Test fun localDayHandlesNegativeOffsets() {
        assertEquals(-1, ImportPlanner.localDay(0, -60))
        assertEquals(0, ImportPlanner.localDay(0, 60))
    }

    @Test fun addedAtMadeUniqueKeepingAddOrder() {
        // list order is a manual reorder: added_at is not monotonic in list position
        assertEquals(listOf(12L, 10L, 11L), ImportPlanner.uniqueAddedAt(listOf(11, 10, 10)))
        // sorted: 10(idx1)->10, 10(idx2)->11 ... check below
    }

    @Test fun existingPlaylistNameSkippedCaseInsensitively() {
        val f = file(listOf(ExportSong("u1", "/a")), playlists = listOf(
            ExportPlaylist("GYM", 1, 1, listOf(ExportPlaylistItem(0, 5)))))
        val plan = ImportPlanner.plan(f, listOf(SongRef(1, "u1", "/a")), listOf("gym"), emptyList())
        assertEquals(1, plan.playlistsSkippedExisting); assertTrue(plan.playlists.isEmpty())
    }

    @Test fun validationRejectsBadIndexAndBadVersion() {
        assertThrows(ImportException::class.java) { ImportParser.validate(file(emptyList(), listOf(listen(0)))) }
        assertThrows(ImportException::class.java) {
            ImportParser.parse("""{"format":"music-player-export","version":2}""".byteInputStream())
        }
    }
}