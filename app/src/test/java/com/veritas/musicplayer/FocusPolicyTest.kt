package com.veritas.musicplayer

import com.veritas.musicplayer.playback.FocusEvent
import com.veritas.musicplayer.playback.FocusPolicy
import com.veritas.musicplayer.playback.FocusState
import com.veritas.musicplayer.playback.PlaybackChange
import com.veritas.musicplayer.settings.DuckableFocusAction
import com.veritas.musicplayer.settings.FocusSettings
import com.veritas.musicplayer.settings.PermanentFocusAction
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertTrue
import org.junit.Test

class FocusPolicyTest {
    private val defaults = FocusSettings()

    private class Sim(private val s: FocusSettings) {
        var playing = true
        var pausedByFocus = false
        var volume = 1f
        fun focus(e: FocusEvent) {
            val step = FocusPolicy.decide(e, s, FocusState(playing, pausedByFocus))
            pausedByFocus = step.pausedByFocus
            step.volume?.let { volume = it }
            when (step.playback) {
                PlaybackChange.Pause -> playing = false
                PlaybackChange.Resume -> playing = true
                PlaybackChange.None -> Unit
            }
        }
        fun userPause() { playing = false }                         // does not touch pausedByFocus
        fun userPlay() { playing = true; pausedByFocus = false }    // mirrors the USER_REQUEST clear
    }

    @Test
    fun permanentLoss_ignore_keepsPlaying() {
        val sim = Sim(defaults.copy(onPermanentLoss = PermanentFocusAction.IGNORE))
        sim.focus(FocusEvent.PermanentLoss)
        assertTrue(sim.playing)
    }

    @Test fun permanentLoss_pause_neverAutoResumes() {
        val sim = Sim(defaults.copy(onPermanentLoss = PermanentFocusAction.PAUSE))
        sim.focus(FocusEvent.PermanentLoss); sim.focus(FocusEvent.Gain)
        assertFalse(sim.playing)
    }

    @Test fun call_pausesThenResumes() {
        val sim = Sim(defaults)
        sim.focus(FocusEvent.TransientLoss)
        assertFalse(sim.playing)
        sim.focus(FocusEvent.Gain)
        assertTrue(sim.playing); assertFalse(sim.pausedByFocus)
    }

    @Test fun call_resumeDisabled_staysPaused() {
        val sim = Sim(defaults.copy(resumeAfterInterruption = false))
        sim.focus(FocusEvent.TransientLoss); sim.focus(FocusEvent.Gain)
        assertFalse(sim.playing)
    }

    @Test fun transientLoss_whilePaused_doesNotArmResume() {
        val sim = Sim(defaults)
        sim.userPause()
        sim.focus(FocusEvent.TransientLoss); sim.focus(FocusEvent.Gain)
        assertFalse(sim.playing)                 // the owner paused it; a call ending must not start it
    }

    @Test fun userPlayDuringCall_clearsPendingResume() {
        val sim = Sim(defaults)
        sim.focus(FocusEvent.TransientLoss)
        sim.userPlay(); sim.userPause()
        sim.focus(FocusEvent.Gain)
        assertFalse(sim.playing)
    }

    @Test fun duck_lowersThenRestoresVolume() {
        val sim = Sim(defaults.copy(onDuckableLoss = DuckableFocusAction.DUCK, duckVolumePercent = 20))
        sim.focus(FocusEvent.DuckableLoss)
        assertEquals(0.2f, sim.volume, 1e-6f); assertTrue(sim.playing)
        sim.focus(FocusEvent.Gain)
        assertEquals(1f, sim.volume, 1e-6f)
    }

    @Test fun duckPercent_isClamped() {
        val sim = Sim(defaults.copy(onDuckableLoss = DuckableFocusAction.DUCK, duckVolumePercent = 150))
        sim.focus(FocusEvent.DuckableLoss)
        assertEquals(1f, sim.volume, 1e-6f)
    }

    @Test fun unplugDuringCall_doesNotResumeOnSpeaker() {
        val sim = Sim(defaults)
        sim.focus(FocusEvent.TransientLoss)
        sim.focus(FocusEvent.HeadphonesUnplugged)
        sim.focus(FocusEvent.Gain)
        assertFalse(sim.playing)
    }

    @Test fun unplug_settingOff_doesNothing() {
        val sim = Sim(defaults.copy(pauseOnHeadphonesUnplugged = false))
        sim.focus(FocusEvent.HeadphonesUnplugged)
        assertTrue(sim.playing)
    }
}