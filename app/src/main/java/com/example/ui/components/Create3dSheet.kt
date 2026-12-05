package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.scene.SceneTurnRecord
import com.example.particle.MotionProfile
import com.example.particle.MotionType
import com.example.particle.PaletteTheme
import com.example.shapes.DepthQualityLevel
import com.example.ui.theme.NeuroCyan
import com.example.ui.theme.NeuroElectricBlue
import com.example.ui.theme.NeuroError
import com.example.ui.theme.NeuroOutline
import com.example.ui.theme.NeuroOutlineSubtle
import com.example.ui.theme.NeuroSurface
import com.example.ui.theme.NeuroSurfaceElevated
import com.example.ui.theme.NeuroTextPrimary
import com.example.ui.theme.NeuroTextSecondary
import com.example.ui.theme.NeuroViolet
import com.example.ui.theme.NeuroVoid

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Create3dSheet(
    activeTitle: String,
    activeQualityLevel: DepthQualityLevel,
    activeMotionProfile: MotionProfile,
    activeProviderSummary: String,
    isGenerating3D: Boolean,
    generationStage: String?,
    generationError: String?,
    pendingPhotoBitmap: Bitmap?,
    isInterpretingScene: Boolean,
    sceneHistory: List<SceneTurnRecord>,
    onGeneratePrompt: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onReconstructPhoto: (useAiDepthAssist: Boolean) -> Unit,
    onClearPendingPhoto: () -> Unit,
    onExecuteSceneCommand: (String) -> Unit,
    onClearSceneHistory: () -> Unit,
    onApplyManualMotion: (MotionType, PaletteTheme?) -> Unit,
    onSaveCurrentToLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var promptText by remember { mutableStateOf("") }
    var sceneText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NeuroSurface,
        contentColor = NeuroTextPrimary,
        modifier = Modifier.testTag("create_3d_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.create3d_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = NeuroTextPrimary
                )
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

            // Active Object Info + Save CTA
            Surface(
                color = NeuroSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, NeuroOutline, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(activeTitle, style = MaterialTheme.typography.titleMedium, color = NeuroTextPrimary)
                        Text(
                            text = "${activeQualityLevel.badgeTitle} • ${activeMotionProfile.motionType.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeuroCyan
                        )
                        Text(
                            text = activeProviderSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = NeuroTextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onSaveCurrentToLibrary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("create3d_save_current_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkAdd,
                            contentDescription = null,
                            tint = NeuroCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.create3d_save_current), color = NeuroTextPrimary)
                    }
                }
            }

            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = NeuroSurfaceElevated,
                contentColor = NeuroCyan,
                modifier = Modifier.clip(RoundedCornerShape(14.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.create3d_tab_prompt)) },
                    modifier = Modifier.testTag("tab_create_prompt")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.create3d_tab_photo)) },
                    modifier = Modifier.testTag("tab_create_photo")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.create3d_tab_scene)) },
                    modifier = Modifier.testTag("tab_create_scene")
                )
            }

            if (isGenerating3D) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = NeuroCyan,
                        trackColor = NeuroSurfaceElevated
                    )
                    Text(
                        text = generationStage ?: "Synthesizing 3D particle sculpture…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroCyan
                    )
                }
            }

            if (generationError != null) {
                Surface(
                    color = NeuroError.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NeuroError.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = generationError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroError,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    // Tab 1: AI Prompt-to-3D
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = { Text(stringResource(R.string.create3d_prompt_label)) },
                        placeholder = { Text("Glowing crystal butterfly") },
                        minLines = 2,
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeuroCyan,
                            unfocusedBorderColor = NeuroOutlineSubtle,
                            focusedTextColor = NeuroTextPrimary,
                            unfocusedTextColor = NeuroTextPrimary,
                            cursorColor = NeuroCyan
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create3d_prompt_input")
                    )

                    val examples = listOf(
                        "Glowing butterfly",
                        "Beating crystal heart",
                        "Saturn rings",
                        "Bioluminescent jellyfish"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        examples.forEach { sample ->
                            FilterChip(
                                selected = promptText.equals(sample, ignoreCase = true),
                                onClick = { promptText = sample },
                                label = { Text(sample, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Button(
                        onClick = { onGeneratePrompt(promptText) },
                        enabled = !isGenerating3D && promptText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeuroCyan,
                            contentColor = NeuroVoid
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("generate_3d_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.create3d_generate))
                    }
                }

                1 -> {
                    // Tab 2: Camera / Gallery Photo -> 3D (Zero storage permission + explicit privacy consent)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPickPhoto,
                            enabled = !isGenerating3D,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("pick_photo_button")
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = NeuroCyan)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.create3d_pick_photo), color = NeuroTextPrimary)
                        }
                        OutlinedButton(
                            onClick = onTakePhoto,
                            enabled = !isGenerating3D,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("take_photo_button")
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, tint = NeuroViolet)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.create3d_take_photo), color = NeuroTextPrimary)
                        }
                    }

                    Text(
                        text = stringResource(R.string.create3d_photo_privacy_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroTextSecondary
                    )

                    if (pendingPhotoBitmap != null) {
                        Image(
                            bitmap = pendingPhotoBitmap.asImageBitmap(),
                            contentDescription = "Selected photo preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, NeuroOutline, RoundedCornerShape(16.dp))
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onReconstructPhoto(false) },
                                enabled = !isGenerating3D,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeuroElectricBlue,
                                    contentColor = NeuroTextPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("photo_local_reconstruct_button")
                            ) {
                                Text(stringResource(R.string.create3d_photo_local))
                            }
                            Button(
                                onClick = { onReconstructPhoto(true) },
                                enabled = !isGenerating3D,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeuroCyan,
                                    contentColor = NeuroVoid
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("photo_ai_reconstruct_button")
                            ) {
                                Text(stringResource(R.string.create3d_photo_ai))
                            }
                            TextButton(
                                onClick = onClearPendingPhoto,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Clear Photo", color = NeuroTextSecondary)
                            }
                        }
                    }
                }

                else -> {
                    // Tab 3: Natural-Language Scene Control + Motion/Palette Tuning
                    OutlinedTextField(
                        value = sceneText,
                        onValueChange = { sceneText = it },
                        label = { Text(stringResource(R.string.scene_control_label)) },
                        placeholder = { Text("Make particles smaller and change color to gold") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeuroCyan,
                            unfocusedBorderColor = NeuroOutlineSubtle,
                            focusedTextColor = NeuroTextPrimary,
                            unfocusedTextColor = NeuroTextPrimary,
                            cursorColor = NeuroCyan
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scene_control_input")
                    )

                    val quickCommands = listOf(
                        "Make particles smaller",
                        "Change color to gold",
                        "Flap wings faster",
                        "Pure black background",
                        "Disperse"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickCommands.forEach { cmd ->
                            FilterChip(
                                selected = false,
                                onClick = { sceneText = cmd },
                                label = { Text(cmd, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onExecuteSceneCommand(sceneText)
                                sceneText = ""
                            },
                            enabled = !isInterpretingScene && sceneText.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeuroCyan,
                                contentColor = NeuroVoid
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("scene_control_apply_button")
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.scene_control_apply))
                        }
                        OutlinedButton(
                            onClick = onClearSceneHistory,
                            enabled = sceneHistory.isNotEmpty(),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(stringResource(R.string.scene_control_clear), color = NeuroTextSecondary)
                        }
                    }

                    Text("Motion Style", style = MaterialTheme.typography.labelLarge, color = NeuroTextSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MotionType.entries.forEach { m ->
                            FilterChip(
                                selected = activeMotionProfile.motionType == m,
                                onClick = { onApplyManualMotion(m, null) },
                                label = { Text(m.displayName, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeuroViolet.copy(alpha = 0.25f),
                                    selectedLabelColor = NeuroCyan
                                )
                            )
                        }
                    }

                    Text("Palette Theme", style = MaterialTheme.typography.labelLarge, color = NeuroTextSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaletteTheme.entries.forEach { pal ->
                            FilterChip(
                                selected = activeMotionProfile.paletteHint == pal,
                                onClick = { onApplyManualMotion(activeMotionProfile.motionType, pal) },
                                label = { Text(pal.displayName, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeuroCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = NeuroCyan
                                )
                            )
                        }
                    }

                    if (sceneHistory.isNotEmpty()) {
                        Text("Recent Scene Context", style = MaterialTheme.typography.labelLarge, color = NeuroTextSecondary)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            sceneHistory.takeLast(4).reversed().forEach { rec ->
                                Text(
                                    text = "• \"${rec.prompt}\" → ${rec.summary}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NeuroTextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
