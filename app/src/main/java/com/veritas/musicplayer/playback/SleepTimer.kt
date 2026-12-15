package com.veritas.musicplayer.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

sealed interface SleepTimer {
    data class Minutes(val n: Int) : SleepTimer
    data object EndOfTrack : SleepTimer
    data object Off : SleepTimer
}

sealed interface SleepTimerState {
    data object Idle : SleepTimerState
    data class Counting(val remainingMs: Long) : SleepTimerState
    data object UntilTrackEnd : SleepTimerState
}

class SleepTimerController(
    private val scope: CoroutineScope,                 // Dispatchers.Main, same thread as the player
    private val nowMs: () -> Long,                     // SystemClock::elapsedRealtime in production
    private val pauseNow: () -> Unit,                  // player.pause() + clear "paused by focus"
    private val setPauseAtEndOfItems: (Boolean) -> Unit,
    private val state: MutableStateFlow<SleepTimerState>,
) {
    private var job: Job? = null

    fun set(timer: SleepTimer) {
        cancel()
        when (timer) {
            SleepTimer.Off -> Unit
            SleepTimer.EndOfTrack -> {
                setPauseAtEndOfItems(true)
                state.value = SleepTimerState.UntilTrackEnd
            }
            is SleepTimer.Minutes -> {
                val deadline = nowMs() + timer.n.coerceAtLeast(1) * 60_000L
                job = scope.launch {
                    while (true) {
                        val left = deadline - nowMs()
                        if (left <= 0) { fire(); break }
                        state.value = SleepTimerState.Counting(left)
                        delay(minOf(left, 1_000L).milliseconds)
                    }
                }
            }
        }
    }

    /** TODO: Call from Player.Listener.onPlayWhenReadyChanged when reason == END_OF_MEDIA_ITEM. */
    fun onEndOfItemPause() {
        if (state.value == SleepTimerState.UntilTrackEnd) cancel()   // flag cleared, state Idle
    }

    fun cancel() {
        job?.cancel(); job = null
        setPauseAtEndOfItems(false)
        state.value = SleepTimerState.Idle
    }

    private fun fire() { pauseNow(); cancel() }
}

class SleepTimerHub {
    internal val mutableState = MutableStateFlow<SleepTimerState>(SleepTimerState.Idle)
    val state: StateFlow<SleepTimerState> = mutableState.asStateFlow()

    private var controller: SleepTimerController? = null
    internal fun attach(c: SleepTimerController?) { controller = c }

    /** Main thread only, same as the player. No-op if the service isn't running. */
    fun set(timer: SleepTimer) { controller?.set(timer) }
}