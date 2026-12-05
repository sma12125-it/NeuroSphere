package com.example

import com.example.ai.model.AiCapability
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderConfig
import com.example.ai.model.AiProviderType
import com.example.ai.model.AiTask
import com.example.ai.model.AuthMethod
import com.example.ai.model.PricingTier
import com.example.ai.provider.EndpointValidationResult
import com.example.ai.provider.EndpointValidator
import com.example.ai.registry.FreeModelCatalog
import com.example.ai.security.CredentialStorage
import com.example.ai.security.KeyCipher
import com.example.ai.security.SecureCredentialVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1AiProviderTest {

    private class InMemoryStorage : CredentialStorage {
        private val map = mutableMapOf<String, String>()
        override fun putString(key: String, value: String) { map[key] = value }
        override fun getString(key: String): String? = map[key]
        override fun remove(key: String) { map.remove(key) }
    }

    private class ReversingTestCipher : KeyCipher {
        override fun encrypt(plaintext: String): String = "ENC:${plaintext.reversed()}"
        override fun decrypt(encoded: String): String? =
            if (encoded.startsWith("ENC:")) encoded.removePrefix("ENC:").reversed() else null
    }

    @Test
    fun `secure credential vault encrypts deletes masks and redacts secrets`() {
        val vault = SecureCredentialVault(InMemoryStorage(), ReversingTestCipher())
        vault.storeApiKey("openrouter_1", "sk-or-v1-supersecret1234567890")
        assertTrue(vault.hasApiKey("openrouter_1"))
        assertEquals("sk-or-v1-supersecret1234567890", vault.getApiKey("openrouter_1"))
        assertEquals("sk-o••••7890", SecureCredentialVault.maskKeyPreview(vault.getApiKey("openrouter_1")))

        vault.deleteApiKey("openrouter_1")
        assertFalse(vault.hasApiKey("openrouter_1"))
        assertNull(vault.getApiKey("openrouter_1"))

        val logLine = "Failed request with Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.abcdef and key sk-proj-1234567890abcdef"
        val redacted = SecureCredentialVault.redactSecrets(logLine)
        assertFalse(redacted.contains("eyJhbGci"))
        assertFalse(redacted.contains("1234567890abcdef"))
        assertTrue(redacted.contains("[REDACTED"))
    }

    @Test
    fun `endpoint validator enforces https for remote hosts and allows local lan http`() {
        assertTrue(EndpointValidator.validate("https://api.openai.com/v1") is EndpointValidationResult.Valid)
        assertTrue(EndpointValidator.validate("http://api.openai.com/v1") is EndpointValidationResult.Invalid)

        val localLan = EndpointValidator.validate("http://192.168.1.42:11434/")
        assertTrue(localLan is EndpointValidationResult.Valid)
        assertTrue((localLan as EndpointValidationResult.Valid).isLocalNetwork)
        assertEquals("http://192.168.1.42:11434", localLan.normalizedUrl)

        assertTrue(EndpointValidator.validate("http://10.0.2.2:11434") is EndpointValidationResult.Valid)
        assertTrue(EndpointValidator.validate("http://localhost:11434") is EndpointValidationResult.Valid)
    }

    @Test
    fun `provider capability filtering detects unsupported tasks accurately`() {
        val localOllama = AiProviderConfig(
            id = "ollama_local",
            name = "Local Ollama",
            type = AiProviderType.LOCAL_OLLAMA,
            baseUrl = "http://192.168.1.50:11434",
            authMethod = AuthMethod.NONE,
            enabled = true,
            selectedModelId = "llama3.2",
            availableModels = listOf(
                AiModelDescriptor(
                    id = "llama3.2",
                    capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING),
                    pricingTier = PricingTier.LOCAL_FREE
                )
            ),
            supportedCapabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING)
        )

        assertTrue(localOllama.supportsTask(AiTask.CONVERSATION))
        assertFalse(localOllama.supportsTask(AiTask.IMAGE_GENERATION))
        assertFalse(localOllama.supportsTask(AiTask.REALTIME_VOICE))
    }

    @Test
    fun `free model catalog includes verification dates and disclaimers`() {
        assertTrue(FreeModelCatalog.catalogEntries.isNotEmpty())
        FreeModelCatalog.catalogEntries.forEach { entry ->
            assertTrue(entry.lastVerifiedDate.isNotBlank())
            assertTrue(entry.quotaDisclaimer.isNotBlank())
            assertTrue(entry.recommendedModels.isNotEmpty())
        }
    }
}
