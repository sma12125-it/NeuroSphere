package com.example.ai.provider

import com.example.ai.model.AiCapability
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AuthMethod
import com.example.ai.model.ConnectionStatus
import com.example.ai.model.ConnectionTestResult
import com.example.ai.model.PricingTier
import com.example.ai.security.SecureCredentialVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

class OpenAiCompatibleAdapter(
    private val client: OkHttpClient
) : AiProviderAdapter {

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    override suspend fun testConnection(
        config: AiProviderConfig,
        apiKey: String?
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        when (val validation = EndpointValidator.validate(config.baseUrl, allowLocalHttp = true)) {
            is EndpointValidationResult.Invalid -> {
                return@withContext ConnectionTestResult(
                    success = false,
                    status = ConnectionStatus.ERROR,
                    message = validation.reason
                )
            }
            is EndpointValidationResult.Valid -> {
                val baseUrl = validation.normalizedUrl
                if (config.authMethod != AuthMethod.NONE && apiKey.isNullOrBlank()) {
                    return@withContext ConnectionTestResult(
                        success = false,
                        status = ConnectionStatus.UNCONFIGURED,
                        message = "API key is missing for ${config.name}."
                    )
                }

                val startNs = System.nanoTime()
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/models")
                    .get()
                applyAuthHeader(reqBuilder, config, apiKey)

                try {
                    client.newCall(reqBuilder.build()).execute().use { resp ->
                        val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
                        val bodyStr = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            return@withContext ConnectionTestResult(
                                success = false,
                                status = ConnectionStatus.ERROR,
                                message = SecureCredentialVault.redactSecrets(
                                    "HTTP ${resp.code}: ${extractErrorMessage(bodyStr)}"
                                ),
                                latencyMs = latencyMs
                            )
                        }

                        val models = parseModelsPayload(bodyStr)
                        val caps = inferAggregateCapabilities(models)
                        val usage = extractRateLimitHeaders(resp.headers("x-ratelimit-remaining-requests").firstOrNull(),
                            resp.headers("x-ratelimit-limit-requests").firstOrNull())

                        ConnectionTestResult(
                            success = true,
                            status = ConnectionStatus.CONNECTED,
                            message = "Connected (${models.size} models discovered in ${latencyMs}ms)",
                            discoveredModels = models,
                            detectedCapabilities = caps,
                            usageSummary = usage,
                            latencyMs = latencyMs
                        )
                    }
                } catch (e: Exception) {
                    ConnectionTestResult(
                        success = false,
                        status = ConnectionStatus.ERROR,
                        message = SecureCredentialVault.redactSecrets(
                            e.localizedMessage ?: "Failed to connect to OpenAI-compatible endpoint."
                        )
                    )
                }
            }
        }
    }

    override suspend fun listModels(
        config: AiProviderConfig,
        apiKey: String?
    ): List<AiModelDescriptor> {
        val result = testConnection(config, apiKey)
        return if (result.success) result.discoveredModels else config.availableModels
    }

    override fun streamChat(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        systemPrompt: String?
    ): Flow<String> = streamConversation(config, apiKey, emptyList(), prompt, systemPrompt)

    override fun streamConversation(
        config: AiProviderConfig,
        apiKey: String?,
        history: List<AiChatTurn>,
        userPrompt: String,
        systemPrompt: String?
    ): Flow<String> = flow {
        val validation = EndpointValidator.validate(config.baseUrl, allowLocalHttp = true)
        if (validation is EndpointValidationResult.Invalid) {
            throw IllegalArgumentException(validation.reason)
        }
        val baseUrl = (validation as EndpointValidationResult.Valid).normalizedUrl
        val modelId = config.selectedModelId.ifBlank {
            config.availableModels.firstOrNull()?.id
                ?: throw IllegalStateException("No model selected for ${config.name}.")
        }

        val messages = JSONArray().apply {
            if (!systemPrompt.isNullOrBlank()) {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
            }
            history.takeLast(14).forEach { turn ->
                put(
                    JSONObject()
                        .put("role", if (turn.isUser) "user" else "assistant")
                        .put("content", turn.text)
                )
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }

        val payload = JSONObject()
            .put("model", modelId)
            .put("messages", messages)
            .put("temperature", config.temperature.toDouble())
            .put("max_tokens", config.maxTokens)
            .put("stream", true)

        val reqBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
        applyAuthHeader(reqBuilder, config, apiKey)

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val err = SecureCredentialVault.redactSecrets(resp.body?.string().orEmpty())
                throw IllegalStateException("HTTP ${resp.code}: ${extractErrorMessage(err)}")
            }
            val stream = resp.body?.byteStream() ?: return@use
            BufferedReader(InputStreamReader(stream)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    val chunk = runCatching {
                        val obj = JSONObject(data)
                        val choices = obj.optJSONArray("choices")
                        choices?.optJSONObject(0)
                            ?.optJSONObject("delta")
                            ?.optString("content")
                    }.getOrNull()
                    if (!chunk.isNullOrEmpty()) {
                        emit(chunk)
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun analyzeImage(
        config: AiProviderConfig,
        apiKey: String?,
        bitmap: android.graphics.Bitmap,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        val validation = EndpointValidator.validate(config.baseUrl, allowLocalHttp = true)
        if (validation is EndpointValidationResult.Invalid) {
            throw IllegalArgumentException(validation.reason)
        }
        val baseUrl = (validation as EndpointValidationResult.Valid).normalizedUrl
        val modelId = config.selectedModelId.ifBlank {
            config.availableModels.firstOrNull()?.id
                ?: throw IllegalStateException("No vision model selected for ${config.name}.")
        }
        val b64 = bitmapToBase64Jpeg(bitmap)
        val contentArr = JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(
                JSONObject()
                    .put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
            )
        val payload = JSONObject()
            .put("model", modelId)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
            .put("max_tokens", config.maxTokens)

        val reqBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
        applyAuthHeader(reqBuilder, config, apiKey)

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(
                    SecureCredentialVault.redactSecrets("HTTP ${resp.code}: ${extractErrorMessage(raw)}")
                )
            }
            JSONObject(raw).optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Vision endpoint returned empty response.")
        }
    }

    override suspend fun generateImage(
        config: AiProviderConfig,
        apiKey: String?,
        prompt: String,
        referenceBitmap: android.graphics.Bitmap?
    ): android.graphics.Bitmap = withContext(Dispatchers.IO) {
        val validation = EndpointValidator.validate(config.baseUrl, allowLocalHttp = true)
        if (validation is EndpointValidationResult.Invalid) {
            throw IllegalArgumentException(validation.reason)
        }
        val baseUrl = (validation as EndpointValidationResult.Valid).normalizedUrl
        val modelId = config.selectedModelId.ifBlank { "dall-e-3" }
        val payload = JSONObject()
            .put("model", modelId)
            .put("prompt", prompt)
            .put("n", 1)
            .put("size", "1024x1024")
            .put("response_format", "b64_json")

        val reqBuilder = Request.Builder()
            .url("$baseUrl/images/generations")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
        applyAuthHeader(reqBuilder, config, apiKey)

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(
                    SecureCredentialVault.redactSecrets("HTTP ${resp.code}: ${extractErrorMessage(raw)}")
                )
            }
            val dataObj = JSONObject(raw).optJSONArray("data")?.optJSONObject(0)
                ?: throw IllegalStateException("Image endpoint returned no data.")
            val b64 = dataObj.optString("b64_json")
            if (b64.isNotBlank()) {
                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw IllegalStateException("Failed to decode generated image bytes.")
            } else {
                val url = dataObj.optString("url")
                if (url.isNotBlank()) {
                    client.newCall(Request.Builder().url(url).get().build()).execute().use { imgResp ->
                        val bytes = imgResp.body?.bytes()
                            ?: throw IllegalStateException("Empty image download response.")
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            ?: throw IllegalStateException("Failed to decode downloaded image.")
                    }
                } else {
                    throw IllegalStateException("Image response did not include b64_json or url.")
                }
            }
        }
    }

    private fun applyAuthHeader(
        builder: Request.Builder,
        config: AiProviderConfig,
        apiKey: String?
    ) {
        if (apiKey.isNullOrBlank()) return
        when (config.authMethod) {
            AuthMethod.BEARER_TOKEN -> builder.header("Authorization", "Bearer $apiKey")
            AuthMethod.API_KEY_HEADER -> {
                val header = config.customHeaderName.ifBlank { "x-api-key" }
                builder.header(header, apiKey)
            }
            AuthMethod.FIREBASE_APP_CHECK, AuthMethod.NONE -> Unit
        }
    }

    private fun parseModelsPayload(body: String): List<AiModelDescriptor> {
        return try {
            val root = JSONObject(body)
            val data = root.optJSONArray("data") ?: return emptyList()
            buildList {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val id = item.optString("id").trim()
                    if (id.isNotEmpty()) {
                        add(
                            AiModelDescriptor(
                                id = id,
                                displayName = id,
                                capabilities = detectModelCapabilities(id),
                                pricingTier = if (id.contains(":free")) PricingTier.LIMITED_FREE else PricingTier.PAID
                            )
                        )
                    }
                }
            }.sortedBy { it.id }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun detectModelCapabilities(modelId: String): Set<AiCapability> {
        val lower = modelId.lowercase()
        val caps = mutableSetOf(
            AiCapability.TEXT_GENERATION,
            AiCapability.STREAMING,
            AiCapability.STRUCTURED_OUTPUT
        )
        if ("reason" in lower || "r1" in lower || "o1" in lower || "o3" in lower || "o4" in lower || "thinking" in lower || "pro" in lower || "4o" in lower || "claude" in lower) {
            caps.add(AiCapability.REASONING)
        }
        if ("vision" in lower || "4o" in lower || "gpt-4" in lower || "vl" in lower || "gemini" in lower || "claude-3" in lower || "claude-4" in lower || "pixtral" in lower || "llava" in lower) {
            caps.add(AiCapability.MULTIMODAL_VISION)
        }
        if ("dall-e" in lower || "image" in lower || "flux" in lower || "imagen" in lower) {
            caps.add(AiCapability.IMAGE_GENERATION)
        }
        if ("whisper" in lower || "transcribe" in lower) {
            caps.add(AiCapability.SPEECH_TO_TEXT)
        }
        if ("tts" in lower) {
            caps.add(AiCapability.TEXT_TO_SPEECH)
        }
        if ("realtime" in lower) {
            caps.add(AiCapability.REALTIME_VOICE)
        }
        return caps
    }

    private fun inferAggregateCapabilities(models: List<AiModelDescriptor>): Set<AiCapability> {
        if (models.isEmpty()) {
            return setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING)
        }
        return models.flatMapTo(mutableSetOf()) { it.capabilities }
    }

    private fun extractErrorMessage(body: String): String {
        return try {
            val err = JSONObject(body).optJSONObject("error")?.optString("message")
            if (!err.isNullOrBlank()) err else body.take(180)
        } catch (_: Exception) {
            body.take(180).ifBlank { "Request failed" }
        }
    }

    private fun extractRateLimitHeaders(remaining: String?, limit: String?): String? {
        return if (!remaining.isNullOrBlank() && !limit.isNullOrBlank()) {
            "Rate limit remaining: $remaining / $limit requests"
        } else null
    }
}
