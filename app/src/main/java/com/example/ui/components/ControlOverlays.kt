package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.KeyboardVoice
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.avatar.AvatarState
import com.example.avatar.LivingAvatarSignal
import com.example.particle.AudioSpectrumState
import com.example.shapes.DepthQualityLevel
import com.example.ui.ActivePanel
import com.example.ui.theme.NeuroCyan
import com.example.ui.theme.NeuroElectricBlue
import com.example.ui.theme.NeuroError
import com.example.ui.theme.NeuroGlass
import com.example.ui.theme.NeuroOutline
import com.example.ui.theme.NeuroOutlineSubtle
import com.example.ui.theme.NeuroSuccess
import com.example.ui.theme.NeuroTextPrimary
import com.example.ui.theme.NeuroTextSecondary
import com.example.ui.theme.NeuroViolet
import com.example.voice.VoiceStatus

@Composable
fun TopTelemetryHud(
    activeTitle: String,
    qualityLevel: DepthQualityLevel,
    avatarSignal: LivingAvatarSignal,
    activeParticles: Int,
    fps: Int,
    isImmersive: Boolean,
    onDisperse: () -> Unit,
    onResetBrain: () -> Unit,
    onToggleImmersive: () -> Unit,
    onOpenConversation: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            visible = !isImmersive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.weight(1f, fill = false)
        ) {
            val infiniteTransition = rememberInfiniteTransition(label = "hudPulse")
            val pulseAlpha by infiniteTransition.animateFloat(
                initialValue = 0.45f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1400),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "pulseAlpha"
            )

            val dotColor = when (avatarSignal.state) {
                AvatarState.LISTENING -> NeuroSuccess
                AvatarState.THINKING -> NeuroViolet
                AvatarState.SPEAKING -> NeuroCyan
                AvatarState.INTERRUPTED -> NeuroElectricBlue
                AvatarState.ERROR -> NeuroError
                AvatarState.IDLE -> NeuroCyan
            }
            val levelTag = when (qualityLevel) {
                DepthQualityLevel.LEVEL_1_DEPTH_EXTRUDED -> "L1"
                DepthQualityLevel.LEVEL_2_DEPTH_ASSISTED -> "L2"
                DepthQualityLevel.LEVEL_3_TRUE_3D -> "L3"
            }

            Surface(
                color = NeuroGlass,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .border(1.dp, NeuroOutline, RoundedCornerShape(50))
                    .clickable(onClick = onOpenConversation)
                    .testTag("hud_telemetry_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor.copy(alpha = pulseAlpha))
                    )
                    Text(
                        text = activeTitle.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = NeuroTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 110.dp)
                    )
                    Text(
                        text = levelTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroViolet
                    )
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroTextSecondary
                    )
                    Text(
                        text = stringResource(R.string.hud_particles_unit, activeParticles),
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroCyan
                    )
                    Text(
                        text = stringResource(R.string.hud_fps_unit, fps),
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroTextSecondary
                    )
                }
            }
        }

        if (isImmersive) {
            Spacer(modifier = Modifier.width(1.dp))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(visible = !isImmersive, enter = fadeIn(), exit = fadeOut()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HudCircleButton(
                        icon = Icons.Outlined.AutoAwesome,
                        contentDescription = stringResource(R.string.hud_disperse),
                        onClick = onDisperse,
                        testTag = "disperse_button"
                    )
                    HudCircleButton(
                        icon = Icons.Outlined.Psychology,
                        contentDescription = stringResource(R.string.hud_reset_view),
                        onClick = onResetBrain,
                        testTag = "reset_brain_button"
                    )
                }
            }

            HudCircleButton(
                icon = if (isImmersive) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                contentDescription = stringResource(
                    if (isImmersive) R.string.hud_show_ui else R.string.hud_hide_ui
                ),
                onClick = onToggleImmersive,
                alpha = if (isImmersive) 0.45f else 1.0f,
                testTag = "immersive_toggle_button"
            )
        }
    }
}

