package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.avatar.AvatarState
import com.example.avatar.LivingAvatarSignal
import com.example.ui.theme.NeuroCyan
import com.example.ui.theme.NeuroElectricBlue
import com.example.ui.theme.NeuroError
import com.example.ui.theme.NeuroOutline
import com.example.ui.theme.NeuroOutlineSubtle
import com.example.ui.theme.NeuroSuccess
import com.example.ui.theme.NeuroSurface
import com.example.ui.theme.NeuroSurfaceElevated
import com.example.ui.theme.NeuroTextPrimary
import com.example.ui.theme.NeuroTextSecondary
import com.example.ui.theme.NeuroViolet
import com.example.ui.theme.NeuroVoid
import com.example.voice.ConversationLanguage
import com.example.voice.ConversationMessage
import com.example.voice.ConversationUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiConversationSheet(
    conversation: ConversationUiState,
    avatarSignal: LivingAvatarSignal,
    onSendMessage: (String) -> Unit,
    onStartLiveVoice: () -> Unit,
    onStopLiveVoice: () -> Unit,
    onToggleMuteMic: () -> Unit,
    onInterrupt: () -> Unit,
    onSelectLanguage: (ConversationLanguage) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onClearConversation: () -> Unit,
    onDismissError: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(conversation.messages.size) {
        if (conversation.messages.isNotEmpty()) {
            listState.animateScrollToItem(conversation.messages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NeuroSurface,
        contentColor = NeuroTextPrimary,
        modifier = Modifier.testTag("ai_conversation_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Avatar State
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.convo_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = NeuroTextPrimary
                    )
                    Text(
                        text = "${conversation.sessionMode.label} • ${avatarSignal.state.label}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroTextSecondary
                    )
                }
                IconButton(
                    onClick = onClearConversation,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("convo_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = stringResource(R.string.convo_clear),
                        tint = NeuroTextSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.settings_close),
                        tint = NeuroTextSecondary
                    )
                }
            }

            // Living Avatar Acoustic Telemetry Strip
            Surface(
                color = NeuroSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, avatarAccentColor(avatarSignal.state).copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(avatarAccentColor(avatarSignal.state))
                    )
                    Text(
                        text = "Avatar: ${avatarSignal.state.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = NeuroTextPrimary
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "Wave ${(avatarSignal.speechEnvelope * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroCyan
                    )
                }
            }

            // Live Voice Control Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (conversation.isVoiceSessionActive) onStopLiveVoice() else onStartLiveVoice()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (conversation.isVoiceSessionActive) NeuroError else NeuroCyan,
                        contentColor = NeuroVoid
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("live_voice_toggle_button")
                ) {
                    Icon(
                        imageVector = if (conversation.isVoiceSessionActive) {
                            Icons.Outlined.StopCircle
                        } else {
                            Icons.Rounded.GraphicEq
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (conversation.isVoiceSessionActive) R.string.convo_stop_live else R.string.convo_start_live
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (conversation.isVoiceSessionActive) {
                    OutlinedButton(
                        onClick = onToggleMuteMic,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("convo_mute_button")
                    ) {
                        Icon(
                            imageVector = if (conversation.isMicMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                            contentDescription = stringResource(
                                if (conversation.isMicMuted) R.string.convo_unmute_mic else R.string.convo_mute_mic
                            ),
                            tint = if (conversation.isMicMuted) NeuroError else NeuroCyan
                        )
                    }
                }

                val canInterrupt = avatarSignal.state == AvatarState.SPEAKING ||
                    avatarSignal.state == AvatarState.THINKING ||
                    conversation.isProcessingText
                OutlinedButton(
                    onClick = onInterrupt,
                    enabled = canInterrupt,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("convo_interrupt_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PanTool,
                        contentDescription = stringResource(R.string.convo_interrupt),
                        tint = if (canInterrupt) NeuroViolet else NeuroTextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.convo_interrupt),
                        color = if (canInterrupt) NeuroTextPrimary else NeuroTextSecondary.copy(alpha = 0.4f)
                    )
                }
            }

            // Language & Auto-Speak row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConversationLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = conversation.language == lang,
                        onClick = { onSelectLanguage(lang) },
                        label = { Text(lang.displayName, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeuroElectricBlue.copy(alpha = 0.25f),
                            selectedLabelColor = NeuroCyan
                        ),
                        modifier = Modifier.testTag("lang_chip_${lang.name.lowercase()}")
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Speak",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuroTextSecondary
                )
                Switch(
                    checked = conversation.ttsAutoSpeakReplies,
                    onCheckedChange = onToggleAutoSpeak,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = NeuroVoid,
                        checkedTrackColor = NeuroCyan
                    ),
                    modifier = Modifier.testTag("convo_autospeak_switch")
                )
            }

            // Live transcripts if active
            if (conversation.liveInputTranscript.isNotBlank() || conversation.liveOutputTranscript.isNotBlank()) {
                Surface(
                    color = NeuroSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NeuroOutline, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (conversation.liveInputTranscript.isNotBlank()) {
                            Text(
                                text = "You: ${conversation.liveInputTranscript}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NeuroCyan
                            )
                        }
                        if (conversation.liveOutputTranscript.isNotBlank()) {
                            Text(
                                text = "AI: ${conversation.liveOutputTranscript}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NeuroTextPrimary
                            )
                        }
                    }
                }
            }

            // Error display
            if (conversation.errorMessage != null) {
                Surface(
                    color = NeuroError.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NeuroError.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = conversation.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeuroError,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissError) {
                            Text("OK", color = NeuroTextPrimary)
                        }
                    }
                }
            }

            // Conversation messages list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (conversation.messages.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.convo_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeuroTextSecondary,
                            modifier = Modifier.padding(vertical = 18.dp)
                        )
                    }
                }
                items(conversation.messages, key = { it.id }) { msg ->
                    ConversationBubble(msg = msg)
                }
            }

            if (conversation.isProcessingText) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = NeuroCyan,
                    trackColor = NeuroSurfaceElevated
                )
            }

            // Text Composer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(stringResource(R.string.convo_input_hint)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeuroCyan,
                        unfocusedBorderColor = NeuroOutlineSubtle,
                        focusedTextColor = NeuroTextPrimary,
                        unfocusedTextColor = NeuroTextPrimary,
                        cursorColor = NeuroCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("convo_text_input")
                )
                IconButton(
                    onClick = {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendMessage(trimmed)
                            inputText = ""
                        }
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(NeuroCyan)
                        .testTag("convo_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send",
                        tint = NeuroVoid
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationBubble(msg: ConversationMessage) {
    val bg = if (msg.isUser) NeuroElectricBlue.copy(alpha = 0.22f) else NeuroSurfaceElevated
    val border = if (msg.isUser) NeuroElectricBlue.copy(alpha = 0.5f) else NeuroOutlineSubtle

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (msg.isUser) "You" else "NeuroSphere AI",
                style = MaterialTheme.typography.labelSmall,
                color = if (msg.isUser) NeuroCyan else NeuroViolet
            )
            if (msg.providerLabel.isNotBlank()) {
                Text(
                    text = msg.providerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuroTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = if (msg.text.isBlank() && msg.isStreaming) "Thinking…" else msg.text,
            style = MaterialTheme.typography.bodyMedium,
            color = NeuroTextPrimary
        )
    }
}

private fun avatarAccentColor(state: AvatarState) = when (state) {
    AvatarState.IDLE -> NeuroCyan
    AvatarState.LISTENING -> NeuroSuccess
    AvatarState.THINKING -> NeuroViolet
    AvatarState.SPEAKING -> NeuroCyan
    AvatarState.INTERRUPTED -> NeuroElectricBlue
    AvatarState.ERROR -> NeuroError
}
