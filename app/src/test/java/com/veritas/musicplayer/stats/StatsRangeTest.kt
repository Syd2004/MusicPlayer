package com.veritas.musicplayer.stats

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

class StatsRangeTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test
    fun weekStartsOnSunday() {
        // Wed 2026-12-09 -> Sun Dec 6 .. Sat Dec 12
        val b = StatsRange.Week(d(2026, 12, 9)).bounds()
        assertEquals(d(2026, 12, 6).toEpochDay().toInt(), b.from)
        assertEquals(d(2026, 12, 12).toEpochDay().toInt(), b.to)
    }
    @Test fun sundayIsItsOwnWeekStart() {
        assertEquals(d(2026, 12, 6).toEpochDay().toInt(), StatsRange.Week(d(2026, 12, 6)).bounds().from)
    }
    @Test fun saturdayBelongsToTheSundayBefore() {
        assertEquals(d(2026, 12, 6).toEpochDay().toInt(), StatsRange.Week(d(2026, 12, 12)).bounds().from)
    }
    @Test fun weekMathWorksBefore1970() {
        val date = d(1969, 12, 30)                      // Tuesday
        assertEquals(d(1969, 12, 28).toEpochDay().toInt(), StatsRange.Week(date).bounds().from)
    }
    @Test fun weekFormulaMatchesJavaTime() {
        var date = d(2020, 1, 1)
        repeat(800) {
            val expected = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).toEpochDay().toInt()
            assertEquals(expected, StatsRange.Week(date).bounds().from)
            date = date.plusDays(1)
        }
    }
    @Test fun monthAndYearBoundsIncludingLeapYear() {
        assertEquals(d(2024, 2, 29).toEpochDay().toInt(), StatsRange.Month(YearMonth.of(2024, 2)).bounds().to)
        assertEquals(d(2026, 12, 31).toEpochDay().toInt(), StatsRange.Year(2026).bounds().to)
    }
    @Test fun stepCrossesYearBoundary() {
        assertEquals(StatsRange.Month(YearMonth.of(2025, 12)), StatsRange.Month(YearMonth.of(2026, 1)).step(-1))
    }
}

class EntityRankTest {
    private fun e(id: Long, name: String, ms: Long, plays: Long) = EntityTotals(id, name, name.lowercase(), ms, plays)

    @Test fun ranksByEachMetricIndependently() {
        val all = listOf(e(1, "A", 100, 1), e(2, "B", 50, 9))
        val b = allTimeFor(2, all)!!
        assertEquals(2, b.timeRank); assertEquals(1, b.playsRank)
    }
    @Test fun tiesBreakByName() {
        val all = listOf(e(1, "Zed", 100, 1), e(2, "Abe", 100, 1))
        assertEquals(1, allTimeFor(2, all)!!.timeRank)
        assertEquals(2, allTimeFor(1, all)!!.timeRank)
    }
    @Test fun unknownEntityIsNotRanked() = assertNull(allTimeFor(9, listOf(e(1, "A", 1, 0))))
    @Test fun zeroPlayEntityStillRanksLast() {
        val all = listOf(e(1, "A", 10, 2), e(2, "B", 500, 0))
        assertEquals(2, allTimeFor(2, all)!!.playsRank)
    }
}