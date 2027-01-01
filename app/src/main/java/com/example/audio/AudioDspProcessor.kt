package com.example.audio

import com.example.model.AudioSettings
import com.example.model.FadeCurve
import com.example.model.NoiseType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Unified offline audio DSP graph shared identically by live playback (AudioTrack)
 * and offline export (ExportRenderer).
 *
 * Processing order:
 *   1. 10-band peaking biquad EQ (32..16k Hz)
 *   2. Procedural ambient texture bed (Vinyl Crackle / Soft Rain / Tape Hiss)
 *   3. Fade In / Fade Out envelope (Linear / Exponential / S-Curve)
 *   4. Adaptive loudness normalizer (~ -14 LUFS target RMS) + soft peak limiter
 */
class AudioDspProcessor(sampleRate: Int, channels: Int) {

    @Volatile
    private var sampleRateHz: Int = sampleRate.coerceIn(8_000, 48_000)

    @Volatile
    private var channelCount: Int = channels.coerceIn(1, 2)

    @Volatile
    private var bypassed: Boolean = false

    @Volatile
    private var params: DspParams = DspParams()

    // Per-channel biquad filters for 10 EQ bands
    private var biquads: Array<Array<Biquad>> = buildBiquads(channelCount)

    // Deterministic noise generator state
    private var rngState = 0x123456789ABCDEF1L
    private var rainLp = 0f
    private var rainLp2 = 0f
    private var hissPrev = 0f

    // Adaptive RMS tracker for loudness normalization
    private var rmsEnv = 0.16f

    // Reusable scratch buffer for PCM16 conversion during offline export
    private var pcmScratchFloat = FloatArray(0)

    data class DspParams(
        val eqBands: FloatArray = FloatArray(10),
        val fadeInMs: Long = 0L,
        val fadeOutMs: Long = 0L,
        val fadeCurve: FadeCurve = FadeCurve.S_CURVE,
        val ambientNoise: NoiseType = NoiseType.NONE,
        val ambientNoiseMix: Float = 0f,
        val normalizeLufs: Boolean = false,
        val totalDurationMs: Long = 60_000L,
    ) {
        override fun equals(other: Any?): Boolean = other is DspParams &&
            eqBands.contentEquals(other.eqBands) &&
            fadeInMs == other.fadeInMs &&
            fadeOutMs == other.fadeOutMs &&
            fadeCurve == other.fadeCurve &&
            ambientNoise == other.ambientNoise &&
            ambientNoiseMix == other.ambientNoiseMix &&
            normalizeLufs == other.normalizeLufs &&
            totalDurationMs == other.totalDurationMs

        override fun hashCode(): Int = eqBands.contentHashCode() * 31 + fadeInMs.hashCode()
    }

    private class Biquad {
        @Volatile var b0 = 1f
        @Volatile var b1 = 0f
        @Volatile var b2 = 0f
        @Volatile var a1 = 0f
        @Volatile var a2 = 0f
        var z1 = 0f
        var z2 = 0f

        fun resetState() {
            z1 = 0f
            z2 = 0f
        }

        fun setPeaking(sampleRate: Float, freqHz: Float, q: Float, gainDb: Float) {
            if (abs(gainDb) < 0.05f || freqHz >= sampleRate * 0.48f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb.toDouble() / 40.0)
            val omega = 2.0 * PI * freqHz.toDouble() / sampleRate.toDouble()
            val sn = sin(omega)
            val cs = cos(omega)
            val alpha = sn / (2.0 * q.toDouble())

            val nb0 = 1.0 + alpha * a
            val nb1 = -2.0 * cs
            val nb2 = 1.0 - alpha * a
            val na0 = 1.0 + alpha / a
            val na1 = -2.0 * cs
            val na2 = 1.0 - alpha / a

            b0 = (nb0 / na0).toFloat()
            b1 = (nb1 / na0).toFloat()
            b2 = (nb2 / na0).toFloat()
            a1 = (na1 / na0).toFloat()
            a2 = (na2 / na0).toFloat()
        }

        fun process(input: Float): Float {
            val out = b0 * input + z1
            z1 = b1 * input - a1 * out + z2
            z2 = b2 * input - a2 * out
            return if (out.isFinite()) out else 0f
        }
    }

    fun configure(sampleRate: Int, channels: Int) {
        val sr = sampleRate.coerceIn(8_000, 48_000)
        val ch = channels.coerceIn(1, 2)
        if (sr == sampleRateHz && ch == channelCount) return
        sampleRateHz = sr
        channelCount = ch
        biquads = buildBiquads(ch)
        recomputeEqCoefficients(params.eqBands)
    }

    fun reset() {
        for (ch in biquads) {
            for (b in ch) b.resetState()
        }
        rainLp = 0f
        rainLp2 = 0f
        hissPrev = 0f
        rmsEnv = 0.16f
    }

