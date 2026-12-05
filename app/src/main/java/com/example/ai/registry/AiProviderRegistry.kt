package com.example.ai.registry

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.model.AiCapability
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AiProviderType
import com.example.ai.model.AiTask
import com.example.ai.model.AuthMethod
import com.example.ai.model.ConnectionStatus
import com.example.ai.model.ConnectionTestResult
import com.example.ai.model.DiscoveryCatalogEntry
import com.example.ai.model.PricingTier
import com.example.ai.model.TaskModelAssignment
import com.example.ai.model.TaskResolution
import com.example.ai.provider.AiProviderAdapter
import com.example.ai.provider.AiProviderClientFactory
import com.example.ai.security.SecureCredentialVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.aiRegistryStore: DataStore<Preferences> by preferencesDataStore(
    name = "neurosphere_ai_providers"
)

data class AiRegistrySnapshot(
    val providers: List<AiProviderConfig> = emptyList(),
    val taskAssignments: Map<AiTask, TaskModelAssignment> = emptyMap()
)

/**
 * Modular, DataStore-persisted Multi-Provider Registry + Task Routing Engine.
 * Never persists raw API keys in preferences (keys are delegated to SecureCredentialVault).
 */
class AiProviderRegistry(
    private val context: Context,
    private val vault: SecureCredentialVault = SecureCredentialVault.create(context),
    private val clientFactory: AiProviderClientFactory = AiProviderClientFactory(context.applicationContext)
) {
    private object Keys {
        val PROVIDERS_JSON = stringPreferencesKey("providers_json")
        val TASK_MAP_JSON = stringPreferencesKey("task_assignments_json")
    }

    val registryFlow: Flow<AiRegistrySnapshot> = context.aiRegistryStore.data.map { prefs ->
        val rawProviders = prefs[Keys.PROVIDERS_JSON]
        val providers = if (rawProviders.isNullOrBlank()) {
            defaultProviders()
        } else {
            deserializeProviders(rawProviders)
        }.map { cfg ->
            cfg.copy(hasStoredKey = vault.hasApiKey(cfg.id))
        }

        val rawTasks = prefs[Keys.TASK_MAP_JSON]
        val tasks = if (rawTasks.isNullOrBlank()) {
            defaultTaskAssignments(providers)
        } else {
            deserializeTaskAssignments(rawTasks)
        }
        AiRegistrySnapshot(providers, tasks)
    }

    suspend fun addOrUpdateProvider(
        config: AiProviderConfig,
        newApiKey: String? = null,
        clearExistingKey: Boolean = false
    ) {
        if (clearExistingKey) {
            vault.deleteApiKey(config.id)
        } else if (!newApiKey.isNullOrBlank()) {
            vault.storeApiKey(config.id, newApiKey)
        }

        updateSnapshot { snapshot ->
            val updatedList = snapshot.providers.toMutableList()
            val cleanConfig = config.copy(hasStoredKey = vault.hasApiKey(config.id))
            val existingIdx = updatedList.indexOfFirst { it.id == cleanConfig.id }
            if (existingIdx >= 0) {
                updatedList[existingIdx] = cleanConfig
            } else {
                updatedList.add(cleanConfig)
            }
            if (cleanConfig.isDefault) {
                for (i in updatedList.indices) {
                    if (updatedList[i].id != cleanConfig.id) {
                        updatedList[i] = updatedList[i].copy(isDefault = false)
                    }
                }
            }
            snapshot.copy(providers = updatedList)
        }
    }

    suspend fun deleteProvider(providerId: String) {
        vault.deleteApiKey(providerId)
        updateSnapshot { snapshot ->
            val remaining = snapshot.providers.filterNot { it.id == providerId }.toMutableList()
            if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
                remaining[0] = remaining[0].copy(isDefault = true)
            }
            val cleanedTasks = snapshot.taskAssignments.filterValues { it.providerId != providerId }
            snapshot.copy(providers = remaining, taskAssignments = cleanedTasks)
        }
    }

    suspend fun deleteProviderKey(providerId: String) {
        vault.deleteApiKey(providerId)
        updateSnapshot { snapshot ->
            val updated = snapshot.providers.map {
                if (it.id == providerId) it.copy(hasStoredKey = false) else it
            }
            snapshot.copy(providers = updated)
        }
    }

    suspend fun setDefaultProvider(providerId: String) {
        updateSnapshot { snapshot ->
            val updated = snapshot.providers.map {
                it.copy(isDefault = it.id == providerId)
            }
            snapshot.copy(providers = updated)
        }
    }

    suspend fun setProviderEnabled(providerId: String, enabled: Boolean) {
        updateSnapshot { snapshot ->
            val updated = snapshot.providers.map {
                if (it.id == providerId) it.copy(enabled = enabled) else it
            }
            snapshot.copy(providers = updated)
        }
    }

    suspend fun assignTaskModel(task: AiTask, providerId: String, modelId: String) {
        updateSnapshot { snapshot ->
            val updatedTasks = snapshot.taskAssignments.toMutableMap()
            updatedTasks[task] = TaskModelAssignment(providerId, modelId)
            snapshot.copy(taskAssignments = updatedTasks)
        }
    }

    suspend fun addFromCatalog(entry: DiscoveryCatalogEntry): AiProviderConfig {
        val id = "prov_${entry.id}_${UUID.randomUUID().toString().take(6)}"
        val firstModel = entry.recommendedModels.firstOrNull()
        val caps = entry.recommendedModels.flatMapTo(mutableSetOf()) { it.capabilities }
        val config = AiProviderConfig(
            id = id,
            name = entry.providerName,
            type = entry.providerType,
            baseUrl = entry.baseUrl,
            authMethod = entry.authMethod,
            enabled = true,
            isDefault = false,
            selectedModelId = firstModel?.id.orEmpty(),
            availableModels = entry.recommendedModels,
            supportedCapabilities = caps,
            connectionStatus = if (entry.authMethod == AuthMethod.NONE) ConnectionStatus.UNTESTED else ConnectionStatus.UNCONFIGURED,
            usageSummary = entry.quotaDisclaimer
        )
        addOrUpdateProvider(config)
        return config
    }

    suspend fun testConnection(providerId: String): ConnectionTestResult {
        val snapshot = registryFlow.first()
        val provider = snapshot.providers.firstOrNull { it.id == providerId }
            ?: return ConnectionTestResult(false, ConnectionStatus.ERROR, "Provider not found")

        val apiKey = vault.getApiKey(provider.id)
        val adapter = clientFactory.adapterFor(provider.type)
        val result = adapter.testConnection(provider, apiKey)

        addOrUpdateProvider(
            provider.copy(
                connectionStatus = result.status,
                lastStatusMessage = result.message,
                availableModels = if (result.discoveredModels.isNotEmpty()) result.discoveredModels else provider.availableModels,
                selectedModelId = provider.selectedModelId.ifBlank {
                    result.discoveredModels.firstOrNull()?.id.orEmpty()
                },
                supportedCapabilities = if (result.detectedCapabilities.isNotEmpty()) {
                    result.detectedCapabilities
                } else {
                    provider.supportedCapabilities
                },
                usageSummary = result.usageSummary ?: provider.usageSummary
            )
        )
        return result
    }

    fun getMaskedKeyPreview(providerId: String): String {
        return SecureCredentialVault.maskKeyPreview(vault.getApiKey(providerId))
    }

    suspend fun markGeminiAppCheckStatus(ready: Boolean) {
        updateSnapshot { snapshot ->
            val updated = snapshot.providers.map { p ->
                if (p.type == AiProviderType.GOOGLE_GEMINI && p.authMethod == AuthMethod.FIREBASE_APP_CHECK) {
                    p.copy(
                        connectionStatus = if (ready) ConnectionStatus.CONNECTED else ConnectionStatus.ERROR,
                        lastStatusMessage = if (ready) {
                            "Firebase AI Logic + App Check active"
                        } else {
                            "App Check initialization failed — check Firebase configuration"
                        }
                    )
                } else {
                    p
                }
            }
            snapshot.copy(providers = updated)
        }
    }

    data class ExecutionTarget(
        val config: AiProviderConfig,
        val adapter: AiProviderAdapter,
        val apiKey: String?
    )

    suspend fun resolveExecutionTarget(task: AiTask): Result<ExecutionTarget> {
        val snapshot = registryFlow.first()
        return when (val resolution = resolveTask(snapshot, task)) {
            is TaskResolution.Resolved -> {
                val cfg = resolution.provider.copy(selectedModelId = resolution.modelId)
                val key = vault.getApiKey(cfg.id)
                val adapter = clientFactory.adapterFor(cfg.type)
                Result.success(ExecutionTarget(cfg, adapter, key))
            }
            is TaskResolution.Incompatible -> {
                val suggestion = resolution.compatibleProviders.firstOrNull()?.name?.let {
                    " Compatible provider available: $it."
                }.orEmpty()
                Result.failure(IllegalStateException(resolution.reason + suggestion))
            }
        }
    }

    /**
     * Resolves a provider + model for a specific task.
     * Never silently falls back to an incompatible model!
     */
    fun resolveTask(snapshot: AiRegistrySnapshot, task: AiTask): TaskResolution {
        val assignment = snapshot.taskAssignments[task]
        val assignedProvider = assignment?.let { a ->
            snapshot.providers.firstOrNull { it.id == a.providerId }
        }
        val compatibleAlternatives = snapshot.providers.filter { it.supportsTask(task) }

        if (assignedProvider == null) {
            val defaultProv = snapshot.providers.firstOrNull { it.isDefault && it.supportsTask(task) }
            if (defaultProv != null) {
                return TaskResolution.Resolved(defaultProv, defaultProv.selectedModelId)
            }
            return TaskResolution.Incompatible(
                task = task,
                reason = "No provider is assigned for ${task.displayName}.",
                compatibleProviders = compatibleAlternatives
            )
        }

        if (!assignedProvider.enabled) {
            return TaskResolution.Incompatible(
                task = task,
                reason = "${assignedProvider.name} is currently disabled.",
                compatibleProviders = compatibleAlternatives
            )
        }

        val chosenModelId = assignment.modelId.ifBlank { assignedProvider.selectedModelId }
        val modelDescriptor = assignedProvider.availableModels.firstOrNull { it.id == chosenModelId }
        val effectiveCaps = modelDescriptor?.capabilities ?: assignedProvider.supportedCapabilities

        if (!effectiveCaps.contains(task.requiredCapability)) {
            return TaskResolution.Incompatible(
                task = task,
                reason = "${assignedProvider.name} ($chosenModelId) does not support ${task.requiredCapability.displayName}.",
                compatibleProviders = compatibleAlternatives
            )
        }

        return TaskResolution.Resolved(assignedProvider, chosenModelId)
    }

    private suspend fun updateSnapshot(transform: (AiRegistrySnapshot) -> AiRegistrySnapshot) {
        context.aiRegistryStore.edit { prefs ->
            val currentProviders = prefs[Keys.PROVIDERS_JSON]?.let { deserializeProviders(it) }
                ?: defaultProviders()
            val currentTasks = prefs[Keys.TASK_MAP_JSON]?.let { deserializeTaskAssignments(it) }
                ?: defaultTaskAssignments(currentProviders)
            val next = transform(AiRegistrySnapshot(currentProviders, currentTasks))
            prefs[Keys.PROVIDERS_JSON] = serializeProviders(next.providers)
            prefs[Keys.TASK_MAP_JSON] = serializeTaskAssignments(next.taskAssignments)
        }
    }

    private fun defaultProviders(): List<AiProviderConfig> {
        val gemini = AiProviderConfig(
            id = "gemini_firebase_default",
            name = "Google Gemini (Firebase AI Logic)",
            type = AiProviderType.GOOGLE_GEMINI,
            baseUrl = "firebase://ai-logic",
            authMethod = AuthMethod.FIREBASE_APP_CHECK,
            enabled = true,
            isDefault = true,
            selectedModelId = "gemini-4-hydrogen",
            availableModels = FreeModelCatalog.defaultGeminiModels,
            supportedCapabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.REASONING,
                AiCapability.STREAMING,
                AiCapability.MULTIMODAL_VISION,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.IMAGE_GENERATION,
                AiCapability.SPEECH_TO_TEXT,
                AiCapability.TEXT_TO_SPEECH,
                AiCapability.REALTIME_VOICE
            ),
            connectionStatus = ConnectionStatus.UNTESTED,
            lastStatusMessage = "Protected via Firebase AI Logic + App Check",
            usageSummary = "Managed securely via Firebase App Check (no API key embedded)"
        )
        return listOf(gemini)
    }

    private fun defaultTaskAssignments(providers: List<AiProviderConfig>): Map<AiTask, TaskModelAssignment> {
        val geminiId = providers.firstOrNull { it.type == AiProviderType.GOOGLE_GEMINI }?.id
            ?: return emptyMap()
        return mapOf(
            AiTask.CONVERSATION to TaskModelAssignment(geminiId, "gemini-4-hydrogen"),
            AiTask.REASONING to TaskModelAssignment(geminiId, "gemini-4-hydrogen"),
            AiTask.IMAGE_GENERATION to TaskModelAssignment(geminiId, "gemini-nano-banana-2.1"),
            AiTask.IMAGE_UNDERSTANDING to TaskModelAssignment(geminiId, "gemini-4-hydrogen"),
            AiTask.SPEECH_TO_TEXT to TaskModelAssignment(geminiId, "gemini-live-native-audio"),
            AiTask.TEXT_TO_SPEECH to TaskModelAssignment(geminiId, "gemini-3.1-flash-tts-preview"),
            AiTask.REALTIME_VOICE to TaskModelAssignment(geminiId, "gemini-live-native-audio"),
            AiTask.GENERATION_3D to TaskModelAssignment(geminiId, "gemini-4-hydrogen")
        )
    }

    private fun serializeProviders(list: List<AiProviderConfig>): String {
        val arr = JSONArray()
        for (p in list) {
            val obj = JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("type", p.type.name)
                .put("baseUrl", p.baseUrl)
                .put("authMethod", p.authMethod.name)
                .put("customHeaderName", p.customHeaderName)
                .put("enabled", p.enabled)
                .put("isDefault", p.isDefault)
                .put("selectedModelId", p.selectedModelId)
                .put("connectionStatus", p.connectionStatus.name)
                .put("lastStatusMessage", p.lastStatusMessage ?: "")
                .put("usageSummary", p.usageSummary ?: "")
                .put("temperature", p.temperature.toDouble())
                .put("maxTokens", p.maxTokens)

            val capsArr = JSONArray()
            p.supportedCapabilities.forEach { capsArr.put(it.name) }
            obj.put("supportedCapabilities", capsArr)

            val modelsArr = JSONArray()
            p.availableModels.forEach { m ->
                val mCaps = JSONArray()
                m.capabilities.forEach { mCaps.put(it.name) }
                modelsArr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("displayName", m.displayName)
                        .put("capabilities", mCaps)
                        .put("pricingTier", m.pricingTier.name)
                        .put("quotaSummary", m.quotaSummary ?: "")
                        .put("lastVerifiedDate", m.lastVerifiedDate ?: "")
                )
            }
            obj.put("availableModels", modelsArr)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun deserializeProviders(raw: String): List<AiProviderConfig> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val type = runCatching { AiProviderType.valueOf(obj.optString("type")) }
                        .getOrDefault(AiProviderType.CUSTOM_ENDPOINT)
                    val auth = runCatching { AuthMethod.valueOf(obj.optString("authMethod")) }
                        .getOrDefault(AuthMethod.BEARER_TOKEN)
                    val status = runCatching { ConnectionStatus.valueOf(obj.optString("connectionStatus")) }
                        .getOrDefault(ConnectionStatus.UNTESTED)

                    val capsArr = obj.optJSONArray("supportedCapabilities") ?: JSONArray()
                    val caps = buildSet {
                        for (j in 0 until capsArr.length()) {
                            runCatching { AiCapability.valueOf(capsArr.optString(j)) }
                                .getOrNull()?.let(::add)
                        }
                    }

                    val modelsArr = obj.optJSONArray("availableModels") ?: JSONArray()
                    val models = buildList {
                        for (j in 0 until modelsArr.length()) {
                            val mObj = modelsArr.optJSONObject(j) ?: continue
                            val mcArr = mObj.optJSONArray("capabilities") ?: JSONArray()
                            val mc = buildSet {
                                for (k in 0 until mcArr.length()) {
                                    runCatching { AiCapability.valueOf(mcArr.optString(k)) }
                                        .getOrNull()?.let(::add)
                                }
                            }
                            val tier = runCatching { PricingTier.valueOf(mObj.optString("pricingTier")) }
                                .getOrDefault(PricingTier.PAID)
                            add(
                                AiModelDescriptor(
                                    id = mObj.optString("id"),
                                    displayName = mObj.optString("displayName"),
                                    capabilities = mc,
                                    pricingTier = tier,
                                    quotaSummary = mObj.optString("quotaSummary").ifBlank { null },
                                    lastVerifiedDate = mObj.optString("lastVerifiedDate").ifBlank { null }
                                )
                            )
                        }
                    }

                    add(
                        AiProviderConfig(
                            id = obj.optString("id"),
                            name = obj.optString("name"),
                            type = type,
                            baseUrl = obj.optString("baseUrl"),
                            authMethod = auth,
                            customHeaderName = obj.optString("customHeaderName", "Authorization"),
                            enabled = obj.optBoolean("enabled", true),
                            isDefault = obj.optBoolean("isDefault", false),
                            selectedModelId = obj.optString("selectedModelId"),
                            availableModels = models,
                            supportedCapabilities = caps,
                            connectionStatus = status,
                            lastStatusMessage = obj.optString("lastStatusMessage").ifBlank { null },
                            usageSummary = obj.optString("usageSummary").ifBlank { null },
                            temperature = obj.optDouble("temperature", 0.7).toFloat(),
                            maxTokens = obj.optInt("maxTokens", 2048)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            defaultProviders()
        }
    }

    private fun serializeTaskAssignments(map: Map<AiTask, TaskModelAssignment>): String {
        val obj = JSONObject()
        for ((task, assignment) in map) {
            obj.put(
                task.name,
                JSONObject()
                    .put("providerId", assignment.providerId)
                    .put("modelId", assignment.modelId)
            )
        }
        return obj.toString()
    }

    private fun deserializeTaskAssignments(raw: String): Map<AiTask, TaskModelAssignment> {
        return try {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val task = runCatching { AiTask.valueOf(k) }.getOrNull() ?: continue
                    val entry = obj.optJSONObject(k) ?: continue
                    put(
                        task,
                        TaskModelAssignment(
                            providerId = entry.optString("providerId"),
                            modelId = entry.optString("modelId")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
