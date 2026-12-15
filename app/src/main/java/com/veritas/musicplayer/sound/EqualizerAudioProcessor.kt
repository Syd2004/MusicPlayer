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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * ReplayGain + preamp + 10-band peaking EQ + peak limiter, in that order (design 5.4 Flow A).
 *
 * Threading: setters are called from any thread and publish immutable snapshots / volatile
 * floats. The audio thread reads them once per buffer and slews toward them.
 */
@OptIn(UnstableApi::class)
class EqualizerAudioProcessor : BaseAudioProcessor() {

    companion object {
        val BAND_FREQUENCIES_HZ = floatArrayOf(
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
        )
        const val BAND_COUNT = 10
        private const val DEFAULT_Q = 1.4142135f
        private const val RAMP_TIME_SECONDS = 0.015f
        private const val COEFF_UPDATE_STRIDE_FRAMES = 32
        private const val LIMITER_THRESHOLD = 0.98f
        private const val FLAT_EPS_DB = 0.01f
    }

    private class EqParams(val preampDb: Float, val bandGainsDb: FloatArray)

    private val flat = EqParams(0f, FloatArray(BAND_COUNT))

    @Volatile private var eqTarget: EqParams = flat
    @Volatile private var replayGainTargetDb: Float = 0f

    /** EQ off means "ramp to flat", not "bypass", so toggling never clicks. */
    fun setEq(enabled: Boolean, preampDb: Float, bandGainsDb: FloatArray) {
        require(bandGainsDb.size == BAND_COUNT) { "Expected $BAND_COUNT bands, got ${bandGainsDb.size}" }
        eqTarget = if (enabled) {
            EqParams(
                preampDb.coerceIn(-12f, 12f),
                FloatArray(BAND_COUNT) { bandGainsDb[it].coerceIn(-12f, 12f) },
            )
        } else flat
    }

    fun setReplayGainDb(db: Float) {
        replayGainTargetDb = db.coerceIn(-30f, 30f)
    }

    // ---- Audio-thread state ----
    private var sampleRate = 44100f
    private var channelCount = 2
    private var currentGainDb = 0f          // preamp + replay gain
    private var currentGainLinear = 1f
    private val currentBandGainsDb = FloatArray(BAND_COUNT)

    private val b0 = FloatArray(BAND_COUNT)
    private val b1 = FloatArray(BAND_COUNT)
    private val b2 = FloatArray(BAND_COUNT)
    private val a1 = FloatArray(BAND_COUNT)
    private val a2 = FloatArray(BAND_COUNT)
    private val bandActive = BooleanArray(BAND_COUNT)

    private var z1 = FloatArray(0)   // index = band * channelCount + channel
    private var z2 = FloatArray(0)

