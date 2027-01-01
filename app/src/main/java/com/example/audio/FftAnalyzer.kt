package com.example.audio

import com.example.model.FrequencyBand
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

data class FftSnapshot(
    val bins: FloatArray = FloatArray(64),
    val waveform: FloatArray = FloatArray(64),
    val sub: Float = 0f,
    val bass: Float = 0f,
    val mid: Float = 0f,
    val high: Float = 0f,
    val beatPulse: Float = 0f,
    val peakDb: Float = -60f,
    val isClipping: Boolean = false,
) {
    fun energyFor(band: FrequencyBand): Float = when (band) {
        FrequencyBand.SUB -> sub
        FrequencyBand.BASS -> bass
        FrequencyBand.MID -> mid
        FrequencyBand.HIGH -> high
    }

    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

/**
 * Pure Kotlin Cooley-Tukey Radix-2 FFT + multi-band analyzer (Sub, Bass, Mid, High)
 * with Hann windowing, attack/release envelope smoothing, and beat onset detection.
 */
class FftAnalyzer(
    private val fftSize: Int = 512,
    private val sampleRateHz: Int = 22050,
    private val binCount: Int = 64,
) {
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val hann = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val smoothedBins = FloatArray(binCount)
    private val smoothWave = FloatArray(binCount)

    private var smoothSub = 0f
    private var smoothBass = 0f
    private var smoothMid = 0f
    private var smoothHigh = 0f
    private var prevEnergy = 0f
    private var beatEnvelope = 0f

    fun processSamples(pcmSamples: FloatArray, attack: Float = 0.55f, release: Float = 0.24f): FftSnapshot {
        val len = minOf(pcmSamples.size, fftSize)
        var maxAmp = 0f
        for (i in 0 until fftSize) {
            val s = if (i < len) pcmSamples[i] else 0f
            val abs = kotlin.math.abs(s)
            if (abs > maxAmp) maxAmp = abs
            real[i] = s * hann[i]
            imag[i] = 0f
        }

        // Waveform downsample
        val waveStep = max(1, len / binCount)
        for (i in 0 until binCount) {
            val idx = minOf(len - 1, i * waveStep).coerceAtLeast(0)
            val target = if (len > 0) pcmSamples[idx] else 0f
            smoothWave[i] = smoothWave[i] * 0.40f + target * 0.60f
        }

        computeFft(real, imag)

        val half = fftSize / 2
        val freqPerBin = sampleRateHz.toFloat() / fftSize.toFloat()
        var subSum = 0f; var subN = 0
        var bassSum = 0f; var bassN = 0
        var midSum = 0f; var midN = 0
        var highSum = 0f; var highN = 0

        val mags = FloatArray(half)
        for (i in 1 until half) {
            val m = (hypot(real[i], imag[i]) / (fftSize / 4f)).coerceIn(0f, 1.8f)
            mags[i] = m
            val hz = i * freqPerBin
            when {
                hz < 70f -> { subSum += m; subN++ }
                hz < 280f -> { bassSum += m; bassN++ }
                hz < 3800f -> { midSum += m; midN++ }
                hz <= 18000f -> { highSum += m; highN++ }
            }
        }

        val rawSub = if (subN > 0) (subSum / subN * 1.25f).coerceIn(0f, 1f) else 0f
        val rawBass = if (bassN > 0) (bassSum / bassN * 1.55f).coerceIn(0f, 1f) else 0f
        val rawMid = if (midN > 0) (midSum / midN * 3.1f).coerceIn(0f, 1f) else 0f
        val rawHigh = if (highN > 0) (highSum / highN * 5.2f).coerceIn(0f, 1f) else 0f

        smoothSub = smoothEnv(smoothSub, rawSub, attack, release)
        smoothBass = smoothEnv(smoothBass, rawBass, attack, release)
        smoothMid = smoothEnv(smoothMid, rawMid, attack, release)
        smoothHigh = smoothEnv(smoothHigh, rawHigh, attack, release)

        val energy = smoothSub * 0.45f + smoothBass * 0.45f + smoothMid * 0.10f
        if (energy - prevEnergy > 0.10f && energy > 0.28f) {
            beatEnvelope = 1f
        } else {
            beatEnvelope = (beatEnvelope * 0.85f).coerceAtLeast(0f)
        }
        prevEnergy = energy

        // Log-mapped frequency display bins with perceptual tilt boost for lively Mid & High
        val minLog = ln(1f)
        val maxLog = ln(half.toFloat())
        for (i in 0 until binCount) {
            val t0 = i.toFloat() / binCount
            val t1 = (i + 1).toFloat() / binCount
            val startIdx = kotlin.math.exp(minLog + (maxLog - minLog) * t0).toInt().coerceIn(1, half - 1)
            val endIdx = kotlin.math.exp(minLog + (maxLog - minLog) * t1).toInt().coerceIn(startIdx, half - 1)
            var peak = 0f
            for (k in startIdx..endIdx) {
                if (mags[k] > peak) peak = mags[k]
            }
            val perceptualBoost = 0.8f + t0 * 3.4f
            val target = (peak * perceptualBoost).coerceIn(0f, 1f)
            smoothedBins[i] = smoothEnv(smoothedBins[i], target, attack, release)
        }

        val db = if (maxAmp > 0.0001f) (20f * kotlin.math.log10(maxAmp)).coerceIn(-60f, 3f) else -60f
        return FftSnapshot(
            bins = smoothedBins.copyOf(),
            waveform = smoothWave.copyOf(),
            sub = smoothSub,
            bass = smoothBass,
            mid = smoothMid,
            high = smoothHigh,
            beatPulse = beatEnvelope,
            peakDb = db,
            isClipping = db > -0.3f,
        )
    }

    private fun smoothEnv(current: Float, target: Float, attack: Float, release: Float): Float {
        val alpha = if (target > current) attack.coerceIn(0.08f, 0.95f) else release.coerceIn(0.04f, 0.85f)
        return current + (target - current) * alpha
    }

    private fun computeFft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = (-2.0 * PI / len)
            val wlenRe = cos(ang).toFloat()
            val wlenIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + len / 2] * wRe - im[i + k + len / 2] * wIm
                    val vIm = re[i + k + len / 2] * wIm + im[i + k + len / 2] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + len / 2] = uRe - vRe
                    im[i + k + len / 2] = uIm - vIm
                    val nextWRe = wRe * wlenRe - wIm * wlenIm
                    wIm = wRe * wlenIm + wIm * wlenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
