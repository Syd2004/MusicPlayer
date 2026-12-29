package com.veritas.musicplayer.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class AlbumSummaryTuple(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "album_artist") val albumArtist: String?,
    @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "search_text") val searchText: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "date_created") val dateCreated: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "rep_song_id") val repSongId: Long?,
    @ColumnInfo(name = "rep_song_path") val repSongPath: String?,
)

data class EntitySummaryTuple(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "search_text") val searchText: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "date_created") val dateCreated: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
)

data class EntitySongRefTuple(
    @ColumnInfo(name = "entity_id") val entityId: Long,
    @ColumnInfo(name = "song_id") val songId: Long,
    @ColumnInfo(name = "song_path") val songPath: String,
)

data class PlaylistSummaryTuple(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "missing_count") val missingCount: Int,
)

data class PlaylistNameTuple(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "name") val name: String,
)

data class PlaylistItemRefTuple(
    @ColumnInfo(name = "id") val itemId: Long,
    @ColumnInfo(name = "song_id") val songId: Long,
)

data class PlaylistItemWithSong(
    @Embedded val item: PlaylistItemEntity,
    @Relation(parentColumn = "song_id", entityColumn = "id") val song: SongEntity,
)

@Dao
interface SongDao {
    @Query("SELECT * FROM song WHERE is_missing = 0 ORDER BY sort_key ASC")
    fun observeActiveSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM song")
    suspend fun getAllSongs(): List<SongEntity>

    @Query("SELECT * FROM song WHERE is_missing = 0 AND album_id = :albumId ORDER BY COALESCE(disc_no, 0) ASC, COALESCE(track_no, 0) ASC, sort_key ASC")
    fun observeByAlbum(albumId: Long): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.* FROM song s
        INNER JOIN song_artist sa ON sa.song_id = s.id
        WHERE s.is_missing = 0 AND sa.artist_id = :artistId
        ORDER BY s.sort_key ASC
        """
    )
    fun observeByArtist(artistId: Long): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.* FROM song s
        INNER JOIN song_genre sg ON sg.song_id = s.id
        WHERE s.is_missing = 0 AND sg.genre_id = :genreId
        ORDER BY s.sort_key ASC
        """
    )
    fun observeByGenre(genreId: Long): Flow<List<SongEntity>>

    @Query("SELECT * FROM song WHERE id = :id")
    suspend fun getById(id: Long): SongEntity?

    @Query("SELECT * FROM song WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<SongEntity>

    @Query("SELECT * FROM song WHERE path = :path")
    suspend fun getByPath(path: String): SongEntity?

    @Query("SELECT * FROM song WHERE uuid = :uuid")
    suspend fun getByUuid(uuid: String): SongEntity?

    @Query("SELECT * FROM song WHERE is_missing = 0 AND search_text LIKE '%' || :escapedQuery || '%' ESCAPE '\\' ORDER BY sort_key ASC")
    fun searchActiveSongs(escapedQuery: String): Flow<List<SongEntity>>

    @Query("SELECT COUNT(*) FROM song")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(song: SongEntity): Long

    @Update
    suspend fun update(song: SongEntity)

    @Query("DELETE FROM song WHERE is_missing = 1")
    suspend fun deleteMissing(): Int

    @Query("SELECT COUNT(*) FROM song WHERE is_missing = 1")
    suspend fun countMissing(): Int

    @Query("SELECT COUNT(*) FROM song WHERE is_missing = 1")
    fun observeMissingCount(): Flow<Int>
}

@Dao
interface AlbumDao {
    @Query("SELECT * FROM album ORDER BY sort_key ASC")
    fun observeAll(): Flow<List<AlbumEntity>>

    @Query(
        """
        SELECT a.*,
               COUNT(s.id) AS song_count,
               COALESCE(MAX(s.date_added), 0) AS date_created,
               COALESCE(MAX(s.file_modified), 0) AS date_modified,
               MIN(s.id) AS rep_song_id,
               MIN(s.path) AS rep_song_path
        FROM album a
        INNER JOIN song s ON s.album_id = a.id AND s.is_missing = 0
        GROUP BY a.id
        ORDER BY a.sort_key ASC
        """
    )
    fun observeSummaries(): Flow<List<AlbumSummaryTuple>>

