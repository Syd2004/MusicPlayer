package com.veritas.musicplayer.stats

import org.junit.Assert.*
import org.junit.Test

class PassAccumulatorTest {
    private fun pass(durationMs: Long = 200_000L) =
        PassAccumulator(songId = 1, startedAtMs = 1_000_000L, tzOffsetMin = 0, durationMs = durationMs)

    /** Plays steadily from `from` for `seconds`, one tick per second at 1x. */
    private fun PassAccumulator.playFor(seconds: Int, from: Long, nowStart: Long): Pair<Long, Long> {
        var pos = from; var now = nowStart
        repeat(seconds) { pos += 1000; now += 1000; onTick(pos, now) }
        return pos to now
    }

    @Test fun steadyPlayback() {
        val p = pass(); p.onPlayingChanged(true, 0, 0)
        p.playFor(10, 0, 0)
        assertEquals(10_000L, p.snapshot().listenedMs)
    }

    @Test fun pauseTimeIsNotCounted() {
        val p = pass(); p.onPlayingChanged(true, 0, 0)
        val (pos, now) = p.playFor(5, 0, 0)
        p.onPlayingChanged(false, pos, now)
        p.onPlayingChanged(true, pos, now + 60_000)        // 60 s later
        p.playFor(5, pos, now + 60_000)
        assertEquals(10_000L, p.snapshot().listenedMs)
    }

    @Test fun seekForwardIsNotCounted() {
        val p = pass(); p.onPlayingChanged(true, 0, 0)
        val (pos, now) = p.playFor(5, 0, 0)
        p.onSeek(pos, 100_000, now)
        p.playFor(5, 100_000, now)
        assertEquals(10_000L, p.snapshot().listenedMs)
    }

    @Test fun timeBeforeSeekBetweenTicksIsKept() {
        val p = pass(); p.onPlayingChanged(true, 0, 0)
        val (pos, now) = p.playFor(5, 0, 0)
        p.onSeek(pos + 700, 90_000, now + 700)             // 700 ms since last tick
        assertEquals(5_700L, p.snapshot().listenedMs)
    }

    @Test fun undetectedJumpIsCapped() {
        val p = pass(); p.onPlayingChanged(true, 0, 0)
        p.onTick(80_000, 1000)                              // 80 s of media in 1 s of wall time
        assertEquals(0L, p.snapshot().listenedMs)
    }

    @Test fun doubleSpeedCountsMediaTime() {
        val p = pass(); p.onPlayingChanged(true, 0, 0)
        p.onSpeedChanged(2f, 0, 0)
        p.onTick(2000, 1000)
        assertEquals(2_000L, p.snapshot().listenedMs)
    }

    @Test fun playThresholdIs60Percent() {
        val a = pass(100_000); a.onPlayingChanged(true, 0, 0)
        a.onTick(59_999, 60_000)
        assertFalse(a.snapshot().isPlay)
        a.onTick(60_000, 60_001)
        assertTrue(a.snapshot().isPlay)
    }

    @Test fun unknownDurationNeverPlaysUntilKnown() {
        val p = pass(durationMs = 0); p.onPlayingChanged(true, 0, 0)
        p.onTick(60_000, 60_000)
        assertFalse(p.snapshot().isPlay)
        p.onDurationKnown(100_000)
        assertTrue(p.snapshot().isPlay)
    }

    @Test fun underOneSecondIsNotStored() {
        val p = pass(); p.onPlayingChanged(true, 0, 0)
        p.onTick(900, 900)
        assertFalse(p.snapshot().shouldStore)
    }

    @Test fun localDayHandlesNegativeOffsets() {
        assertEquals(0, localDayOf(1_000_000L, 0))
        assertEquals(-1, localDayOf(1_000_000L, -60))       // still Dec 31, 1969 locally
    }
}