    fun updateFromAudioSettings(
        audio: AudioSettings,
        durationMsOverride: Long = audio.durationMs,
        bypass: Boolean = false,
    ) {
        bypassed = bypass
        val eqArr = FloatArray(10) { i ->
            audio.eqBands.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
        }
        val next = DspParams(
            eqBands = eqArr,
            fadeInMs = audio.fadeInMs.coerceAtLeast(0L),
            fadeOutMs = audio.fadeOutMs.coerceAtLeast(0L),
            fadeCurve = audio.fadeCurve,
            ambientNoise = audio.ambientNoise,
            ambientNoiseMix = audio.ambientNoiseMix.coerceIn(0f, 0.7f),
            normalizeLufs = audio.normalizeLufs,
            totalDurationMs = durationMsOverride.coerceAtLeast(1000L),
        )
        val eqChanged = !next.eqBands.contentEquals(params.eqBands)
        params = next
        if (eqChanged) {
            recomputeEqCoefficients(next.eqBands)
        }
    }

    private fun buildBiquads(ch: Int): Array<Array<Biquad>> =
        Array(ch) { Array(BAND_FREQS_HZ.size) { Biquad() } }

    private fun recomputeEqCoefficients(gainsDb: FloatArray) {
        val sr = sampleRateHz.toFloat()
        for (ch in biquads.indices) {
            val bank = biquads[ch]
            for (b in BAND_FREQS_HZ.indices) {
                bank[b].setPeaking(sr, BAND_FREQS_HZ[b], EQ_Q, gainsDb.getOrElse(b) { 0f })
            }
        }
    }

    /** Processes interleaved float samples in [-1, 1] in place starting at [startTimeMs]. */
    fun processInterleavedFloat(buffer: FloatArray, frameCount: Int, startTimeMs: Long) {
        if (bypassed || frameCount <= 0) return
        val p = params
        val ch = channelCount
        val sr = sampleRateHz.toFloat()
        val hasEq = p.eqBands.any { abs(it) >= 0.05f }
        val hasNoise = p.ambientNoise != NoiseType.NONE && p.ambientNoiseMix > 0.005f
        val hasFades = p.fadeInMs > 10L || p.fadeOutMs > 10L
        if (!hasEq && !hasNoise && !hasFades && !p.normalizeLufs) return
        val targetRms = 0.19f // ~ -14 LUFS equivalent perceptual level
        val envAlpha = (1f / (sr * 0.18f)).coerceIn(0.0001f, 0.01f)

        var idx = 0
        for (f in 0 until frameCount) {
            val curTimeMs = startTimeMs + ((f * 1000L) / sampleRateHz)
            val fadeGain = if (hasFades) {
                computeFadeGain(curTimeMs, p.totalDurationMs, p.fadeInMs, p.fadeOutMs, p.fadeCurve)
            } else 1f
            val noiseSample = if (hasNoise) nextAmbientNoise(p.ambientNoise) * p.ambientNoiseMix else 0f

            // Estimate RMS energy across frame for smooth adaptive loudness leveling
            var frameSq = 0f
            for (c in 0 until ch) {
                val sampleIdx = idx + c
                if (sampleIdx >= buffer.size) break
                var s = buffer[sampleIdx]
                if (hasEq) {
                    val bank = biquads[c]
                    for (b in bank.indices) {
                        s = bank[b].process(s)
                    }
                }
                s += noiseSample
                s *= fadeGain
                buffer[sampleIdx] = s
                frameSq += s * s
            }

            if (p.normalizeLufs) {
                val rms = sqrt((frameSq / ch.toFloat()).coerceAtLeast(1e-7f))
                val alpha = if (rms > rmsEnv) envAlpha * 2.5f else envAlpha * 0.4f
                rmsEnv += (rms - rmsEnv) * alpha
                val gain = (targetRms / rmsEnv.coerceAtLeast(0.035f)).coerceIn(0.55f, 2.2f)
                for (c in 0 until ch) {
                    val sampleIdx = idx + c
                    if (sampleIdx >= buffer.size) break
                    buffer[sampleIdx] = softLimit(buffer[sampleIdx] * gain)
                }
            } else {
                for (c in 0 until ch) {
                    val sampleIdx = idx + c
                    if (sampleIdx >= buffer.size) break
                    buffer[sampleIdx] = softLimit(buffer[sampleIdx])
                }
            }

            idx += ch
        }
    }

