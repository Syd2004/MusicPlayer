package com.veritas.musicplayer.library

import com.veritas.musicplayer.settings.SortPreference

data class SongRow(
    val id: Long,
    val uuid: String?,
    val path: String,
    val folder: String,
    val title: String,
    val artistDisplay: String,
    val artistNames: List<String>,
    val albumTitle: String?,
    val albumId: Long?,
    val trackNo: Int?,
    val discNo: Int?,
    val year: Int?,
    val durationMs: Long,
    val dateCreated: Long,
    val dateModified: Long,
    val sortKey: String,
    val artistSortKey: String,
    val albumSortKey: String,
    val totalListenMs: Long = 0L,
)

data class AlbumRow(
    val id: Long,
    val title: String,
    val albumArtist: String?,
    val songCount: Int,
    val dateCreated: Long,
    val dateModified: Long,
    val sortKey: String,
    val albumArtistSortKey: String,
    val representativeSongId: Long?,
    val representativeSongPath: String?,
)

data class EntityRow(
    val id: Long,
    val name: String,
    val songCount: Int,
    val dateCreated: Long,
    val dateModified: Long,
    val sortKey: String,
    val sampleSongs: List<Pair<Long, String>> = emptyList(),
)

data class FolderRow(
    val path: String,
    val name: String,
    val songCount: Int,
    val dateCreated: Long,
    val dateModified: Long,
    val representativeSongId: Long?,
    val representativeSongPath: String?,
)

data class FolderContents(
    val currentPath: String,
    val displayName: String,
    val parentPath: String?,
    val subfolders: List<FolderRow>,
    val songs: List<SongRow>,
)

data class SearchResults(
    val query: String,
    val songs: List<SongRow> = emptyList(),
    val albums: List<AlbumRow> = emptyList(),
    val artists: List<EntityRow> = emptyList(),
    val genres: List<EntityRow> = emptyList(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && genres.isEmpty()
}

data class SongDetail(
    val song: SongRow,
    val fileSize: Long,
    val format: String,
    val genreDisplay: String?,
    val rgTrackGainDb: Float?,
    val rgTrackPeak: Float?,
    val rgAlbumGainDb: Float?,
    val rgAlbumPeak: Float?,
)

data class FileIssue(
    val type: FileIssueType,
    val songId: Long?,
    val fileName: String,
    val path: String,
    val reason: String,
)

enum class ScanTrigger {
    APP_OPEN,
    RESUME,
    MANUAL,
    AFTER_EDIT,
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(
        val scannedCount: Int = 0,
        val totalCount: Int = 0,
    ) : ScanState
    data class Completed(val report: ScanReport) : ScanState
}

data class ScanReport(
    val scannedFiles: Int = 0,
    val addedCount: Int = 0,
    val updatedCount: Int = 0,
    val movedCount: Int = 0,
    val skippedUnchanged: Int = 0,
    val markedMissingCount: Int = 0,
    val unreadableCount: Int = 0,
    val unreadableFolders: List<String> = emptyList(),
    val skippedMissingPass: Boolean = false,
)

data class PurgeReport(
    val deletedSongs: Int,
    val deletedListens: Int,
)

sealed interface SongFilter {
    data object All : SongFilter
    data class Album(val albumId: Long) : SongFilter
    data class Artist(val artistId: Long) : SongFilter
    data class Genre(val genreId: Long) : SongFilter
}

data class LibrarySortOptions(
    val songSort: SortPreference,
    val albumSort: SortPreference,
    val artistSort: SortPreference,
    val genreSort: SortPreference,
    val folderSort: SortPreference,
)
