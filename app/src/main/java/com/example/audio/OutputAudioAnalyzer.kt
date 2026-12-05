package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

data class OutputAudioFrame(
    val isPlaying: Boolean = false,
    val rms: Float = 0f,
    val peak: Float = 0f,
    val lowBand: Float = 0f,
    val midBand: Float = 0f,
    val highBand: Float = 0f,
    val envelope: Float = 0f,
    val visemeOpen: Float = 0f,
    val isSilentPause: Boolean = true
)

/**
 * Analyzes REAL outgoing AI speech PCM buffers using RMS, peak, smoothed envelope,
 * silence detection, and a Radix-2 512-point FFT across low/mid/high speech bands.
 * Zero fake timers or simulated waveforms — strictly driven by actual playback samples.
 */
class OutputAudioAnalyzer {

    companion object {
        private const val FFT_SIZE = 512
        private const val LOG2_N = 9
        private const val SILENCE_ENTER_THRESHOLD = 0.032f
        private const val SILENCE_EXIT_THRESHOLD = 0.055f
    }

    private val real = FloatArray(FFT_SIZE)
    private val imag = FloatArray(FFT_SIZE)
    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5f * (1f - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }

    private var smoothLow = 0f
    private var smoothMid = 0f
    private var smoothHigh = 0f
    private var smoothEnv = 0f
    private var silentPause = true

    fun reset(): OutputAudioFrame {
        smoothLow = 0f
        smoothMid = 0f
        smoothHigh = 0f
        smoothEnv = 0f
        silentPause = true
        return OutputAudioFrame()
    }

    /**
     * Analyzes a little-endian PCM 16-bit mono chunk right before/during AudioTrack playback.
     */
    fun analyzePcm16(
        pcmBytes: ByteArray,
        offsetBytes: Int = 0,
        lengthBytes: Int = pcmBytes.size,
        sampleRateHz: Int = 24_000
    ): OutputAudioFrame {
        val sampleCount = (lengthBytes - offsetBytes).coerceAtLeast(0) / 2
        if (sampleCount <= 0) {
            return OutputAudioFrame(isPlaying = false, isSilentPause = true)
        }

        var sumSq = 0.0
        var peakAbs = 0f
        val windowSamples = minOf(sampleCount, FFT_SIZE)
        val stride = maxOf(1, sampleCount / FFT_SIZE)

        real.fill(0f)
        imag.fill(0f)

        var idx = 0
        var s = 0
        while (s < sampleCount && idx < FFT_SIZE) {
            val bytePos = offsetBytes + s * 2
            if (bytePos + 1 >= pcmBytes.size) break
            val lo = pcmBytes[bytePos].toInt() and 0xFF
            val hi = pcmBytes[bytePos + 1].toInt()
            val sample16 = (hi shl 8) or lo
            val norm = sample16 / 32768.0f
            val absVal = kotlin.math.abs(norm)
            if (absVal > peakAbs) peakAbs = absVal
            sumSq += norm * norm

            real[idx] = norm * hannWindow[idx]
            idx++
            s += stride
        }

        // Accumulate full chunk RMS if stride > 1
        if (stride > 1) {
            sumSq = 0.0
            for (k in 0 until sampleCount) {
                val bytePos = offsetBytes + k * 2
                if (bytePos + 1 >= pcmBytes.size) break
                val lo = pcmBytes[bytePos].toInt() and 0xFF
                val hi = pcmBytes[bytePos + 1].toInt()
                val norm = ((hi shl 8) or lo) / 32768.0f
                sumSq += norm * norm
            }
        }

        val rms = sqrt((sumSq / sampleCount.coerceAtLeast(1)).toFloat()).coerceIn(0f, 1f)
        val scaledRms = (rms * 3.8f).coerceIn(0f, 1f)

        fftRadix2(real, imag)

        val binHz = sampleRateHz.toFloat() / FFT_SIZE.toFloat()
        var lowSum = 0f
        var lowCount = 0
        var midSum = 0f
        var midCount = 0
        var highSum = 0f
        var highCount = 0

        for (bin in 1 until FFT_SIZE / 2) {
            val freq = bin * binHz
            val mag = sqrt(real[bin] * real[bin] + imag[bin] * imag[bin]) / (windowSamples * 0.25f)
            when {
                freq in 70f..360f -> {
                    lowSum += mag
                    lowCount++
                }
                freq in 360f..2500f -> {
                    midSum += mag
                    midCount++
                }
                freq in 2500f..9000f -> {
                    highSum += mag
                    highCount++
                }
            }
        }

        val rawLow = ln(1f + (lowSum / maxOf(1, lowCount)) * 12f).coerceIn(0f, 1.3f) / 1.3f
        val rawMid = ln(1f + (midSum / maxOf(1, midCount)) * 16f).coerceIn(0f, 1.3f) / 1.3f
        val rawHigh = ln(1f + (highSum / maxOf(1, highCount)) * 22f).coerceIn(0f, 1.3f) / 1.3f

        // Fast attack, smooth release for crisp speech articulation
        smoothLow = envelopeFollow(smoothLow, rawLow, attack = 0.55f, release = 0.22f)
        smoothMid = envelopeFollow(smoothMid, rawMid, attack = 0.62f, release = 0.24f)
        smoothHigh = envelopeFollow(smoothHigh, rawHigh, attack = 0.65f, release = 0.28f)
        smoothEnv = envelopeFollow(smoothEnv, scaledRms, attack = 0.65f, release = 0.20f)

        // Hysteresis silence pause detection so pauses between phrases settle naturally
        silentPause = if (silentPause) {
            smoothEnv < SILENCE_EXIT_THRESHOLD
        } else {
            smoothEnv < SILENCE_ENTER_THRESHOLD
        }

        val visemeOpen = if (silentPause) {
            0f
        } else {
            (smoothMid * 0.65f + smoothLow * 0.25f + smoothEnv * 0.25f).coerceIn(0f, 1f)
        }

        return OutputAudioFrame(
            isPlaying = true,
            rms = scaledRms,
            peak = peakAbs.coerceIn(0f, 1f),
            lowBand = smoothLow,
            midBand = smoothMid,
            highBand = smoothHigh,
            envelope = smoothEnv,
            visemeOpen = visemeOpen,
            isSilentPause = silentPause
        )
    }

    private fun envelopeFollow(current: Float, target: Float, attack: Float, release: Float): Float {
        val coeff = if (target > current) attack else release
        return current + (target - current) * coeff
    }

    private fun fftRadix2(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        for (step in 1..LOG2_N) {
            val len = 1 shl step
            val half = len shr 1
            val angle = (-2.0 * PI / len).toFloat()
            val wStepRe = cos(angle)
            val wStepIm = sin(angle)

            var start = 0
            while (start < n) {
                var wRe = 1f
                var wIm = 0f
                for (k in 0 until half) {
                    val evenIdx = start + k
                    val oddIdx = evenIdx + half
                    val oddRe = re[oddIdx] * wRe - im[oddIdx] * wIm
                    val oddIm = re[oddIdx] * wIm + im[oddIdx] * wRe
                    re[oddIdx] = re[evenIdx] - oddRe
                    im[oddIdx] = im[evenIdx] - oddIm
                    re[evenIdx] += oddRe
                    im[evenIdx] += oddIm
                    val nextWRe = wRe * wStepRe - wIm * wStepIm
                    wIm = wRe * wStepIm + wIm * wStepRe
                    wRe = nextWRe
                }
                start += len
            }
        }
    }
}