    /** Convenience wrapper for little-endian interleaved PCM16 byte arrays (used in ExportRenderer). */
    fun processPcm16Bytes(bytes: ByteArray, offset: Int, length: Int, startTimeMs: Long) {
        if (bypassed || length < 2 * channelCount) return
        val p = params
        val hasAny = p.eqBands.any { abs(it) >= 0.05f } ||
            p.fadeInMs > 10L ||
            p.fadeOutMs > 10L ||
            (p.ambientNoise != NoiseType.NONE && p.ambientNoiseMix > 0.005f) ||
            p.normalizeLufs
        if (!hasAny) return
        val sampleCount = length / 2
        val frameCount = sampleCount / channelCount
        if (frameCount <= 0) return
        val totalSamples = frameCount * channelCount
        if (pcmScratchFloat.size < totalSamples) {
            pcmScratchFloat = FloatArray(totalSamples)
        }
        val floatBuf = pcmScratchFloat
        var bytePos = offset
        for (i in 0 until totalSamples) {
            val lo = bytes[bytePos].toInt() and 0xFF
            val hi = bytes[bytePos + 1].toInt()
            val s16 = ((hi shl 8) or lo).toShort()
            floatBuf[i] = s16 / 32768f
            bytePos += 2
        }
        processInterleavedFloat(floatBuf, frameCount, startTimeMs)
        bytePos = offset
        for (i in 0 until totalSamples) {
            val s16 = (floatBuf[i] * 32767f).toInt().coerceIn(-32767, 32767)
            bytes[bytePos] = (s16 and 0xFF).toByte()
            bytes[bytePos + 1] = ((s16 shr 8) and 0xFF).toByte()
            bytePos += 2
        }
    }

    private fun softLimit(x: Float): Float {
        if (abs(x) <= 0.85f) return x
        return (tanh(x.toDouble() * 1.15) * 0.96).toFloat().coerceIn(-0.98f, 0.98f)
    }

    private fun nextWhiteNoise(): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x shr 7)
        x = x xor (x shl 17)
        rngState = x
        return ((x and 0xFFFF).toFloat() / 32767.5f) - 1f
    }

    private fun nextAmbientNoise(type: NoiseType): Float = when (type) {
        NoiseType.NONE -> 0f
        NoiseType.VINYL_CRACKLE -> {
            val w = nextWhiteNoise()
            val pop = if (abs(w) > 0.986f) w * 0.65f else 0f
            rainLp = rainLp * 0.96f + w * 0.04f
            (rainLp * 0.14f + pop).coerceIn(-0.9f, 0.9f)
        }
        NoiseType.RAIN_SOFT -> {
            val w = nextWhiteNoise()
            rainLp = rainLp * 0.88f + w * 0.12f
            rainLp2 = rainLp2 * 0.72f + rainLp * 0.28f
            (rainLp2 * 0.55f + w * 0.04f).coerceIn(-0.85f, 0.85f)
        }
        NoiseType.TAPE_HISS -> {
            val w = nextWhiteNoise()
            val hp = w - hissPrev * 0.65f
            hissPrev = w
            (hp * 0.14f).coerceIn(-0.5f, 0.5f)
        }
    }

    companion object {
        val BAND_FREQS_HZ = floatArrayOf(
            32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f,
        )
        const val EQ_Q = 1.41f

        fun computeFadeGain(
            timeMs: Long,
            totalDurationMs: Long,
            fadeInMs: Long,
            fadeOutMs: Long,
            curve: FadeCurve,
        ): Float {
            var gain = 1f
            if (fadeInMs > 10L && timeMs < fadeInMs) {
                val t = (timeMs.toFloat() / fadeInMs.toFloat()).coerceIn(0f, 1f)
                gain = minOf(gain, shapeCurve(t, curve))
            }
            val remaining = totalDurationMs - timeMs
            if (fadeOutMs > 10L && remaining < fadeOutMs) {
                val t = (remaining.toFloat() / fadeOutMs.toFloat()).coerceIn(0f, 1f)
                gain = minOf(gain, shapeCurve(t, curve))
            }
            return gain.coerceIn(0f, 1f)
        }

        private fun shapeCurve(t: Float, curve: FadeCurve): Float {
            val x = t.coerceIn(0f, 1f)
            return when (curve) {
                FadeCurve.LINEAR -> x
                FadeCurve.EXPONENTIAL -> x * x
                FadeCurve.S_CURVE -> x * x * (3f - 2f * x)
            }
        }

        /** Returns true when any sample-domain DSP effect (EQ, fades, noise, loudness) is active. */
        fun hasSampleDsp(audio: AudioSettings): Boolean {
            if (audio.eqBands.any { abs(it) >= 0.05f }) return true
            if (audio.fadeInMs > 10L || audio.fadeOutMs > 10L) return true
            if (audio.ambientNoise != NoiseType.NONE && audio.ambientNoiseMix > 0.005f) return true
            if (audio.normalizeLufs) return true
            return false
        }

        /** Returns true when any DSP effect differs from neutral/bypass. */
        fun hasActiveDsp(audio: AudioSettings): Boolean {
            if (hasSampleDsp(audio)) return true
            if (abs(audio.speed - 1.0f) > 0.02f || audio.pitchSemitones != 0) return true
            return false
        }
    }
}
