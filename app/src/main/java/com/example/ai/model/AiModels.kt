package com.example.ai.model

enum class AiProviderType(val displayName: String) {
    GOOGLE_GEMINI("Google Gemini"),
    OPENAI_COMPATIBLE("OpenAI-Compatible API"),
    LOCAL_OLLAMA("Local Ollama"),
    CUSTOM_ENDPOINT("Custom Endpoint")
}

enum class AiCapability(val displayName: String) {
    TEXT_GENERATION("Text & Chat"),
    REASONING("Reasoning"),
    STREAMING("Streaming"),
    MULTIMODAL_VISION("Vision / Images In"),
    STRUCTURED_OUTPUT("Structured JSON"),
    IMAGE_GENERATION("Image Generation"),
    SPEECH_TO_TEXT("Speech-to-Text"),
    TEXT_TO_SPEECH("Text-to-Speech"),
    REALTIME_VOICE("Live Voice Audio"),
    MESH_3D_GENERATION("3D Mesh / Point Cloud")
}

enum class AiTask(
    val displayName: String,
    val requiredCapability: AiCapability
) {
    CONVERSATION("Conversation", AiCapability.TEXT_GENERATION),
    REASONING("Deep Reasoning", AiCapability.REASONING),
    IMAGE_GENERATION("Image Generation", AiCapability.IMAGE_GENERATION),
    IMAGE_UNDERSTANDING("Image Understanding", AiCapability.MULTIMODAL_VISION),
    SPEECH_TO_TEXT("Speech-to-Text", AiCapability.SPEECH_TO_TEXT),
    TEXT_TO_SPEECH("Text-to-Speech", AiCapability.TEXT_TO_SPEECH),
    REALTIME_VOICE("Real-time Voice", AiCapability.REALTIME_VOICE),
    GENERATION_3D("3D Generation", AiCapability.MESH_3D_GENERATION)
}

enum class AuthMethod(val displayName: String) {
    FIREBASE_APP_CHECK("Firebase AI Logic (App Check)"),
    BEARER_TOKEN("Bearer Token (Authorization)"),
    API_KEY_HEADER("Custom API Key Header"),
    NONE("No Authentication (Local)")
}

enum class ConnectionStatus(val label: String) {
    UNCONFIGURED("Not Configured"),
    UNTESTED("Untested"),
    CONNECTED("Connected"),
    ERROR("Connection Error")
}

enum class PricingTier(val label: String) {
    FREE("Free Tier"),
    LIMITED_FREE("Limited Free Quota"),
    PAID("Paid / Usage-Billed"),
    LOCAL_FREE("Free (Local Hardware)")
}

data class AiModelDescriptor(
    val id: String,
    val displayName: String = id,
    val capabilities: Set<AiCapability> = setOf(AiCapability.TEXT_GENERATION),
    val pricingTier: PricingTier = PricingTier.PAID,
    val quotaSummary: String? = null,
    val lastVerifiedDate: String? = null
)

data class AiProviderConfig(
    val id: String,
    val name: String,
    val type: AiProviderType,
    val baseUrl: String,
    val authMethod: AuthMethod,
    val customHeaderName: String = "Authorization",
    val enabled: Boolean = true,
    val isDefault: Boolean = false,
    val selectedModelId: String = "",
    val availableModels: List<AiModelDescriptor> = emptyList(),
    val supportedCapabilities: Set<AiCapability> = emptySet(),
    val connectionStatus: ConnectionStatus = ConnectionStatus.UNTESTED,
    val lastStatusMessage: String? = null,
    val usageSummary: String? = null,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2048,
    val hasStoredKey: Boolean = false
) {
    fun effectiveCapabilities(): Set<AiCapability> {
        val modelCaps = availableModels.firstOrNull { it.id == selectedModelId }?.capabilities
        return if (!modelCaps.isNullOrEmpty()) {
            supportedCapabilities.intersect(modelCaps).ifEmpty { modelCaps }
        } else {
            supportedCapabilities
        }
    }

    fun supportsTask(task: AiTask): Boolean {
        return enabled && effectiveCapabilities().contains(task.requiredCapability)
    }
}

data class TaskModelAssignment(
    val providerId: String,
    val modelId: String
)

sealed interface TaskResolution {
    data class Resolved(
        val provider: AiProviderConfig,
        val modelId: String
    ) : TaskResolution

    data class Incompatible(
        val task: AiTask,
        val reason: String,
        val compatibleProviders: List<AiProviderConfig>
    ) : TaskResolution
}

data class ConnectionTestResult(
    val success: Boolean,
    val status: ConnectionStatus,
    val message: String,
    val discoveredModels: List<AiModelDescriptor> = emptyList(),
    val detectedCapabilities: Set<AiCapability> = emptySet(),
    val usageSummary: String? = null,
    val latencyMs: Long = 0L
)

data class DiscoveryCatalogEntry(
    val id: String,
    val providerName: String,
    val providerType: AiProviderType,
    val baseUrl: String,
    val authMethod: AuthMethod,
    val pricingTier: PricingTier,
    val recommendedModels: List<AiModelDescriptor>,
    val quotaDisclaimer: String,
    val lastVerifiedDate: String,
    val requiresLocalNetworkNote: Boolean = false
)