    private var limiterGain = 1f
    private var limiterReleaseCoeff = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
        ) throw UnhandledAudioFormatException(inputAudioFormat)

        sampleRate = inputAudioFormat.sampleRate.toFloat()
        channelCount = inputAudioFormat.channelCount

        val stateSize = BAND_COUNT * channelCount
        z1 = FloatArray(stateSize)
        z2 = FloatArray(stateSize)

        val t = eqTarget
        currentGainDb = t.preampDb + replayGainTargetDb
        currentGainLinear = dbToLinear(currentGainDb)
        for (b in 0 until BAND_COUNT) {
            currentBandGainsDb[b] = t.bandGainsDb[b]
            updateBandCoefficients(b, currentBandGainsDb[b])
        }

        limiterGain = 1f
        limiterReleaseCoeff = exp(-1f / (0.050f * sampleRate))
        return inputAudioFormat
    }

    override fun onFlush() {            // seeks and discontinuities: no stale filter tails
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

        val target = eqTarget
        val targetGainDb = target.preampDb + replayGainTargetDb
        val out = replaceOutputBuffer(remaining)

        if (isFlat(target, targetGainDb)) {      // bit-exact passthrough
            currentGainDb = 0f
            currentGainLinear = 1f
            limiterGain = 1f
            out.put(inputBuffer)
            out.flip()
            return
        }

        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val frameCount = remaining / bytesPerSample / channelCount
        val maxDbStepPerFrame = 24f / max(1f, RAMP_TIME_SECONDS * sampleRate)
        val strideStep = maxDbStepPerFrame * COEFF_UPDATE_STRIDE_FRAMES

        for (frame in 0 until frameCount) {
            if (frame % COEFF_UPDATE_STRIDE_FRAMES == 0) stepParameters(target, targetGainDb, strideStep)

            for (ch in 0 until channelCount) {
                val raw = if (isFloat) inputBuffer.getFloat() else inputBuffer.getShort() / 32768f
                var x = raw * currentGainLinear

                for (b in 0 until BAND_COUNT) {
                    if (!bandActive[b]) continue
                    val idx = b * channelCount + ch
                    val y = b0[b] * x + z1[idx]
                    z1[idx] = b1[b] * x - a1[b] * y + z2[idx]
                    z2[idx] = b2[b] * x - a2[b] * y
                    x = y
                }

                val absX = abs(x)
                val desired = if (absX > LIMITER_THRESHOLD) LIMITER_THRESHOLD / absX else 1f
                limiterGain = if (desired < limiterGain) desired
                else limiterReleaseCoeff * limiterGain + (1f - limiterReleaseCoeff) * desired
                x *= limiterGain

                if (isFloat) out.putFloat(x)
                else out.putShort((x * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
            }
        }
        out.flip()
    }

    private fun isFlat(t: EqParams, targetGainDb: Float): Boolean {
        if (abs(targetGainDb) >= FLAT_EPS_DB || abs(currentGainDb) >= FLAT_EPS_DB) return false
        for (b in 0 until BAND_COUNT) {
            if (bandActive[b] || abs(t.bandGainsDb[b]) >= FLAT_EPS_DB) return false
        }
        return true
    }

    private fun stepParameters(t: EqParams, targetGainDb: Float, maxStepDb: Float) {
        if (currentGainDb != targetGainDb) {
            currentGainDb = moveTowards(currentGainDb, targetGainDb, maxStepDb)
            currentGainLinear = dbToLinear(currentGainDb)
        }
        for (b in 0 until BAND_COUNT) {
            val target = t.bandGainsDb[b]
            if (currentBandGainsDb[b] != target) {
                currentBandGainsDb[b] = moveTowards(currentBandGainsDb[b], target, maxStepDb)
                updateBandCoefficients(b, currentBandGainsDb[b])
            }
        }
    }

    private fun updateBandCoefficients(band: Int, gainDb: Float) {
        val freq = BAND_FREQUENCIES_HZ[band]
        if (abs(gainDb) < FLAT_EPS_DB || freq >= sampleRate * 0.49f) {
            bandActive[band] = false
            b0[band] = 1f; b1[band] = 0f; b2[band] = 0f; a1[band] = 0f; a2[band] = 0f
            for (ch in 0 until channelCount) {           // no stale state on reactivation
                z1[band * channelCount + ch] = 0f
                z2[band * channelCount + ch] = 0f
            }
            return
        }
        bandActive[band] = true
        val a = 10.0.pow(gainDb / 40.0)
        val omega = 2.0 * PI * freq / sampleRate
        val sn = sin(omega); val cs = cos(omega)
        val alpha = sn / (2.0 * DEFAULT_Q)
        val rawA0 = 1.0 + alpha / a
        b0[band] = ((1.0 + alpha * a) / rawA0).toFloat()
        b1[band] = ((-2.0 * cs) / rawA0).toFloat()
        b2[band] = ((1.0 - alpha * a) / rawA0).toFloat()
        a1[band] = ((-2.0 * cs) / rawA0).toFloat()
        a2[band] = ((1.0 - alpha / a) / rawA0).toFloat()
    }

    private fun moveTowards(current: Float, target: Float, maxStep: Float): Float {
        val diff = target - current
        return if (abs(diff) <= maxStep) target else current + if (diff > 0f) maxStep else -maxStep
    }

    private fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()
}