    @Query(
        """
        SELECT a.*,
               COUNT(s.id) AS song_count,
               COALESCE(MAX(s.date_added), 0) AS date_created,
               COALESCE(MAX(s.file_modified), 0) AS date_modified,
               MIN(s.id) AS rep_song_id,
               MIN(s.path) AS rep_song_path
        FROM album a
        INNER JOIN song s ON s.album_id = a.id AND s.is_missing = 0
        WHERE a.search_text LIKE '%' || :escapedQuery || '%' ESCAPE '\'
        GROUP BY a.id
        ORDER BY a.sort_key ASC
        """
    )
    fun searchSummaries(escapedQuery: String): Flow<List<AlbumSummaryTuple>>

    @Query(
        """
        SELECT DISTINCT a.*,
               COUNT(s.id) AS song_count,
               COALESCE(MAX(s.date_added), 0) AS date_created,
               COALESCE(MAX(s.file_modified), 0) AS date_modified,
               MIN(s.id) AS rep_song_id,
               MIN(s.path) AS rep_song_path
        FROM album a
        INNER JOIN song s ON s.album_id = a.id AND s.is_missing = 0
        INNER JOIN song_artist sa ON sa.song_id = s.id AND sa.artist_id = :artistId
        GROUP BY a.id
        ORDER BY a.sort_key ASC
        """
    )
    fun observeSummariesForArtist(artistId: Long): Flow<List<AlbumSummaryTuple>>

    @Query("SELECT * FROM album WHERE id = :id")
    suspend fun getById(id: Long): AlbumEntity?

    @Query("SELECT * FROM album WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<AlbumEntity>

    @Query("SELECT * FROM album WHERE `key` = :key")
    suspend fun getByKey(key: String): AlbumEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(album: AlbumEntity): Long

    @Query("DELETE FROM album WHERE id NOT IN (SELECT DISTINCT album_id FROM song WHERE album_id IS NOT NULL)")
    suspend fun deleteOrphaned(): Int
}

@Dao
interface ArtistDao {
    @Query("SELECT * FROM artist ORDER BY sort_key ASC")
    fun observeAll(): Flow<List<ArtistEntity>>

    @Query(
        """
        SELECT ar.*,
               COUNT(DISTINCT s.id) AS song_count,
               COALESCE(MAX(s.date_added), 0) AS date_created,
               COALESCE(MAX(s.file_modified), 0) AS date_modified
        FROM artist ar
        INNER JOIN song_artist sa ON sa.artist_id = ar.id
        INNER JOIN song s ON s.id = sa.song_id AND s.is_missing = 0
        GROUP BY ar.id
        ORDER BY ar.sort_key ASC
        """
    )
    fun observeSummaries(): Flow<List<EntitySummaryTuple>>

    @Query(
        """
        SELECT ar.*,
               COUNT(DISTINCT s.id) AS song_count,
               COALESCE(MAX(s.date_added), 0) AS date_created,
               COALESCE(MAX(s.file_modified), 0) AS date_modified
        FROM artist ar
        INNER JOIN song_artist sa ON sa.artist_id = ar.id
        INNER JOIN song s ON s.id = sa.song_id AND s.is_missing = 0
        WHERE ar.search_text LIKE '%' || :escapedQuery || '%' ESCAPE '\'
        GROUP BY ar.id
        ORDER BY ar.sort_key ASC
        """
    )
    fun searchSummaries(escapedQuery: String): Flow<List<EntitySummaryTuple>>

    @Query(
        """
        SELECT sa.artist_id AS entity_id, s.id AS song_id, s.path AS song_path
        FROM song_artist sa
        INNER JOIN song s ON s.id = sa.song_id AND s.is_missing = 0
        ORDER BY sa.artist_id ASC, s.id ASC
        """
    )
    fun observeSongRefs(): Flow<List<EntitySongRefTuple>>

    @Query("SELECT * FROM artist WHERE id = :id")
    suspend fun getById(id: Long): ArtistEntity?

