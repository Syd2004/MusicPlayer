package com.veritas.musicplayer.stats

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RangeKind { Day, Week, Month, Year, AllTime }

fun StatsRange.kind() = when (this) {
    is StatsRange.Day -> RangeKind.Day
    is StatsRange.Week -> RangeKind.Week
    is StatsRange.Month -> RangeKind.Month
    is StatsRange.Year -> RangeKind.Year
    StatsRange.AllTime -> RangeKind.AllTime
}

fun RangeKind.currentPeriod(today: LocalDate): StatsRange = when (this) {
    RangeKind.Day -> StatsRange.Day(today)
    RangeKind.Week -> StatsRange.Week(today)
    RangeKind.Month -> StatsRange.Month(YearMonth.from(today))
    RangeKind.Year -> StatsRange.Year(today.year)
    RangeKind.AllTime -> StatsRange.AllTime
}

/** The next arrow is disabled on the current period (visual doc 4.7). */
fun StatsRange.canStepForward(today: LocalDate) =
    this !is StatsRange.AllTime && bounds().to < today.toEpochDay()

private val MD = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

fun StatsRange.label(): String = when (this) {
    is StatsRange.Day -> date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH))
    is StatsRange.Week -> {
        val b = bounds()
        val s = LocalDate.ofEpochDay(b.from.toLong()); val e = LocalDate.ofEpochDay(b.to.toLong())
        if (s.month == e.month) "${s.format(MD)} to ${e.dayOfMonth}" else "${s.format(MD)} to ${e.format(MD)}"
    }
    is StatsRange.Month -> ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
    is StatsRange.Year -> year.toString()
    StatsRange.AllTime -> "All time"
}

fun formatListenTime(ms: Long): String {
    val totalMin = ms / 60_000
    return when {
        totalMin >= 60 -> "${totalMin / 60} h ${totalMin % 60} min"
        totalMin > 0 -> "$totalMin min"
        else -> "${ms / 1000} s"
    }
}

data class StatsScope(val range: StatsRange, val metric: Metric) {
    companion object {
        /** Used when a page is opened from anywhere except the Stats tab (visual doc 4.7, item 6). */
        val Default = StatsScope(StatsRange.AllTime, Metric.ListenTime)
    }
}