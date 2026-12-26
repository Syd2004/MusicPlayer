package com.veritas.musicplayer.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class TotalsRow(val listenedMs: Long, val plays: Long)
data class SongStatRow(
    val songId: Long, val title: String?,
    val path: String, val artistRaw: String?,
    val listenedMs: Long, val plays: Long
)
data class EntityStatRow(
    val entityId: Long, val name: String, val sortKey: String,
    val listenedMs: Long, val plays: Long,
)

@Dao
interface StatsDao {
    @Query("""
        SELECT COALESCE(SUM(listened_ms), 0) AS listenedMs, COALESCE(SUM(is_play), 0) AS plays
        FROM listen WHERE local_day BETWEEN :from AND :to
    """)
    fun totals(from: Int, to: Int): Flow<TotalsRow>

    @Query("""
        SELECT COALESCE(SUM(listened_ms), 0) AS listenedMs, COALESCE(SUM(is_play), 0) AS plays
        FROM listen
        WHERE song_id IN (SELECT song_id FROM playlist_item WHERE playlist_id = :playlistId)
    """)
    fun playlistTotals(playlistId: Long): Flow<TotalsRow>

    @Query("""
        SELECT * FROM (
            SELECT s.id AS songId, s.title AS title, s.path AS path, s.artist_raw AS artistRaw, s.sort_key AS sortKey,
                   SUM(l.listened_ms) AS listenedMs, SUM(l.is_play) AS plays
            FROM listen l JOIN song s ON s.id = l.song_id
            WHERE l.local_day BETWEEN :from AND :to
              AND (:artistId IS NULL OR l.song_id IN (SELECT song_id FROM song_artist WHERE artist_id = :artistId))
              AND (:genreId  IS NULL OR l.song_id IN (SELECT song_id FROM song_genre  WHERE genre_id  = :genreId))
            GROUP BY s.id
        )
        ORDER BY CASE WHEN :byPlays = 1 THEN plays ELSE listenedMs END DESC,
                 CASE WHEN :byPlays = 1 THEN listenedMs ELSE plays END DESC,
                 sortKey ASC, songId ASC
        LIMIT :limit
    """)
    fun topSongs(from: Int, to: Int, byPlays: Int, limit: Int, artistId: Long?, genreId: Long?): Flow<List<SongStatRow>>

    @Query("""
        SELECT * FROM (
            SELECT a.id AS entityId, a.name AS name, a.sort_key AS sortKey,
                   SUM(l.listened_ms) AS listenedMs, SUM(l.is_play) AS plays
            FROM listen l
            JOIN song_artist sa ON sa.song_id = l.song_id
            JOIN artist a ON a.id = sa.artist_id
            WHERE l.local_day BETWEEN :from AND :to
            GROUP BY a.id
        )
        ORDER BY CASE WHEN :byPlays = 1 THEN plays ELSE listenedMs END DESC,
                 CASE WHEN :byPlays = 1 THEN listenedMs ELSE plays END DESC,
                 sortKey ASC, entityId ASC
        LIMIT :limit
    """)
    fun topArtists(from: Int, to: Int, byPlays: Int, limit: Int): Flow<List<EntityStatRow>>

    @Query("""
        SELECT * FROM (
            SELECT g.id AS entityId, g.name AS name, g.sort_key AS sortKey,
                   SUM(l.listened_ms) AS listenedMs, SUM(l.is_play) AS plays
            FROM listen l
            JOIN song_genre sg ON sg.song_id = l.song_id
            JOIN genre g ON g.id = sg.genre_id
            WHERE l.local_day BETWEEN :from AND :to
            GROUP BY g.id
        )
        ORDER BY CASE WHEN :byPlays = 1 THEN plays ELSE listenedMs END DESC,
                 CASE WHEN :byPlays = 1 THEN listenedMs ELSE plays END DESC,
                 sortKey ASC, entityId ASC
        LIMIT :limit
    """)
    fun topGenres(from: Int, to: Int, byPlays: Int, limit: Int): Flow<List<EntityStatRow>>
}