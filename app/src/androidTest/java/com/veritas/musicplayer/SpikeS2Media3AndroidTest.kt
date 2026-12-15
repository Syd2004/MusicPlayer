package com.veritas.musicplayer

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.musicplayer.sound.SpikeS2EqualizerAudioProcessor
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import kotlin.system.measureNanoTime

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class SpikeS2Media3AndroidTest {

    companion object {
        private const val TAG = "SpikeS2Android"
    }

    @Test
    fun spikeS2_media3Pipeline_andOnDeviceCpuBenchmark() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext

        // 1. On-device CPU benchmark (60s of 48kHz stereo float, all 10 bands active)
        val benchProcessor = SpikeS2EqualizerAudioProcessor().apply {
            setPreampDb(-2f)
            setAllBandGainsDb(floatArrayOf(3f, 2f, 1f, -1f, 2f, 4f, -2f, 1f, 3f, -1f))
            configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
            flush()
        }
        val blockFrames = 1024
        val totalBlocks = (60 * 48000) / blockFrames
        val inputBlock = ByteBuffer.allocateDirect(blockFrames * 2 * 4).order(ByteOrder.nativeOrder())
        for (f in 0 until blockFrames) {
            val s = (0.3 * sin(2.0 * PI * 440.0 * f / 48000.0)).toFloat()
            inputBlock.putFloat(s)
            inputBlock.putFloat(s)
        }
        inputBlock.flip()

        repeat(30) {
            inputBlock.rewind()
            benchProcessor.queueInput(inputBlock)
            benchProcessor.output
        }
        val elapsedNs = measureNanoTime {
            repeat(totalBlocks) {
                inputBlock.rewind()
                benchProcessor.queueInput(inputBlock)
                benchProcessor.output
            }
        }
        val elapsedMs = elapsedNs / 1_000_000.0
        val cpuPct = (elapsedMs / 60_000.0) * 100.0
        Log.i(TAG, "On-device 60s @ 48kHz stereo float (10 bands): ${"%.2f".format(elapsedMs)} ms (${"%.3f".format(cpuPct)}% of 1 core)")
        assertTrue("On-device EQ slower than real-time: $elapsedMs ms", elapsedMs < 60_000.0)

        // 2. End-to-end ExoPlayer pipeline with SpikeS2EqualizerAudioProcessor
        val wavFile = File(context.cacheDir, "spike_s2_test.wav")
        writeTestWav(wavFile, sampleRate = 44100, durationSeconds = 2)

        val eqProcessor = SpikeS2EqualizerAudioProcessor()
        var playerError: PlaybackException? = null
        val endedLatch = CountDownLatch(1)
        var playerRef: ExoPlayer? = null

        instrumentation.runOnMainSync {
            val renderersFactory = object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink {
                    return DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(true)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(arrayOf(eqProcessor))
                        .build()
                }
            }
            val player = ExoPlayer.Builder(context, renderersFactory).build()
            playerRef = player
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        endedLatch.countDown()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    playerError = error
                    endedLatch.countDown()
                }
            })
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(wavFile)))
            player.prepare()
            player.play()
        }

        // Toggle band gains mid-playback
        Thread.sleep(500)
        eqProcessor.setBandGainDb(5, 12f)
        Thread.sleep(500)
        eqProcessor.setBandGainDb(5, -12f)

        val completed = endedLatch.await(15, TimeUnit.SECONDS)
        instrumentation.runOnMainSync {
            playerRef?.release()
        }
        wavFile.delete()

        assertNull("ExoPlayer playback error: $playerError", playerError)
        assertTrue("ExoPlayer did not finish playback in time", completed)
        Log.i(TAG, "Media3 ExoPlayer + SpikeS2EqualizerAudioProcessor playback completed cleanly!")
    }

    private fun writeTestWav(file: File, sampleRate: Int, durationSeconds: Int) {
        val channels = 2
        val bitsPerSample = 16
        val totalFrames = sampleRate * durationSeconds
        val dataSize = totalFrames * channels * (bitsPerSample / 8)
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)

        // RIFF header
        buf.put("RIFF".toByteArray())
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16) // PCM chunk size
        buf.putShort(1) // PCM format
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * channels * (bitsPerSample / 8))
        buf.putShort((channels * (bitsPerSample / 8)).toShort())
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray())
        buf.putInt(dataSize)

        val inc = 2.0 * PI * 440.0 / sampleRate
        var phase = 0.0
        for (f in 0 until totalFrames) {
            val s = (8000.0 * sin(phase)).toInt().toShort()
            buf.putShort(s)
            buf.putShort(s)
            phase += inc
        }

        FileOutputStream(file).use { it.write(buf.array()) }
    }
}
