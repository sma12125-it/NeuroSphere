package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Cyclone
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.particle.QualityPreset
import com.example.particle.TouchMode
import com.example.settings.NeuroSettings
import com.example.shapes.ShapeType
import com.example.ui.theme.NeuroCyan
import com.example.ui.theme.NeuroElectricBlue
import com.example.ui.theme.NeuroGlass
import com.example.ui.theme.NeuroOutline
import com.example.ui.theme.NeuroOutlineSubtle
import com.example.ui.theme.NeuroSurface
import com.example.ui.theme.NeuroSurfaceElevated
import com.example.ui.theme.NeuroTextPrimary
import com.example.ui.theme.NeuroTextSecondary
import com.example.ui.theme.NeuroViolet
import com.example.ui.theme.NeuroVoid
import kotlin.math.roundToInt

@Composable
fun ShapeSelectionPanel(
    visible: Boolean,
    currentShape: ShapeType,
    onSelectShape: (ShapeType) -> Unit,
    onOpenTextInput: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Surface(
            color = NeuroGlass,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .border(1.dp, NeuroOutline, RoundedCornerShape(24.dp))
                .testTag("shape_selection_panel")
        ) {
            Column(modifier = Modifier.padding(vertical = 14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.shapes_sheet_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = NeuroTextPrimary
                        )
                        Text(
                            text = stringResource(R.string.shapes_sheet_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeuroTextSecondary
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

                Spacer(modifier = Modifier.height(10.dp))

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(ShapeType.entries) { shape ->
                        val selected = shape == currentShape
                        ShapeCard(
                            shape = shape,
                            selected = selected,
                            onClick = {
                                if (shape == ShapeType.TEXT_3D) {
                                    onOpenTextInput()
                                } else {
                                    onSelectShape(shape)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapeCard(
    shape: ShapeType,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) NeuroCyan.copy(alpha = 0.14f) else NeuroSurfaceElevated.copy(alpha = 0.85f)
    val border = if (selected) NeuroCyan else NeuroOutlineSubtle
    Column(
        modifier = Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag("shape_card_${shape.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = shapeIcon(shape),
            contentDescription = stringResource(shape.titleResId),
            tint = if (selected) NeuroCyan else NeuroTextPrimary,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = stringResource(shape.titleResId),
            style = MaterialTheme.typography.labelLarge,
            color = NeuroTextPrimary,
            maxLines = 1
        )
        Text(
            text = stringResource(shape.descResId),
            style = MaterialTheme.typography.bodyMedium,
            color = NeuroTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun shapeIcon(shape: ShapeType): ImageVector = when (shape) {
    ShapeType.BRAIN -> Icons.Outlined.Psychology
    ShapeType.SPHERE -> Icons.Outlined.Public
    ShapeType.TORUS -> Icons.Outlined.AllInclusive
    ShapeType.DNA_HELIX -> Icons.Outlined.Hub
    ShapeType.HUMAN_FACE -> Icons.Outlined.Face
    ShapeType.SPIRAL -> Icons.Outlined.Cyclone
    ShapeType.TEXT_3D -> Icons.Outlined.TextFields
    ShapeType.GALAXY -> Icons.Outlined.Grain
}

@Composable
fun TouchModePanel(
    visible: Boolean,
    currentMode: TouchMode,
    onSelectMode: (TouchMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Surface(
            color = NeuroGlass,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .border(1.dp, NeuroOutline, RoundedCornerShape(22.dp))
                .testTag("touch_mode_panel")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.touch_mode_title),
                        style = MaterialTheme.typography.titleMedium,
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TouchMode.entries.forEach { mode ->
                        val label = when (mode) {
                            TouchMode.REPEL -> stringResource(R.string.touch_mode_repel)
                            TouchMode.ATTRACT -> stringResource(R.string.touch_mode_attract)
                            TouchMode.VORTEX -> stringResource(R.string.touch_mode_vortex)
                            TouchMode.ORBIT -> "Orbit"
                        }
                        FilterChip(
                            selected = mode == currentMode,
                            onClick = { onSelectMode(mode) },
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeuroElectricBlue.copy(alpha = 0.25f),
                                selectedLabelColor = NeuroCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("touch_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.touch_gesture_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuroTextSecondary
                )
            }
        }
    }
}

@Composable
fun CustomTextDialog(
    initialText: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var textValue by remember(initialText) { mutableStateOf(initialText) }
    val presets = listOf("NEURO", "COSMOS", "SYNAPSE", "3D AI")

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = NeuroSurface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .border(1.dp, NeuroOutline, RoundedCornerShape(24.dp))
                .testTag("custom_text_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.text_panel_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = NeuroTextPrimary
                )

                OutlinedTextField(
                    value = textValue,
                    onValueChange = { if (it.length <= 24) textValue = it },
                    label = { Text(stringResource(R.string.text_input_label)) },
                    placeholder = { Text(stringResource(R.string.text_input_placeholder)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeuroCyan,
                        unfocusedBorderColor = NeuroOutlineSubtle,
                        focusedLabelColor = NeuroCyan,
                        cursorColor = NeuroCyan,
                        focusedTextColor = NeuroTextPrimary,
                        unfocusedTextColor = NeuroTextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_text_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = textValue.equals(preset, ignoreCase = true),
                            onClick = { textValue = preset },
                            label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("text_preset_$preset")
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.text_rtl_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuroTextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.text_cancel), color = NeuroTextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onApply(textValue) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeuroCyan,
                            contentColor = NeuroVoid
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("synthesize_text_button")
                    ) {
                        Text(stringResource(R.string.text_apply))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: NeuroSettings,
    configuredProvidersCount: Int,
    onOpenAiProviders: () -> Unit,
    onSelectPreset: (QualityPreset) -> Unit,
    onUpdateSettings: ((NeuroSettings) -> NeuroSettings) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NeuroSurface,
        contentColor = NeuroTextPrimary,
        modifier = Modifier.testTag("settings_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = NeuroTextPrimary
                )
                TextButton(
                    onClick = onResetDefaults,
                    modifier = Modifier.testTag("settings_reset_button")
                ) {
                    Text(stringResource(R.string.settings_reset_defaults), color = NeuroCyan)
                }
            }

            // AI Providers entry card
            Surface(
                color = NeuroSurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, NeuroCyan.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenAiProviders)
                    .testTag("open_ai_providers_card")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = NeuroCyan,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_ai_providers_entry),
                            style = MaterialTheme.typography.titleMedium,
                            color = NeuroTextPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_ai_providers_summary),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeuroTextSecondary
                        )
                    }
                    Text(
                        text = "$configuredProvidersCount",
                        style = MaterialTheme.typography.labelLarge,
                        color = NeuroCyan
                    )
                }
            }

            // Quality Presets
            Text(
                text = stringResource(R.string.settings_quality_preset),
                style = MaterialTheme.typography.labelLarge,
                color = NeuroTextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QualityPreset.entries.forEach { preset ->
                    val label = when (preset) {
                        QualityPreset.LOW -> stringResource(R.string.preset_low)
                        QualityPreset.BALANCED -> stringResource(R.string.preset_balanced)
                        QualityPreset.HIGH -> stringResource(R.string.preset_high)
                        QualityPreset.ULTRA -> stringResource(R.string.preset_ultra)
                    }
                    FilterChip(
                        selected = settings.qualityPreset == preset,
                        onClick = { onSelectPreset(preset) },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeuroCyan.copy(alpha = 0.22f),
                            selectedLabelColor = NeuroCyan
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preset_chip_${preset.name.lowercase()}")
                    )
                }
            }
            Text(
                text = when (settings.qualityPreset) {
                    QualityPreset.LOW -> stringResource(R.string.preset_low_desc)
                    QualityPreset.BALANCED -> stringResource(R.string.preset_balanced_desc)
                    QualityPreset.HIGH -> stringResource(R.string.preset_high_desc)
                    QualityPreset.ULTRA -> stringResource(R.string.preset_ultra_desc)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = NeuroTextSecondary
            )

            Text(
                text = stringResource(R.string.settings_background_theme),
                style = MaterialTheme.typography.labelLarge,
                color = NeuroTextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val bgThemes = listOf("Cosmic", "Obsidian", "Violet", "Black")
                bgThemes.forEachIndexed { idx, title ->
                    FilterChip(
                        selected = settings.backgroundTheme == idx,
                        onClick = { onUpdateSettings { it.copy(backgroundTheme = idx) } },
                        label = { Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeuroElectricBlue.copy(alpha = 0.25f),
                            selectedLabelColor = NeuroCyan
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("bg_theme_chip_$idx")
                    )
                }
            }

            SettingSliderRow(
                label = stringResource(R.string.settings_particle_density),
                value = settings.particleDensity,
                valueRange = 0.45f..1.15f,
                displayValue = "${(settings.particleDensity * 100).roundToInt()}%",
                onValueChange = { v -> onUpdateSettings { it.copy(particleDensity = v) } }
            )
            SettingSliderRow(
                label = stringResource(R.string.settings_particle_size),
                value = settings.particleSize,
                valueRange = 0.5f..1.8f,
                displayValue = "${((settings.particleSize * 10).roundToInt() / 10f)}x",
                onValueChange = { v -> onUpdateSettings { it.copy(particleSize = v) } }
            )
            SettingSliderRow(
                label = stringResource(R.string.settings_animation_speed),
                value = settings.animationSpeed,
                valueRange = 0.35f..2.2f,
                displayValue = "${((settings.animationSpeed * 10).roundToInt() / 10f)}x",
                onValueChange = { v -> onUpdateSettings { it.copy(animationSpeed = v) } }
            )
            SettingSliderRow(
                label = stringResource(R.string.settings_glow_intensity),
                value = settings.glowIntensity,
                valueRange = 0.3f..1.8f,
                displayValue = "${(settings.glowIntensity * 100).roundToInt()}%",
                onValueChange = { v -> onUpdateSettings { it.copy(glowIntensity = v) } }
            )
            SettingSliderRow(
                label = stringResource(R.string.settings_interaction_sensitivity),
                value = settings.interactionSensitivity,
                valueRange = 0.4f..2.0f,
                displayValue = "${((settings.interactionSensitivity * 10).roundToInt() / 10f)}x",
                onValueChange = { v -> onUpdateSettings { it.copy(interactionSensitivity = v) } }
            )
            SettingSliderRow(
                label = stringResource(R.string.settings_audio_sensitivity),
                value = settings.audioSensitivity,
                valueRange = 0.4f..2.2f,
                displayValue = "${((settings.audioSensitivity * 10).roundToInt() / 10f)}x",
                onValueChange = { v -> onUpdateSettings { it.copy(audioSensitivity = v) } }
            )

            SettingToggleRow(
                label = stringResource(R.string.settings_connection_lines),
                checked = settings.connectionLinesEnabled,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(connectionLinesEnabled = checked) }
                },
                testTag = "toggle_connection_lines"
            )
            if (settings.connectionLinesEnabled) {
                SettingSliderRow(
                    label = stringResource(R.string.settings_connection_density),
                    value = settings.connectionDensity,
                    valueRange = 0.2f..1.5f,
                    displayValue = "${(settings.connectionDensity * 100).roundToInt()}%",
                    onValueChange = { v -> onUpdateSettings { it.copy(connectionDensity = v) } }
                )
                SettingSliderRow(
                    label = stringResource(R.string.settings_connection_distance),
                    value = settings.connectionDistance,
                    valueRange = 0.12f..0.42f,
                    displayValue = "${((settings.connectionDistance * 100).roundToInt() / 100f)}",
                    onValueChange = { v -> onUpdateSettings { it.copy(connectionDistance = v) } }
                )
                SettingSliderRow(
                    label = stringResource(R.string.settings_connection_brightness),
                    value = settings.connectionBrightness,
                    valueRange = 0.2f..1.8f,
                    displayValue = "${(settings.connectionBrightness * 100).roundToInt()}%",
                    onValueChange = { v -> onUpdateSettings { it.copy(connectionBrightness = v) } }
                )
                SettingToggleRow(
                    label = stringResource(R.string.settings_connection_animated),
                    checked = settings.connectionAnimationEnabled,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(connectionAnimationEnabled = checked) }
                    },
                    testTag = "toggle_connection_animated"
                )
            }
            SettingToggleRow(
                label = stringResource(R.string.settings_neural_speech_waves),
                checked = settings.neuralSpeechWavesEnabled,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(neuralSpeechWavesEnabled = checked) }
                },
                testTag = "toggle_neural_speech_waves"
            )
            SettingToggleRow(
                label = stringResource(R.string.settings_auto_rotation),
                checked = settings.autoRotationEnabled,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(autoRotationEnabled = checked) }
                },
                testTag = "toggle_auto_rotation"
            )
            SettingToggleRow(
                label = stringResource(R.string.settings_adaptive_fps),
                checked = settings.adaptiveFpsEnabled,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(adaptiveFpsEnabled = checked) }
                },
                testTag = "toggle_adaptive_fps"
            )

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
            ) {
                Text(stringResource(R.string.settings_close), color = NeuroTextPrimary)
            }
        }
    }
}

@Composable
private fun SettingSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: String,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = NeuroTextPrimary)
            Text(displayValue, style = MaterialTheme.typography.labelSmall, color = NeuroCyan)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = NeuroCyan,
                activeTrackColor = NeuroCyan,
                inactiveTrackColor = NeuroOutlineSubtle
            )
        )
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = NeuroTextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NeuroVoid,
                checkedTrackColor = NeuroCyan,
                uncheckedThumbColor = NeuroTextSecondary,
                uncheckedTrackColor = NeuroSurfaceElevated
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
