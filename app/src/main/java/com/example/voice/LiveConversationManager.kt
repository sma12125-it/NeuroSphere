package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.ai.model.AiCapability
import com.example.ai.model.AiProviderType
import com.example.ai.model.AiTask
import com.example.ai.model.AuthMethod
import com.example.ai.provider.AiChatTurn
import com.example.ai.registry.AiProviderRegistry
import com.example.audio.OutputAudioAnalyzer
import com.example.avatar.AvatarState
import com.example.avatar.LivingAvatarController
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private const val TAG = "LiveConversationMgr"

enum class ConversationLanguage(val localeTag: String, val displayName: String) {
    ENGLISH("en-US", "English"),
    PERSIAN("fa-IR", "فارسی (Persian)")
}

enum class VoiceSessionMode(val label: String) {
    IDLE("Ready"),
    GEMINI_LIVE("Gemini Live Audio"),
    MODULAR_PIPELINE("STT → AI → Voice")
}

data class ConversationMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val providerLabel: String = ""
)

data class ConversationUiState(
    val messages: List<ConversationMessage> = emptyList(),
    val isVoiceSessionActive: Boolean = false,
    val isMicMuted: Boolean = false,
    val isProcessingText: Boolean = false,
    val sessionMode: VoiceSessionMode = VoiceSessionMode.IDLE,
    val language: ConversationLanguage = ConversationLanguage.ENGLISH,
    val liveInputTranscript: String = "",
    val liveOutputTranscript: String = "",
    val ttsAutoSpeakReplies: Boolean = true,
    val errorMessage: String? = null
)

/**
 * Unified Conversational AI & Real-Time Voice engine supporting:
 *  - Text chat streaming across ANY configured provider (Gemini, OpenAI, Ollama, Custom)
 *  - Real-time bidirectional voice via Gemini Live API when resolved to Google Gemini (App Check)
 *  - Modular STT -> Active LLM -> TTS (PCM AudioTrack + real OutputAudioAnalyzer FFT) for all providers
 *  - English & Persian language routing, Start/Stop/Mute/Interrupt/Clear controls
 */
