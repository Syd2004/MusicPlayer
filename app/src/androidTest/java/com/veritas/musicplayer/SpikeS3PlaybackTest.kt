package com.veritas.musicplayer

import android.content.ComponentName
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.musicplayer.playback.SpikeS3PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SpikeS3PlaybackTest {

    companion object {
        private const val TAG = "SpikeS3Test"
    }

    @Test
    fun spikeS3_ignorePermanentFocusLoss_andGaplessMp3Transition() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext

        val sharedDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "SpikeS3"
        )
        val mp3s = sharedDir.listFiles { f -> f.isFile && f.extension.equals("mp3", ignoreCase = true) }
            ?.sortedBy { it.name }
            ?: emptyList()
        assertTrue("Expected at least 2 MP3 files in ${sharedDir.absolutePath}", mp3s.size >= 2)

        // Stage one MP3 in filesDir for later force-stop playback resumption test
        val resumeFile = File(context.filesDir, "spike_s3_resume.mp3")
        mp3s[0].copyTo(resumeFile, overwrite = true)

        val token = SessionToken(context, ComponentName(context, SpikeS3PlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, token).buildAsync()
        val controller = controllerFuture.get(10, TimeUnit.SECONDS)

        val playingLatch = CountDownLatch(1)
        val gaplessLatch = CountDownLatch(1)
        var playerError: PlaybackException? = null
        var transitionReason: Int? = null

        instrumentation.runOnMainSync {
            SpikeS3PlaybackService.ignorePermanentFocusLoss = true
            SpikeS3PlaybackService.lastFocusChange = null

            controller.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) playingLatch.countDown()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    Log.i(TAG, "onMediaItemTransition: uri=${mediaItem?.localConfiguration?.uri}, reason=$reason")
                    if (mediaItem?.localConfiguration?.uri == Uri.fromFile(mp3s[1])) {
                        transitionReason = reason
                        gaplessLatch.countDown()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    playerError = error
                    playingLatch.countDown()
                    gaplessLatch.countDown()
                }
            })

            controller.setMediaItems(
                listOf(
                    MediaItem.fromUri(Uri.fromFile(mp3s[0])),
                    MediaItem.fromUri(Uri.fromFile(mp3s[1]))
                )
            )
            controller.prepare()
            controller.play()
        }

        assertTrue("Playback did not start in time", playingLatch.await(10, TimeUnit.SECONDS))
        assertNull("Playback error on start: $playerError", playerError)

        // Simulate another app requesting permanent audio focus
        val audioManager = context.getSystemService(AudioManager::class.java)
        val competingFocus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                PlatformAudioAttributes.Builder()
                    .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                    .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { }
            .build()
        val focusRes = audioManager.requestAudioFocus(competingFocus)
        Log.i(TAG, "Competing app requestAudioFocus result=$focusRes")

        Thread.sleep(1000)
        var stillPlayingAfterFocusLoss = false
        var track0DurationMs = 0L
        instrumentation.runOnMainSync {
            stillPlayingAfterFocusLoss = controller.isPlaying
            track0DurationMs = controller.duration
            // Seek near end of track 0 to test gapless auto-transition to track 1
            if (track0DurationMs > 2000L) {
                controller.seekTo(0, track0DurationMs - 1500L)
            }
        }
        audioManager.abandonAudioFocusRequest(competingFocus)

        Log.i(
            TAG,
            "After permanent AUDIOFOCUS_LOSS: lastFocusChange=${SpikeS3PlaybackService.lastFocusChange}, stillPlaying=$stillPlayingAfterFocusLoss"
        )
        assertEquals(AudioManager.AUDIOFOCUS_LOSS, SpikeS3PlaybackService.lastFocusChange)
        assertTrue("Expected playback to continue when ignoring permanent focus loss", stillPlayingAfterFocusLoss)

        assertTrue("Gapless transition to track 1 did not happen in time", gaplessLatch.await(15, TimeUnit.SECONDS))
        assertEquals(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, transitionReason)
        assertNull("Playback error during gapless transition: $playerError", playerError)

        var playingTrack1 = false
        instrumentation.runOnMainSync {
            playingTrack1 = controller.isPlaying && controller.currentMediaItemIndex == 1
            controller.stop()
            MediaController.releaseFuture(controllerFuture)
        }
        assertTrue("Expected track 1 to be playing after gapless transition", playingTrack1)
        Log.i(TAG, "Gapless MP3 transition + Ignore permanent focus loss PASSED")
    }

    @Test
    fun spikeS3_gaplessM4aAacTransition() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext

        val m4aDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "SpikeS3_M4A"
        )
        val m4a = m4aDir.listFiles { f -> f.isFile && f.extension.equals("m4a", ignoreCase = true) }
            ?.firstOrNull()
            ?: error("Expected .m4a file in ${m4aDir.absolutePath}")

        val token = SessionToken(context, ComponentName(context, SpikeS3PlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, token).buildAsync()
        val controller = controllerFuture.get(10, TimeUnit.SECONDS)

        val playingLatch = CountDownLatch(1)
        val gaplessLatch = CountDownLatch(1)
        var playerError: PlaybackException? = null
        var transitionReason: Int? = null

        instrumentation.runOnMainSync {
            controller.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) playingLatch.countDown()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (mediaItem?.mediaId == "m4a-2") {
                        transitionReason = reason
                        gaplessLatch.countDown()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    playerError = error
                    playingLatch.countDown()
                    gaplessLatch.countDown()
                }
            })

            val uri = Uri.fromFile(m4a)
            controller.setMediaItems(
                listOf(
                    MediaItem.Builder().setUri(uri).setMediaId("m4a-1").build(),
                    MediaItem.Builder().setUri(uri).setMediaId("m4a-2").build()
                )
            )
            controller.prepare()
            controller.play()
        }

        assertTrue("M4A playback did not start in time", playingLatch.await(10, TimeUnit.SECONDS))
        assertNull("M4A playback error on start: $playerError", playerError)

        instrumentation.runOnMainSync {
            val dur = controller.duration
            if (dur > 2000L) {
                controller.seekTo(0, dur - 1500L)
            }
        }

        assertTrue("Gapless M4A transition did not happen in time", gaplessLatch.await(15, TimeUnit.SECONDS))
        assertEquals(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, transitionReason)
        assertNull("M4A playback error during gapless transition: $playerError", playerError)

        var playingTrack2 = false
        instrumentation.runOnMainSync {
            playingTrack2 = controller.isPlaying && controller.currentMediaItemIndex == 1
            controller.stop()
            MediaController.releaseFuture(controllerFuture)
        }
        assertTrue("Expected m4a-2 to be playing after gapless transition", playingTrack2)
        Log.i(TAG, "Gapless M4A/AAC transition PASSED")
    }
}
