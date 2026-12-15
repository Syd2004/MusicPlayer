package com.veritas.musicplayer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

data class ExportSongRow(
    val id: Long,
    val uuid: String?,
    val path: String,
    val title: String?,
    val artistRaw: String?,
)

@Dao
interface ExportDao {
    @Query(
        """SELECT id, uuid, path, title, artist_raw AS artistRaw FROM song
           WHERE id IN (SELECT song_id FROM listen UNION SELECT song_id FROM playlist_item)
           ORDER BY id"""
    )
    suspend fun referencedSongs(): List<ExportSongRow>

    @Query("SELECT * FROM listen ORDER BY started_at, id")
    suspend fun allListens(): List<ListenEntity>

    @Query("SELECT * FROM playlist ORDER BY id")
    suspend fun allPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_item ORDER BY playlist_id, position, id")
    suspend fun allPlaylistItems(): List<PlaylistItemEntity>

    @Query("SELECT * FROM eq_preset ORDER BY id")
    suspend fun allEqPresets(): List<EqPresetEntity>

    // Returns -1 for each row ignored because (song_id, started_at) already exists.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertListensIgnore(listens: List<ListenEntity>): List<Long>

    @Query("SELECT name FROM playlist")
    suspend fun playlistNames(): List<String>

    @Query("SELECT name FROM eq_preset")
    suspend fun eqPresetNames(): List<String>

    @Insert
    suspend fun insertEqPreset(preset: EqPresetEntity): Long
}