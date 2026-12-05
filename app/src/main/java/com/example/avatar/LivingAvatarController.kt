package com.example.avatar

import com.example.audio.OutputAudioFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI

/**
 * Living AI organism states reflected visually in the 3D particle simulation.
 */
enum class AvatarState(val shaderCode: Int, val label: String) {
    IDLE(0, "Idle"),
    LISTENING(1, "Listening"),
    THINKING(2, "Thinking"),
    SPEAKING(3, "Speaking"),
    INTERRUPTED(4, "Interrupted"),
    ERROR(5, "Attention")
}

data class LivingAvatarSignal(
    val state: AvatarState = AvatarState.IDLE,
    val speechEnergy: Float = 0f,
    val speechLow: Float = 0f,
    val speechMid: Float = 0f,
    val speechHigh: Float = 0f,
    val speechEnvelope: Float = 0f,
    val wavePhase: Float = 0f,
    val neuralWaveEnabled: Boolean = true,
    val visemeOpen: Float = 0f,
    val isSilentPause: Boolean = true
)

/**
 * Coordinates the Living AI Avatar behavioral state and real-time acoustic modulation.
 * Feeds GPU shader uniforms for neural speech waves, listening pulse, thinking swirl,
 * interruption recoil, and future mouth/viseme articulation hooks.
 */
class LivingAvatarController {

    private val _signal = MutableStateFlow(LivingAvatarSignal())
    val signal: StateFlow<LivingAvatarSignal> = _signal.asStateFlow()

    @Volatile
    private var neuralWaveEnabled: Boolean = true

    @Volatile
    private var accumulatedWavePhase: Float = 0f

    private var lastPhaseUpdateNs: Long = System.nanoTime()

    fun setNeuralWaveEnabled(enabled: Boolean) {
        neuralWaveEnabled = enabled
        _signal.value = _signal.value.copy(neuralWaveEnabled = enabled)
    }

    fun setState(newState: AvatarState) {
        val current = _signal.value
        val clearAudio = newState != AvatarState.SPEAKING
        _signal.value = current.copy(
            state = newState,
            speechEnergy = if (clearAudio) 0f else current.speechEnergy,
            speechLow = if (clearAudio) 0f else current.speechLow,
            speechMid = if (clearAudio) 0f else current.speechMid,
            speechHigh = if (clearAudio) 0f else current.speechHigh,
            speechEnvelope = if (clearAudio) 0f else current.speechEnvelope,
            visemeOpen = if (clearAudio) 0f else current.visemeOpen,
            isSilentPause = clearAudio || current.isSilentPause,
            neuralWaveEnabled = neuralWaveEnabled
        )
    }

    fun onOutputAudioFrame(frame: OutputAudioFrame) {
        val now = System.nanoTime()
        val dt = ((now - lastPhaseUpdateNs).coerceIn(1_000_000L, 100_000_000L)) / 1_000_000_000f
        lastPhaseUpdateNs = now

        val waveSpeed = 3.2f + frame.envelope * 5.8f + frame.highBand * 2.4f
        accumulatedWavePhase = ((accumulatedWavePhase + dt * waveSpeed) % (200f * PI.toFloat()))

        val currentState = _signal.value.state
        val effectiveState = if (frame.isPlaying && currentState != AvatarState.INTERRUPTED) {
            AvatarState.SPEAKING
        } else {
            currentState
        }

        _signal.value = LivingAvatarSignal(
            state = effectiveState,
            speechEnergy = if (frame.isSilentPause) frame.rms * 0.25f else frame.rms,
            speechLow = frame.lowBand,
            speechMid = frame.midBand,
            speechHigh = frame.highBand,
            speechEnvelope = frame.envelope,
            wavePhase = accumulatedWavePhase,
            neuralWaveEnabled = neuralWaveEnabled,
            visemeOpen = frame.visemeOpen,
            isSilentPause = frame.isSilentPause
        )
    }

    fun decaySpeakingSilence() {
        val current = _signal.value
        if (current.speechEnvelope <= 0.005f) return
        _signal.value = current.copy(
            speechEnergy = current.speechEnergy * 0.78f,
            speechLow = current.speechLow * 0.78f,
            speechMid = current.speechMid * 0.78f,
            speechHigh = current.speechHigh * 0.78f,
            speechEnvelope = current.speechEnvelope * 0.78f,
            visemeOpen = current.visemeOpen * 0.72f,
            isSilentPause = true
        )
    }
}
