package com.veritas.musicplayer.library.export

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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class ExportImportRoundTripTest {
    private lateinit var ctx: Context
    private lateinit var db: MusicDatabase
    private lateinit var exporter: Exporter
    private lateinit var importer: Importer

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, MusicDatabase::class.java).build()
        exporter = Exporter(db, clock = { 1_765_100_000_000L })
        importer = Importer(db)
    }

    @After
    fun tearDown() = db.close()

    // ---------- helpers ----------

    private fun song(path: String, uuid: String?) = SongEntity(
        uuid = uuid, path = path, folder = path.substringBeforeLast('/'),
        fileSize = 1000, fileModified = 1, format = "mp3", durationMs = 200_000,
        title = path.substringAfterLast('/'), searchText = path.lowercase(),
        sortKey = path.lowercase(), dateAdded = 1,
    )

    private suspend fun insertSong(path: String, uuid: String?): Long =
        db.songDao().insert(song(path, uuid))

    /** Stands in for "fresh install, then the scan finds the same files again" (new row ids). */
    private suspend fun rescan() {
        insertSong("/m/a.mp3", "uuid-a")
        insertSong("/m/b.mp3", "uuid-b")
        insertSong("/m/c.mp3", null)
        insertSong("/m/unused.mp3", "uuid-unused")
    }

    private suspend fun seed() {
        val a = insertSong("/m/a.mp3", "uuid-a")
        val b = insertSong("/m/b.mp3", "uuid-b")
        val c = insertSong("/m/c.mp3", null)          // no SONG_ID: matched by path only
        insertSong("/m/unused.mp3", "uuid-unused")     // never played or in a playlist

        val dao = db.exportDao()
        dao.insertListensIgnore(listOf(
            ListenEntity(songId = a, startedAt = 1_765_000_000_000, updatedAt = 1_765_000_190_000,
                tzOffsetMin = 180, localDay = 20428, listenedMs = 190_000, isPlay = 1),
            ListenEntity(songId = a, startedAt = 1_765_058_400_000, updatedAt = 1_765_058_405_000,
                tzOffsetMin = 180, localDay = 20429, listenedMs = 5_000, isPlay = 0),   // crosses local midnight
            ListenEntity(songId = c, startedAt = 1_765_100_000_000, updatedAt = 1_765_100_100_000,
                tzOffsetMin = -600, localDay = 20428, listenedMs = 100_000, isPlay = 1), // negative offset
        ))

        val pl = db.playlistDao()
        val gym = pl.insertPlaylist(PlaylistEntity(name = "Gym", createdAt = 10, updatedAt = 20))
        // Manually reordered: added_at is NOT monotonic in list position.
        pl.insertItems(listOf(
            PlaylistItemEntity(playlistId = gym, songId = a, position = 0, addedAt = 300),
            PlaylistItemEntity(playlistId = gym, songId = c, position = 1, addedAt = 100),
            PlaylistItemEntity(playlistId = gym, songId = b, position = 2, addedAt = 200),
        ))

        dao.insertEqPreset(EqPresetEntity(name = "Warm", preampDb = -2f,
            bandGains = "3.0,2.0,1.0,0.0,0.0,0.0,0.0,-1.0,-1.0,-2.0"))
    }

    private suspend fun exportBytes(): ByteArray =
        ByteArrayOutputStream().also { exporter.export(it) }.toByteArray()

    private suspend fun import(bytes: ByteArray) = importer.import(ByteArrayInputStream(bytes))

    // Row ids differ after a wipe, so compare by song path and leave out updated_at (not exported).
    private data class L(val path: String, val startedAt: Long, val tz: Int, val day: Int, val ms: Long, val play: Int)
    private data class PI(val path: String, val addedAt: Long)
    private data class Snap(
        val listens: List<L>,
        val playlists: Map<String, List<PI>>,
        val presets: Map<String, Pair<Float, List<Float>>>,
    )

    private suspend fun snapshot(): Snap {
        val dao = db.exportDao()
        val pathById = db.songDao().getAllSongs().associate { it.id to it.path }
        val items = dao.allPlaylistItems().groupBy { it.playlistId }
        return Snap(
            listens = dao.allListens()
                .map { L(pathById.getValue(it.songId), it.startedAt, it.tzOffsetMin, it.localDay, it.listenedMs, it.isPlay) }
                .sortedWith(compareBy({ it.path }, { it.startedAt })),
            playlists = dao.allPlaylists().associate { p ->
                p.name to items[p.id].orEmpty().sortedBy { it.position }
                    .map { PI(pathById.getValue(it.songId), it.addedAt) }
            },
            presets = dao.allEqPresets().associate {
                it.name to (it.preampDb to ExportMapper.parseBandGains(it.bandGains))
            },
        )
    }

    // ---------- tests ----------

    @Test
    fun roundTripRestoresEverything() = runBlocking<Unit> {
        seed()
        val before = snapshot()
        val bytes = exportBytes()

        val parsed = ImportParser.parse(ByteArrayInputStream(bytes))
        assertEquals("only referenced songs are exported", 3, parsed.songs.size)

        db.clearAllTables()
        rescan()
        val report = import(bytes)

        assertEquals(before, snapshot())
        assertEquals(3, report.listensAdded)
        assertEquals(0, report.listensAlreadyPresent)
        assertEquals(1, report.playlistsAdded)
        assertEquals(1, report.presetsAdded)
        assertEquals(0, report.unmatchedSongs)
    }

    @Test
    fun uuidMatchSurvivesMoveAndMissingSongIsSkipped() = runBlocking<Unit> {
        seed()
        val bytes = exportBytes()

        db.clearAllTables()
        insertSong("/m/unused.mp3", "uuid-unused")  // shifts ids relative to the original
        insertSong("/new/a.mp3", "uuid-a")           // moved: same UUID, new path
        insertSong("/m/c.mp3", null)                 // same path, no UUID
        // b is gone

        val report = import(bytes)
        val snap = snapshot()

        assertEquals(setOf("/new/a.mp3", "/m/c.mp3"), snap.listens.map { it.path }.toSet())
        assertEquals(3, snap.listens.size)
        assertEquals(1, report.unmatchedSongs)
        assertEquals(0, report.listensSkippedUnmatched)   // b had no listens
        assertEquals(1, report.playlistItemsSkipped)
        assertEquals(
            listOf(PI("/new/a.mp3", 300), PI("/m/c.mp3", 100)),
            snap.playlists.getValue("Gym"),
        )
    }

    @Test
    fun secondImportOfSameFileChangesNothing() = runBlocking<Unit> {
        seed()
        val bytes = exportBytes()
        db.clearAllTables()
        rescan()
        import(bytes)
        val afterFirst = snapshot()

        val second = import(bytes)

        assertEquals(afterFirst, snapshot())
        assertEquals(0, second.listensAdded)
        assertEquals(3, second.listensAlreadyPresent)
        assertEquals(0, second.playlistsAdded)
        assertEquals(1, second.playlistsSkippedExisting)
        assertEquals(0, second.presetsAdded)
        assertEquals(1, second.presetsSkippedExisting)
    }

    @Test
    fun emptyDatabaseExportsAndImportsCleanly() = runBlocking<Unit> {
        val bytes = exportBytes()
        val parsed = ImportParser.parse(ByteArrayInputStream(bytes))
        assertTrue(parsed.songs.isEmpty() && parsed.listens.isEmpty() &&
                parsed.playlists.isEmpty() && parsed.eqPresets.isEmpty())

        val report = import(bytes)

        assertEquals(0, report.listensAdded + report.playlistsAdded + report.presetsAdded + report.unmatchedSongs)
        assertEquals(Snap(emptyList(), emptyMap(), emptyMap()), snapshot())
    }

    @Test
    fun badFilesAreRejectedAndWriteNothing() = runBlocking<Unit> {
        seed()
        val before = snapshot()

        val outOfRange = Json.encodeToString(
            ExportFile.serializer(),
            ExportFile(EXPORT_FORMAT, EXPORT_VERSION, 0, emptyList(),
                listOf(ExportListen(song = 99, startedAt = 1, tzOffsetMin = 0, listenedMs = 1, isPlay = 0)),
                emptyList(), emptyList()),
        )
        val bad = listOf(
            """{"format":"music-player-export","version":2}""",
            "this is not json",
            outOfRange,
        )
        for (text in bad) {
            try {
                import(text.toByteArray())
                fail("expected ImportException for: ${text.take(40)}")
            } catch (_: ImportException) {
                // expected
            }
            assertEquals("database changed after rejected import", before, snapshot())
        }
    }

    @Test
    fun collidingAddedAtIsMadeUniqueInAddOrder() = runBlocking<Unit> {
        val a = insertSong("/m/a.mp3", "uuid-a")
        val b = insertSong("/m/b.mp3", "uuid-b")
        val c = insertSong("/m/c.mp3", null)
        val pl = db.playlistDao()
        val id = pl.insertPlaylist(PlaylistEntity(name = "Dupes", createdAt = 1, updatedAt = 1))
        pl.insertItems(listOf(
            PlaylistItemEntity(playlistId = id, songId = a, position = 0, addedAt = 500),
            PlaylistItemEntity(playlistId = id, songId = b, position = 1, addedAt = 500),
            PlaylistItemEntity(playlistId = id, songId = c, position = 2, addedAt = 500),
        ))
        val bytes = exportBytes()

        db.clearAllTables()
        insertSong("/m/a.mp3", "uuid-a"); insertSong("/m/b.mp3", "uuid-b"); insertSong("/m/c.mp3", null)
        import(bytes)

        assertEquals(listOf(500L, 501L, 502L), snapshot().playlists.getValue("Dupes").map { it.addedAt })
    }

    @Test
    fun exportToFileLeavesOnlyTheFinalFile() = runBlocking<Unit> {
        seed()
        val dir = File(ctx.cacheDir, "export-test").apply { deleteRecursively(); mkdirs() }
        val target = File(dir, ExportSchedule.fileName(1L))

        val report = exporter.exportToFile(target)

        assertEquals(3, report.listens)
        assertEquals(listOf(target.name), dir.list()!!.toList())   // no .tmp left behind
        target.inputStream().use { ImportParser.parse(it) }         // and it parses
        dir.deleteRecursively()
    }
}