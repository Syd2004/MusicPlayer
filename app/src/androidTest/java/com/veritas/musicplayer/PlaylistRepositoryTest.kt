package com.veritas.musicplayer

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.library.playlist.AddResult
import com.veritas.musicplayer.library.playlist.PlaylistRepository
import com.veritas.musicplayer.library.playlist.PlaylistSaveResult
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNotNull
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistRepositoryTest {
    private lateinit var db: MusicDatabase
    private lateinit var repo: PlaylistRepository
    private var now = 1_000L
    private val byName = SortPreference(SortField.NAME, true)
    private val inOrder = SortPreference(SortField.PLAYLIST_ORDER, true)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MusicDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = PlaylistRepository(db, nowMs = { now })
    }
    @After
    fun tearDown() = db.close()

    private fun song(title: String, missing: Boolean) = SongEntity(
        uuid = null,
        path = "/music/$title.mp3",
        folder = "/music",
        fileSize = 1_000,
        fileModified = 1,
        format = "mp3",
        durationMs = 200_000,
        title = title,
        searchText = title.lowercase(),
        sortKey = title.lowercase(),
        dateAdded = 1,
        isMissing = missing,
        missingSince = if (missing) now else null,
    )

    // Use the same SongEntity seeding pattern as ExportImportRoundTripTest.
    private suspend fun seedSong(title: String, missing: Boolean = false): Long =
        db.songDao().insert(song(title, missing))

    private suspend fun detail(id: Long) = repo.playlist(id, inOrder).first()!!
    private suspend fun create(name: String, songs: List<Long> = emptyList()) =
        (repo.create(name, songs) as PlaylistSaveResult.Saved).id

    @Test
    fun duplicatesAreAllowed() = runBlocking {
        val s = seedSong("a")
        val p = create("P")
        repo.add(p, listOf(s, s))
        assertEquals(listOf(s, s), detail(p).entries.map { it.song.id })
    }

    @Test fun addReportsAlreadyPresent() = runBlocking {
        val a = seedSong("a"); val b = seedSong("b")
        val p = create("P", listOf(a))
        assertEquals(AddResult(added = 2, alreadyPresent = 1), repo.add(p, listOf(a, b)))
    }

    @Test fun itemsAddedTogetherKeepOrderWithIncreasingAddedAt() = runBlocking {
        val ids = listOf(seedSong("a"), seedSong("b"), seedSong("c"))
        val p = create("P", ids)
        val e = detail(p).entries
        assertEquals(ids, e.map { it.song.id })
        assertEquals(listOf(0, 1, 2), e.map { it.position })
        assertTrue(e.zipWithNext().all { (x, y) -> y.addedAt > x.addedAt })
        repo.add(p, listOf(ids[0]))
        val after = detail(p).entries
        assertTrue(after.last().addedAt > after[2].addedAt)     // later adds stay strictly after
        assertEquals(3, after.last().position)
    }

    @Test fun removeDuplicatesKeepsFirstAndRenumbers() = runBlocking {
        val a = seedSong("a"); val b = seedSong("b")
        val p = create("P", listOf(a, b, a, b, a))
        assertEquals(3, detail(p).duplicateCount)
        assertEquals(3, repo.removeDuplicates(p))
        val d = detail(p)
        assertEquals(listOf(a, b), d.entries.map { it.song.id })
        assertEquals(listOf(0, 1), d.entries.map { it.position })
        assertEquals(0, d.duplicateCount)
        assertEquals(0, repo.removeDuplicates(p))                // idempotent
    }

    @Test fun missingSongsStayAndAreCountedSeparately() = runBlocking {
        val a = seedSong("a"); val gone = seedSong("gone", missing = true)
        val p = create("P", listOf(a, gone))
        val d = detail(p)
        assertEquals(2, d.entries.size)
        assertTrue(d.entries[1].isMissing)
        assertEquals(1, d.playableCount); assertEquals(1, d.missingCount)
        val row = repo.playlists(byName).first().single()
        assertEquals(1, row.songCount); assertEquals(1, row.missingCount)
        assertEquals(listOf(a), row.sampleSongs.map { it.first })   // missing song not in the collage
    }

    @Test fun missingEntriesCanBeRemoved() = runBlocking {
        val a = seedSong("a"); val gone = seedSong("gone", missing = true)
        val p = create("P", listOf(a, gone))
        repo.remove(p, listOf(detail(p).entries[1].itemId))
        assertEquals(listOf(a), detail(p).entries.map { it.song.id })
    }

    @Test fun dedupeAlsoCollapsesMissingDuplicates() = runBlocking {
        val gone = seedSong("gone", missing = true)
        val p = create("P", listOf(gone, gone))
        assertEquals(1, repo.removeDuplicates(p))
    }

    @Test fun purgeMissingCascadesPlaylistEntries() = runBlocking {
        val a = seedSong("a"); val gone = seedSong("gone", missing = true)
        val p = create("P", listOf(a, gone))
        db.songDao().deleteMissing()
        assertEquals(listOf(a), detail(p).entries.map { it.song.id })
    }

    @Test fun moveReordersAndNoOpDoesNotTouch() = runBlocking {
        val ids = listOf(seedSong("a"), seedSong("b"), seedSong("c"))
        val p = create("P", ids)
        val items = detail(p).entries.map { it.itemId }
        now = 2_000
        repo.move(p, items[0], 2)
        assertEquals(listOf(ids[1], ids[2], ids[0]), detail(p).entries.map { it.song.id })
        assertEquals(2_000, detail(p).updatedAt)
        now = 3_000
        repo.move(p, items[0], 2)                                // already there
        assertEquals(2_000, detail(p).updatedAt)
    }

    @Test fun orderAddedSortIsAViewOnly() = runBlocking {
        val ids = listOf(seedSong("a"), seedSong("b"))
        val p = create("P", ids)
        repo.move(p, detail(p).entries[1].itemId, 0)             // manual order is now b, a
        val added = repo.playlist(p, SortPreference(SortField.ORDER_ADDED, true)).first()!!
        assertEquals(ids, added.entries.map { it.song.id })      // a was added first
        assertEquals(listOf(ids[1], ids[0]), detail(p).entries.map { it.song.id })  // stored order unchanged
    }

    @Test fun namingRulesApply() = runBlocking {
        assertEquals(PlaylistSaveResult.NameEmpty, repo.create("   "))
        assertEquals(PlaylistSaveResult.NameTooLong, repo.create("a".repeat(41)))
        val p = create("  Gym   Mix ")
        assertEquals("Gym Mix", detail(p).name)
        assertEquals(PlaylistSaveResult.NameTaken, repo.create("gym mix"))
    }

    @Test fun renameRules() = runBlocking {
        val p = create("Gym"); val q = create("Run")
        assertEquals(PlaylistSaveResult.Saved(p), repo.rename(p, "GYM"))     // case-only rename of itself
        assertEquals("GYM", detail(p).name)
        assertEquals(PlaylistSaveResult.NameTaken, repo.rename(p, "run"))
        assertEquals(PlaylistSaveResult.NameEmpty, repo.rename(q, " "))
        assertEquals("Run", detail(q).name)                                   // failed rename changes nothing
    }

    @Test fun updatedAtChangesOnEveryEdit() = runBlocking {
        val a = seedSong("a"); val b = seedSong("b")
        val p = create("P", listOf(a, a))
        suspend fun at(t: Long, block: suspend () -> Unit): Long { now = t; block(); return detail(p).updatedAt }
        assertEquals(2_000, at(2_000) { repo.rename(p, "Q") })
        assertEquals(3_000, at(3_000) { repo.add(p, listOf(b)) })
        assertEquals(4_000, at(4_000) { repo.removeDuplicates(p) })
        assertEquals(5_000, at(5_000) { repo.remove(p, listOf(detail(p).entries[0].itemId)) })
        assertEquals(1_000, detail(p).createdAt)
    }

    @Test fun deletePlaylistLeavesSongs() = runBlocking {
        val a = seedSong("a")
        val p = create("P", listOf(a))
        repo.delete(p)
        assertNull(repo.playlist(p, inOrder).first())
        assertNotNull(db.songDao().getById(a))
    }
}