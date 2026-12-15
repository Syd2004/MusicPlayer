package com.veritas.musicplayer.stats

import java.time.LocalDate
import java.time.YearMonth

enum class Metric { ListenTime, Plays }

sealed interface StatsRange {
    data class Day(val date: LocalDate) : StatsRange
    data class Week(val date: LocalDate) : StatsRange          // any date inside the week
    data class Month(val ym: YearMonth) : StatsRange
    data class Year(val year: Int) : StatsRange
    data object AllTime : StatsRange
}

/** Inclusive bounds on listen.local_day. */
data class DayBounds(val from: Int, val to: Int)

fun StatsRange.bounds(): DayBounds = when (this) {
    is StatsRange.Day -> date.toEpochDay().toInt().let { DayBounds(it, it) }
    is StatsRange.Week -> {
        val d = date.toEpochDay()
        val start = d - Math.floorMod(d + 4, 7L)               // 1970-01-01 was a Thursday
        DayBounds(start.toInt(), (start + 6).toInt())
    }
    is StatsRange.Month -> DayBounds(ym.atDay(1).toEpochDay().toInt(), ym.atEndOfMonth().toEpochDay().toInt())
    is StatsRange.Year -> DayBounds(
        LocalDate.of(year, 1, 1).toEpochDay().toInt(),
        LocalDate.of(year, 12, 31).toEpochDay().toInt(),
    )
    StatsRange.AllTime -> DayBounds(Int.MIN_VALUE, Int.MAX_VALUE)
}

/** Previous (-1) and next (+1) period for the arrows in the Stats screen. */
fun StatsRange.step(n: Int): StatsRange = when (this) {
    is StatsRange.Day -> StatsRange.Day(date.plusDays(n.toLong()))
    is StatsRange.Week -> StatsRange.Week(date.plusWeeks(n.toLong()))
    is StatsRange.Month -> StatsRange.Month(ym.plusMonths(n.toLong()))
    is StatsRange.Year -> StatsRange.Year(year + n)
    StatsRange.AllTime -> this
}