package com.example.ai.provider

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AuthMethod
import com.example.ai.model.ConnectionStatus
import com.example.ai.model.ConnectionTestResult
import com.example.ai.security.SecureCredentialVault
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

private const val TAG = "FirebaseGeminiAdapter"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L
private const val PROBE_TIMEOUT_MS = 12_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

/**
 * Production Google Gemini provider using Firebase AI Logic (`Firebase.ai`) + App Check.
 * Supports:
 *  - Split-timeout failover (`gemini-4-hydrogen` LOW -> `gemini-3.5-flash-lite` MINIMAL)
 *  - Streaming text & multi-turn chat (`generateContentStream` / `startChat().sendMessageStream`)
 *  - Multimodal vision analysis (`content { image(...); text(...) }`)
 *  - Structured JSON output (`Schema.obj(...)`)
 *  - Runtime image synthesis/editing (`gemini-nano-banana-2.1`, 60s timeout, zero fake fallbacks)
 *  - Optional user-supplied Gemini OpenAI-compatible key if explicitly selected in settings.
 */
class FirebaseGeminiAdapter(
    private val context: Context?,
    private val openAiFallbackAdapter: OpenAiCompatibleAdapter
) : AiProviderAdapter {

    private val probeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 24
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun resolvePrimaryAndFallbackModels(requestedModelId: String): Pair<String, String?> {
        val clean = requestedModelId.trim().lowercase()
        return when {
            clean.isEmpty() || clean == "gemini-4-hydrogen" ->
                "gemini-4-hydrogen" to "gemini-3.5-flash-lite"
            clean == "gemini-3.8-flash" ->
                "gemini-3.8-flash" to "gemini-3.5-flash-lite"
            clean == "gemini-4-argon" ->
                "gemini-4-argon" to "gemini-4-hydrogen"
            clean == "gemini-3.5-flash-lite" ->
                "gemini-3.5-flash-lite" to null
            clean.contains("nano-banana") || clean.contains("image") ->
                "gemini-4-hydrogen" to "gemini-3.5-flash-lite"
            clean.contains("live") || clean.contains("tts") ->
                "gemini-4-hydrogen" to "gemini-3.5-flash-lite"
            else -> requestedModelId to "gemini-3.5-flash-lite"
        }
    }

    private fun thinkingLevelFor(modelName: String): ThinkingLevel? {
        return when (modelName.lowercase()) {
            // gemini-4-hydrogen, gemini-3.8-flash, and gemini-4-argon reject MINIMAL with HTTP 400
            "gemini-4-hydrogen", "gemini-3.8-flash", "gemini-4-argon" -> ThinkingLevel.LOW
            "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
            else -> null
        }
    }

    private fun createTextModel(
        modelName: String,
        temperature: Float,
        maxTokens: Int,
        systemPrompt: String?,
        schema: Schema? = null
    ): GenerativeModel {
        val level = thinkingLevelFor(modelName)
        val config = generationConfig {
            this.temperature = temperature.coerceIn(0f, 2f)
            this.maxOutputTokens = if (schema != null) {
                maxOf(maxTokens, 4096)
            } else {
                maxTokens.coerceIn(256, 8192)
            }
            if (schema != null) {
                responseMimeType = "application/json"
                responseSchema = schema
            }
            if (level != null) {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = config,
            systemInstruction = systemPrompt?.takeIf { it.isNotBlank() }?.let { sys ->
                content { text(sys) }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel?,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (fallback == null) throw e
            Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (fallback == null || !isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    override suspend fun testConnection(
        config: AiProviderConfig,
        apiKey: String?
    ): ConnectionTestResult {
        if (config.authMethod != AuthMethod.FIREBASE_APP_CHECK) {
            val bridged = config.copy(
                baseUrl = if (config.baseUrl.startsWith("firebase://")) {
                    "https://generativelanguage.googleapis.com/v1beta/openai"
                } else {
                    config.baseUrl
                }
            )
            return openAiFallbackAdapter.testConnection(bridged, apiKey)
        }

        val ctx = context
        if (ctx != null && FirebaseApp.getApps(ctx).isEmpty()) {
            return ConnectionTestResult(
                success = false,
                status = ConnectionStatus.UNCONFIGURED,
                message = "FirebaseApp is not initialized."
            )
        }

        val startNs = System.nanoTime()
        return try {
            val reply = withTimeout(PROBE_TIMEOUT_MS) {
                val sb = StringBuilder()
                probeModel.generateContentStream("Reply with OK").collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
                sb.toString().trim()
            }
            val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
            ConnectionTestResult(
                success = true,
                status = ConnectionStatus.CONNECTED,
                message = "Firebase AI Logic + App Check active (${latencyMs}ms${if (reply.isNotEmpty()) ", reply: $reply" else ""})",
                discoveredModels = config.availableModels,
                detectedCapabilities = config.supportedCapabilities,
                usageSummary = "Protected via Firebase App Check (no client API key)",
                latencyMs = latencyMs
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic connection test failed", e)
            ConnectionTestResult(
                success = false,
                status = ConnectionStatus.ERROR,
                message = SecureCredentialVault.redactSecrets(
                    e.localizedMessage ?: "Firebase AI Logic connection failed"
                ),
                latencyMs = (System.nanoTime() - startNs) / 1_000_000L
            )
        }
    }

    override suspend fun listModels(
        config: AiProviderConfig,
        apiKey: String?
    ): List<AiModelDescriptor> = config.availableModels

    override fun streamChat(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        systemPrompt: String?
    ): Flow<String> {
        if (config.authMethod != AuthMethod.FIREBASE_APP_CHECK) {
            val bridged = config.copy(
                baseUrl = if (config.baseUrl.startsWith("firebase://")) {
                    "https://generativelanguage.googleapis.com/v1beta/openai"
                } else config.baseUrl
            )
            return openAiFallbackAdapter.streamChat(bridged, apiKey, prompt, systemPrompt)
        }

        return flow {
            val (primaryName, fallbackName) = resolvePrimaryAndFallbackModels(config.selectedModelId)
            val primary = createTextModel(primaryName, config.temperature, config.maxTokens, systemPrompt)
            val fallback = fallbackName?.let {
                createTextModel(it, config.temperature, config.maxTokens, systemPrompt)
            }
            runWithFallback(primary, fallback) { model ->
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emit(delta)
                    }
                }
            }
        }
    }

    override fun streamConversation(
        config: AiProviderConfig,
        apiKey: String?,
        history: List<AiChatTurn>,
        userPrompt: String,
        systemPrompt: String?
    ): Flow<String> {
        if (config.authMethod != AuthMethod.FIREBASE_APP_CHECK) {
            val bridged = config.copy(
                baseUrl = if (config.baseUrl.startsWith("firebase://")) {
                    "https://generativelanguage.googleapis.com/v1beta/openai"
                } else config.baseUrl
            )
            return openAiFallbackAdapter.streamConversation(bridged, apiKey, history, userPrompt, systemPrompt)
        }

        return flow {
            val (primaryName, fallbackName) = resolvePrimaryAndFallbackModels(config.selectedModelId)
            val primary = createTextModel(primaryName, config.temperature, config.maxTokens, systemPrompt)
            val fallback = fallbackName?.let {
                createTextModel(it, config.temperature, config.maxTokens, systemPrompt)
            }
            val sdkHistory: List<Content> = history.takeLast(14).map { turn ->
                content(role = if (turn.isUser) "user" else "model") {
                    text(turn.text)
                }
            }
            runWithFallback(primary, fallback) { model ->
                val chat = model.startChat(history = sdkHistory)
                chat.sendMessageStream(userPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emit(delta)
                    }
                }
            }
        }
    }

    override suspend fun generateStructuredJson(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        systemPrompt: String,
        properties: List<StructuredJsonProperty>
    ): String {
        if (config.authMethod != AuthMethod.FIREBASE_APP_CHECK) {
            val bridged = config.copy(
                baseUrl = if (config.baseUrl.startsWith("firebase://")) {
                    "https://generativelanguage.googleapis.com/v1beta/openai"
                } else config.baseUrl
            )
            return openAiFallbackAdapter.generateStructuredJson(bridged, apiKey, prompt, systemPrompt, properties)
        }

        val schemaProps = linkedMapOf<String, Schema>()
        val optionalProps = mutableListOf<String>()
        for (prop in properties) {
            val schemaType = when (prop.type) {
                StructuredJsonProperty.PropertyType.STRING ->
                    if (prop.enumValues.isNotEmpty()) {
                        Schema.enumeration(values = prop.enumValues, description = prop.description)
                    } else {
                        Schema.string(description = prop.description)
                    }
                StructuredJsonProperty.PropertyType.NUMBER ->
                    Schema.double(description = prop.description)
                StructuredJsonProperty.PropertyType.INTEGER ->
                    Schema.integer(description = prop.description)
                StructuredJsonProperty.PropertyType.BOOLEAN ->
                    Schema.boolean(description = prop.description)
            }
            schemaProps[prop.name] = schemaType
            if (!prop.required) {
                optionalProps.add(prop.name)
            }
        }
        val schema = Schema.obj(
            properties = schemaProps,
            optionalProperties = optionalProps
        )

        val (primaryName, fallbackName) = resolvePrimaryAndFallbackModels(config.selectedModelId)
        val primary = createTextModel(primaryName, 0.25f, 4096, systemPrompt, schema)
        val fallback = fallbackName?.let {
            createTextModel(it, 0.25f, 4096, systemPrompt, schema)
        }

        return runWithFallback(primary, fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            val raw = buffer.toString()
            if (raw.isBlank()) {
                throw IllegalStateException("Gemini returned an empty structured JSON response.")
            }
            raw
        }
    }

    override suspend fun analyzeImage(
        config: AiProviderConfig,
        apiKey: String?,
        bitmap: Bitmap,
        prompt: String
    ): String {
        if (config.authMethod != AuthMethod.FIREBASE_APP_CHECK) {
            return openAiFallbackAdapter.analyzeImage(config, apiKey, bitmap, prompt)
        }

        val scaledBitmap = downscaleBitmapUnderLimit(bitmap, maxSide = 1024)
        val (primaryName, fallbackName) = resolvePrimaryAndFallbackModels(config.selectedModelId)
        val primary = createTextModel(primaryName, config.temperature, 2048, null)
        val fallback = fallbackName?.let {
            createTextModel(it, config.temperature, 2048, null)
        }

        val multimodalContent = content {
            image(scaledBitmap)
            text(prompt)
        }

        return runWithFallback(primary, fallback) { model ->
            val sb = StringBuilder()
            model.generateContentStream(multimodalContent).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString().ifBlank {
                throw IllegalStateException("Gemini returned no description for this image.")
            }
        }
    }

    override suspend fun generateImage(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        referenceBitmap: Bitmap?
    ): Bitmap {
        if (config.authMethod != AuthMethod.FIREBASE_APP_CHECK) {
            throw UnsupportedOperationException(
                "Gemini image generation via Nano Banana requires Firebase AI Logic (App Check) authentication."
            )
        }

        val requested = config.selectedModelId.lowercase()
        val imageModelName = when {
            requested == "gemini-3-pro-image" || requested == "gemini-3.1-flash-lite-image" || requested == "gemini-nano-banana-2.1" ->
                config.selectedModelId
            else -> "gemini-nano-banana-2.1"
        }

        val imageModel = Firebase.ai.generativeModel(
            modelName = imageModelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )

        return withTimeout(IMAGE_TIMEOUT_MS) {
            val response = if (referenceBitmap != null) {
                val bounded = downscaleBitmapUnderLimit(referenceBitmap, maxSide = 1024)
                imageModel.generateContent(
                    content {
                        image(bounded)
                        text(prompt)
                    }
                )
            } else {
                imageModel.generateContent(prompt)
            }

            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<ImagePart>()
                ?.firstOrNull()

            imagePart?.image ?: throw IllegalStateException(
                "No image was returned by $imageModelName. Ensure Firebase Blaze billing is active if required."
            )
        }
    }
}

internal fun downscaleBitmapUnderLimit(bitmap: Bitmap, maxSide: Int = 1024): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= maxSide && h <= maxSide) {
        // Also ensure JPEG byte footprint < 20MB (1024x1024 PNG/JPEG is well under 2MB)
        return bitmap
    }
    val ratio = maxSide.toFloat() / maxOf(w, h).toFloat()
    val targetW = (w * ratio).toInt().coerceAtLeast(1)
    val targetH = (h * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
}

internal fun bitmapToBase64Jpeg(bitmap: Bitmap, quality: Int = 88): String {
    val scaled = downscaleBitmapUnderLimit(bitmap, maxSide = 1024)
    val baos = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
    return android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
}
