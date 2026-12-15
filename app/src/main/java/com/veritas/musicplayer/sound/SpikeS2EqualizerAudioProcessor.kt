package com.veritas.musicplayer.sound

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * 10-band float biquad graphic equalizer + preamp + peak limiter for Media3.
 *
 * Band center frequencies (Hz): 31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000.
 * Gain range: +/-12 dB per band and +/-12 dB preamp.
 */
@OptIn(UnstableApi::class)
class SpikeS2EqualizerAudioProcessor : BaseAudioProcessor() {

    companion object {
        val BAND_FREQUENCIES_HZ = floatArrayOf(
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
        )
        const val BAND_COUNT = 10
        private const val DEFAULT_Q = 1.4142135f
        private const val RAMP_TIME_SECONDS = 0.015f
        private const val COEFF_UPDATE_STRIDE_FRAMES = 32
        private const val LIMITER_THRESHOLD = 0.98f
    }

    @Volatile
    var enabled: Boolean = true

    @Volatile
    private var targetPreampDb: Float = 0f

    private val targetBandGainsDb = FloatArray(BAND_COUNT)

    // Audio-thread DSP state
    private var sampleRate: Float = 44100f
    private var channelCount: Int = 2
    private var currentPreampDb: Float = 0f
    private var currentPreampLinear: Float = 1f
    private val currentBandGainsDb = FloatArray(BAND_COUNT)

    // Flattened biquad coefficients per band: [b0, b1, b2, a1, a2]
    private val b0 = FloatArray(BAND_COUNT)
    private val b1 = FloatArray(BAND_COUNT)
    private val b2 = FloatArray(BAND_COUNT)
    private val a1 = FloatArray(BAND_COUNT)
    private val a2 = FloatArray(BAND_COUNT)
    private val bandActive = BooleanArray(BAND_COUNT)

    // Flattened biquad filter state: index = band * channelCount + channel
    private var z1 = FloatArray(0)
    private var z2 = FloatArray(0)

    // Limiter envelope
    private var limiterGain: Float = 1f
    private var limiterAttackCoeff: Float = 0f
    private var limiterReleaseCoeff: Float = 0f

    fun setPreampDb(db: Float) {
        targetPreampDb = db.coerceIn(-12f, 12f)
    }

    fun setBandGainDb(bandIndex: Int, db: Float) {
        require(bandIndex in 0 until BAND_COUNT) { "Invalid bandIndex: $bandIndex" }
        targetBandGainsDb[bandIndex] = db.coerceIn(-12f, 12f)
    }

    fun setAllBandGainsDb(gainsDb: FloatArray) {
        require(gainsDb.size == BAND_COUNT) { "Expected $BAND_COUNT bands, got ${gainsDb.size}" }
        for (i in 0 until BAND_COUNT) {
            targetBandGainsDb[i] = gainsDb[i].coerceIn(-12f, 12f)
        }
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
        ) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate.toFloat()
        channelCount = inputAudioFormat.channelCount

        val stateSize = BAND_COUNT * channelCount
        if (z1.size != stateSize) {
            z1 = FloatArray(stateSize)
            z2 = FloatArray(stateSize)
        } else {
            z1.fill(0f)
            z2.fill(0f)
        }

        // Initialize current gains to target on configure (no initial ramp needed)
        currentPreampDb = targetPreampDb
        currentPreampLinear = dbToLinear(currentPreampDb)
        for (b in 0 until BAND_COUNT) {
            currentBandGainsDb[b] = targetBandGainsDb[b]
            updateBandCoefficients(b, currentBandGainsDb[b])
        }

        limiterGain = 1f
        // ~0.5 ms attack, ~50 ms release
        limiterAttackCoeff = kotlin.math.exp(-1f / (0.0005f * sampleRate))
        limiterReleaseCoeff = kotlin.math.exp(-1f / (0.050f * sampleRate))

