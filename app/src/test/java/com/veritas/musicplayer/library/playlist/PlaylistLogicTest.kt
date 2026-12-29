package com.veritas.musicplayer.library.playlist

import com.veritas.musicplayer.library.SongRow
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNull
import org.junit.Test

class PlaylistLogicTest {
    private fun song(id: Long, title: String = "t$id") = SongRow(
        id = id, uuid = null, path = "/m/$id.mp3", folder = "/m", title = title,
        artistDisplay = "A", artistNames = listOf("A"), albumTitle = null, albumId = null,
        trackNo = null, discNo = null, year = null, durationMs = 1000,
        dateCreated = id, dateModified = id,
        sortKey = title.lowercase(), artistSortKey = "a", albumSortKey = "",
    )
    private fun entry(itemId: Long, songId: Long, pos: Int, addedAt: Long = itemId,
                      missing: Boolean = false, title: String = "t$songId") =
        PlaylistEntryRow(itemId, pos, addedAt, song(songId, title), missing)

    @Test
    fun duplicatesKeepFirstEntry() {
        val refs = listOf(ItemRef(1, 10), ItemRef(2, 11), ItemRef(3, 10), ItemRef(4, 10))
        assertEquals(listOf(3L, 4L), PlaylistLogic.duplicateItemIds(refs))
    }
    @Test fun noDuplicatesGivesEmpty() {
        assertEquals(emptyList<Long>(), PlaylistLogic.duplicateItemIds(listOf(ItemRef(1, 1), ItemRef(2, 2))))
        assertEquals(emptyList<Long>(), PlaylistLogic.duplicateItemIds(emptyList()))
    }
    @Test fun addedAtStrictlyIncreasing() {
        assertEquals(listOf(100L, 101L, 102L), PlaylistLogic.addedAtValues(0, 100, 3))
    }
    @Test fun addedAtBumpsPastNewerExistingValue() {
        assertEquals(listOf(501L, 502L), PlaylistLogic.addedAtValues(500, 100, 2))   // clock behind
        assertEquals(listOf(101L), PlaylistLogic.addedAtValues(100, 100, 1))          // equal clock
    }
    @Test fun moveCases() {
        val ids = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(2L, 3L, 1L, 4L), PlaylistLogic.moved(ids, 1, 2))
        assertEquals(listOf(4L, 1L, 2L, 3L), PlaylistLogic.moved(ids, 4, 0))
        assertEquals(listOf(1L, 3L, 4L, 2L), PlaylistLogic.moved(ids, 2, 99))   // clamped to end
        assertEquals(listOf(2L, 1L, 3L, 4L), PlaylistLogic.moved(ids, 1, -5).let { PlaylistLogic.moved(it, 2, 0) })
        assertEquals(ids, PlaylistLogic.moved(ids, 99, 0))                       // unknown id
    }
    @Test fun playbackSkipsMissing() {
        val es = listOf(entry(1, 10, 0), entry(2, 11, 1, missing = true), entry(3, 12, 2))
        assertEquals(PlaybackPlan(listOf(10L, 12L), 0), PlaylistLogic.playbackPlan(es))
        assertEquals(PlaybackPlan(listOf(10L, 12L), 1), PlaylistLogic.playbackPlan(es, tappedItemId = 3))
    }
    @Test fun playbackTapOnMissingIsNull() {
        val es = listOf(entry(1, 10, 0), entry(2, 11, 1, missing = true))
        assertNull(PlaylistLogic.playbackPlan(es, tappedItemId = 2))
    }
    @Test fun playbackAllMissingIsNull() {
        assertNull(PlaylistLogic.playbackPlan(listOf(entry(1, 10, 0, missing = true))))
        assertNull(PlaylistLogic.playbackPlan(emptyList()))
    }
    @Test fun playbackWithDuplicatesStartsAtTappedEntry() {
        val es = listOf(entry(1, 10, 0), entry(2, 11, 1), entry(3, 10, 2))
        assertEquals(PlaybackPlan(listOf(10L, 11L, 10L), 2), PlaylistLogic.playbackPlan(es, tappedItemId = 3))
    }
    @Test fun sortByOrderAddedAndDescending() {
        val es = listOf(entry(1, 10, 0, addedAt = 30), entry(2, 11, 1, addedAt = 10), entry(3, 12, 2, addedAt = 20))
        val asc = SortPreference(SortField.ORDER_ADDED, ascending = true)
        assertEquals(listOf(2L, 3L, 1L), PlaylistLogic.sortEntries(es, asc).map { it.itemId })
        assertEquals(listOf(1L, 3L, 2L), PlaylistLogic.sortEntries(es, asc.copy(ascending = false)).map { it.itemId })
    }
    @Test fun playlistOrderUsesPosition() {
        val es = listOf(entry(1, 10, 2), entry(2, 11, 0), entry(3, 12, 1))
        val pref = SortPreference(SortField.PLAYLIST_ORDER, ascending = true)
        assertEquals(listOf(2L, 3L, 1L), PlaylistLogic.sortEntries(es, pref).map { it.itemId })
    }
    @Test fun songSortTiesBreakByPosition() {
        val es = listOf(entry(1, 10, 1, title = "same"), entry(2, 10, 0, title = "same"), entry(3, 11, 2, title = "aaa"))
        val pref = SortPreference(SortField.TITLE, ascending = true)
        assertEquals(listOf(3L, 2L, 1L), PlaylistLogic.sortEntries(es, pref).map { it.itemId })
    }
    @Test fun playlistsSortByNameIgnoringTheOnlyWhenNotStripped() {
        fun row(id: Long, name: String, count: Int = 0, c: Long = 0, u: Long = 0) =
            PlaylistRow(id, name, count, 0, c, u, emptyList())
        val rows = listOf(row(1, "The Mix"), row(2, "Alpha"), row(3, "zed"))
        val byName = PlaylistLogic.sortPlaylists(rows, SortPreference(SortField.NAME, true))
        assertEquals(listOf(2L, 1L, 3L), byName.map { it.id })   // "the mix" sorts under T, as the visual doc says
        val byCount = PlaylistLogic.sortPlaylists(
            listOf(row(1, "a", 5), row(2, "b", 9), row(3, "c", 5)), SortPreference(SortField.SONG_COUNT, false))
        assertEquals(listOf(2L, 3L, 1L), byCount.map { it.id })  // desc; ties reversed by name too
    }

    @Test fun filterEntriesMatchesTitleAndArtistAccentInsensitively() {
        val beyonceSong = SongRow(
            id = 1, uuid = null, path = "/m/1.mp3", folder = "/m", title = "Déjà Vu",
            artistDisplay = "Beyoncé", artistNames = listOf("Beyoncé"), albumTitle = null, albumId = null,
            trackNo = null, discNo = null, year = null, durationMs = 1000,
            dateCreated = 1, dateModified = 1,
            sortKey = "déjà vu", artistSortKey = "beyoncé", albumSortKey = "",
        )
        val otherSong = song(2, title = "Midnight")
        val entries = listOf(
            PlaylistEntryRow(10, 0, 1, beyonceSong, false),
            PlaylistEntryRow(20, 1, 2, otherSong, false),
        )

        assertEquals(listOf(10L), PlaylistLogic.filterEntries(entries, "deja").map { it.itemId })
        assertEquals(listOf(10L), PlaylistLogic.filterEntries(entries, "BEYONCE").map { it.itemId })
        assertEquals(listOf(20L), PlaylistLogic.filterEntries(entries, "night").map { it.itemId })
        assertEquals(listOf(10L, 20L), PlaylistLogic.filterEntries(entries, "   ").map { it.itemId })
        assertEquals(emptyList<Long>(), PlaylistLogic.filterEntries(entries, "zzzz").map { it.itemId })
    }
}