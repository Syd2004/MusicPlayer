package com.veritas.musicplayer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.veritas.musicplayer.sound.EqualizerAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.system.measureNanoTime

class SpikeS2EqualizerTest {

    @Test
    fun spikeS2_sineSweepPerBand_matchesTargetGain() {
        val sampleRate = 48000
        val channels = 2
        val processor = EqualizerAudioProcessor()
        val format = AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)

        val results = mutableListOf<String>()
        for ((bandIdx, freq) in EqualizerAudioProcessor.BAND_FREQUENCIES_HZ.withIndex()) {
            val gains = FloatArray(EqualizerAudioProcessor.BAND_COUNT)
            gains[bandIdx] = 6.0f
            processor.setEq(enabled = true, preampDb = 0f, bandGainsDb = gains)
            processor.configure(format)
            processor.flush()

            // Feed 0.5 s of sine wave at `freq` Hz (0.2 amplitude to stay well below limiter)
            val totalFrames = sampleRate / 2
            val input = generateSineFloatBuffer(sampleRate, channels, freq, 0.2f, totalFrames)
            processor.queueInput(input)
            val output = processor.output

            // Measure RMS of last 25% (steady state)
            val skipFrames = (totalFrames * 3) / 4
            val outRms = computeRmsFloat(output, channels, skipFrames, totalFrames)
            val inRms = 0.2f / sqrt(2f)
            val measuredDb = 20.0 * log10((outRms / inRms).toDouble())

            results.add("${freq.toInt()}Hz: measured=${"%.2f".format(measuredDb)} dB (target +6.00 dB)")
            assertTrue(
                "Band $bandIdx (${freq}Hz) gain $measuredDb dB too far from +6.0 dB",
                abs(measuredDb - 6.0) < 0.75
            )
        }
        println("=== SPIKE S2 SINE SWEEP (+6 dB) ===")
        results.forEach { println(it) }
    }

    @Test
    fun spikeS2_gainJump_producesNoClicks() {
        val sampleRate = 48000
        val channels = 2
        val processor = EqualizerAudioProcessor()
        val format = AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.flush()

        // 1000 Hz sine wave at 0.2 amplitude, fed in 10 ms blocks (480 frames)
        val blockFrames = 480
        var phase = 0.0
        val phaseInc = 2.0 * PI * 1000.0 / sampleRate

        var prevLeft = 0f
        var maxDeltaDuringJump = 0f

        val bandGains = FloatArray(EqualizerAudioProcessor.BAND_COUNT)
        for (block in 0 until 20) {
            when (block) {
                5 -> {
                    bandGains[5] = 12f
                    processor.setEq(enabled = true, preampDb = 0f, bandGainsDb = bandGains)
                }
                10 -> {
                    bandGains[5] = -12f
                    processor.setEq(enabled = true, preampDb = 0f, bandGainsDb = bandGains)
                }
                15 -> {
                    bandGains[5] = 0f
                    processor.setEq(enabled = true, preampDb = 0f, bandGainsDb = bandGains)
                }
            }

            val buf = ByteBuffer.allocateDirect(blockFrames * channels * 4)
                .order(ByteOrder.nativeOrder())
            for (f in 0 until blockFrames) {
                val s = (0.2 * sin(phase)).toFloat()
                buf.putFloat(s)
                buf.putFloat(s)
                phase += phaseInc
            }
            buf.flip()

            processor.queueInput(buf)
            val out = processor.output
            for (f in 0 until blockFrames) {
                val left = out.getFloat()
                out.getFloat() // right
                if (block > 0 || f > 0) {
                    val delta = abs(left - prevLeft)
                    if (delta > maxDeltaDuringJump) maxDeltaDuringJump = delta
                }
                prevLeft = left
            }
        }

        // At 1000 Hz, max amplitude ~0.8 (0.2 * +12dB), theoretical max step per sample is ~0.105.
        // An unsmoothed step jump would cause a discontinuity > 0.3-0.6.
        println("=== SPIKE S2 CLICK CHECK: maxSampleDelta=${"%.4f".format(maxDeltaDuringJump)} ===")
        assertTrue(
            "Detected large sample discontinuity (possible click): $maxDeltaDuringJump",
            maxDeltaDuringJump < 0.16f
        )
    }

    @Test
    fun spikeS2_limiter_preventsClipping() {
        val sampleRate = 48000
        val channels = 2
        val processor = EqualizerAudioProcessor()
        val bandGains = FloatArray(EqualizerAudioProcessor.BAND_COUNT)
        bandGains[5] = 12f
        processor.setEq(enabled = true, preampDb = 12f, bandGainsDb = bandGains)
        val format = AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.flush()

        val input = generateSineFloatBuffer(sampleRate, channels, 1000f, 0.5f, sampleRate / 4)
        processor.queueInput(input)
        val out = processor.output
        var peak = 0f
        while (out.hasRemaining()) {
            val s = abs(out.getFloat())
            if (s > peak) peak = s
        }
        println("=== SPIKE S2 LIMITER PEAK: ${"%.4f".format(peak)} ===")
        assertTrue("Limiter failed to prevent clipping: peak=$peak", peak <= 1.0f)
    }

    @Test
    fun spikeS2_jvmCpuBenchmark_all10BandsActive() {
        val sampleRate = 48000
        val channels = 2
        val processor = EqualizerAudioProcessor()
        processor.setEq(
            enabled = true,
            preampDb = -2f,
            bandGainsDb = floatArrayOf(3f, 2f, 1f, -1f, 2f, 4f, -2f, 1f, 3f, -1f)
        )
        val format = AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.flush()

        // 60 seconds of 48 kHz stereo float in 1024-frame chunks
        val blockFrames = 1024
        val totalBlocks = (60 * sampleRate) / blockFrames
        val inputBlock = generateSineFloatBuffer(sampleRate, channels, 440f, 0.3f, blockFrames)

        // Warmup
        repeat(50) {
            inputBlock.rewind()
            processor.queueInput(inputBlock)
            processor.output
        }

        val elapsedNs = measureNanoTime {
            repeat(totalBlocks) {
                inputBlock.rewind()
                processor.queueInput(inputBlock)
                processor.output
            }
        }
        val elapsedMs = elapsedNs / 1_000_000.0
        val cpuPercentOfOneCore = (elapsedMs / 60_000.0) * 100.0
        println(
            "=== SPIKE S2 JVM BENCHMARK (60s @ 48kHz stereo float, 10 bands active): " +
                "${"%.2f".format(elapsedMs)} ms (${"%.3f".format(cpuPercentOfOneCore)}% of 1 core) ==="
        )
        assertTrue("EQ processing slower than real-time!", elapsedMs < 60_000.0)
    }

    @Test
    fun spikeS2_flatPassthrough_isBitExact() {
        val sampleRate = 48000
        val channels = 2
        val processor = EqualizerAudioProcessor()
        processor.setEq(enabled = false, preampDb = 0f, bandGainsDb = FloatArray(EqualizerAudioProcessor.BAND_COUNT))
        processor.setReplayGainDb(0f)
        val format = AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.flush()

        val frameCount = 1000
        val input = generateSineFloatBuffer(sampleRate, channels, 1000f, 1.0f, frameCount)
        val copy = input.duplicate().order(input.order())

        processor.queueInput(input)
        val output = processor.output

        assertEquals(copy.remaining(), output.remaining())
        while (copy.hasRemaining()) {
            assertEquals("Output float sample does not match input sample", copy.getFloat(), output.getFloat(), 0.0f)
        }
    }

    @Test
    fun spikeS2_replayGain_appliesWithEqOff() {
        val sampleRate = 48000
        val channels = 2
        val processor = EqualizerAudioProcessor()
        processor.setEq(enabled = false, preampDb = 0f, bandGainsDb = FloatArray(EqualizerAudioProcessor.BAND_COUNT))
        processor.setReplayGainDb(-6f)
        val format = AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.flush()

        val totalFrames = sampleRate / 2
        val input = generateSineFloatBuffer(sampleRate, channels, 1000f, 1.0f, totalFrames)
        processor.queueInput(input)
        val out = processor.output

        var peak = 0f
        while (out.hasRemaining()) {
            val sample = abs(out.getFloat())
            if (sample > peak) peak = sample
        }

        val expectedGain = 10.0.pow(-6.0 / 20.0).toFloat()
        println("=== SPIKE S2 RG PEAK: ${"%.4f".format(peak)} (expected ~${"%.4f".format(expectedGain)}) ===")
        assertEquals("ReplayGain -6 dB should yield output amplitude ~0.5", expectedGain, peak, 0.01f)
    }

    @Test
    fun spikeS2_flush_clearsState() {
        val sampleRate = 48000
        val channels = 2
        val processor = EqualizerAudioProcessor()
        val gains = FloatArray(EqualizerAudioProcessor.BAND_COUNT)
        gains[5] = 12f
        processor.setEq(enabled = true, preampDb = 0f, bandGainsDb = gains)
        val format = AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.flush()

        val sineInput = generateSineFloatBuffer(sampleRate, channels, 1000f, 0.5f, 4800)
        processor.queueInput(sineInput)
        val initialOut = processor.output
        assertTrue("Processor output should have frames", initialOut.hasRemaining())

        processor.flush()

        val silenceFrames = 4800
        val silenceInput = ByteBuffer.allocateDirect(silenceFrames * channels * 4)
            .order(ByteOrder.nativeOrder())
        repeat(silenceFrames * channels) {
            silenceInput.putFloat(0f)
        }
        silenceInput.flip()

        processor.queueInput(silenceInput)
        val outAfterFlush = processor.output

        assertEquals(silenceFrames * channels * 4, outAfterFlush.remaining())
        while (outAfterFlush.hasRemaining()) {
            val sample = outAfterFlush.getFloat()
            assertEquals("Output sample after flush with silence input must be zero", 0f, sample, 0f)
        }
    }

    private fun generateSineFloatBuffer(
        sampleRate: Int,
        channels: Int,
        freqHz: Float,
        amplitude: Float,
        frameCount: Int
    ): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frameCount * channels * 4).order(ByteOrder.nativeOrder())
        val inc = 2.0 * PI * freqHz / sampleRate
        var phase = 0.0
        for (f in 0 until frameCount) {
            val s = (amplitude * sin(phase)).toFloat()
            for (c in 0 until channels) {
                buf.putFloat(s)
            }
            phase += inc
        }
        buf.flip()
        return buf
    }

    private fun computeRmsFloat(
        buffer: ByteBuffer,
        channels: Int,
        startFrame: Int,
        endFrame: Int
    ): Float {
        buffer.position(startFrame * channels * 4)
        var sumSq = 0.0
        var count = 0
        for (f in startFrame until endFrame) {
            val s = buffer.getFloat().toDouble()
            for (c in 1 until channels) buffer.getFloat()
            sumSq += s * s
            count++
        }
        return sqrt(sumSq / count).toFloat()
    }
}
