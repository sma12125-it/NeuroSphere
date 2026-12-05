package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.ai.model.AiCapability
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AiProviderType
import com.example.ai.model.AuthMethod
import com.example.ai.model.ConnectionStatus
import com.example.ai.model.PricingTier
import com.example.ai.provider.EndpointValidationResult
import com.example.ai.provider.EndpointValidator
import com.example.ui.theme.NeuroCyan
import com.example.ui.theme.NeuroError
import com.example.ui.theme.NeuroOutline
import com.example.ui.theme.NeuroOutlineSubtle
import com.example.ui.theme.NeuroSurface
import com.example.ui.theme.NeuroSurfaceElevated
import com.example.ui.theme.NeuroTextPrimary
import com.example.ui.theme.NeuroTextSecondary
import com.example.ui.theme.NeuroVoid
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiProviderEditorDialog(
    existing: AiProviderConfig?,
    maskedKeyPreview: String,
    onSave: (config: AiProviderConfig, newApiKey: String?, clearKey: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var providerType by remember(existing) {
        mutableStateOf(existing?.type ?: AiProviderType.OPENAI_COMPATIBLE)
    }
    var name by remember(existing) {
        mutableStateOf(existing?.name ?: "")
    }
    var baseUrl by remember(existing) {
        mutableStateOf(existing?.baseUrl ?: defaultBaseUrlFor(providerType))
    }
    var authMethod by remember(existing) {
        mutableStateOf(existing?.authMethod ?: defaultAuthFor(providerType))
    }
    var customHeaderName by remember(existing) {
        mutableStateOf(existing?.customHeaderName ?: "x-api-key")
    }
    var selectedModelId by remember(existing) {
        mutableStateOf(existing?.selectedModelId ?: "")
    }
    var apiKeyInput by remember { mutableStateOf("") }
    var clearStoredKey by remember { mutableStateOf(false) }
    var selectedCapabilities by remember(existing) {
        mutableStateOf(
            existing?.supportedCapabilities?.ifEmpty { null }
                ?: defaultCapabilitiesFor(providerType)
        )
    }
    var temperature by remember(existing) { mutableFloatStateOf(existing?.temperature ?: 0.7f) }
    var maxTokens by remember(existing) { mutableFloatStateOf((existing?.maxTokens ?: 2048).toFloat()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = NeuroSurface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .border(1.dp, NeuroOutline, RoundedCornerShape(24.dp))
                .testTag("ai_provider_editor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (existing == null) {
                        stringResource(R.string.ai_provider_add_title)
                    } else {
                        stringResource(R.string.ai_provider_edit_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = NeuroTextPrimary
                )

                Text(
                    text = stringResource(R.string.ai_provider_category_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = NeuroTextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiProviderType.entries.forEach { type ->
                        FilterChip(
                            selected = providerType == type,
                            onClick = {
                                providerType = type
                                if (existing == null) {
                                    baseUrl = defaultBaseUrlFor(type)
                                    authMethod = defaultAuthFor(type)
                                    selectedCapabilities = defaultCapabilitiesFor(type)
                                }
                            },
                            label = { Text(type.displayName, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeuroCyan.copy(alpha = 0.2f),
                                selectedLabelColor = NeuroCyan
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ai_provider_name_label)) },
                    placeholder = { Text("e.g., My OpenRouter / Home Ollama") },
                    singleLine = true,
                    colors = editorFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_name_input")
                )

                if (authMethod != AuthMethod.FIREBASE_APP_CHECK) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = {
                            baseUrl = it
                            validationError = null
                        },
                        label = { Text(stringResource(R.string.ai_provider_url_label)) },
                        placeholder = { Text(defaultBaseUrlFor(providerType)) },
                        singleLine = true,
                        colors = editorFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_url_input")
                    )
                }

                if (providerType == AiProviderType.LOCAL_OLLAMA) {
                    Surface(
                        color = NeuroSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.ai_ollama_lan_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeuroTextSecondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.ai_provider_auth_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = NeuroTextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AuthMethod.entries.forEach { method ->
                        FilterChip(
                            selected = authMethod == method,
                            onClick = { authMethod = method },
                            label = { Text(method.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (authMethod == AuthMethod.API_KEY_HEADER) {
                    OutlinedTextField(
                        value = customHeaderName,
                        onValueChange = { customHeaderName = it },
                        label = { Text("Header Name") },
                        singleLine = true,
                        colors = editorFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (authMethod == AuthMethod.BEARER_TOKEN || authMethod == AuthMethod.API_KEY_HEADER) {
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = {
                            apiKeyInput = it
                            if (it.isNotBlank()) clearStoredKey = false
                        },
                        label = { Text(stringResource(R.string.ai_provider_key_label)) },
                        placeholder = {
                            Text(
                                if (existing?.hasStoredKey == true && !clearStoredKey) {
                                    "Stored: $maskedKeyPreview (leave blank to keep)"
                                } else {
                                    "Enter API key (encrypted via Android Keystore)"
                                }
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = editorFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_key_input")
                    )

                    if (existing?.hasStoredKey == true && !clearStoredKey) {
                        OutlinedButton(
                            onClick = { clearStoredKey = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.ai_provider_delete_key), color = NeuroError)
                        }
                    }

                    Text(
                        text = stringResource(R.string.ai_keystore_security_warning),
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroTextSecondary
                    )
                }

                OutlinedTextField(
                    value = selectedModelId,
                    onValueChange = { selectedModelId = it },
                    label = { Text(stringResource(R.string.ai_provider_model_label)) },
                    placeholder = { Text("e.g., llama3.2 or gpt-4o-mini") },
                    singleLine = true,
                    colors = editorFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_model_input")
                )

                val existingModels = existing?.availableModels.orEmpty()
                if (existingModels.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        existingModels.take(8).forEach { model ->
                            FilterChip(
                                selected = selectedModelId == model.id,
                                onClick = { selectedModelId = model.id },
                                label = { Text(model.id, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.ai_provider_capabilities_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = NeuroTextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiCapability.entries.forEach { cap ->
                        val active = cap in selectedCapabilities
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedCapabilities = if (active) {
                                    selectedCapabilities - cap
                                } else {
                                    selectedCapabilities + cap
                                }
                            },
                            label = { Text(cap.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Temperature", style = MaterialTheme.typography.bodyMedium, color = NeuroTextPrimary)
                        Text("${(temperature * 100).roundToInt() / 100f}", style = MaterialTheme.typography.labelSmall, color = NeuroCyan)
                    }
                    Slider(
                        value = temperature,
                        onValueChange = { temperature = it },
                        valueRange = 0f..1.5f,
                        colors = SliderDefaults.colors(thumbColor = NeuroCyan, activeTrackColor = NeuroCyan)
                    )
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Max Output Tokens", style = MaterialTheme.typography.bodyMedium, color = NeuroTextPrimary)
                        Text("${maxTokens.roundToInt()}", style = MaterialTheme.typography.labelSmall, color = NeuroCyan)
                    }
                    Slider(
                        value = maxTokens,
                        onValueChange = { maxTokens = it },
                        valueRange = 256f..8192f,
                        colors = SliderDefaults.colors(thumbColor = NeuroCyan, activeTrackColor = NeuroCyan)
                    )
                }

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroError
                    )
                }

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
                        onClick = {
                            val cleanName = name.trim().ifEmpty { providerType.displayName }
                            val cleanUrl = if (authMethod == AuthMethod.FIREBASE_APP_CHECK) {
                                "firebase://ai-logic"
                            } else {
                                when (val res = EndpointValidator.validate(baseUrl, allowLocalHttp = true)) {
                                    is EndpointValidationResult.Invalid -> {
                                        validationError = res.reason
                                        return@Button
                                    }
                                    is EndpointValidationResult.Valid -> res.normalizedUrl
                                }
                            }

                            val cleanModel = selectedModelId.trim()
                            val modelsList = if (cleanModel.isNotEmpty() && existingModels.none { it.id == cleanModel }) {
                                existingModels + AiModelDescriptor(
                                    id = cleanModel,
                                    displayName = cleanModel,
                                    capabilities = selectedCapabilities,
                                    pricingTier = if (providerType == AiProviderType.LOCAL_OLLAMA) {
                                        PricingTier.LOCAL_FREE
                                    } else {
                                        PricingTier.PAID
                                    }
                                )
                            } else {
                                existingModels
                            }

                            val newConfig = AiProviderConfig(
                                id = existing?.id ?: "prov_${UUID.randomUUID().toString().take(8)}",
                                name = cleanName,
                                type = providerType,
                                baseUrl = cleanUrl,
                                authMethod = authMethod,
                                customHeaderName = customHeaderName.trim(),
                                enabled = existing?.enabled ?: true,
                                isDefault = existing?.isDefault ?: false,
                                selectedModelId = cleanModel,
                                availableModels = modelsList,
                                supportedCapabilities = selectedCapabilities,
                                connectionStatus = existing?.connectionStatus ?: ConnectionStatus.UNTESTED,
                                lastStatusMessage = existing?.lastStatusMessage,
                                usageSummary = existing?.usageSummary,
                                temperature = temperature,
                                maxTokens = maxTokens.roundToInt(),
                                hasStoredKey = existing?.hasStoredKey ?: false
                            )
                            onSave(newConfig, apiKeyInput.takeIf { it.isNotBlank() }, clearStoredKey)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeuroCyan,
                            contentColor = NeuroVoid
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("save_provider_button")
                    ) {
                        Text(stringResource(R.string.ai_provider_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun editorFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = NeuroCyan,
    unfocusedBorderColor = NeuroOutlineSubtle,
    focusedLabelColor = NeuroCyan,
    cursorColor = NeuroCyan,
    focusedTextColor = NeuroTextPrimary,
    unfocusedTextColor = NeuroTextPrimary
)

private fun defaultBaseUrlFor(type: AiProviderType): String = when (type) {
    AiProviderType.GOOGLE_GEMINI -> "firebase://ai-logic"
    AiProviderType.OPENAI_COMPATIBLE -> "https://api.openai.com/v1"
    AiProviderType.LOCAL_OLLAMA -> "http://192.168.1.100:11434"
    AiProviderType.CUSTOM_ENDPOINT -> "https://your-proxy.example.com/v1/chat"
}

private fun defaultAuthFor(type: AiProviderType): AuthMethod = when (type) {
    AiProviderType.GOOGLE_GEMINI -> AuthMethod.FIREBASE_APP_CHECK
    AiProviderType.OPENAI_COMPATIBLE -> AuthMethod.BEARER_TOKEN
    AiProviderType.LOCAL_OLLAMA -> AuthMethod.NONE
    AiProviderType.CUSTOM_ENDPOINT -> AuthMethod.BEARER_TOKEN
}

private fun defaultCapabilitiesFor(type: AiProviderType): Set<AiCapability> = when (type) {
    AiProviderType.GOOGLE_GEMINI -> setOf(
        AiCapability.TEXT_GENERATION,
        AiCapability.REASONING,
        AiCapability.STREAMING,
        AiCapability.MULTIMODAL_VISION,
        AiCapability.STRUCTURED_OUTPUT,
        AiCapability.IMAGE_GENERATION,
        AiCapability.TEXT_TO_SPEECH,
        AiCapability.REALTIME_VOICE
    )
    AiProviderType.OPENAI_COMPATIBLE -> setOf(
        AiCapability.TEXT_GENERATION,
        AiCapability.REASONING,
        AiCapability.STREAMING,
        AiCapability.STRUCTURED_OUTPUT
    )
    AiProviderType.LOCAL_OLLAMA -> setOf(
        AiCapability.TEXT_GENERATION,
        AiCapability.STREAMING,
        AiCapability.STRUCTURED_OUTPUT
    )
    AiProviderType.CUSTOM_ENDPOINT -> setOf(AiCapability.TEXT_GENERATION)
}
