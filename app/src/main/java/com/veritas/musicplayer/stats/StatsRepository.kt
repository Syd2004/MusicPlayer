package com.veritas.musicplayer.stats

import com.veritas.musicplayer.data.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class Totals(val listenedMs: Long, val plays: Long)
data class SongStat(val songId: Long, val title: String?, val path: String, val artistRaw: String?, val listenedMs: Long, val plays: Long)
data class EntityStat(val id: Long, val name: String, val listenedMs: Long, val plays: Long)
sealed interface Within { data class Artist(val id: Long) : Within; data class Genre(val id: Long) : Within }

interface StatsRepository {
    fun topSongs(range: StatsRange, metric: Metric, limit: Int = 50, within: Within? = null): Flow<List<SongStat>>
    fun topArtists(range: StatsRange, metric: Metric, limit: Int = 50): Flow<List<EntityStat>>
    fun topGenres(range: StatsRange, metric: Metric, limit: Int = 50): Flow<List<EntityStat>>
    fun totals(range: StatsRange): Flow<Totals>
    fun artistAllTime(artistId: Long): Flow<EntityAllTime?>
    fun genreAllTime(genreId: Long): Flow<EntityAllTime?>
}

class RoomStatsRepository(private val dao: StatsDao) : StatsRepository {
    private fun Metric.flag() = if (this == Metric.Plays) 1 else 0

    override fun topSongs(range: StatsRange, metric: Metric, limit: Int, within: Within?) =
        range.bounds().let { b ->
            dao.topSongs(
                b.from, b.to, metric.flag(), limit,
                (within as? Within.Artist)?.id, (within as? Within.Genre)?.id,
            )
        }.map { rows -> rows.map { SongStat(it.songId, it.title, it.path, it.artistRaw, it.listenedMs, it.plays) } }

    override fun topArtists(range: StatsRange, metric: Metric, limit: Int) =
        range.bounds().let { dao.topArtists(it.from, it.to, metric.flag(), limit) }
            .map { rows -> rows.map { EntityStat(it.entityId, it.name, it.listenedMs, it.plays) } }

    override fun topGenres(range: StatsRange, metric: Metric, limit: Int) =
        range.bounds().let { dao.topGenres(it.from, it.to, metric.flag(), limit) }
            .map { rows -> rows.map { EntityStat(it.entityId, it.name, it.listenedMs, it.plays) } }

    override fun totals(range: StatsRange) =
        range.bounds().let { dao.totals(it.from, it.to) }.map { Totals(it.listenedMs, it.plays) }

    override fun artistAllTime(artistId: Long) = allTime(artistId) { b -> dao.topArtists(b.from, b.to, 0, NO_LIMIT) }
    override fun genreAllTime(genreId: Long) = allTime(genreId) { b -> dao.topGenres(b.from, b.to, 0, NO_LIMIT) }

    private fun allTime(id: Long, query: (DayBounds) -> Flow<List<EntityStatRow>>): Flow<EntityAllTime?> =
        query(StatsRange.AllTime.bounds()).map { rows ->
            allTimeFor(id, rows.map { EntityTotals(it.entityId, it.name, it.sortKey, it.listenedMs, it.plays) })
        }

    private companion object { const val NO_LIMIT = -1 }   // SQLite treats a negative LIMIT as unlimited
}