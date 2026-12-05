package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.interaction.NeuroGLSurfaceView
import com.example.interaction.TouchInteractionController
import com.example.ui.components.AiConversationSheet
import com.example.ui.components.AiProvidersSheet
import com.example.ui.components.AudioSpectrumPill
import com.example.ui.components.Create3dSheet
import com.example.ui.components.CreationsLibrarySheet
import com.example.ui.components.CustomTextDialog
import com.example.ui.components.FloatingBottomControlBar
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.components.ShapeSelectionPanel
import com.example.ui.components.StatusBannerPill
import com.example.ui.components.TopTelemetryHud
import com.example.ui.components.TouchModePanel
import com.example.voice.VoiceCommandController
import com.example.voice.VoiceStatus
import java.io.File

private enum class MicPurpose { AUDIO, VOICE, LIVE_AI }

@Composable
fun MainScreen(
    viewModel: NeuroSphereViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val voiceController = remember(context) {
        VoiceCommandController(context) { action ->
            viewModel.handleVoiceAction(action)
        }
    }
    val voiceStatus by voiceController.status.collectAsStateWithLifecycle()

    var pendingMicPurpose by remember { mutableStateOf<MicPurpose?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.loadPhotoFromUri(uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            viewModel.loadPhotoFromUri(uri)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val purpose = pendingMicPurpose
        pendingMicPurpose = null
        if (granted) {
            when (purpose) {
                MicPurpose.AUDIO -> viewModel.startAudioReactivity()
                MicPurpose.VOICE -> voiceController.startListening()
                MicPurpose.LIVE_AI -> viewModel.startLiveVoiceSession()
                null -> Unit
            }
        } else {
            val msgRes = if (purpose == MicPurpose.AUDIO) {
                R.string.audio_permission_denied
            } else {
                R.string.voice_permission_denied
            }
            viewModel.showBanner(context.getString(msgRes))
        }
    }

    val touchController = remember(context, viewModel) {
        TouchInteractionController(
            context = context,
            renderer = viewModel.particleEngine.renderer,
            onDoubleTapReset = { viewModel.restoreDefaultBrain() }
        )
    }

    // Keep TouchInteractionController synchronized with selected touch polarity & sensitivity
    LaunchedEffect(uiState.touchMode, uiState.settings.interactionSensitivity) {
        touchController.activeTouchMode = uiState.touchMode
        touchController.sensitivity = uiState.settings.interactionSensitivity
    }

    val glSurfaceView = remember(context, viewModel) {
        NeuroGLSurfaceView(
            context = context,
            renderer = viewModel.particleEngine.renderer,
            touchController = touchController
        )
    }

    // Handle Android lifecycle (pause GL, stop audio & voice when backgrounded)
    DisposableEffect(lifecycleOwner, glSurfaceView, voiceController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glSurfaceView.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    glSurfaceView.onPause()
                    viewModel.stopAudioReactivity()
                    voiceController.stopListening()
                    viewModel.stopLiveVoiceSession()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopAudioReactivity()
            voiceController.release()
        }
    }

    // BackHandler for secondary panels or immersive mode
    BackHandler(enabled = uiState.activePanel != ActivePanel.NONE || uiState.isImmersiveMode) {
        when {
            uiState.activePanel != ActivePanel.NONE -> viewModel.closePanels()
            uiState.isImmersiveMode -> viewModel.setImmersiveMode(false)
        }
    }

    // Surface voice errors cleanly as transient HUD banner
    LaunchedEffect(voiceStatus) {
        when (val status = voiceStatus) {
            is VoiceStatus.Error -> viewModel.showBanner(status.message)
            else -> Unit
        }
    }

    fun requestOrRunMic(purpose: MicPurpose, onGranted: () -> Unit) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            onGranted()
        } else {
            pendingMicPurpose = purpose
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun launchCameraCapture() {
        val capturesDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(capturesDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-screen real-time OpenGL ES 3.0 particle canvas
        AndroidView(
            factory = { glSurfaceView },
            modifier = Modifier.fillMaxSize()
        )

        // Top HUD + Live Audio / Voice pills
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopTelemetryHud(
                activeTitle = uiState.activeTitle,
                qualityLevel = uiState.activeQualityLevel,
                avatarSignal = uiState.avatarSignal,
                activeParticles = uiState.activeParticleCount,
                fps = uiState.fps,
                isImmersive = uiState.isImmersiveMode,
                onDisperse = { viewModel.triggerDispersion() },
                onResetBrain = { viewModel.restoreDefaultBrain() },
                onToggleImmersive = { viewModel.setImmersiveMode(!uiState.isImmersiveMode) },
                onOpenConversation = { viewModel.openPanel(ActivePanel.CONVERSATION) }
            )

            AnimatedVisibility(
                visible = !uiState.isImmersiveMode,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AudioSpectrumPill(spectrum = uiState.audioSpectrum)
                    StatusBannerPill(
                        message = uiState.statusBanner,
                        voiceStatus = voiceStatus
                    )
                }
            }
        }

        // Bottom panels + Floating Control Dock
        AnimatedVisibility(
            visible = !uiState.isImmersiveMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ShapeSelectionPanel(
                    visible = uiState.activePanel == ActivePanel.SHAPES,
                    currentShape = uiState.currentShape,
                    onSelectShape = { shape -> viewModel.selectShape(shape) },
                    onOpenTextInput = { viewModel.togglePanel(ActivePanel.TEXT) },
                    onDismiss = { viewModel.closePanels() }
                )

                TouchModePanel(
                    visible = uiState.activePanel == ActivePanel.TOUCH,
                    currentMode = uiState.touchMode,
                    onSelectMode = { mode -> viewModel.setTouchMode(mode) },
                    onDismiss = { viewModel.closePanels() }
                )

                Spacer(modifier = Modifier.height(4.dp))

                FloatingBottomControlBar(
                    activePanel = uiState.activePanel,
                    isAudioActive = uiState.isAudioActive,
                    isVoiceListening = voiceStatus is VoiceStatus.Listening,
                    isLiveVoiceActive = uiState.conversation.isVoiceSessionActive,
                    onChatClick = { viewModel.togglePanel(ActivePanel.CONVERSATION) },
                    onLiveVoiceClick = {
                        if (uiState.conversation.isVoiceSessionActive) {
                            viewModel.stopLiveVoiceSession()
                        } else {
                            requestOrRunMic(MicPurpose.LIVE_AI) {
                                viewModel.startLiveVoiceSession()
                            }
                        }
                    },
                    onCreate3dClick = { viewModel.togglePanel(ActivePanel.CREATE_3D) },
                    onLibraryClick = { viewModel.togglePanel(ActivePanel.LIBRARY) },
                    onShapesClick = { viewModel.togglePanel(ActivePanel.SHAPES) },
                    onTouchClick = { viewModel.togglePanel(ActivePanel.TOUCH) },
                    onAudioClick = {
                        if (uiState.isAudioActive) {
                            viewModel.stopAudioReactivity()
                        } else {
                            requestOrRunMic(MicPurpose.AUDIO) {
                                viewModel.startAudioReactivity()
                            }
                        }
                    },
                    onVoiceClick = {
                        if (voiceStatus is VoiceStatus.Listening) {
                            voiceController.stopListening()
                        } else {
                            requestOrRunMic(MicPurpose.VOICE) {
                                voiceController.startListening()
                            }
                        }
                    },
                    onTextClick = { viewModel.togglePanel(ActivePanel.TEXT) },
                    onSettingsClick = { viewModel.togglePanel(ActivePanel.SETTINGS) }
                )
            }
        }

        // Living AI Conversation & Real-Time Voice Sheet
        if (uiState.activePanel == ActivePanel.CONVERSATION) {
            AiConversationSheet(
                conversation = uiState.conversation,
                avatarSignal = uiState.avatarSignal,
                onSendMessage = { msg -> viewModel.sendConversationMessage(msg) },
                onStartLiveVoice = {
                    requestOrRunMic(MicPurpose.LIVE_AI) {
                        viewModel.startLiveVoiceSession()
                    }
                },
                onStopLiveVoice = { viewModel.stopLiveVoiceSession() },
                onToggleMuteMic = { viewModel.toggleConversationMicMute() },
                onInterrupt = { viewModel.interruptAiOutput() },
                onSelectLanguage = { lang -> viewModel.setConversationLanguage(lang) },
                onToggleAutoSpeak = { enabled -> viewModel.setConversationAutoSpeak(enabled) },
                onClearConversation = { viewModel.clearConversation() },
                onDismissError = { viewModel.dismissConversationError() },
                onDismiss = { viewModel.closePanels() }
            )
        }

        // 3D Creation Studio (AI Prompt-to-3D, Camera/Photo-to-3D, Natural-Language Scene Control)
        if (uiState.activePanel == ActivePanel.CREATE_3D) {
            Create3dSheet(
                activeTitle = uiState.activeTitle,
                activeQualityLevel = uiState.activeQualityLevel,
                activeMotionProfile = uiState.activeMotionProfile,
                activeProviderSummary = uiState.activeProviderSummary,
                isGenerating3D = uiState.isGenerating3D,
                generationStage = uiState.generationStage,
                generationError = uiState.generationError,
                pendingPhotoBitmap = uiState.pendingPhotoBitmap,
                isInterpretingScene = uiState.isInterpretingScene,
                sceneHistory = uiState.sceneHistory,
                onGeneratePrompt = { prompt -> viewModel.generate3dFromPrompt(prompt) },
                onPickPhoto = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onTakePhoto = { launchCameraCapture() },
                onReconstructPhoto = { useAi -> viewModel.reconstructPendingPhoto(useAi) },
                onClearPendingPhoto = { viewModel.clearPendingPhoto() },
                onExecuteSceneCommand = { cmd -> viewModel.executeSceneCommand(cmd) },
                onClearSceneHistory = { viewModel.clearSceneHistory() },
                onApplyManualMotion = { motion, palette ->
                    viewModel.applyManualMotionProfile(motion, palette)
                },
                onSaveCurrentToLibrary = { viewModel.saveCurrentCreationToLibrary() },
                onDismiss = { viewModel.closePanels() }
            )
        }

        // Room Creations Library & Sanitized PLY/JSON Export
        if (uiState.activePanel == ActivePanel.LIBRARY) {
            CreationsLibrarySheet(
                creations = uiState.savedCreations,
                activeTitle = uiState.activeTitle,
                onSaveCurrent = { viewModel.saveCurrentCreationToLibrary() },
                onOpenCreation = { entity -> viewModel.openSavedCreation(entity) },
                onRenameCreation = { id, newTitle -> viewModel.renameCreation(id, newTitle) },
                onDuplicateCreation = { entity -> viewModel.duplicateCreation(entity) },
                onToggleFavorite = { entity -> viewModel.toggleCreationFavorite(entity) },
                onExportCreation = { entity, asPly ->
                    viewModel.exportCreation(entity, asPly) { shareIntent ->
                        context.startActivity(shareIntent)
                    }
                },
                onDeleteCreation = { entity -> viewModel.deleteCreation(entity) },
                onDismiss = { viewModel.closePanels() }
            )
        }

        // Custom 3D Text Input Dialog
        if (uiState.activePanel == ActivePanel.TEXT) {
            CustomTextDialog(
                initialText = uiState.customText,
                onApply = { text -> viewModel.applyCustomText(text) },
                onDismiss = { viewModel.closePanels() }
            )
        }

        // Engine & Performance Settings Sheet
        if (uiState.activePanel == ActivePanel.SETTINGS) {
            SettingsBottomSheet(
                settings = uiState.settings,
                configuredProvidersCount = uiState.aiSnapshot.providers.size,
                onOpenAiProviders = { viewModel.openAiProviders() },
                onSelectPreset = { preset -> viewModel.applyQualityPreset(preset) },
                onUpdateSettings = { transform -> viewModel.updateSettings(transform) },
                onResetDefaults = { viewModel.resetSettingsDefaults() },
                onDismiss = { viewModel.closePanels() }
            )
        }

        // Multi-Provider AI Management Sheet
        if (uiState.activePanel == ActivePanel.AI_PROVIDERS) {
            AiProvidersSheet(
                snapshot = uiState.aiSnapshot,
                testingProviderId = uiState.testingProviderId,
                resolveTask = { task -> viewModel.resolveTask(task) },
                getMaskedKeyPreview = { id -> viewModel.getMaskedKeyPreview(id) },
                onTestConnection = { id -> viewModel.testProviderConnection(id) },
                onSaveProvider = { cfg, key, clear -> viewModel.saveProvider(cfg, key, clear) },
                onDeleteProvider = { id -> viewModel.deleteProvider(id) },
                onSetDefault = { id -> viewModel.setDefaultProvider(id) },
                onToggleEnabled = { id, enabled -> viewModel.setProviderEnabled(id, enabled) },
                onAssignTask = { task, pid, mid -> viewModel.assignTaskModel(task, pid, mid) },
                onAddFromCatalog = { entry -> viewModel.addProviderFromCatalog(entry) },
                onDismiss = { viewModel.closePanels() }
            )
        }
    }
}