    @Query("SELECT * FROM artist WHERE `key` = :key")
    suspend fun getByKey(key: String): ArtistEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(artist: ArtistEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrossRefs(refs: List<SongArtistCrossRef>)

    @Query("DELETE FROM song_artist WHERE song_id = :songId")
    suspend fun deleteCrossRefsForSong(songId: Long)

    @Query("DELETE FROM artist WHERE id NOT IN (SELECT DISTINCT artist_id FROM song_artist)")
    suspend fun deleteOrphaned(): Int
}

@Dao
interface GenreDao {
    @Query("SELECT * FROM genre ORDER BY sort_key ASC")
    fun observeAll(): Flow<List<GenreEntity>>

    @Query(
        """
        SELECT g.*,
               COUNT(DISTINCT s.id) AS song_count,
               COALESCE(MAX(s.date_added), 0) AS date_created,
               COALESCE(MAX(s.file_modified), 0) AS date_modified
        FROM genre g
        INNER JOIN song_genre sg ON sg.genre_id = g.id
        INNER JOIN song s ON s.id = sg.song_id AND s.is_missing = 0
        GROUP BY g.id
        ORDER BY g.sort_key ASC
        """
    )
    fun observeSummaries(): Flow<List<EntitySummaryTuple>>

    @Query(
        """
        SELECT g.*,
               COUNT(DISTINCT s.id) AS song_count,
               COALESCE(MAX(s.date_added), 0) AS date_created,
               COALESCE(MAX(s.file_modified), 0) AS date_modified
        FROM genre g
        INNER JOIN song_genre sg ON sg.genre_id = g.id
        INNER JOIN song s ON s.id = sg.song_id AND s.is_missing = 0
        WHERE g.search_text LIKE '%' || :escapedQuery || '%' ESCAPE '\'
        GROUP BY g.id
        ORDER BY g.sort_key ASC
        """
    )
    fun searchSummaries(escapedQuery: String): Flow<List<EntitySummaryTuple>>

    @Query(
        """
        SELECT sg.genre_id AS entity_id, s.id AS song_id, s.path AS song_path
        FROM song_genre sg
        INNER JOIN song s ON s.id = sg.song_id AND s.is_missing = 0
        ORDER BY sg.genre_id ASC, s.id ASC
        """
    )
    fun observeSongRefs(): Flow<List<EntitySongRefTuple>>

    @Query("SELECT * FROM genre WHERE id = :id")
    suspend fun getById(id: Long): GenreEntity?

    @Query("SELECT * FROM genre WHERE `key` = :key")
    suspend fun getByKey(key: String): GenreEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(genre: GenreEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrossRefs(refs: List<SongGenreCrossRef>)

    @Query("DELETE FROM song_genre WHERE song_id = :songId")
    suspend fun deleteCrossRefsForSong(songId: Long)

    @Query("DELETE FROM genre WHERE id NOT IN (SELECT DISTINCT genre_id FROM song_genre)")
    suspend fun deleteOrphaned(): Int
}

@Dao
interface ListenDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(listen: ListenEntity): Long

    @Update
    suspend fun update(listen: ListenEntity)

    @Query("SELECT * FROM listen WHERE song_id = :songId AND started_at = :startedAt")
    suspend fun getBySongAndStart(songId: Long, startedAt: Long): ListenEntity?

    @Query("SELECT COUNT(*) FROM listen WHERE song_id IN (SELECT id FROM song WHERE is_missing = 1)")
    suspend fun countForMissingSongs(): Int

    @Query("SELECT song_id, SUM(listened_ms) AS total_ms FROM listen GROUP BY song_id")
    fun observeSongListenTotals(): Flow<List<SongListenTotalTuple>>
}

data class SongListenTotalTuple(
    @ColumnInfo(name = "song_id") val songId: Long,
    @ColumnInfo(name = "total_ms") val totalMs: Long,
)

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlist ORDER BY name ASC")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistReplace(playlist: PlaylistEntity): Long

