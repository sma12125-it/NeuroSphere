package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.generation.ObjectGenerationPipeline
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AiTask
import com.example.ai.model.DiscoveryCatalogEntry
import com.example.ai.model.TaskResolution
import com.example.ai.registry.AiProviderRegistry
import com.example.ai.registry.AiRegistrySnapshot
import com.example.ai.scene.SceneControlEngine
import com.example.ai.scene.SceneIntentCategory
import com.example.ai.scene.SceneTurnRecord
import com.example.audio.AudioAnalyzer
import com.example.avatar.LivingAvatarController
import com.example.avatar.LivingAvatarSignal
import com.example.library.CreationEntity
import com.example.library.CreationRepository
import com.example.particle.AudioSpectrumState
import com.example.particle.MotionProfile
import com.example.particle.MotionType
import com.example.particle.PaletteTheme
import com.example.particle.ParticleEngine
import com.example.particle.ParticleSystem
import com.example.particle.QualityPreset
import com.example.particle.TouchMode
import com.example.settings.NeuroSettings
import com.example.settings.SettingsManager
import com.example.shapes.DepthQualityLevel
import com.example.shapes.ShapeRegistry
import com.example.shapes.ShapeType
import com.example.voice.ConversationLanguage
import com.example.voice.ConversationUiState
import com.example.voice.LiveConversationManager
import com.example.voice.VoiceAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ActivePanel {
    NONE,
    SHAPES,
    TOUCH,
    TEXT,
    SETTINGS,
    AI_PROVIDERS,
    CONVERSATION,
    CREATE_3D,
    LIBRARY
}

data class NeuroUiState(
    val currentShape: ShapeType = ShapeType.BRAIN,
    val activeTitle: String = "Brain",
    val activePrompt: String = "",
    val activeObjectType: String = "builtin",
    val activeQualityLevel: DepthQualityLevel = DepthQualityLevel.LEVEL_3_TRUE_3D,
    val activeMotionProfile: MotionProfile = MotionProfile(MotionType.NEURAL_PULSE),
    val activeProviderSummary: String = "On-Device Procedural",
    val customText: String = "NEURO",
    val touchMode: TouchMode = TouchMode.REPEL,
    val activePanel: ActivePanel = ActivePanel.NONE,
    val isImmersiveMode: Boolean = false,
    val isAudioActive: Boolean = false,
    val audioSpectrum: AudioSpectrumState = AudioSpectrumState(),
    val avatarSignal: LivingAvatarSignal = LivingAvatarSignal(),
    val conversation: ConversationUiState = ConversationUiState(),
    val isGenerating3D: Boolean = false,
    val generationStage: String? = null,
    val generationError: String? = null,
    val isInterpretingScene: Boolean = false,
    val sceneHistory: List<SceneTurnRecord> = emptyList(),
    val pendingPhotoBitmap: Bitmap? = null,
    val savedCreations: List<CreationEntity> = emptyList(),
    val fps: Int = 60,
    val activeParticleCount: Int = QualityPreset.BALANCED.baseParticles,
    val settings: NeuroSettings = NeuroSettings(),
    val aiSnapshot: AiRegistrySnapshot = AiRegistrySnapshot(),
    val testingProviderId: String? = null,
    val statusBanner: String? = null
)

class NeuroSphereViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsManager = SettingsManager(application)
    private val aiRegistry = AiProviderRegistry(application)
    private val shapeRegistry = ShapeRegistry()
    private val avatarController = LivingAvatarController()
    private val generationPipeline = ObjectGenerationPipeline(aiRegistry)
    private val sceneControlEngine = SceneControlEngine(aiRegistry)
    private val creationRepository by lazy { CreationRepository(application) }

    val audioAnalyzer = AudioAnalyzer()
    private val liveConversationManager = LiveConversationManager(
        context = application,
        scope = viewModelScope,
        aiRegistry = aiRegistry,
        avatarController = avatarController
    )

    private val _uiState = MutableStateFlow(NeuroUiState())
    val uiState: StateFlow<NeuroUiState> = _uiState.asStateFlow()

    val particleEngine = ParticleEngine { fps, activeCount ->
        _uiState.update { state ->
            if (state.fps == fps && state.activeParticleCount == activeCount) {
                state
            } else {
                state.copy(fps = fps, activeParticleCount = activeCount)
            }
        }
    }

    private var bannerJob: Job? = null
    private var morphJob: Job? = null
    private var generationJob: Job? = null
    private var lastGeneratedBitmap: Bitmap? = null

    init {
        // Generate the initial high-density 3D brain off the Main Thread so Activity window sync completes immediately
        val brainProfile = MotionProfile.defaultForShapeName("brain")
        viewModelScope.launch(Dispatchers.Default) {
            val initialSettings = settingsManager.settingsFlow.first()
            val initialCount = (initialSettings.qualityPreset.baseParticles * initialSettings.particleDensity)
                .toInt()
                .coerceIn(8_000, ParticleSystem.MAX_PARTICLES)
            val initialCloud = shapeRegistry.getOrGenerate(ShapeType.BRAIN, initialCount)
            particleEngine.applyShape(
                cloud = initialCloud,
                shapeType = ShapeType.BRAIN,
                animateMorph = false,
                motionProfile = brainProfile
            )
        }

        // Observe persisted settings
        viewModelScope.launch {
            settingsManager.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
                avatarController.setNeuralWaveEnabled(settings.neuralSpeechWavesEnabled)
                particleEngine.updateSettings(
                    qualityPreset = settings.qualityPreset,
                    densityFraction = settings.particleDensity,
                    particleSize = settings.particleSize,
                    animationSpeed = settings.animationSpeed,
                    glowIntensity = settings.glowIntensity,
                    connectionLines = settings.connectionLinesEnabled,
                    connectionDensityScale = settings.connectionDensity,
                    connectionDist = settings.connectionDistance,
                    connectionBrightness = settings.connectionBrightness,
                    connectionAnimated = settings.connectionAnimationEnabled,
                    autoRotation = settings.autoRotationEnabled,
                    interactionSensitivity = settings.interactionSensitivity,
                    audioSensitivity = settings.audioSensitivity,
                    adaptiveFps = settings.adaptiveFpsEnabled,
                    backgroundTheme = settings.backgroundTheme
                )
            }
        }

        // Observe AI provider registry
        viewModelScope.launch {
            aiRegistry.registryFlow.collect { snapshot ->
                _uiState.update { it.copy(aiSnapshot = snapshot) }
            }
        }

        // Observe Living Avatar behavioral + acoustic state
        viewModelScope.launch {
            avatarController.signal.collect { signal ->
                particleEngine.renderer.updateAvatarSignal(signal)
                _uiState.update { it.copy(avatarSignal = signal) }
            }
        }

        // Observe Live Conversation Manager state
        viewModelScope.launch {
            liveConversationManager.state.collect { convoState ->
                _uiState.update { it.copy(conversation = convoState) }
            }
        }

        // Observe Room Creations Library off the Main Thread
        viewModelScope.launch(Dispatchers.IO) {
            creationRepository.creationsFlow.collect { items ->
                _uiState.update { it.copy(savedCreations = items) }
            }
        }

        // Observe live local microphone spectrum
        viewModelScope.launch {
            audioAnalyzer.spectrumState.collect { spectrum ->
                particleEngine.renderer.updateAudioSpectrum(spectrum)
                _uiState.update { state ->
                    state.copy(
                        isAudioActive = spectrum.isActive,
                        audioSpectrum = spectrum
                    )
                }
            }
        }

        viewModelScope.launch {
            audioAnalyzer.errorMessage.collect { msg ->
                if (msg != null) showBanner(msg)
            }
        }
    }

    fun onAppCheckInitialized(ready: Boolean) {
        viewModelScope.launch {
            aiRegistry.markGeminiAppCheckStatus(ready)
        }
    }

    fun selectShape(shapeType: ShapeType, customTextOverride: String? = null) {
        val textToUse = customTextOverride?.trim()?.ifEmpty { null } ?: _uiState.value.customText
        val displayTitle = when (shapeType) {
            ShapeType.TEXT_3D -> textToUse
            ShapeType.BRAIN -> "Brain"
            ShapeType.SPHERE -> "Sphere"
            ShapeType.TORUS -> "Torus"
            ShapeType.DNA_HELIX -> "DNA Helix"
            ShapeType.HUMAN_FACE -> "Human Face"
            ShapeType.SPIRAL -> "Spiral"
            ShapeType.GALAXY -> "Galaxy"
        }
        val profile = MotionProfile.defaultForShapeName(displayTitle)
        lastGeneratedBitmap = null

        _uiState.update {
            it.copy(
                currentShape = shapeType,
                customText = textToUse,
                activeTitle = displayTitle,
                activePrompt = if (shapeType == ShapeType.TEXT_3D) textToUse else "",
                activeObjectType = "builtin",
                activeQualityLevel = DepthQualityLevel.LEVEL_3_TRUE_3D,
                activeMotionProfile = profile,
                activeProviderSummary = "On-Device Procedural"
            )
        }

        morphJob?.cancel()
        morphJob = viewModelScope.launch {
            val count = particleEngine.particleSystem.activeParticleCount
                .coerceIn(4000, ParticleSystem.MAX_PARTICLES)
            val cloud = withContext(Dispatchers.Default) {
                shapeRegistry.getOrGenerate(shapeType, count, textToUse)
            }
            particleEngine.applyShape(
                cloud = cloud,
                shapeType = shapeType,
                animateMorph = true,
                motionProfile = profile
            )
        }
    }

    fun applyCustomText(text: String) {
        val trimmed = text.trim().ifEmpty { "NEURO" }
        _uiState.update { it.copy(activePanel = ActivePanel.NONE) }
        selectShape(ShapeType.TEXT_3D, trimmed)
    }

    fun restoreDefaultBrain() {
        particleEngine.renderer.resetCamera()
        selectShape(ShapeType.BRAIN)
    }

    fun triggerDispersion() {
        particleEngine.disperse(1.15f)
    }

    fun setTouchMode(mode: TouchMode) {
        _uiState.update { it.copy(touchMode = mode) }
    }

    fun togglePanel(panel: ActivePanel) {
        _uiState.update { state ->
            val next = if (state.activePanel == panel) ActivePanel.NONE else panel
            state.copy(activePanel = next)
        }
    }

    fun openPanel(panel: ActivePanel) {
        _uiState.update { it.copy(activePanel = panel) }
    }

    fun closePanels() {
        _uiState.update { it.copy(activePanel = ActivePanel.NONE) }
    }

    fun setImmersiveMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isImmersiveMode = enabled,
                activePanel = if (enabled) ActivePanel.NONE else it.activePanel
            )
        }
    }

    fun startAudioReactivity() {
        audioAnalyzer.start(viewModelScope)
    }

    fun stopAudioReactivity() {
        audioAnalyzer.stop()
        particleEngine.renderer.updateAudioSpectrum(AudioSpectrumState(isActive = false))
    }

    fun handleVoiceAction(action: VoiceAction) {
        when (action) {
            is VoiceAction.MorphShape -> {
                selectShape(action.shapeType, action.customText)
                showBanner("Morphing → ${action.shapeType.name.replace('_', ' ')}")
            }
            VoiceAction.Disperse -> {
                triggerDispersion()
                showBanner("Dispersing particle field")
            }
            VoiceAction.ResetBrain -> {
                restoreDefaultBrain()
                showBanner("Restoring neural brain")
            }
            is VoiceAction.Unrecognized -> {
                showBanner("Unrecognized: \"${action.transcript}\"")
            }
        }
    }

    // --- Living AI Conversation & Live Voice ---

    fun sendConversationMessage(text: String) {
        liveConversationManager.sendTextMessage(text)
    }

    fun startLiveVoiceSession() {
        if (_uiState.value.isAudioActive) {
            stopAudioReactivity()
        }
        liveConversationManager.startVoiceSession()
    }

    fun stopLiveVoiceSession() {
        liveConversationManager.stopVoiceSession()
    }

    fun toggleConversationMicMute() {
        liveConversationManager.toggleMuteMic()
    }

    fun interruptAiOutput() {
        liveConversationManager.interruptCurrentOutput()
    }

    fun setConversationLanguage(language: ConversationLanguage) {
        liveConversationManager.setLanguage(language)
    }

    fun setConversationAutoSpeak(enabled: Boolean) {
        liveConversationManager.setTtsAutoSpeak(enabled)
    }

    fun clearConversation() {
        liveConversationManager.clearConversation()
    }

    fun dismissConversationError() {
        liveConversationManager.dismissError()
    }

    // --- AI 3D Creation & Photo/Camera Pipeline ---

    fun generate3dFromPrompt(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGenerating3D = true,
                    generationStage = "Preparing 3D AI pipeline…",
                    generationError = null
                )
            }

            val count = particleEngine.particleSystem.activeParticleCount
                .coerceIn(12_000, ParticleSystem.MAX_PARTICLES)

            val result = generationPipeline.generateFromPrompt(
                userPrompt = trimmed,
                targetParticleCount = count
            ) { stage ->
                _uiState.update { it.copy(generationStage = stage) }
            }

            result.onSuccess { gen ->
                lastGeneratedBitmap = gen.sourceBitmap
                particleEngine.applyShape(
                    cloud = gen.cloud,
                    shapeType = _uiState.value.currentShape,
                    animateMorph = true,
                    motionProfile = gen.motionProfile
                )
                _uiState.update {
                    it.copy(
                        isGenerating3D = false,
                        generationStage = null,
                        generationError = null,
                        activeTitle = gen.title,
                        activePrompt = trimmed,
                        activeObjectType = "ai_prompt",
                        activeQualityLevel = gen.qualityLevel,
                        activeMotionProfile = gen.motionProfile,
                        activeProviderSummary = gen.providerSummary
                    )
                }
                showBanner("Created 3D: ${gen.title}")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGenerating3D = false,
                        generationStage = null,
                        generationError = err.localizedMessage ?: "3D generation failed."
                    )
                }
            }
        }
    }

    fun loadPhotoFromUri(uri: Uri) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeScaledBitmap(uri, maxDim = 768) }
            if (bmp == null) {
                _uiState.update { it.copy(generationError = "Unable to decode selected image.") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    pendingPhotoBitmap = bmp,
                    generationError = null
                )
            }
        }
    }

    fun clearPendingPhoto() {
        _uiState.update { it.copy(pendingPhotoBitmap = null) }
    }

    fun reconstructPendingPhoto(useAiDepthAssist: Boolean) {
        val bmp = _uiState.value.pendingPhotoBitmap ?: return
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGenerating3D = true,
                    generationStage = if (useAiDepthAssist) {
                        "Analyzing foreground & 3D volume with AI Vision…"
                    } else {
                        "Building on-device Level 1 depth cloud…"
                    },
                    generationError = null
                )
            }

            val count = particleEngine.particleSystem.activeParticleCount
                .coerceIn(12_000, ParticleSystem.MAX_PARTICLES)

            val result = generationPipeline.convertPhotoTo3D(
                bitmap = bmp,
                targetParticleCount = count,
                useAiDepthAssist = useAiDepthAssist
            ) { stage ->
                _uiState.update { it.copy(generationStage = stage) }
            }

            result.onSuccess { gen ->
                lastGeneratedBitmap = gen.sourceBitmap
                particleEngine.applyShape(
                    cloud = gen.cloud,
                    shapeType = _uiState.value.currentShape,
                    animateMorph = true,
                    motionProfile = gen.motionProfile
                )
                _uiState.update {
                    it.copy(
                        isGenerating3D = false,
                        generationStage = null,
                        generationError = null,
                        pendingPhotoBitmap = null,
                        activeTitle = gen.title,
                        activePrompt = if (useAiDepthAssist) "AI Depth-Assisted Photo" else "Local Photo Scan",
                        activeObjectType = if (useAiDepthAssist) "ai_photo" else "local_photo",
                        activeQualityLevel = gen.qualityLevel,
                        activeMotionProfile = gen.motionProfile,
                        activeProviderSummary = gen.providerSummary
                    )
                }
                showBanner("Reconstructed: ${gen.title}")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGenerating3D = false,
                        generationStage = null,
                        generationError = err.localizedMessage ?: "Photo reconstruction failed."
                    )
                }
            }
        }
    }

    // --- Natural-Language Scene Control ---

    fun executeSceneCommand(commandText: String) {
        val trimmed = commandText.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isInterpretingScene = true) }
            val result = sceneControlEngine.interpretCommand(
                rawCommand = trimmed,
                activeObjectTitle = _uiState.value.activeTitle
            )
            _uiState.update {
                it.copy(
                    isInterpretingScene = false,
                    sceneHistory = sceneControlEngine.history
                )
            }

            result.onSuccess { cmd ->
                when (cmd.category) {
                    SceneIntentCategory.BUILTIN_SHAPE -> {
                        val shape = cmd.builtinShape ?: ShapeType.BRAIN
                        selectShape(shape, cmd.customText)
                        showBanner(cmd.summary)
                    }
                    SceneIntentCategory.REGENERATE_GEOMETRY -> {
                        val prompt = cmd.newObjectPrompt ?: trimmed
                        generate3dFromPrompt(prompt)
                    }
                    SceneIntentCategory.MODIFY_PARAMETERS,
                    SceneIntentCategory.MODIFY_MOTION -> {
                        applySceneDeltas(cmd)
                        showBanner(cmd.summary)
                    }
                }
            }.onFailure { err ->
                showBanner(err.localizedMessage ?: "Could not interpret command")
            }
        }
    }

    private fun applySceneDeltas(cmd: com.example.ai.scene.SceneControlCommand) {
        if (cmd.triggerDispersion) {
            triggerDispersion()
        }
        cmd.paletteTheme?.let { palette ->
            particleEngine.applyPalette(palette)
            val updatedProfile = _uiState.value.activeMotionProfile.copy(paletteHint = palette)
            particleEngine.updateMotionProfile(updatedProfile)
            _uiState.update { it.copy(activeMotionProfile = updatedProfile) }
        }
        if (cmd.motionType != null || cmd.motionFreqScale != null || cmd.motionAmpScale != null) {
            val cur = _uiState.value.activeMotionProfile
            val updated = cur.copy(
                motionType = cmd.motionType ?: cur.motionType,
                frequency = (cur.frequency * (cmd.motionFreqScale ?: 1f)).coerceIn(0.35f, 3.0f),
                amplitude = (cur.amplitude * (cmd.motionAmpScale ?: 1f)).coerceIn(0.25f, 2.2f)
            )
            particleEngine.updateMotionProfile(updated)
            _uiState.update { it.copy(activeMotionProfile = updated) }
        }

        val hasSettingChanges = cmd.particleSizeDelta != null ||
            cmd.densityScaleDelta != null ||
            cmd.glowDelta != null ||
            cmd.animationSpeedScale != null ||
            cmd.backgroundTheme != null ||
            cmd.connectionLinesEnabled != null ||
            cmd.autoRotationEnabled != null

        if (hasSettingChanges) {
            updateSettings { s ->
                s.copy(
                    particleSize = (s.particleSize + (cmd.particleSizeDelta ?: 0f)).coerceIn(0.5f, 1.8f),
                    particleDensity = (s.particleDensity + (cmd.densityScaleDelta ?: 0f)).coerceIn(0.45f, 1.15f),
                    glowIntensity = (s.glowIntensity + (cmd.glowDelta ?: 0f)).coerceIn(0.3f, 1.8f),
                    animationSpeed = (s.animationSpeed * (cmd.animationSpeedScale ?: 1f)).coerceIn(0.35f, 2.2f),
                    backgroundTheme = cmd.backgroundTheme ?: s.backgroundTheme,
                    connectionLinesEnabled = cmd.connectionLinesEnabled ?: s.connectionLinesEnabled,
                    autoRotationEnabled = cmd.autoRotationEnabled ?: s.autoRotationEnabled
                )
            }
        }
    }

    fun applyManualMotionProfile(motionType: MotionType, palette: PaletteTheme? = null) {
        val current = _uiState.value.activeMotionProfile
        val updated = current.copy(
            motionType = motionType,
            paletteHint = palette ?: current.paletteHint
        )
        particleEngine.updateMotionProfile(updated)
        if (palette != null) {
            particleEngine.applyPalette(palette)
        }
        _uiState.update { it.copy(activeMotionProfile = updated) }
    }

    fun clearSceneHistory() {
        sceneControlEngine.clearHistory()
        _uiState.update { it.copy(sceneHistory = emptyList()) }
        showBanner("Scene command memory cleared")
    }

    // --- Room Creations Library & Sanitized Export ---

    fun saveCurrentCreationToLibrary(customTitle: String? = null) {
        val cloud = particleEngine.activeCloud ?: return
        val st = _uiState.value
        val title = customTitle?.trim()?.ifEmpty { null } ?: st.activeTitle

        viewModelScope.launch {
            creationRepository.saveCreation(
                title = title,
                prompt = st.activePrompt,
                objectType = st.activeObjectType,
                shapeType = st.currentShape,
                qualityLevel = st.activeQualityLevel,
                cloud = cloud,
                sourceBitmap = lastGeneratedBitmap,
                motionProfile = st.activeMotionProfile,
                backgroundTheme = st.settings.backgroundTheme,
                particleSizeScale = st.settings.particleSize,
                glowIntensity = st.settings.glowIntensity,
                connectionLinesEnabled = st.settings.connectionLinesEnabled,
                providerSummary = st.activeProviderSummary
            )
            showBanner("Saved \"$title\" to Library")
        }
    }

    fun openSavedCreation(entity: CreationEntity) {
        viewModelScope.launch {
            val cloud = creationRepository.loadPointCloud(entity)
            if (cloud == null) {
                showBanner("Point cloud file missing for ${entity.title}")
                return@launch
            }
            val shape = runCatching { ShapeType.valueOf(entity.shapeTypeName) }
                .getOrDefault(ShapeType.BRAIN)
            val quality = runCatching { DepthQualityLevel.valueOf(entity.qualityLevelName) }
                .getOrDefault(DepthQualityLevel.LEVEL_2_DEPTH_ASSISTED)
            val profile = creationRepository.extractMotionProfile(entity)

            lastGeneratedBitmap = entity.sourceImagePath?.let { path ->
                withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
            }

            particleEngine.applyShape(
                cloud = cloud,
                shapeType = shape,
                animateMorph = true,
                motionProfile = profile
            )
            updateSettings { s ->
                s.copy(
                    backgroundTheme = entity.backgroundTheme,
                    particleSize = entity.particleSizeScale.coerceIn(0.5f, 1.8f),
                    glowIntensity = entity.glowIntensity.coerceIn(0.3f, 1.8f),
                    connectionLinesEnabled = entity.connectionLinesEnabled
                )
            }
            _uiState.update {
                it.copy(
                    activeTitle = entity.title,
                    activePrompt = entity.prompt,
                    activeObjectType = entity.objectType,
                    currentShape = shape,
                    activeQualityLevel = quality,
                    activeMotionProfile = profile,
                    activeProviderSummary = entity.providerSummary,
                    activePanel = ActivePanel.NONE
                )
            }
            showBanner("Loaded \"${entity.title}\"")
        }
    }

    fun renameCreation(id: String, newTitle: String) {
        viewModelScope.launch {
            creationRepository.renameCreation(id, newTitle)
            showBanner("Renamed creation")
        }
    }

    fun duplicateCreation(entity: CreationEntity) {
        viewModelScope.launch {
            val copy = creationRepository.duplicateCreation(entity)
            showBanner("Duplicated as \"${copy.title}\"")
        }
    }

    fun toggleCreationFavorite(entity: CreationEntity) {
        viewModelScope.launch {
            creationRepository.setFavorite(entity, !entity.isFavorite)
        }
    }

    fun deleteCreation(entity: CreationEntity) {
        viewModelScope.launch {
            creationRepository.deleteCreation(entity)
            showBanner("Deleted \"${entity.title}\"")
        }
    }

    fun exportCreation(entity: CreationEntity, asPly: Boolean, onShareIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            val cloud = creationRepository.loadPointCloud(entity)
            if (cloud == null) {
                showBanner("Unable to load creation data for export")
                return@launch
            }
            val file = creationRepository.exportToShareableFile(entity, cloud, asPly)
            val app = getApplication<Application>()
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            val mime = if (asPly) "application/octet-stream" else "application/json"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, entity.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onShareIntentReady(Intent.createChooser(intent, "Export ${entity.title}"))
        }
    }

    fun showBanner(message: String) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(3200)
            _uiState.update { it.copy(statusBanner = null) }
        }
    }

    fun applyQualityPreset(preset: QualityPreset) {
        viewModelScope.launch { settingsManager.applyPreset(preset) }
    }

    fun updateSettings(transform: (NeuroSettings) -> NeuroSettings) {
        viewModelScope.launch { settingsManager.updateSettings(transform) }
    }

    fun resetSettingsDefaults() {
        viewModelScope.launch { settingsManager.resetDefaults() }
    }

    fun openAiProviders() {
        _uiState.update { it.copy(activePanel = ActivePanel.AI_PROVIDERS) }
    }

    fun resolveTask(task: AiTask): TaskResolution {
        return aiRegistry.resolveTask(_uiState.value.aiSnapshot, task)
    }

    fun getMaskedKeyPreview(providerId: String): String {
        return aiRegistry.getMaskedKeyPreview(providerId)
    }

    fun testProviderConnection(providerId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(testingProviderId = providerId) }
            val result = aiRegistry.testConnection(providerId)
            _uiState.update { it.copy(testingProviderId = null) }
            showBanner(result.message)
        }
    }

    fun saveProvider(config: AiProviderConfig, newApiKey: String?, clearKey: Boolean) {
        viewModelScope.launch {
            aiRegistry.addOrUpdateProvider(config, newApiKey, clearKey)
            showBanner("Saved ${config.name}")
        }
    }

    fun deleteProvider(providerId: String) {
        viewModelScope.launch { aiRegistry.deleteProvider(providerId) }
    }

    fun setDefaultProvider(providerId: String) {
        viewModelScope.launch { aiRegistry.setDefaultProvider(providerId) }
    }

    fun setProviderEnabled(providerId: String, enabled: Boolean) {
        viewModelScope.launch { aiRegistry.setProviderEnabled(providerId, enabled) }
    }

    fun assignTaskModel(task: AiTask, providerId: String, modelId: String) {
        viewModelScope.launch { aiRegistry.assignTaskModel(task, providerId, modelId) }
    }

    fun addProviderFromCatalog(entry: DiscoveryCatalogEntry) {
        viewModelScope.launch {
            val created = aiRegistry.addFromCatalog(entry)
            showBanner("Added ${created.name}")
        }
    }

    private fun decodeScaledBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val maxSide = maxOf(w, h)
                    if (maxSide > maxDim) {
                        val scale = maxDim.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, optsBounds) }
                var sample = 1
                while (maxOf(optsBounds.outWidth / sample, optsBounds.outHeight / sample) > maxDim) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        audioAnalyzer.stop()
        liveConversationManager.release()
    }
}
