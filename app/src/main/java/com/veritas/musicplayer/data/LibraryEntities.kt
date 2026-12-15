package com.veritas.musicplayer.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "album",
    indices = [
        Index(value = ["key"], unique = true),
    ],
)
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "album_artist")
    val albumArtist: String?,
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "search_text")
    val searchText: String,
    @ColumnInfo(name = "sort_key")
    val sortKey: String,
)

@Entity(
    tableName = "song",
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["album_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["path"], unique = true),
        Index(value = ["uuid"], unique = true),
        Index(value = ["folder"]),
        Index(value = ["album_id"]),
    ],
)
data class SongEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "uuid")
    val uuid: String? = null,
    @ColumnInfo(name = "path")
    val path: String,
    @ColumnInfo(name = "folder")
    val folder: String,
    @ColumnInfo(name = "file_size")
    val fileSize: Long,
    @ColumnInfo(name = "file_modified")
    val fileModified: Long,
    @ColumnInfo(name = "format")
    val format: String,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "album_id")
    val albumId: Long? = null,
    @ColumnInfo(name = "track_no")
    val trackNo: Int? = null,
    @ColumnInfo(name = "disc_no")
    val discNo: Int? = null,
    @ColumnInfo(name = "year")
    val year: Int? = null,
    @ColumnInfo(name = "artist_raw")
    val artistRaw: String? = null,
    @ColumnInfo(name = "genre_raw")
    val genreRaw: String? = null,
    @ColumnInfo(name = "rg_track_gain_db")
    val rgTrackGainDb: Float? = null,
    @ColumnInfo(name = "rg_track_peak")
    val rgTrackPeak: Float? = null,
    @ColumnInfo(name = "rg_album_gain_db")
    val rgAlbumGainDb: Float? = null,
    @ColumnInfo(name = "rg_album_peak")
    val rgAlbumPeak: Float? = null,
    @ColumnInfo(name = "cover_hash")
    val coverHash: String? = null,
    @ColumnInfo(name = "search_text")
    val searchText: String,
    @ColumnInfo(name = "sort_key")
    val sortKey: String,
    @ColumnInfo(name = "date_added")
    val dateAdded: Long,
    @ColumnInfo(name = "is_missing")
    val isMissing: Boolean = false,
    @ColumnInfo(name = "missing_since")
    val missingSince: Long? = null,
)

@Entity(
    tableName = "artist",
    indices = [
        Index(value = ["key"], unique = true),
    ],
)
data class ArtistEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "search_text")
    val searchText: String,
    @ColumnInfo(name = "sort_key")
    val sortKey: String,
)

@Entity(
    tableName = "genre",
    indices = [
        Index(value = ["key"], unique = true),
    ],
)
data class GenreEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "key")
    val key: String,
    @ColumnInfo(name = "search_text")
    val searchText: String,
    @ColumnInfo(name = "sort_key")
    val sortKey: String,
)

@Entity(
    tableName = "song_artist",
    primaryKeys = ["song_id", "artist_id"],
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ArtistEntity::class,
            parentColumns = ["id"],
            childColumns = ["artist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["artist_id"]),
    ],
)
data class SongArtistCrossRef(
    @ColumnInfo(name = "song_id")
    val songId: Long,
    @ColumnInfo(name = "artist_id")
    val artistId: Long,
    @ColumnInfo(name = "position")
    val position: Int,
)

@Entity(
    tableName = "song_genre",
    primaryKeys = ["song_id", "genre_id"],
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = GenreEntity::class,
            parentColumns = ["id"],
            childColumns = ["genre_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["genre_id"]),
    ],
)
data class SongGenreCrossRef(
    @ColumnInfo(name = "song_id")
    val songId: Long,
    @ColumnInfo(name = "genre_id")
    val genreId: Long,
    @ColumnInfo(name = "position")
    val position: Int,
)