    @Query("UPDATE playlist SET name = :name, updated_at = :updatedAt WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String, updatedAt: Long)

    @Query("DELETE FROM playlist WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItemsReplace(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_item WHERE id IN (:itemIds)")
    suspend fun deleteItems(itemIds: List<Long>)

    @Query("DELETE FROM playlist_item WHERE playlist_id = :playlistId")
    suspend fun deleteItemsForPlaylist(playlistId: Long)

    @Query("SELECT * FROM playlist WHERE id = :id")
    suspend fun getPlaylistById(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlist_item WHERE playlist_id = :playlistId ORDER BY position ASC, id ASC")
    suspend fun getItems(playlistId: Long): List<PlaylistItemEntity>

    @Query("""
    SELECT p.id, p.name, p.created_at, p.updated_at,
           COALESCE(SUM(CASE WHEN s.is_missing = 0 THEN 1 ELSE 0 END), 0) AS song_count,
           COALESCE(SUM(CASE WHEN s.is_missing = 1 THEN 1 ELSE 0 END), 0) AS missing_count
    FROM playlist p
    LEFT JOIN playlist_item pi ON pi.playlist_id = p.id
    LEFT JOIN song s ON s.id = pi.song_id
    GROUP BY p.id
""")
    fun observeSummaries(): Flow<List<PlaylistSummaryTuple>>

    // Cover collage samples, same shape as the artist/genre refs
    @Query("""
    SELECT pi.playlist_id AS entity_id, s.id AS song_id, s.path AS song_path
    FROM playlist_item pi
    INNER JOIN song s ON s.id = pi.song_id AND s.is_missing = 0
    ORDER BY pi.playlist_id ASC, pi.position ASC
""")
    fun observeSongRefs(): Flow<List<EntitySongRefTuple>>

    @Query("SELECT * FROM playlist WHERE id = :id")
    fun observePlaylist(id: Long): Flow<PlaylistEntity?>

    // No is_missing filter: missing songs stay in the list
    @Transaction
    @Query("SELECT * FROM playlist_item WHERE playlist_id = :id ORDER BY position ASC, id ASC")
    fun observeItems(id: Long): Flow<List<PlaylistItemWithSong>>

    @Query("SELECT id, name FROM playlist")
    suspend fun allNames(): List<PlaylistNameTuple>

    @Query("SELECT id, song_id FROM playlist_item WHERE playlist_id = :id ORDER BY position ASC, id ASC")
    suspend fun itemRefs(id: Long): List<PlaylistItemRefTuple>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_item WHERE playlist_id = :id")
    suspend fun maxPosition(id: Long): Int

    @Query("SELECT COALESCE(MAX(added_at), 0) FROM playlist_item WHERE playlist_id = :id")
    suspend fun maxAddedAt(id: Long): Long

    @Query("UPDATE playlist_item SET position = :position WHERE id = :itemId")
    suspend fun setPosition(itemId: Long, position: Int)

    @Query("UPDATE playlist SET updated_at = :at WHERE id = :id")
    suspend fun touch(id: Long, at: Long)
}

@Dao
interface QueueDao {
    @Query("SELECT * FROM queue_item ORDER BY position ASC")
    fun observeQueue(): Flow<List<QueueItemEntity>>

    @Query("SELECT * FROM queue_item ORDER BY position ASC")
    suspend fun getQueue(): List<QueueItemEntity>

    @Query("DELETE FROM queue_item")
    suspend fun clearQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueue(items: List<QueueItemEntity>)

    @Transaction
    suspend fun replaceQueue(items: List<QueueItemEntity>) {
        clearQueue()
        if (items.isNotEmpty()) {
            insertQueue(items)
        }
    }

    @Query("SELECT * FROM playback_state WHERE id = 1")
    suspend fun getPlaybackState(): PlaybackStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlaybackState(state: PlaybackStateEntity)
}

@Dao
interface EqPresetDao {
    @Query("SELECT * FROM eq_preset ORDER BY name ASC")
    fun observeAll(): Flow<List<EqPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(preset: EqPresetEntity): Long

    @Query("DELETE FROM eq_preset WHERE id = :id")
    suspend fun deleteById(id: Long)
}
