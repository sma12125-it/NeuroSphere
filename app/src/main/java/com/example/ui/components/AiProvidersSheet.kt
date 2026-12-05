package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AiTask
import com.example.ai.model.AuthMethod
import com.example.ai.model.ConnectionStatus
import com.example.ai.model.DiscoveryCatalogEntry
import com.example.ai.model.PricingTier
import com.example.ai.model.TaskResolution
import com.example.ai.registry.AiRegistrySnapshot
import com.example.ai.registry.FreeModelCatalog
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiProvidersSheet(
    snapshot: AiRegistrySnapshot,
    testingProviderId: String?,
    resolveTask: (AiTask) -> TaskResolution,
    getMaskedKeyPreview: (String) -> String,
    onTestConnection: (String) -> Unit,
    onSaveProvider: (AiProviderConfig, String?, Boolean) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onSetDefault: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onAssignTask: (AiTask, String, String) -> Unit,
    onAddFromCatalog: (DiscoveryCatalogEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NeuroSurface,
        contentColor = NeuroTextPrimary,
        modifier = Modifier.testTag("ai_providers_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_providers_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = NeuroTextPrimary
                    )
                    Text(
                        text = stringResource(R.string.ai_providers_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroTextSecondary
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.settings_close), color = NeuroCyan)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = NeuroSurface,
                contentColor = NeuroCyan
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Providers") },
                    modifier = Modifier.testTag("ai_tab_providers")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Task Models") },
                    modifier = Modifier.testTag("ai_tab_tasks")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Free & Local") },
                    modifier = Modifier.testTag("ai_tab_discovery")
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> ProvidersListTab(
                        providers = snapshot.providers,
                        testingProviderId = testingProviderId,
                        getMaskedKeyPreview = getMaskedKeyPreview,
                        onAddNew = { showCreateDialog = true },
                        onTest = onTestConnection,
                        onEdit = { editingProvider = it },
                        onDelete = onDeleteProvider,
                        onSetDefault = onSetDefault,
                        onToggleEnabled = onToggleEnabled
                    )

                    1 -> TaskRoutingTab(
                        snapshot = snapshot,
                        resolveTask = resolveTask,
                        onAssignTask = onAssignTask
                    )

                    2 -> DiscoveryCatalogTab(
                        onAddEntry = { entry ->
                            onAddFromCatalog(entry)
                            selectedTab = 0
                        }
                    )
                }
            }
        }
    }

    if (showCreateDialog || editingProvider != null) {
        val target = editingProvider
        AiProviderEditorDialog(
            existing = target,
            maskedKeyPreview = target?.let { getMaskedKeyPreview(it.id) } ?: "Not set",
            onSave = { config, key, clearKey ->
                onSaveProvider(config, key, clearKey)
                showCreateDialog = false
                editingProvider = null
            },
            onDismiss = {
                showCreateDialog = false
                editingProvider = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvidersListTab(
    providers: List<AiProviderConfig>,
    testingProviderId: String?,
    getMaskedKeyPreview: (String) -> String,
    onAddNew: () -> Unit,
    onTest: (String) -> Unit,
    onEdit: (AiProviderConfig) -> Unit,
    onDelete: (String) -> Unit,
    onSetDefault: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit
) {
    Button(
        onClick = onAddNew,
        colors = ButtonDefaults.buttonColors(containerColor = NeuroCyan, contentColor = NeuroVoid),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("add_provider_button")
    ) {
        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.ai_provider_add_title))
    }

    providers.forEach { provider ->
        val statusColor = when (provider.connectionStatus) {
            ConnectionStatus.CONNECTED -> NeuroSuccess
            ConnectionStatus.ERROR -> NeuroError
            ConnectionStatus.UNTESTED -> NeuroCyan
            ConnectionStatus.UNCONFIGURED -> NeuroTextSecondary
        }

        Surface(
            color = NeuroSurfaceElevated,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (provider.isDefault) NeuroCyan.copy(alpha = 0.65f) else NeuroOutlineSubtle,
                    RoundedCornerShape(18.dp)
                )
                .testTag("provider_card_${provider.id}")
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
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Column {
                            Text(
                                text = provider.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = NeuroTextPrimary
                            )
                            Text(
                                text = "${provider.type.displayName} • ${provider.connectionStatus.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onSetDefault(provider.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (provider.isDefault) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Default provider",
                                tint = if (provider.isDefault) NeuroCyan else NeuroTextSecondary
                            )
                        }
                        Switch(
                            checked = provider.enabled,
                            onCheckedChange = { onToggleEnabled(provider.id, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = NeuroVoid,
                                checkedTrackColor = NeuroCyan
                            )
                        )
                    }
                }

                Text(
                    text = "Model: ${provider.selectedModelId.ifBlank { "Auto / None" }} • Key: ${
                        when (provider.authMethod) {
                            AuthMethod.FIREBASE_APP_CHECK -> "App Check Managed"
                            AuthMethod.NONE -> "Not required"
                            else -> getMaskedKeyPreview(provider.id)
                        }
                    }",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeuroTextSecondary
                )

                if (!provider.lastStatusMessage.isNullOrBlank()) {
                    Text(
                        text = provider.lastStatusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (provider.connectionStatus == ConnectionStatus.ERROR) NeuroError else NeuroTextSecondary
                    )
                }

                if (!provider.usageSummary.isNullOrBlank()) {
                    Text(
                        text = provider.usageSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroCyan.copy(alpha = 0.85f)
                    )
                }

                val caps = provider.effectiveCapabilities()
                if (caps.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        caps.forEach { cap ->
                            Surface(
                                color = Color.White.copy(alpha = 0.06f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = cap.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeuroTextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isTesting = testingProviderId == provider.id
                    OutlinedButton(
                        onClick = { onTest(provider.id) },
                        enabled = !isTesting,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("test_provider_${provider.id}")
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = NeuroCyan
                            )
                        } else {
                            Icon(
                                Icons.Outlined.NetworkCheck,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isTesting) "Testing..." else "Test")
                    }

                    IconButton(
                        onClick = { onEdit(provider) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit provider", tint = NeuroTextPrimary)
                    }

                    if (providers.size > 1) {
                        IconButton(
                            onClick = { onDelete(provider.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete provider", tint = NeuroError)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskRoutingTab(
    snapshot: AiRegistrySnapshot,
    resolveTask: (AiTask) -> TaskResolution,
    onAssignTask: (AiTask, String, String) -> Unit
) {
    Text(
        text = stringResource(R.string.ai_task_routing_note),
        style = MaterialTheme.typography.bodyMedium,
        color = NeuroTextSecondary
    )

    AiTask.entries.forEach { task ->
        val resolution = resolveTask(task)
        Surface(
            color = NeuroSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeuroOutlineSubtle, RoundedCornerShape(16.dp))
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
                        text = task.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = NeuroTextPrimary
                    )
                    Text(
                        text = task.requiredCapability.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroCyan
                    )
                }

                when (resolution) {
                    is TaskResolution.Resolved -> {
                        Text(
                            text = "Active: ${resolution.provider.name} → ${resolution.modelId}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeuroSuccess
                        )
                    }
                    is TaskResolution.Incompatible -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = NeuroError,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = resolution.reason,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NeuroError
                            )
                        }
                    }
                }

                val compatibleProviders = snapshot.providers.filter { it.supportsTask(task) }
                if (compatibleProviders.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        compatibleProviders.forEach { provider ->
                            val matchingModels = provider.availableModels.filter {
                                it.capabilities.contains(task.requiredCapability)
                            }
                            val targetModel = matchingModels.firstOrNull()?.id ?: provider.selectedModelId
                            val isSelected = (resolution as? TaskResolution.Resolved)?.provider?.id == provider.id
                            FilterChip(
                                selected = isSelected,
                                onClick = { onAssignTask(task, provider.id, targetModel) },
                                label = {
                                    Text(
                                        "${provider.name.take(18)} ($targetModel)",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeuroElectricBlue.copy(alpha = 0.25f),
                                    selectedLabelColor = NeuroCyan
                                )
                            )
                        }
                    }
                } else {
                    Text(
                        text = "No enabled provider supports ${task.requiredCapability.displayName} yet. Add one in Providers or Free & Local.",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveryCatalogTab(
    onAddEntry: (DiscoveryCatalogEntry) -> Unit
) {
    Surface(
        color = NeuroSurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, NeuroOutline, RoundedCornerShape(14.dp))
    ) {
        Text(
            text = stringResource(R.string.ai_discovery_disclaimer),
            style = MaterialTheme.typography.bodyMedium,
            color = NeuroTextSecondary,
            modifier = Modifier.padding(12.dp)
        )
    }

    FreeModelCatalog.catalogEntries.forEach { entry ->
        val tierColor = when (entry.pricingTier) {
            PricingTier.LOCAL_FREE -> NeuroSuccess
            PricingTier.FREE -> NeuroCyan
            PricingTier.LIMITED_FREE -> NeuroViolet
            PricingTier.PAID -> NeuroTextSecondary
        }

        Surface(
            color = NeuroSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeuroOutlineSubtle, RoundedCornerShape(16.dp))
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
                        text = entry.providerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = NeuroTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = tierColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = entry.pricingTier.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tierColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = entry.quotaDisclaimer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NeuroTextSecondary
                )

                Text(
                    text = "Last verified: ${entry.lastVerifiedDate} • Models: ${
                        entry.recommendedModels.joinToString { it.id }
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuroCyan.copy(alpha = 0.85f)
                )

                OutlinedButton(
                    onClick = { onAddEntry(entry) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Configure ${entry.providerName}", color = NeuroCyan)
                }
            }
        }
    }
}
