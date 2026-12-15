package com.veritas.musicplayer.playback

import com.veritas.musicplayer.settings.DuckableFocusAction
import com.veritas.musicplayer.settings.FocusSettings
import com.veritas.musicplayer.settings.PermanentFocusAction
import com.veritas.musicplayer.settings.TransientFocusAction

enum class FocusEvent { PermanentLoss, TransientLoss, DuckableLoss, Gain, HeadphonesUnplugged }
enum class PlaybackChange { None, Pause, Resume }

data class FocusState(val wasPlaying: Boolean, val pausedByFocus: Boolean)

data class FocusStep(
    val pausedByFocus: Boolean,
    val playback: PlaybackChange = PlaybackChange.None,
    val volume: Float? = null,
)

object FocusPolicy {
    fun decide(event: FocusEvent, s: FocusSettings, st: FocusState): FocusStep {
        val keep = FocusStep(st.pausedByFocus)
        val pauseAndRemember =
            if (st.wasPlaying) FocusStep(pausedByFocus = true, playback = PlaybackChange.Pause) else keep

        return when (event) {
            FocusEvent.PermanentLoss -> when (s.onPermanentLoss) {
                PermanentFocusAction.IGNORE -> keep                                   // spike S3
                PermanentFocusAction.PAUSE -> FocusStep(false, PlaybackChange.Pause)  // never auto-resumes
            }
            FocusEvent.TransientLoss -> when (s.onTransientLoss) {
                TransientFocusAction.IGNORE -> keep
                TransientFocusAction.PAUSE -> pauseAndRemember
            }
            FocusEvent.DuckableLoss -> when (s.onDuckableLoss) {
                DuckableFocusAction.DUCK ->
                    FocusStep(st.pausedByFocus, volume = (s.duckVolumePercent / 100f).coerceIn(0f, 1f))
                DuckableFocusAction.PAUSE -> pauseAndRemember
                DuckableFocusAction.IGNORE -> keep
            }
            FocusEvent.Gain ->
                if (st.pausedByFocus && s.resumeAfterInterruption)
                    FocusStep(false, PlaybackChange.Resume, volume = 1f)
                else FocusStep(st.pausedByFocus, volume = 1f)
            FocusEvent.HeadphonesUnplugged ->
                if (s.pauseOnHeadphonesUnplugged) FocusStep(false, PlaybackChange.Pause) else keep
        }
    }
}