        return inputAudioFormat
    }

    override fun onFlush() {
        z1.fill(0f)
        z2.fill(0f)
        limiterGain = 1f
    }

    override fun onReset() {
        z1 = FloatArray(0)
        z2 = FloatArray(0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val totalSamples = remaining / bytesPerSample
        val frameCount = totalSamples / channelCount

        val outputBuffer = replaceOutputBuffer(remaining)
        if (!enabled) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val maxDbStepPerFrame = 24f / max(1f, RAMP_TIME_SECONDS * sampleRate)
        val strideStep = maxDbStepPerFrame * COEFF_UPDATE_STRIDE_FRAMES

        for (frame in 0 until frameCount) {
            if (frame % COEFF_UPDATE_STRIDE_FRAMES == 0) {
                stepParameters(strideStep)
            }

            // Read frame samples, run 10 biquads in float, apply preamp + limiter
            for (ch in 0 until channelCount) {
                val raw = if (isFloat) {
                    inputBuffer.getFloat()
                } else {
                    inputBuffer.getShort() / 32768f
                }

                var x = raw * currentPreampLinear

                for (b in 0 until BAND_COUNT) {
                    if (!bandActive[b]) continue
                    val idx = b * channelCount + ch
                    val y = b0[b] * x + z1[idx]
                    z1[idx] = b1[b] * x - a1[b] * y + z2[idx]
                    z2[idx] = b2[b] * x - a2[b] * y
                    x = y
                }

                // Brickwall peak limiter (instant attack, ~50 ms smooth release)
                val absX = abs(x)
                val desiredGain = if (absX > LIMITER_THRESHOLD) LIMITER_THRESHOLD / absX else 1f
                limiterGain = if (desiredGain < limiterGain) {
                    desiredGain
                } else {
                    limiterReleaseCoeff * limiterGain + (1f - limiterReleaseCoeff) * desiredGain
                }
                x *= limiterGain

                if (isFloat) {
                    outputBuffer.putFloat(x)
                } else {
                    val clamped = (x * 32767f).coerceIn(-32768f, 32767f)
                    outputBuffer.putShort(clamped.toInt().toShort())
                }
            }
        }

        outputBuffer.flip()
    }

    private fun stepParameters(maxStepDb: Float) {
        val targetPre = targetPreampDb
        if (currentPreampDb != targetPre) {
            currentPreampDb = moveTowards(currentPreampDb, targetPre, maxStepDb)
            currentPreampLinear = dbToLinear(currentPreampDb)
        }
        for (b in 0 until BAND_COUNT) {
            val target = targetBandGainsDb[b]
            if (currentBandGainsDb[b] != target) {
                currentBandGainsDb[b] = moveTowards(currentBandGainsDb[b], target, maxStepDb)
                updateBandCoefficients(b, currentBandGainsDb[b])
            }
        }
    }

    private fun updateBandCoefficients(band: Int, gainDb: Float) {
        val freq = BAND_FREQUENCIES_HZ[band]
        if (abs(gainDb) < 0.01f || freq >= sampleRate * 0.49f) {
            bandActive[band] = false
            b0[band] = 1f
            b1[band] = 0f
            b2[band] = 0f
            a1[band] = 0f
            a2[band] = 0f
            return
        }

        bandActive[band] = true
        val a = 10.0.pow(gainDb / 40.0)
        val omega = 2.0 * PI * freq / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * DEFAULT_Q)

        val rawB0 = 1.0 + alpha * a
        val rawB1 = -2.0 * cs
        val rawB2 = 1.0 - alpha * a
        val rawA0 = 1.0 + alpha / a
        val rawA1 = -2.0 * cs
        val rawA2 = 1.0 - alpha / a

        b0[band] = (rawB0 / rawA0).toFloat()
        b1[band] = (rawB1 / rawA0).toFloat()
        b2[band] = (rawB2 / rawA0).toFloat()
        a1[band] = (rawA1 / rawA0).toFloat()
        a2[band] = (rawA2 / rawA0).toFloat()
    }

    private fun moveTowards(current: Float, target: Float, maxStep: Float): Float {
        val diff = target - current
        return if (abs(diff) <= maxStep) target else current + if (diff > 0f) maxStep else -maxStep
    }

    private fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()
}
