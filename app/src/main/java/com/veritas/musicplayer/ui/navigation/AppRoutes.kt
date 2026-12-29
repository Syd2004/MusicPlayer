package com.veritas.musicplayer.ui.navigation

import com.veritas.musicplayer.stats.Metric
import com.veritas.musicplayer.stats.RangeKind
import com.veritas.musicplayer.stats.StatsRange
import com.veritas.musicplayer.stats.StatsScope
import com.veritas.musicplayer.stats.kind
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth

@Serializable
data object LibraryRoute

@Serializable
data object PlaylistsRoute

@Serializable
data object StatsRoute

@Serializable
data object SettingsRoute

@Serializable
data class AlbumDetailRoute(val albumId: Long)

@Serializable
data class ArtistDetailRoute(
    val artistId: Long,
    val rangeKind: String = RangeKind.AllTime.name,
    val epochDay: Long = 0L,
    val metric: String = Metric.ListenTime.name,
    val fromStats: Boolean = false,
)

@Serializable
data class GenreDetailRoute(
    val genreId: Long,
    val rangeKind: String = RangeKind.AllTime.name,
    val epochDay: Long = 0L,
    val metric: String = Metric.ListenTime.name,
    val fromStats: Boolean = false,
)

@Serializable
data object NowPlayingRoute

@Serializable
data object QueueRoute

@Serializable
data object SearchRoute

@Serializable
data object ScanFoldersRoute

@Serializable
data object AudioFocusRoute

@Serializable
data object FilesWithIssuesRoute

@Serializable
data object DiagnosticsRoute

@Serializable
data object SoundRoute

@Serializable
data class TagEditorRoute(
    val songIds: List<Long>,
    val sessionId: Long,
)

@Serializable
data class PlaylistDetailRoute(val playlistId: Long)

data class StatsScopeArgs(
    val rangeKind: String,
    val epochDay: Long,
    val metric: String,
)

fun StatsScope.toRouteArgs(): StatsScopeArgs {
    val epochDay = when (val r = range) {
        is StatsRange.Day -> r.date.toEpochDay()
        is StatsRange.Week -> r.date.toEpochDay()
        is StatsRange.Month -> r.ym.atDay(1).toEpochDay()
        is StatsRange.Year -> LocalDate.of(r.year, 1, 1).toEpochDay()
        StatsRange.AllTime -> 0L
    }
    return StatsScopeArgs(
        rangeKind = range.kind().name,
        epochDay = epochDay,
        metric = metric.name,
    )
}

fun statsScopeFromRouteArgs(
    rangeKind: String,
    epochDay: Long,
    metric: String,
): StatsScope {
    val kind = runCatching { RangeKind.valueOf(rangeKind) }.getOrDefault(RangeKind.AllTime)
    val parsedMetric = runCatching { Metric.valueOf(metric) }.getOrDefault(Metric.ListenTime)
    val date = LocalDate.ofEpochDay(epochDay)
    val range = when (kind) {
        RangeKind.Day -> StatsRange.Day(date)
        RangeKind.Week -> StatsRange.Week(date)
        RangeKind.Month -> StatsRange.Month(YearMonth.from(date))
        RangeKind.Year -> StatsRange.Year(date.year)
        RangeKind.AllTime -> StatsRange.AllTime
    }
    return StatsScope(range = range, metric = parsedMetric)
}
