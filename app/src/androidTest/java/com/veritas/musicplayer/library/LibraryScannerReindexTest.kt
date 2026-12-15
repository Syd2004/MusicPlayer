package com.veritas.musicplayer.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.veritas.musicplayer.data.AlbumEntity
import com.veritas.musicplayer.data.ArtistEntity
import com.veritas.musicplayer.data.GenreEntity
import com.veritas.musicplayer.data.ListenEntity
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.SongArtistCrossRef
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.data.SongGenreCrossRef
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import com.veritas.musicplayer.tags.AudioFileTags
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.FileFingerprint
import com.veritas.musicplayer.tags.RawTags
import com.veritas.musicplayer.tags.TagField
import com.veritas.musicplayer.tags.TagReadResult
import com.veritas.musicplayer.tags.TagService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryScannerReindexTest {

    private lateinit var db: MusicDatabase
    private lateinit var scanner: LibraryScanner

    private val dummyTagService = object : TagService {
        override suspend fun read(path: String): TagReadResult = TagReadResult.Success(AudioFileTags())
        override suspend fun readCover(path: String): ByteArray? = null
        override suspend fun readRaw(path: String): RawTags? = null
        override suspend fun writeInPlace(path: String, fields: Map<TagField, String?>, cover: CoverChange) {}
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        val crashGuard = ScanCrashGuard(context.cacheDir.resolve("test_crash_guard"))
        val diagnosticsLog = DiagnosticsLog(context.cacheDir.resolve("test_diag.log"))
        scanner = LibraryScanner(
            database = db,
            tagService = dummyTagService,
            crashGuard = crashGuard,
            diagnosticsLog = diagnosticsLog,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun reindexAfterEdit_lastUseRetaggedCasing_createsNewCasingAndRemovesOldRow() = runBlocking {
        // Last use of "Drake" retagged "DRAKE" creates the new casing, and the old row is gone.
        val songId = createSong(id = 1L, artistRaw = "Drake")
        setupArtistLinks(songId, "Drake")

        val initialArtist = db.artistDao().getByKey("drake")
        assertNotNull(initialArtist)
        assertEquals("Drake", initialArtist?.name)

        val tags = AudioFileTags(title = "Title 1", artistRaw = "DRAKE")
        val fingerprint = FileFingerprint(size = 2000L, modified = 5000L)
        scanner.reindexAfterEdit(songId, fingerprint, tags)

        val updatedArtist = db.artistDao().getByKey("drake")
        assertNotNull(updatedArtist)
        assertEquals("DRAKE", updatedArtist?.name)

        val allArtists = db.artistDao().observeAll().first()
        assertEquals(1, allArtists.size)
        assertEquals("DRAKE", allArtists[0].name)
    }

    @Test
    fun reindexAfterEdit_retaggedCasing_whileAnotherSongUsesIt_keepsExistingRow() = runBlocking {
        // "Drake" retagged "DRAKE" while another song still uses "Drake" keeps the existing row.
        val song1Id = createSong(id = 1L, path = "/music/song1.mp3", artistRaw = "Drake")
        val song2Id = createSong(id = 2L, path = "/music/song2.mp3", artistRaw = "Drake")
        setupArtistLinks(song1Id, "Drake")
        setupArtistLinks(song2Id, "Drake")

        val initialArtist = db.artistDao().getByKey("drake")
        assertNotNull(initialArtist)
        assertEquals("Drake", initialArtist?.name)

        val tags = AudioFileTags(title = "Title 1", artistRaw = "DRAKE")
        val fingerprint = FileFingerprint(size = 2000L, modified = 5000L)
        scanner.reindexAfterEdit(song1Id, fingerprint, tags)

        val artistAfter = db.artistDao().getByKey("drake")
        assertNotNull(artistAfter)
        assertEquals("Drake", artistAfter?.name)
        assertEquals(initialArtist?.id, artistAfter?.id)

        val song1Artists = getSongArtistsInOrder(song1Id)
        val song2Artists = getSongArtistsInOrder(song2Id)
        assertEquals(listOf("Drake" to 0), song1Artists)
        assertEquals(listOf("Drake" to 0), song2Artists)
    }

    @Test
    fun reindexAfterEdit_genreAndArtistLists_reorderedByPosition() = runBlocking {
        // Genre and artist lists are re-ordered by position.
        val songId = createSong(id = 1L, artistRaw = "Artist A, Artist B", genreRaw = "Genre X, Genre Y")
        setupArtistLinks(songId, "Artist A, Artist B")
        setupGenreLinks(songId, "Genre X, Genre Y")

        assertEquals(listOf("Artist A" to 0, "Artist B" to 1), getSongArtistsInOrder(songId))
        assertEquals(listOf("Genre X" to 0, "Genre Y" to 1), getSongGenresInOrder(songId))

        val tags = AudioFileTags(
            title = "Title 1",
            artistRaw = "Artist B, Artist A",
            genreRaw = "Genre Y, Genre X",
        )
        val fingerprint = FileFingerprint(size = 2000L, modified = 5000L)
        scanner.reindexAfterEdit(songId, fingerprint, tags)

        assertEquals(listOf("Artist B" to 0, "Artist A" to 1), getSongArtistsInOrder(songId))
        assertEquals(listOf("Genre Y" to 0, "Genre X" to 1), getSongGenresInOrder(songId))
    }

    @Test
    fun reindexAfterEdit_albumChange_deletesOrphanedOldAlbumAndRegroups() = runBlocking {
        // An album change deletes the orphaned old album and regroups.
        val oldAlbumId = createAlbum("Old Album", "Artist")
        val newAlbumId = createAlbum("New Album", "Artist")

        val song1Id = createSong(id = 1L, path = "/music/song1.mp3", albumId = oldAlbumId)
        val song2Id = createSong(id = 2L, path = "/music/song2.mp3", albumId = newAlbumId)

        assertNotNull(db.albumDao().getById(oldAlbumId))
        assertNotNull(db.albumDao().getById(newAlbumId))

        val tags = AudioFileTags(title = "Title 1", album = "New Album", albumArtist = "Artist")
        val fingerprint = FileFingerprint(size = 2000L, modified = 5000L)
        scanner.reindexAfterEdit(song1Id, fingerprint, tags)

        assertNull(db.albumDao().getById(oldAlbumId))

        val song1 = db.songDao().getById(song1Id)
        val song2 = db.songDao().getById(song2Id)
        assertNotNull(song1)
        assertNotNull(song2)
        assertEquals(newAlbumId, song1?.albumId)
        assertEquals(newAlbumId, song2?.albumId)
    }

    @Test
    fun reindexAfterEdit_dateAddedUnchanged_fileModifiedUpdated_listenRowsPointAtSong() = runBlocking {
        // dateAdded is unchanged, fileModified is updated, and listen rows still point at the song.
        val initialDateAdded = 1000L
        val initialFileModified = 500L
        val songId = createSong(
            id = 10L,
            path = "/music/song10.mp3",
            dateAdded = initialDateAdded,
            fileModified = initialFileModified,
        )

        val listen = ListenEntity(
            id = 0L,
            songId = songId,
            startedAt = 5000L,
            updatedAt = 5200L,
            tzOffsetMin = 0,
            localDay = 20260101,
            listenedMs = 200000L,
            isPlay = 1,
        )
        db.listenDao().insert(listen)

        val newModified = 9999L
        val newSize = 4321L
        val tags = AudioFileTags(title = "Updated Title", artistRaw = "New Artist")
        val fingerprint = FileFingerprint(size = newSize, modified = newModified)
        scanner.reindexAfterEdit(songId, fingerprint, tags)

        val updatedSong = db.songDao().getById(songId)
        assertNotNull(updatedSong)
        assertEquals(initialDateAdded, updatedSong?.dateAdded)
        assertEquals(newModified, updatedSong?.fileModified)
        assertEquals(newSize, updatedSong?.fileSize)
        assertEquals("Updated Title", updatedSong?.title)

        val listenAfter = db.listenDao().getBySongAndStart(songId, 5000L)
        assertNotNull(listenAfter)
        assertEquals(songId, listenAfter?.songId)
    }

    // ---------- Helpers ----------

    private suspend fun createSong(
        id: Long = 0L,
        path: String = "/music/song_$id.mp3",
        folder: String = "/music",
        fileSize: Long = 1000L,
        fileModified: Long = 100L,
        format: String = "mp3",
        durationMs: Long = 180_000L,
        title: String = "Title $id",
        albumId: Long? = null,
        trackNo: Int? = null,
        discNo: Int? = null,
        year: Int? = null,
        artistRaw: String? = null,
        genreRaw: String? = null,
        dateAdded: Long = 1000L,
        uuid: String? = "uuid-$id",
    ): Long {
        val song = SongEntity(
            id = id,
            uuid = uuid,
            path = path,
            folder = folder,
            fileSize = fileSize,
            fileModified = fileModified,
            format = format,
            durationMs = durationMs,
            title = title,
            albumId = albumId,
            trackNo = trackNo,
            discNo = discNo,
            year = year,
            artistRaw = artistRaw,
            genreRaw = genreRaw,
            searchText = EntityResolver.searchText(title, artistRaw, null, genreRaw),
            sortKey = EntityResolver.sortKey(title),
            dateAdded = dateAdded,
        )
        return db.songDao().insert(song)
    }

    private suspend fun setupArtistLinks(songId: Long, artistRaw: String) {
        val entities = EntityResolver.resolveList(artistRaw)
        for ((name, key, position, searchText, sortKey) in entities) {
            val existing = db.artistDao().getByKey(key)
            val artistId = existing?.id ?: db.artistDao().insert(
                ArtistEntity(
                    name = name,
                    key = key,
                    searchText = searchText,
                    sortKey = sortKey,
                ),
            )
            db.artistDao().insertCrossRefs(
                listOf(SongArtistCrossRef(songId = songId, artistId = artistId, position = position)),
            )
        }
    }

    private suspend fun setupGenreLinks(songId: Long, genreRaw: String) {
        val entities = EntityResolver.resolveList(genreRaw)
        for ((name, key, position, searchText, sortKey) in entities) {
            val existing = db.genreDao().getByKey(key)
            val genreId = existing?.id ?: db.genreDao().insert(
                GenreEntity(
                    name = name,
                    key = key,
                    searchText = searchText,
                    sortKey = sortKey,
                ),
            )
            db.genreDao().insertCrossRefs(
                listOf(SongGenreCrossRef(songId = songId, genreId = genreId, position = position)),
            )
        }
    }

    private suspend fun createAlbum(
        title: String,
        albumArtist: String? = null,
        folder: String = "/music",
    ): Long {
        val key = EntityResolver.albumKey(title, albumArtist, folder)
        return db.albumDao().insert(
            AlbumEntity(
                title = title,
                albumArtist = albumArtist,
                key = key,
                searchText = EntityResolver.searchText(title, albumArtist),
                sortKey = EntityResolver.sortKey(title),
            ),
        )
    }

    private fun getSongArtistsInOrder(songId: Long): List<Pair<String, Int>> {
        val result = mutableListOf<Pair<String, Int>>()
        val cursor = db.openHelper.readableDatabase.query(
            """
            SELECT a.name, sa.position 
            FROM song_artist sa 
            JOIN artist a ON sa.artist_id = a.id 
            WHERE sa.song_id = ? 
            ORDER BY sa.position ASC
            """.trimIndent(),
            arrayOf(songId.toString()),
        )
        cursor.use {
            while (it.moveToNext()) {
                val name = it.getString(0)
                val pos = it.getInt(1)
                result.add(name to pos)
            }
        }
        return result
    }

    private fun getSongGenresInOrder(songId: Long): List<Pair<String, Int>> {
        val result = mutableListOf<Pair<String, Int>>()
        val cursor = db.openHelper.readableDatabase.query(
            """
            SELECT g.name, sg.position 
            FROM song_genre sg 
            JOIN genre g ON sg.genre_id = g.id 
            WHERE sg.song_id = ? 
            ORDER BY sg.position ASC
            """.trimIndent(),
            arrayOf(songId.toString()),
        )
        cursor.use {
            while (it.moveToNext()) {
                val name = it.getString(0)
                val pos = it.getInt(1)
                result.add(name to pos)
            }
        }
        return result
    }
}
