package com.veritas.musicplayer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.veritas.musicplayer.data.ArtistEntity
import com.veritas.musicplayer.data.GenreEntity
import com.veritas.musicplayer.data.ListenEntity
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.SongArtistCrossRef
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.data.SongGenreCrossRef
import com.veritas.musicplayer.data.StatsDao
import com.veritas.musicplayer.data.TotalsRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatsDaoTest {
    private lateinit var db: MusicDatabase
    private lateinit var dao: StatsDao
    private var listenCounter = 0L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        dao = db.statsDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun song(
        id: Long,
        title: String,
        artistRaw: String? = null,
        isMissing: Boolean = false,
    ): Long {
        val songEntity = SongEntity(
            id = id,
            path = "/music/song_$id.mp3",
            folder = "/music",
            fileSize = 1000L,
            fileModified = 1L,
            format = "mp3",
            durationMs = 200_000L,
            title = title,
            artistRaw = artistRaw,
            searchText = title.lowercase(),
            sortKey = title.lowercase(),
            dateAdded = 1L,
            isMissing = isMissing,
        )
        return db.songDao().insert(songEntity)
    }

    private suspend fun link(
        songId: Long,
        artists: List<String> = emptyList(),
        genres: List<String> = emptyList(),
    ) {
        artists.forEachIndexed { index, name ->
            val key = name.lowercase()
            val existing = db.artistDao().getByKey(key)
            val artistId = existing?.id ?: db.artistDao().insert(
                ArtistEntity(
                    name = name,
                    key = key,
                    searchText = key,
                    sortKey = key,
                )
            )
            db.artistDao().insertCrossRefs(
                listOf(SongArtistCrossRef(songId = songId, artistId = artistId, position = index))
            )
        }
        genres.forEachIndexed { index, name ->
            val key = name.lowercase()
            val existing = db.genreDao().getByKey(key)
            val genreId = existing?.id ?: db.genreDao().insert(
                GenreEntity(
                    name = name,
                    key = key,
                    searchText = key,
                    sortKey = key,
                )
            )
            db.genreDao().insertCrossRefs(
                listOf(SongGenreCrossRef(songId = songId, genreId = genreId, position = index))
            )
        }
    }

    private suspend fun listen(
        songId: Long,
        day: Int,
        ms: Long,
        play: Int,
        startedAt: Long = day * 86_400_000L + (++listenCounter),
    ) {
        db.listenDao().insert(
            ListenEntity(
                songId = songId,
                startedAt = startedAt,
                updatedAt = startedAt + ms,
                tzOffsetMin = 0,
                localDay = day,
                listenedMs = ms,
                isPlay = play,
            )
        )
    }

    @Test
    fun multiArtistSongCreditsEachArtistInFull() = runBlocking {
        song(1, "Con Calma")
        link(1, artists = listOf("Daddy Yankee", "Snow"))
        listen(1, day = 100, ms = 190_000, play = 1)
        val rows = dao.topArtists(0, 200, byPlays = 0, limit = 50).first()
        assertEquals(setOf("Daddy Yankee", "Snow"), rows.map { it.name }.toSet())
        assertTrue(rows.all { it.listenedMs == 190_000L && it.plays == 1L })
    }

    @Test
    fun rangeBoundsAreInclusive() = runBlocking {
        song(1, "Song 1")
        listen(1, day = 99, ms = 10_000, play = 1)
        listen(1, day = 100, ms = 20_000, play = 1)
        listen(1, day = 106, ms = 30_000, play = 1)
        listen(1, day = 107, ms = 40_000, play = 1)

        val totals = dao.totals(100, 106).first()
        assertEquals(50_000L, totals.listenedMs)
        assertEquals(2L, totals.plays)
    }

    @Test
    fun metricOnlyChangesOrder() = runBlocking {
        song(1, "Song A")
        song(2, "Song B")
        listen(1, day = 100, ms = 100_000, play = 1)
        repeat(5) {
            listen(2, day = 100, ms = 2_000, play = 1)
        }

        val byMs = dao.topSongs(0, 200, byPlays = 0, limit = 50, artistId = null, genreId = null).first()
        assertEquals(listOf(1L, 2L), byMs.map { it.songId })

        val byPlays = dao.topSongs(0, 200, byPlays = 1, limit = 50, artistId = null, genreId = null).first()
        assertEquals(listOf(2L, 1L), byPlays.map { it.songId })
    }

    @Test
    fun untaggedSongInTopSongsButNotInArtists() = runBlocking {
        song(1, "Untagged Song")
        listen(1, day = 100, ms = 50_000, play = 1)

        val topSongs = dao.topSongs(0, 200, byPlays = 0, limit = 50, artistId = null, genreId = null).first()
        assertEquals(1, topSongs.size)
        assertEquals(1L, topSongs.first().songId)

        val topArtists = dao.topArtists(0, 200, byPlays = 0, limit = 50).first()
        assertTrue(topArtists.isEmpty())
    }

    @Test
    fun missingSongStillCounted() = runBlocking {
        song(1, "Missing Song", isMissing = true)
        listen(1, day = 100, ms = 60_000, play = 1)

        val totals = dao.totals(0, 200).first()
        assertEquals(60_000L, totals.listenedMs)
        assertEquals(1L, totals.plays)

        val topSongs = dao.topSongs(0, 200, byPlays = 0, limit = 50, artistId = null, genreId = null).first()
        assertEquals(1, topSongs.size)
        assertEquals(1L, topSongs.first().songId)
    }

    @Test
    fun withinArtistFiltersSongs() = runBlocking {
        song(1, "Song 1")
        song(2, "Song 2")
        link(1, artists = listOf("Artist 1"))
        link(2, artists = listOf("Artist 2"))
        listen(1, day = 100, ms = 30_000, play = 1)
        listen(2, day = 100, ms = 40_000, play = 1)

        val artist1Id = db.artistDao().getByKey("artist 1")!!.id

        val filteredSongs = dao.topSongs(0, 200, byPlays = 0, limit = 50, artistId = artist1Id, genreId = null).first()
        assertEquals(1, filteredSongs.size)
        assertEquals(1L, filteredSongs.first().songId)
    }

    @Test
    fun emptyRangeGivesZeroTotals() = runBlocking {
        assertEquals(TotalsRow(0, 0), dao.totals(0, 10).first())
    }
}
