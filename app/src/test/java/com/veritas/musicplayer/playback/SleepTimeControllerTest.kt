package com.veritas.musicplayer.playback

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class SleepTimerControllerTest {
    private class Fixture(scope: TestScope) {
        var pauses = 0
        var pauseAtEnd = false
        val state = MutableStateFlow<SleepTimerState>(SleepTimerState.Idle)
        @OptIn(ExperimentalCoroutinesApi::class)
        val controller = SleepTimerController(
            scope = scope,
            nowMs = { scope.testScheduler.currentTime },
            pauseNow = { pauses++ },
            setPauseAtEndOfItems = { pauseAtEnd = it },
            state = state,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun minutes_fires_once_at_deadline() = runTest {
        val f = Fixture(this)
        f.controller.set(SleepTimer.Minutes(1))
        advanceTimeBy(59_999.milliseconds); runCurrent()
        assertEquals(0, f.pauses)
        advanceTimeBy(2.milliseconds); runCurrent()
        assertEquals(1, f.pauses)
        assertEquals(SleepTimerState.Idle, f.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun new_timer_replaces_old() = runTest {
        val f = Fixture(this)
        f.controller.set(SleepTimer.Minutes(1))
        f.controller.set(SleepTimer.EndOfTrack)
        assertTrue(f.pauseAtEnd)
        advanceTimeBy(120_000.milliseconds); runCurrent()
        assertEquals(0, f.pauses)                       // the minutes timer never fires
        f.controller.onEndOfItemPause()
        assertFalse(f.pauseAtEnd)
        assertEquals(SleepTimerState.Idle, f.state.value)
    }
}