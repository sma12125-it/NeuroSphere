package com.example.ai.provider

import com.example.ai.model.AiCapability
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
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

/**
 * Local Ollama provider adapter over LAN / Wi-Fi / emulator bridge.
 */
class OllamaProviderAdapter(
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
                val startNs = System.nanoTime()
                val req = Request.Builder()
                    .url("$baseUrl/api/tags")
                    .get()
                    .build()

                try {
                    client.newCall(req).execute().use { resp ->
                        val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            return@withContext ConnectionTestResult(
                                success = false,
                                status = ConnectionStatus.ERROR,
                                message = "Ollama returned HTTP ${resp.code}.",
                                latencyMs = latencyMs
                            )
                        }
                        val models = parseOllamaTags(body)
                        val caps = if (models.isEmpty()) {
                            setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING)
                        } else {
                            models.flatMapTo(mutableSetOf()) { it.capabilities }
                        }
                        ConnectionTestResult(
                            success = true,
                            status = ConnectionStatus.CONNECTED,
                            message = "Local Ollama reachable (${models.size} installed models, ${latencyMs}ms)",
                            discoveredModels = models,
                            detectedCapabilities = caps,
                            usageSummary = "Local execution — no cloud quota consumed",
                            latencyMs = latencyMs
                        )
                    }
                } catch (e: Exception) {
                    val detail = SecureCredentialVault.redactSecrets(e.localizedMessage.orEmpty())
                    ConnectionTestResult(
                        success = false,
                        status = ConnectionStatus.ERROR,
                        message = "Unable to reach Ollama ($detail). Ensure host machine is on the same Wi-Fi/LAN with OLLAMA_HOST=0.0.0.0:11434."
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
                ?: throw IllegalStateException("Select an installed Ollama model first.")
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
            .put("stream", true)
            .put(
                "options",
                JSONObject()
                    .put("temperature", config.temperature.toDouble())
                    .put("num_predict", config.maxTokens)
            )

        val req = Request.Builder()
            .url("$baseUrl/api/chat")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Ollama HTTP ${resp.code}")
            }
            val stream = resp.body?.byteStream() ?: return@use
            BufferedReader(InputStreamReader(stream)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    val text = obj.optJSONObject("message")?.optString("content")
                    if (!text.isNullOrEmpty()) emit(text)
                    if (obj.optBoolean("done", false)) break
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun parseOllamaTags(body: String): List<AiModelDescriptor> {
        return try {
            val modelsArr = JSONObject(body).optJSONArray("models") ?: return emptyList()
            buildList {
                for (i in 0 until modelsArr.length()) {
                    val obj = modelsArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty()) continue
                    val lower = name.lowercase()
                    val caps = mutableSetOf(
                        AiCapability.TEXT_GENERATION,
                        AiCapability.STREAMING,
                        AiCapability.STRUCTURED_OUTPUT
                    )
                    if ("r1" in lower || "qwen" in lower || "llama" in lower || "mistral" in lower || "gemma" in lower) {
                        caps.add(AiCapability.REASONING)
                    }
                    if ("llava" in lower || "vision" in lower || "vl" in lower || "bakllava" in lower || "moondream" in lower) {
                        caps.add(AiCapability.MULTIMODAL_VISION)
                    }
                    add(
                        AiModelDescriptor(
                            id = name,
                            displayName = name,
                            capabilities = caps,
                            pricingTier = PricingTier.LOCAL_FREE,
                            quotaSummary = "Runs locally on your host computer"
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
