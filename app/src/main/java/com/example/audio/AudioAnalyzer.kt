package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.particle.AudioSpectrumState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time on-device microphone spectrum analyzer using native AudioRecord + Radix-2 Cooley-Tukey FFT.
 * Extracts amplitude, volume intensity, low (20-250Hz), mid (250-2kHz), and high (2k-8kHz) band energy.
 * Never records to disk or uploads audio anywhere. Releases hardware immediately when stopped.
 */
class AudioAnalyzer {
    companion object {
        const val FFT_SIZE = 1024
        private val SAMPLE_RATES = intArrayOf(44100, 16000)
    }

    private val _spectrumState = MutableStateFlow(AudioSpectrumState())
    val spectrumState: StateFlow<AudioSpectrumState> = _spectrumState.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null

    // Pre-allocated FFT buffers
    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5f * (1f - cos(2f * PI.toFloat() * i / (FFT_SIZE - 1)))).toFloat()
    }
    private val realBuf = FloatArray(FFT_SIZE)
    private val imagBuf = FloatArray(FFT_SIZE)

    private var smoothAmp = 0f
    private var smoothLow = 0f
    private var smoothMid = 0f
    private var smoothHigh = 0f

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        if (captureJob?.isActive == true) return
        _errorMessage.value = null

        captureJob = scope.launch(Dispatchers.Default) {
            var activeRate = 44100
            var record: AudioRecord? = null

            for (rate in SAMPLE_RATES) {
                val minBuf = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) continue
                val bufSize = maxOf(minBuf, FFT_SIZE * 2)
                try {
                    val candidate = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                    if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                        record = candidate
                        activeRate = rate
                        break
                    } else {
                        candidate.release()
                    }
                } catch (_: SecurityException) {
                    _errorMessage.value = "Microphone permission is required."
                    return@launch
                } catch (_: IllegalArgumentException) {
                    // Try next sample rate
                }
            }

            if (record == null) {
                _errorMessage.value = "Audio input hardware is unavailable."
                _spectrumState.value = AudioSpectrumState(isActive = false)
                return@launch
            }

            audioRecord = record
            val pcmBuffer = ShortArray(FFT_SIZE)

            try {
                record.startRecording()
                while (isActive) {
                    val read = record.read(pcmBuffer, 0, FFT_SIZE)
                    if (read > 0) {
                        val raw = analyzePcmWindow(pcmBuffer, read, activeRate)
                        smoothAmp = envelope(smoothAmp, raw.amplitude, 0.35f, 0.14f)
                        smoothLow = envelope(smoothLow, raw.lowEnergy, 0.42f, 0.16f)
                        smoothMid = envelope(smoothMid, raw.midEnergy, 0.40f, 0.16f)
                        smoothHigh = envelope(smoothHigh, raw.highEnergy, 0.48f, 0.22f)

                        _spectrumState.value = AudioSpectrumState(
                            isActive = true,
                            amplitude = smoothAmp,
                            volumeIntensity = (ln(1f + smoothAmp * 12f) / ln(13f)).coerceIn(0f, 1f),
                            lowEnergy = smoothLow,
                            midEnergy = smoothMid,
                            highEnergy = smoothHigh
                        )
                    }
                }
            } catch (_: Exception) {
                _errorMessage.value = "Audio capture interrupted."
            } finally {
                releaseAudioRecord()
                resetSmoothing()
                _spectrumState.value = AudioSpectrumState(isActive = false)
            }
        }
    }

    fun stop() {
        captureJob?.cancel()
        captureJob = null
        releaseAudioRecord()
        resetSmoothing()
        _spectrumState.value = AudioSpectrumState(isActive = false)
    }

    /**
     * Pure-Kotlin FFT spectrum extractor (testable directly on JVM with synthetic PCM buffers).
     */
    fun analyzePcmWindow(samples: ShortArray, count: Int, sampleRate: Int): AudioSpectrumState {
        val len = count.coerceAtMost(FFT_SIZE)
        var sumSq = 0.0
        for (i in 0 until FFT_SIZE) {
            val s = if (i < len) samples[i] / 32768f else 0f
            sumSq += s * s
            realBuf[i] = s * hannWindow[i]
            imagBuf[i] = 0f
        }

        val rms = sqrt((sumSq / len.coerceAtLeast(1)).toFloat()).coerceIn(0f, 1f)
        fftInPlace(realBuf, imagBuf)

        val binHz = sampleRate.toFloat() / FFT_SIZE
        var lowSum = 0f
        var lowBins = 0
        var midSum = 0f
        var midBins = 0
        var highSum = 0f
        var highBins = 0

        val half = FFT_SIZE / 2
        for (bin in 1 until half) {
            val freq = bin * binHz
            val mag = sqrt(realBuf[bin] * realBuf[bin] + imagBuf[bin] * imagBuf[bin]) / (FFT_SIZE * 0.25f)
            when {
                freq in 20f..250f -> {
                    lowSum += mag
                    lowBins++
                }
                freq in 250f..2000f -> {
                    midSum += mag
                    midBins++
                }
                freq in 2000f..8000f -> {
                    highSum += mag
                    highBins++
                }
            }
        }

        val low = ((lowSum / lowBins.coerceAtLeast(1)) * 2.6f).coerceIn(0f, 1f)
        val mid = ((midSum / midBins.coerceAtLeast(1)) * 3.4f).coerceIn(0f, 1f)
        val high = ((highSum / highBins.coerceAtLeast(1)) * 4.5f).coerceIn(0f, 1f)
        val vol = (ln(1f + rms * 14f) / ln(15f)).coerceIn(0f, 1f)

        return AudioSpectrumState(
            isActive = true,
            amplitude = (rms * 3.2f).coerceIn(0f, 1f),
            volumeIntensity = vol,
            lowEnergy = low,
            midEnergy = mid,
            highEnergy = high
        )
    }

    private fun fftInPlace(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angle = (-2.0 * PI / len).toFloat()
            val wLenR = cos(angle)
            val wLenI = sin(angle)

            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                for (k in 0 until halfLen) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vIdx = i + k + halfLen
                    val vR = real[vIdx] * wR - imag[vIdx] * wI
                    val vI = real[vIdx] * wI + imag[vIdx] * wR

                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[vIdx] = uR - vR
                    imag[vIdx] = uI - vI

                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun envelope(current: Float, target: Float, attack: Float, release: Float): Float {
        val factor = if (target > current) attack else release
        return current + (target - current) * factor
    }

    private fun resetSmoothing() {
        smoothAmp = 0f
        smoothLow = 0f
        smoothMid = 0f
        smoothHigh = 0f
    }

    private fun releaseAudioRecord() {
        val rec = audioRecord ?: return
        audioRecord = null
        try {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: IllegalStateException) {
            // Ignore already stopped
        }
        try {
            rec.release()
        } catch (_: Exception) {
            // Ignore
        }
    }
}