@Composable
private fun HudCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    alpha: Float = 1f,
    testTag: String
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(CircleShape)
            .background(NeuroGlass.copy(alpha = 0.78f * alpha))
            .border(1.dp, NeuroOutlineSubtle.copy(alpha = alpha), CircleShape)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = NeuroTextPrimary.copy(alpha = alpha),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun FloatingBottomControlBar(
    activePanel: ActivePanel,
    isAudioActive: Boolean,
    isVoiceListening: Boolean,
    isLiveVoiceActive: Boolean,
    onChatClick: () -> Unit,
    onLiveVoiceClick: () -> Unit,
    onCreate3dClick: () -> Unit,
    onLibraryClick: () -> Unit,
    onShapesClick: () -> Unit,
    onTouchClick: () -> Unit,
    onAudioClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onTextClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xD90E1629), Color(0xEB070C17))
                    )
                )
                .border(1.dp, NeuroOutline, RoundedCornerShape(26.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockActionItem(
                label = stringResource(R.string.action_chat),
                icon = Icons.Outlined.ChatBubbleOutline,
                isActive = activePanel == ActivePanel.CONVERSATION,
                accentColor = NeuroCyan,
                onClick = onChatClick,
                testTag = "nav_chat_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_live_voice),
                icon = if (isLiveVoiceActive) Icons.Rounded.RecordVoiceOver else Icons.Rounded.GraphicEq,
                isActive = isLiveVoiceActive,
                accentColor = NeuroSuccess,
                onClick = onLiveVoiceClick,
                testTag = "nav_live_ai_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_create_3d),
                icon = Icons.Outlined.ViewInAr,
                isActive = activePanel == ActivePanel.CREATE_3D,
                accentColor = NeuroViolet,
                onClick = onCreate3dClick,
                testTag = "nav_create_3d_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_shapes),
                icon = Icons.Outlined.Hub,
                isActive = activePanel == ActivePanel.SHAPES,
                accentColor = NeuroCyan,
                onClick = onShapesClick,
                testTag = "nav_shapes_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_library),
                icon = Icons.Outlined.Bookmarks,
                isActive = activePanel == ActivePanel.LIBRARY,
                accentColor = NeuroElectricBlue,
                onClick = onLibraryClick,
                testTag = "nav_library_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_touch),
                icon = Icons.Outlined.TouchApp,
                isActive = activePanel == ActivePanel.TOUCH,
                accentColor = NeuroElectricBlue,
                onClick = onTouchClick,
                testTag = "nav_touch_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_audio),
                icon = if (isAudioActive) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq,
                isActive = isAudioActive,
                accentColor = NeuroSuccess,
                onClick = onAudioClick,
                testTag = "nav_audio_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_voice),
                icon = if (isVoiceListening) Icons.Rounded.KeyboardVoice else Icons.Outlined.KeyboardVoice,
                isActive = isVoiceListening,
                accentColor = NeuroViolet,
                onClick = onVoiceClick,
                testTag = "nav_voice_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_text),
                icon = Icons.Outlined.TextFields,
                isActive = activePanel == ActivePanel.TEXT,
                accentColor = NeuroCyan,
                onClick = onTextClick,
                testTag = "nav_text_button"
            )
            DockActionItem(
                label = stringResource(R.string.action_settings),
                icon = Icons.Outlined.Settings,
                isActive = activePanel == ActivePanel.SETTINGS,
                accentColor = NeuroTextPrimary,
                onClick = onSettingsClick,
                testTag = "nav_settings_button"
            )
        }
    }
}

@Composable
private fun DockActionItem(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val containerColor = if (isActive) accentColor.copy(alpha = 0.16f) else Color.Transparent
    val borderColor = if (isActive) accentColor.copy(alpha = 0.55f) else Color.Transparent
    val contentTint = if (isActive) accentColor else NeuroTextSecondary

    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentTint,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive) NeuroTextPrimary else NeuroTextSecondary,
            maxLines = 1
        )
    }
}

@Composable
fun AudioSpectrumPill(
    spectrum: AudioSpectrumState,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = spectrum.isActive,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier
    ) {
        Surface(
            color = NeuroGlass,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .border(1.dp, NeuroSuccess.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .testTag("audio_spectrum_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.audio_active_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuroSuccess
                )
                BandMeter(stringResource(R.string.audio_low_band), spectrum.lowEnergy, NeuroCyan)
                BandMeter(stringResource(R.string.audio_mid_band), spectrum.midEnergy, NeuroElectricBlue)
                BandMeter(stringResource(R.string.audio_high_band), spectrum.highEnergy, NeuroViolet)
            }
        }
    }
}

@Composable
private fun BandMeter(label: String, value: Float, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = NeuroTextSecondary
        )
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.1f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0.08f, 1f))
                    .height(6.dp)
                    .background(color)
            )
        }
    }
}

@Composable
fun StatusBannerPill(
    message: String?,
    voiceStatus: VoiceStatus,
    modifier: Modifier = Modifier
) {
    val displayText = when {
        voiceStatus is VoiceStatus.Listening -> stringResource(R.string.voice_listening)
        message != null -> message
        else -> null
    }
    AnimatedVisibility(
        visible = displayText != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (displayText != null) {
            Surface(
                color = NeuroGlass,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .border(
                        1.dp,
                        if (voiceStatus is VoiceStatus.Listening) NeuroViolet else NeuroOutline,
                        RoundedCornerShape(50)
                    )
                    .testTag("status_banner_pill")
            ) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeuroTextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
