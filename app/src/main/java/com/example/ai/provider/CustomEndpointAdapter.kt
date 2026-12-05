package com.example.ai.provider

import com.example.ai.model.AiCapability
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AuthMethod
import com.example.ai.model.ConnectionStatus
import com.example.ai.model.ConnectionTestResult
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

class CustomEndpointAdapter(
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
                val url = validation.normalizedUrl
                val startNs = System.nanoTime()
                val reqBuilder = Request.Builder().url(url).get()
                applyAuth(reqBuilder, config, apiKey)

                try {
                    client.newCall(reqBuilder.build()).execute().use { resp ->
                        val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
                        // Many custom POST endpoints return 405 Method Not Allowed on GET health probes while reachable
                        val reachable = resp.isSuccessful || resp.code == 405
                        ConnectionTestResult(
                            success = reachable,
                            status = if (reachable) ConnectionStatus.CONNECTED else ConnectionStatus.ERROR,
                            message = if (reachable) {
                                "Endpoint reachable (${latencyMs}ms)"
                            } else {
                                "HTTP ${resp.code} from custom endpoint"
                            },
                            detectedCapabilities = config.supportedCapabilities.ifEmpty {
                                setOf(AiCapability.TEXT_GENERATION)
                            },
                            latencyMs = latencyMs
                        )
                    }
                } catch (e: Exception) {
                    ConnectionTestResult(
                        success = false,
                        status = ConnectionStatus.ERROR,
                        message = SecureCredentialVault.redactSecrets(
                            e.localizedMessage ?: "Custom endpoint connection failed"
                        )
                    )
                }
            }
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
    ): Flow<String> = flow {
        val validation = EndpointValidator.validate(config.baseUrl, allowLocalHttp = true)
        if (validation is EndpointValidationResult.Invalid) {
            throw IllegalArgumentException(validation.reason)
        }
        val url = (validation as EndpointValidationResult.Valid).normalizedUrl
        val payload = JSONObject()
            .put("model", config.selectedModelId.ifBlank { "default" })
            .put("prompt", prompt)
            .put(
                "messages",
                JSONArray().apply {
                    if (!systemPrompt.isNullOrBlank()) {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                    }
                    put(JSONObject().put("role", "user").put("content", prompt))
                }
            )
            .put("temperature", config.temperature.toDouble())
            .put("max_tokens", config.maxTokens)

        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
        applyAuth(reqBuilder, config, apiKey)

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${SecureCredentialVault.redactSecrets(raw.take(180))}")
            }
            val parsed = extractFlexibleResponseText(raw)
            if (parsed.isNotBlank()) emit(parsed)
        }
    }.flowOn(Dispatchers.IO)

    private fun applyAuth(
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

    private fun extractFlexibleResponseText(raw: String): String {
        return try {
            val obj = JSONObject(raw)
            obj.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.takeIf { it.isNotBlank() }
                ?: obj.optString("output_text").takeIf { it.isNotBlank() }
                ?: obj.optString("response").takeIf { it.isNotBlank() }
                ?: obj.optString("text").takeIf { it.isNotBlank() }
                ?: obj.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
        } catch (_: Exception) {
            raw
        }
    }
}
