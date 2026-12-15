package com.veritas.musicplayer.library

import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortingAndFolderTest {

    private fun song(
        id: Long,
        title: String,
        folder: String = "/Music",
        dateCreated: Long = 100L,
        dateModified: Long = 100L,
        totalListenMs: Long = 0L,
    ) = SongRow(
        id = id,
        uuid = null,
        path = "$folder/$title.mp3",
        folder = folder,
        title = title,
        artistDisplay = "Artist",
        artistNames = listOf("Artist"),
        albumTitle = "Album",
        albumId = 1L,
        trackNo = null,
        discNo = null,
        year = 2020,
        durationMs = 180_000L,
        dateCreated = dateCreated,
        dateModified = dateModified,
        sortKey = EntityResolver.sortKey(title),
        artistSortKey = "artist",
        albumSortKey = "album",
        totalListenMs = totalListenMs,
    )

    @Test
    fun sortSongsIgnoresLeadingTheAndSeparatesCreatedFromModified() {
        val a = song(1L, "The Weeknd", dateCreated = 300L, dateModified = 100L)
        val b = song(2L, "Alpha", dateCreated = 100L, dateModified = 300L)
        val c = song(3L, "The", dateCreated = 200L, dateModified = 200L)

        val byTitle = RoomLibraryRepository.sortSongs(
            listOf(a, b, c),
            SortPreference(SortField.TITLE, ascending = true),
        )
        assertEquals(listOf("Alpha", "The", "The Weeknd"), byTitle.map { it.title })

        val byCreatedDesc = RoomLibraryRepository.sortSongs(
            listOf(a, b, c),
            SortPreference(SortField.DATE_CREATED, ascending = false),
        )
        assertEquals(listOf("The Weeknd", "The", "Alpha"), byCreatedDesc.map { it.title })

        val byModifiedDesc = RoomLibraryRepository.sortSongs(
            listOf(a, b, c),
            SortPreference(SortField.DATE_MODIFIED, ascending = false),
        )
        assertEquals(listOf("Alpha", "The", "The Weeknd"), byModifiedDesc.map { it.title })
    }

    @Test
    fun folderHierarchyAggregatesSubfoldersAndSortsByPlainName() {
        val songs = listOf(
            song(1L, "Track 1", folder = "/Music/The Classics/Disc 1", dateCreated = 100L, dateModified = 500L),
            song(2L, "Track 2", folder = "/Music/Alpha", dateCreated = 400L, dateModified = 200L),
            song(3L, "Root Track", folder = "/Music", dateCreated = 50L, dateModified = 50L),
        )

        val insideMusic = RoomLibraryRepository.buildFolderContents(
            currentPath = "/Music",
            allSongs = songs,
            scanRoots = setOf("/Music"),
            sort = SortPreference(SortField.NAME, ascending = true),
        )

        assertEquals(listOf("Alpha", "The Classics"), insideMusic.subfolders.map { it.name })
        assertEquals(1, insideMusic.songs.size)
        assertEquals("Root Track", insideMusic.songs.first().title)
        assertEquals(500L, insideMusic.subfolders.first { it.name == "The Classics" }.dateModified)
    }

    @Test
    fun sortSongsByTotalListenTime() {
        val a = song(1L, "Low", totalListenMs = 10_000L)
        val b = song(2L, "High", totalListenMs = 90_000L)
        val c = song(3L, "None", totalListenMs = 0L)

        val desc = RoomLibraryRepository.sortSongs(
            listOf(a, b, c),
            SortPreference(SortField.TOTAL_LISTEN_TIME, ascending = false),
        )
        assertEquals(listOf("High", "Low", "None"), desc.map { it.title })

        val asc = RoomLibraryRepository.sortSongs(
            listOf(a, b, c),
            SortPreference(SortField.TOTAL_LISTEN_TIME, ascending = true),
        )
        assertEquals(listOf("None", "Low", "High"), asc.map { it.title })
    }
}