@OptIn(PublicPreviewAPI::class)
class LiveConversationManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val aiRegistry: AiProviderRegistry,
    private val avatarController: LivingAvatarController
) {
    private val _state = MutableStateFlow(ConversationUiState())
    val state: StateFlow<ConversationUiState> = _state.asStateFlow()

    private val outputAudioAnalyzer = OutputAudioAnalyzer()
    private val stopAudioFlag = AtomicBoolean(false)

    private var activeGenerationJob: Job? = null
    private var voiceSessionJob: Job? = null
    private var playbackJob: Job? = null
    private var liveSession: LiveSession? = null
    private var activeAudioRecord: AudioRecord? = null
    private var activeAudioTrack: AudioTrack? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private var ttsEngine: TextToSpeech? = null
    private var ttsReady = false

    private val audioPlaybackQueue = Channel<ByteArray>(capacity = Channel.UNLIMITED)

    init {
        scope.launch {
            kotlinx.coroutines.delay(600)
            initAndroidTts()
        }
    }

    private fun initAndroidTts() {
        ttsEngine = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                applyTtsLocale(_state.value.language)
            }
        }
    }

    private fun applyTtsLocale(language: ConversationLanguage) {
        val locale = if (language == ConversationLanguage.PERSIAN) Locale("fa", "IR") else Locale.US
        ttsEngine?.language = locale
    }

    fun setLanguage(language: ConversationLanguage) {
        _state.update { it.copy(language = language) }
        applyTtsLocale(language)
    }

    fun setTtsAutoSpeak(enabled: Boolean) {
        _state.update { it.copy(ttsAutoSpeakReplies = enabled) }
    }

    fun toggleMuteMic() {
        _state.update { it.copy(isMicMuted = !it.isMicMuted) }
    }

    fun clearConversation() {
        interruptCurrentOutput()
        _state.update {
            it.copy(
                messages = emptyList(),
                liveInputTranscript = "",
                liveOutputTranscript = "",
                errorMessage = null
            )
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    /**
     * Interrupts any currently speaking AI audio / streaming reply immediately ("barge-in").
     */
    fun interruptCurrentOutput() {
        stopAudioFlag.set(true)
        activeGenerationJob?.cancel()
        playbackJob?.cancel()
        while (audioPlaybackQueue.tryReceive().isSuccess) { /* drain queued chunks */ }

        runCatching {
            activeAudioTrack?.pause()
            activeAudioTrack?.flush()
            activeAudioTrack?.stop()
            activeAudioTrack?.release()
        }
        activeAudioTrack = null
        ttsEngine?.stop()

        avatarController.setState(AvatarState.INTERRUPTED)
        scope.launch {
            delay(450)
            if (_state.value.isVoiceSessionActive && !_state.value.isMicMuted) {
                avatarController.setState(AvatarState.LISTENING)
            } else if (_state.value.avatarShouldReturnIdle()) {
                avatarController.setState(AvatarState.IDLE)
            }
        }
    }

    private fun ConversationUiState.avatarShouldReturnIdle(): Boolean =
        !isVoiceSessionActive && !isProcessingText

    /**
     * Sends a text turn to the currently assigned CONVERSATION model (Gemini / OpenAI / Ollama / Custom),
     * streams the reply into conversation history, and optionally speaks it through the Living Avatar.
     */
    fun sendTextMessage(userText: String, speakReply: Boolean = _state.value.ttsAutoSpeakReplies) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return

        interruptCurrentOutput()
        stopAudioFlag.set(false)

        val userMsg = ConversationMessage(isUser = true, text = trimmed)
        val placeholderId = UUID.randomUUID().toString()
        val historySnapshot = _state.value.messages.map { AiChatTurn(it.isUser, it.text) }

        _state.update {
            it.copy(
                messages = it.messages + userMsg + ConversationMessage(
                    id = placeholderId,
                    isUser = false,
                    text = "",
                    isStreaming = true
                ),
                isProcessingText = true,
                errorMessage = null
            )
        }
        avatarController.setState(AvatarState.THINKING)

        activeGenerationJob = scope.launch {
            try {
                val target = aiRegistry.resolveExecutionTarget(AiTask.CONVERSATION).getOrThrow()
                val langInstruction = if (_state.value.language == ConversationLanguage.PERSIAN) {
                    "Respond naturally in Persian (Farsi) unless the user asks in English."
                } else {
                    "Respond clearly and concisely as NeuroSphere, a living 3D particle intelligence."
                }

                val acc = StringBuilder()
                target.adapter.streamConversation(
                    config = target.config,
                    apiKey = target.apiKey,
                    history = historySnapshot,
                    userPrompt = trimmed,
                    systemPrompt = "$langInstruction Keep spoken replies engaging, warm, and well-paced."
                ).collect { delta ->
                    acc.append(delta)
                    val currentText = acc.toString()
                    _state.update { st ->
                        st.copy(
                            messages = st.messages.map { m ->
                                if (m.id == placeholderId) {
                                    m.copy(
                                        text = currentText,
                                        providerLabel = "${target.config.name} • ${target.config.selectedModelId}"
                                    )
                                } else m
                            }
                        )
                    }
                }

                val finalText = acc.toString().trim()
                if (finalText.isBlank()) {
                    throw IllegalStateException("AI provider returned an empty reply.")
                }

                _state.update { st ->
                    st.copy(
                        messages = st.messages.map { m ->
                            if (m.id == placeholderId) m.copy(text = finalText, isStreaming = false) else m
                        },
                        isProcessingText = false
                    )
                }

                if (speakReply) {
                    speakTextThroughOutputAnalyzer(finalText)
                } else {
                    avatarController.setState(AvatarState.IDLE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Text conversation failed", e)
                _state.update { st ->
                    st.copy(
                        messages = st.messages.filterNot { it.id == placeholderId && it.text.isBlank() }
                            .map { m -> if (m.id == placeholderId) m.copy(isStreaming = false) else m },
                        isProcessingText = false,
                        errorMessage = e.localizedMessage ?: "Conversation request failed."
                    )
                }
                avatarController.setState(AvatarState.ERROR)
            }
        }
    }

    /**
     * Starts a real-time voice conversation session:
     *  - Uses Gemini Live API if the resolved REALTIME_VOICE provider is Google Gemini + App Check
     *  - Otherwise runs continuous Modular Voice Pipeline (STT -> Active LLM -> PCM TTS + OutputAudioAnalyzer)
     */
    fun startVoiceSession() {
        if (_state.value.isVoiceSessionActive) return
        stopAudioFlag.set(false)
        _state.update {
            it.copy(
                isVoiceSessionActive = true,
                isMicMuted = false,
                liveInputTranscript = "",
                liveOutputTranscript = "",
                errorMessage = null
            )
        }

        voiceSessionJob = scope.launch {
            val realtimeRes = aiRegistry.resolveExecutionTarget(AiTask.REALTIME_VOICE)
            val useGeminiLive = realtimeRes.getOrNull()?.let { target ->
                target.config.type == AiProviderType.GOOGLE_GEMINI &&
                    target.config.authMethod == AuthMethod.FIREBASE_APP_CHECK
            } == true

            if (useGeminiLive) {
                runGeminiLiveSession(realtimeRes.getOrThrow().config.selectedModelId)
            } else {
                runModularVoicePipeline()
            }
        }
    }

    fun stopVoiceSession() {
        stopAudioFlag.set(true)
        voiceSessionJob?.cancel()
        voiceSessionJob = null
        playbackJob?.cancel()
        playbackJob = null

        scope.launch {
            runCatching { liveSession?.close() }
            liveSession = null
        }

        runCatching {
            activeAudioRecord?.stop()
            activeAudioRecord?.release()
        }
        activeAudioRecord = null

        runCatching {
            activeAudioTrack?.pause()
            activeAudioTrack?.flush()
            activeAudioTrack?.stop()
            activeAudioTrack?.release()
        }
        activeAudioTrack = null

        speechRecognizer?.let { sr ->
            scope.launch(Dispatchers.Main) {
                runCatching { sr.destroy() }
            }
        }
        speechRecognizer = null

        _state.update {
            it.copy(
                isVoiceSessionActive = false,
                sessionMode = VoiceSessionMode.IDLE,
                liveInputTranscript = "",
                liveOutputTranscript = ""
            )
        }
        avatarController.setState(AvatarState.IDLE)
    }

    @SuppressLint("MissingPermission")
    private suspend fun runGeminiLiveSession(configuredModelId: String) {
        _state.update { it.copy(sessionMode = VoiceSessionMode.GEMINI_LIVE) }
        avatarController.setState(AvatarState.THINKING)

        val liveModelName = configuredModelId.ifBlank { "gemini-live-native-audio" }
        val langPrompt = if (_state.value.language == ConversationLanguage.PERSIAN) {
            "You are NeuroSphere, a living 3D particle AI intelligence. Converse warmly in Persian (Farsi) unless addressed in English."
        } else {
            "You are NeuroSphere, a living 3D particle AI intelligence. Speak concisely, naturally, and expressively."
        }

        try {
            val liveConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice("Aoede"))
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
            }
            val model = Firebase.ai.liveModel(
                modelName = liveModelName,
                generationConfig = liveConfig,
                systemInstruction = content { text(langPrompt) }
            )
            val session = model.connect()
            liveSession = session
            avatarController.setState(AvatarState.LISTENING)

            // Launch PCM output player & analyzer
            val playerJob = scope.launch(Dispatchers.IO) {
                playPcmStreamWithAnalysis(sampleRateHz = 24_000)
            }
            playbackJob = playerJob

            // Launch mic capture (16kHz mono PCM16) -> LiveSession
            val recorderJob = scope.launch(Dispatchers.IO) {
                val sampleRate = 16_000
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(3200)
                val record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                activeAudioRecord = record
                if (record.state == AudioRecord.STATE_INITIALIZED) {
                    record.startRecording()
                    val buf = ByteArray(1600) // ~50ms chunks
                    while (isActive && _state.value.isVoiceSessionActive) {
                        val read = record.read(buf, 0, buf.size)
                        if (read > 0 && !_state.value.isMicMuted) {
                            val slice = buf.copyOf(read)
                            runCatching {
                                session.sendAudioRealtime(
                                    InlineData(slice, "audio/pcm;rate=16000")
                                )
                            }
                        } else if (_state.value.isMicMuted) {
                            delay(40)
                        }
                    }
                }
            }

            // Collect server audio & transcriptions
            val inputBuffer = StringBuilder()
            val outputBuffer = StringBuilder()
            try {
                session.receive().collect { msg ->
                    if (!currentCoroutineContext().isActive) return@collect
                    if (msg is LiveServerContent) {
                        if (msg.interrupted) {
                            while (audioPlaybackQueue.tryReceive().isSuccess) { }
                            avatarController.setState(AvatarState.INTERRUPTED)
                        }

                        msg.inputTranscription?.text?.let { t ->
                            if (t.isNotBlank()) {
                                inputBuffer.append(t)
                                _state.update { it.copy(liveInputTranscript = inputBuffer.toString().trim()) }
                            }
                        }
                        msg.outputTranscription?.text?.let { t ->
                            if (t.isNotBlank()) {
                                outputBuffer.append(t)
                                _state.update { it.copy(liveOutputTranscript = outputBuffer.toString().trim()) }
                            }
                        }

                        msg.content?.parts?.forEach { part ->
                            when (part) {
                                is InlineDataPart -> {
                                    if (part.mimeType.startsWith("audio/")) {
                                        audioPlaybackQueue.trySend(part.inlineData)
                                    }
                                }
                                is TextPart -> {
                                    if (part.text.isNotBlank()) {
                                        outputBuffer.append(part.text)
                                        _state.update { it.copy(liveOutputTranscript = outputBuffer.toString().trim()) }
                                    }
                                }
                                else -> Unit
                            }
                        }

                        if (msg.turnComplete) {
                            val userFinal = inputBuffer.toString().trim()
                            val aiFinal = outputBuffer.toString().trim()
                            if (userFinal.isNotEmpty() || aiFinal.isNotEmpty()) {
                                _state.update { st ->
                                    val appended = buildList {
                                        addAll(st.messages)
                                        if (userFinal.isNotEmpty()) {
                                            add(ConversationMessage(isUser = true, text = userFinal))
                                        }
                                        if (aiFinal.isNotEmpty()) {
                                            add(
                                                ConversationMessage(
                                                    isUser = false,
                                                    text = aiFinal,
                                                    providerLabel = "Gemini Live"
                                                )
                                            )
                                        }
                                    }
                                    st.copy(
                                        messages = appended,
                                        liveInputTranscript = "",
                                        liveOutputTranscript = ""
                                    )
                                }
                            }
                            inputBuffer.clear()
                            outputBuffer.clear()
                        }
                    }
                }
            } finally {
                recorderJob.cancel()
                playerJob.cancel()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gemini Live session error (${e.message}); falling back to Modular STT->AI->TTS pipeline", e)
            runCatching { liveSession?.close() }
            liveSession = null
            // Transparently report if needed, and switch to Modular Voice Pipeline so user still has live voice!
            _state.update {
                it.copy(
                    errorMessage = "Gemini Live unavailable (${e.localizedMessage ?: "error"}) — switched to STT → AI → TTS voice mode."
                )
            }
            runModularVoicePipeline()
        }
    }

    private suspend fun runModularVoicePipeline() {
        _state.update { it.copy(sessionMode = VoiceSessionMode.MODULAR_PIPELINE) }
        val langTag = _state.value.language.localeTag

        while (currentCoroutineContext().isActive && _state.value.isVoiceSessionActive) {
            if (_state.value.isMicMuted) {
                avatarController.setState(AvatarState.IDLE)
                delay(150)
                continue
            }

            avatarController.setState(AvatarState.LISTENING)
            val transcript = listenSingleUtterance(langTag)
            if (!currentCoroutineContext().isActive || !_state.value.isVoiceSessionActive) break

            if (transcript.isNullOrBlank()) {
                delay(120)
                continue
            }

            _state.update { it.copy(liveInputTranscript = "") }
            val userMsg = ConversationMessage(isUser = true, text = transcript)
            val replyId = UUID.randomUUID().toString()
            val historySnapshot = _state.value.messages.map { AiChatTurn(it.isUser, it.text) }

            _state.update {
                it.copy(
                    messages = it.messages + userMsg + ConversationMessage(
                        id = replyId,
                        isUser = false,
                        text = "",
                        isStreaming = true
                    )
                )
            }
            avatarController.setState(AvatarState.THINKING)

            try {
                val target = aiRegistry.resolveExecutionTarget(AiTask.CONVERSATION).getOrThrow()
                val acc = StringBuilder()
                val sysPrompt = if (_state.value.language == ConversationLanguage.PERSIAN) {
                    "You are NeuroSphere, a living 3D AI organism. Reply concisely in Persian (Farsi) for spoken conversation."
                } else {
                    "You are NeuroSphere, a living 3D AI organism. Keep replies concise and natural for spoken voice conversation."
                }
                target.adapter.streamConversation(
                    config = target.config,
                    apiKey = target.apiKey,
                    history = historySnapshot,
                    userPrompt = transcript,
                    systemPrompt = sysPrompt
                ).collect { delta ->
                    acc.append(delta)
                    val textNow = acc.toString()
                    _state.update { st ->
                        st.copy(
                            liveOutputTranscript = textNow,
                            messages = st.messages.map { m ->
                                if (m.id == replyId) {
                                    m.copy(
                                        text = textNow,
                                        providerLabel = "${target.config.name} • ${target.config.selectedModelId}"
                                    )
                                } else m
                            }
                        )
                    }
                }
                val finalReply = acc.toString().trim()
                _state.update { st ->
                    st.copy(
                        liveOutputTranscript = "",
                        messages = st.messages.map { m ->
                            if (m.id == replyId) m.copy(text = finalReply, isStreaming = false) else m
                        }
                    )
                }
                if (finalReply.isNotEmpty() && _state.value.isVoiceSessionActive) {
                    speakTextThroughOutputAnalyzer(finalReply)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Modular voice turn failed", e)
                _state.update {
                    it.copy(
                        messages = it.messages.filterNot { m -> m.id == replyId && m.text.isBlank() },
                        errorMessage = e.localizedMessage ?: "Voice AI turn failed."
                    )
                }
                avatarController.setState(AvatarState.ERROR)
                delay(1200)
            }
        }
    }

    private suspend fun listenSingleUtterance(languageTag: String): String? =
        withContext(Dispatchers.Main) {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _state.update {
                    it.copy(errorMessage = "On-device SpeechRecognizer is unavailable on this device.")
                }
                return@withContext null
            }

            suspendCancellableCoroutine { cont ->
                val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
                speechRecognizer = recognizer

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            _state.update { it.copy(liveInputTranscript = partial) }
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val best = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                        runCatching { recognizer.destroy() }
                        if (cont.isActive) cont.resume(best)
                    }

                    override fun onError(error: Int) {
                        runCatching { recognizer.destroy() }
                        if (cont.isActive) cont.resume(null)
                    }
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }

                cont.invokeOnCancellation {
                    runCatching {
                        recognizer.cancel()
                        recognizer.destroy()
                    }
                }
                recognizer.startListening(intent)
            }
        }

    /**
     * Synthesizes spoken reply to real PCM WAV audio via Android TTS and plays it through
     * AudioTrack + OutputAudioAnalyzer so Living Avatar neural waves are driven by genuine FFT audio.
     */
    private suspend fun speakTextThroughOutputAnalyzer(text: String) {
        if (!ttsReady || ttsEngine == null) return
        stopAudioFlag.set(false)
        avatarController.setState(AvatarState.SPEAKING)

        val wavFile = File(context.cacheDir, "neurosphere_tts_${System.currentTimeMillis()}.wav")
        try {
            val synthesized = synthesizeTtsToWav(text, wavFile)
            if (!synthesized || !wavFile.exists() || wavFile.length() <= 44L) {
                return
            }

            withContext(Dispatchers.IO) {
                val allBytes = wavFile.readBytes()
                val sampleRate = parseWavSampleRate(allBytes).coerceIn(8000, 48000)
                val pcmOffset = findWavDataOffset(allBytes)
                if (pcmOffset >= allBytes.size) return@withContext

                playPcmBufferBlocking(
                    pcmBytes = allBytes,
                    startOffset = pcmOffset,
                    sampleRateHz = sampleRate
                )
            }
        } finally {
            runCatching { wavFile.delete() }
            avatarController.onOutputAudioFrame(outputAudioAnalyzer.reset())
            val st = _state.value
            avatarController.setState(
                if (st.isVoiceSessionActive && !st.isMicMuted) AvatarState.LISTENING else AvatarState.IDLE
            )
        }
    }

    private suspend fun synthesizeTtsToWav(text: String, outFile: File): Boolean =
        suspendCancellableCoroutine { cont ->
            val tts = ttsEngine ?: run {
                cont.resume(false)
                return@suspendCancellableCoroutine
            }
            val utteranceId = UUID.randomUUID().toString()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(true)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(false)
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) cont.resume(false)
                }
            })
            val res = tts.synthesizeToFile(text.take(800), null, outFile, utteranceId)
            if (res != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(false)
            }
            cont.invokeOnCancellation {
                runCatching { tts.stop() }
            }
        }

    private suspend fun playPcmStreamWithAnalysis(sampleRateHz: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRateHz)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeAudioTrack = track
        track.play()

        try {
            while (currentCoroutineContext().isActive && !stopAudioFlag.get()) {
                val chunk = audioPlaybackQueue.receive()
                if (stopAudioFlag.get()) break
                val frame = outputAudioAnalyzer.analyzePcm16(chunk, 0, chunk.size, sampleRateHz)
                avatarController.onOutputAudioFrame(frame)
                track.write(chunk, 0, chunk.size)
            }
        } finally {
            runCatching {
                track.stop()
                track.release()
            }
            activeAudioTrack = null
            avatarController.onOutputAudioFrame(outputAudioAnalyzer.reset())
        }
    }

    private fun playPcmBufferBlocking(pcmBytes: ByteArray, startOffset: Int, sampleRateHz: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRateHz)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeAudioTrack = track
        track.play()

        val chunkBytes = 2048 // ~46ms window for tight FFT sync
        var pos = startOffset
        try {
            while (pos < pcmBytes.size && !stopAudioFlag.get()) {
                val len = minOf(chunkBytes, pcmBytes.size - pos)
                val frame = outputAudioAnalyzer.analyzePcm16(pcmBytes, pos, len, sampleRateHz)
                avatarController.onOutputAudioFrame(frame)
                track.write(pcmBytes, pos, len)
                pos += len
            }
        } finally {
            runCatching {
                track.stop()
                track.release()
            }
            activeAudioTrack = null
        }
    }

    private fun parseWavSampleRate(bytes: ByteArray): Int {
        if (bytes.size < 28) return 22_050
        return (bytes[24].toInt() and 0xFF) or
            ((bytes[25].toInt() and 0xFF) shl 8) or
            ((bytes[26].toInt() and 0xFF) shl 16) or
            ((bytes[27].toInt() and 0xFF) shl 24)
    }

    private fun findWavDataOffset(bytes: ByteArray): Int {
        var i = 12
        while (i + 8 < bytes.size) {
            val id = String(bytes, i, 4, Charsets.US_ASCII)
            val size = (bytes[i + 4].toInt() and 0xFF) or
                ((bytes[i + 5].toInt() and 0xFF) shl 8) or
                ((bytes[i + 6].toInt() and 0xFF) shl 16) or
                ((bytes[i + 7].toInt() and 0xFF) shl 24)
            if (id == "data") return i + 8
            i += 8 + size.coerceAtLeast(0)
        }
        return 44
    }

    fun release() {
        stopVoiceSession()
        runCatching {
            ttsEngine?.stop()
            ttsEngine?.shutdown()
        }
        ttsEngine = null
    }
}
