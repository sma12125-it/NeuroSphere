package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VoiceStatus {
    data object Idle : VoiceStatus
    data object Listening : VoiceStatus
    data class Recognized(val transcript: String, val action: VoiceAction) : VoiceStatus
    data class Error(val message: String) : VoiceStatus
}

/**
 * Wraps Android SpeechRecognizer completely decoupled from OpenGL rendering.
 */
class VoiceCommandController(
    private val context: Context,
    private val onActionRecognized: (VoiceAction) -> Unit
) {
    private val _status = MutableStateFlow<VoiceStatus>(VoiceStatus.Idle)
    val status: StateFlow<VoiceStatus> = _status.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening() {
        if (!isAvailable()) {
            _status.value = VoiceStatus.Error("Speech recognition service unavailable on this device.")
            return
        }

        stopListening()

        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _status.value = VoiceStatus.Listening
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio capture error"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service requires network or offline pack"
                        SpeechRecognizer.ERROR_NO_MATCH -> "No matching command heard"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                        else -> "Voice recognition unavailable ($error)"
                    }
                    _status.value = VoiceStatus.Error(msg)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull().orEmpty()
                    val action = VoiceCommandParser.parse(best)
                    _status.value = VoiceStatus.Recognized(best, action)
                    onActionRecognized(action)
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            _status.value = VoiceStatus.Listening
            recognizer.startListening(intent)
        } catch (e: Exception) {
            _status.value = VoiceStatus.Error(e.localizedMessage ?: "Failed to start voice recognition")
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
            // Ignore cleanup exceptions
        }
        speechRecognizer = null
        if (_status.value is VoiceStatus.Listening) {
            _status.value = VoiceStatus.Idle
        }
    }

    fun clearFeedback() {
        if (_status.value !is VoiceStatus.Listening) {
            _status.value = VoiceStatus.Idle
        }
    }

    fun release() {
        stopListening()
    }
}
