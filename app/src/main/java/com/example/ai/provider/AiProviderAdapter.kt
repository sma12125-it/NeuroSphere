package com.example.ai.provider

import android.content.Context
import android.graphics.Bitmap
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AiProviderType
import com.example.ai.model.ConnectionTestResult
import kotlinx.coroutines.flow.Flow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

data class AiChatTurn(
    val isUser: Boolean,
    val text: String
)

/**
 * Provider-agnostic schema descriptor so structured JSON works both via
 * Firebase AI Logic `Schema.obj(...)` and OpenAI-compatible `response_format` / JSON prompts.
 */
data class StructuredJsonProperty(
    val name: String,
    val type: PropertyType,
    val description: String,
    val enumValues: List<String> = emptyList(),
    val required: Boolean = true
) {
    enum class PropertyType {
        STRING,
        NUMBER,
        INTEGER,
        BOOLEAN
    }
}

interface AiProviderAdapter {
    suspend fun testConnection(config: AiProviderConfig, apiKey: String?): ConnectionTestResult
    suspend fun listModels(config: AiProviderConfig, apiKey: String?): List<AiModelDescriptor>

    fun streamChat(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        systemPrompt: String? = null
    ): Flow<String>

    fun streamConversation(
        config: AiProviderConfig,
        apiKey: String?,
        history: List<AiChatTurn>,
        userPrompt: String,
        systemPrompt: String? = null
    ): Flow<String> {
        val mergedPrompt = buildString {
            if (history.isNotEmpty()) {
                append("Conversation context:\n")
                history.takeLast(8).forEach { turn ->
                    append(if (turn.isUser) "User: " else "Assistant: ")
                    append(turn.text.trim())
                    append('\n')
                }
                append('\n')
            }
            append(userPrompt)
        }
        return streamChat(config, apiKey, mergedPrompt, systemPrompt)
    }

    suspend fun generateStructuredJson(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        systemPrompt: String,
        properties: List<StructuredJsonProperty>
    ): String {
        val schemaHint = properties.joinToString(", ") { "${it.name} (${it.type.name.lowercase()}: ${it.description})" }
        val fullPrompt = "$prompt\n\nRespond ONLY with valid raw JSON (no markdown fences) containing: $schemaHint"
        val sb = StringBuilder()
        streamChat(config, apiKey, fullPrompt, systemPrompt).collect { sb.append(it) }
        return extractRawJsonObject(sb.toString())
    }

    suspend fun analyzeImage(
        config: AiProviderConfig,
        apiKey: String?,
        bitmap: Bitmap,
        prompt: String
    ): String {
        throw UnsupportedOperationException("${config.name} does not support vision image analysis.")
    }

    suspend fun generateImage(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        referenceBitmap: Bitmap? = null
    ): Bitmap {
        throw UnsupportedOperationException("${config.name} does not support image generation.")
    }
}

internal fun extractRawJsonObject(raw: String): String {
    val trimmed = raw.trim()
    val start = trimmed.indexOf('{')
    val end = trimmed.lastIndexOf('}')
    return if (start >= 0 && end > start) {
        trimmed.substring(start, end + 1)
    } else {
        trimmed
    }
}

class AiProviderClientFactory(
    private val context: Context? = null,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    private val openAiAdapter by lazy { OpenAiCompatibleAdapter(httpClient) }
    private val geminiAdapter by lazy { FirebaseGeminiAdapter(context, openAiAdapter) }
    private val ollamaAdapter by lazy { OllamaProviderAdapter(httpClient) }
    private val customAdapter by lazy { CustomEndpointAdapter(httpClient) }

    fun adapterFor(type: AiProviderType): AiProviderAdapter = when (type) {
        AiProviderType.GOOGLE_GEMINI -> geminiAdapter
        AiProviderType.OPENAI_COMPATIBLE -> openAiAdapter
        AiProviderType.LOCAL_OLLAMA -> ollamaAdapter
        AiProviderType.CUSTOM_ENDPOINT -> customAdapter
    }
}
