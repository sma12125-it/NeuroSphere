package com.example.ai.registry

import com.example.ai.model.AiCapability
import com.example.ai.model.AiModelDescriptor
import com.example.ai.model.AiProviderType
import com.example.ai.model.AuthMethod
import com.example.ai.model.DiscoveryCatalogEntry
import com.example.ai.model.PricingTier

/**
 * Curated discovery catalog highlighting local-free, free-tier, limited-free, and paid providers.
 * Always displays verification date and explicit quota caveats — never assumes permanent free access.
 */
object FreeModelCatalog {

    const val LAST_VERIFIED_DATE = "2026-12-04"

    val defaultGeminiModels: List<AiModelDescriptor> = listOf(
        AiModelDescriptor(
            id = "gemini-4-hydrogen",
            displayName = "Gemini 4 Hydrogen",
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.REASONING,
                AiCapability.STREAMING,
                AiCapability.MULTIMODAL_VISION,
                AiCapability.STRUCTURED_OUTPUT
            ),
            pricingTier = PricingTier.FREE,
            quotaSummary = "No billing required for standard Firebase AI Logic quota; subject to rate limits",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        AiModelDescriptor(
            id = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.STREAMING,
                AiCapability.MULTIMODAL_VISION,
                AiCapability.STRUCTURED_OUTPUT
            ),
            pricingTier = PricingTier.FREE,
            quotaSummary = "Low-latency free-tier eligible via Firebase AI Logic; rate-limited",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        AiModelDescriptor(
            id = "gemini-4-argon",
            displayName = "Gemini 4 Argon",
            capabilities = setOf(
                AiCapability.TEXT_GENERATION,
                AiCapability.REASONING,
                AiCapability.STREAMING,
                AiCapability.MULTIMODAL_VISION,
                AiCapability.STRUCTURED_OUTPUT
            ),
            pricingTier = PricingTier.PAID,
            quotaSummary = "Requires Firebase Blaze pay-as-you-go billing",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        AiModelDescriptor(
            id = "gemini-nano-banana-2.1",
            displayName = "Gemini Nano Banana 2.1 (Image)",
            capabilities = setOf(
                AiCapability.IMAGE_GENERATION,
                AiCapability.MULTIMODAL_VISION
            ),
            pricingTier = PricingTier.PAID,
            quotaSummary = "Image generation requires Firebase Blaze plan",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        AiModelDescriptor(
            id = "gemini-3.1-flash-tts-preview",
            displayName = "Gemini 3.1 Flash TTS",
            capabilities = setOf(AiCapability.TEXT_TO_SPEECH),
            pricingTier = PricingTier.FREE,
            quotaSummary = "Speech synthesis; no Blaze billing required on standard quota",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        AiModelDescriptor(
            id = "gemini-live-native-audio",
            displayName = "Gemini Live (Bidirectional Audio)",
            capabilities = setOf(
                AiCapability.REALTIME_VOICE,
                AiCapability.SPEECH_TO_TEXT,
                AiCapability.TEXT_TO_SPEECH,
                AiCapability.TEXT_GENERATION
            ),
            pricingTier = PricingTier.LIMITED_FREE,
            quotaSummary = "Real-time audio session limits depend on Firebase project tier",
            lastVerifiedDate = LAST_VERIFIED_DATE
        )
    )

    val catalogEntries: List<DiscoveryCatalogEntry> = listOf(
        DiscoveryCatalogEntry(
            id = "catalog_ollama_local",
            providerName = "Local Ollama (LAN)",
            providerType = AiProviderType.LOCAL_OLLAMA,
            baseUrl = "http://192.168.1.100:11434",
            authMethod = AuthMethod.NONE,
            pricingTier = PricingTier.LOCAL_FREE,
            recommendedModels = listOf(
                AiModelDescriptor(
                    id = "llama3.2",
                    displayName = "Llama 3.2 (Local)",
                    capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.STREAMING),
                    pricingTier = PricingTier.LOCAL_FREE,
                    quotaSummary = "Unlimited local inference on your host GPU/CPU",
                    lastVerifiedDate = LAST_VERIFIED_DATE
                ),
                AiModelDescriptor(
                    id = "qwen2.5:7b",
                    displayName = "Qwen 2.5 7B (Local)",
                    capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.REASONING, AiCapability.STREAMING),
                    pricingTier = PricingTier.LOCAL_FREE,
                    quotaSummary = "Runs locally over your Wi-Fi / LAN",
                    lastVerifiedDate = LAST_VERIFIED_DATE
                )
            ),
            quotaDisclaimer = "Free forever on your own hardware. Requires a computer running Ollama on the same Wi-Fi/LAN (or emulator bridge 10.0.2.2:11434).",
            lastVerifiedDate = LAST_VERIFIED_DATE,
            requiresLocalNetworkNote = true
        ),
        DiscoveryCatalogEntry(
            id = "catalog_gemini_firebase",
            providerName = "Google Gemini (Firebase AI Logic)",
            providerType = AiProviderType.GOOGLE_GEMINI,
            baseUrl = "firebase://ai-logic",
            authMethod = AuthMethod.FIREBASE_APP_CHECK,
            pricingTier = PricingTier.LIMITED_FREE,
            recommendedModels = defaultGeminiModels,
            quotaDisclaimer = "Spark plan covers limited free quotas for general text & TTS; Image Generation and Argon require Blaze pay-as-you-go billing. Quotas may change.",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        DiscoveryCatalogEntry(
            id = "catalog_openrouter_free",
            providerName = "OpenRouter (:free models)",
            providerType = AiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://openrouter.ai/api/v1",
            authMethod = AuthMethod.BEARER_TOKEN,
            pricingTier = PricingTier.LIMITED_FREE,
            recommendedModels = listOf(
                AiModelDescriptor(
                    id = "meta-llama/llama-3.3-70b-instruct:free",
                    displayName = "Llama 3.3 70B (:free)",
                    capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.REASONING, AiCapability.STREAMING),
                    pricingTier = PricingTier.LIMITED_FREE,
                    quotaSummary = "Strict RPM / daily request cap; free availability varies by upstream load",
                    lastVerifiedDate = LAST_VERIFIED_DATE
                )
            ),
            quotaDisclaimer = "Limited free developer tier with strict per-minute and daily caps; requires a free OpenRouter API key. Not guaranteed permanently free.",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        DiscoveryCatalogEntry(
            id = "catalog_groq_free",
            providerName = "Groq Cloud (Developer Free Tier)",
            providerType = AiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.groq.com/openai/v1",
            authMethod = AuthMethod.BEARER_TOKEN,
            pricingTier = PricingTier.LIMITED_FREE,
            recommendedModels = listOf(
                AiModelDescriptor(
                    id = "llama-3.3-70b-versatile",
                    displayName = "Llama 3.3 70B Versatile",
                    capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.REASONING, AiCapability.STREAMING),
                    pricingTier = PricingTier.LIMITED_FREE,
                    quotaSummary = "Rate-limited developer tier (tokens/minute cap); paid tier for production",
                    lastVerifiedDate = LAST_VERIFIED_DATE
                )
            ),
            quotaDisclaimer = "Rate-limited free developer tier; requires user API key. Subject to Groq quota changes.",
            lastVerifiedDate = LAST_VERIFIED_DATE
        ),
        DiscoveryCatalogEntry(
            id = "catalog_openai_paid",
            providerName = "OpenAI API (Paid)",
            providerType = AiProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.openai.com/v1",
            authMethod = AuthMethod.BEARER_TOKEN,
            pricingTier = PricingTier.PAID,
            recommendedModels = listOf(
                AiModelDescriptor(
                    id = "gpt-4o-mini",
                    displayName = "GPT-4o Mini",
                    capabilities = setOf(
                        AiCapability.TEXT_GENERATION,
                        AiCapability.STREAMING,
                        AiCapability.MULTIMODAL_VISION,
                        AiCapability.STRUCTURED_OUTPUT
                    ),
                    pricingTier = PricingTier.PAID,
                    quotaSummary = "Pay-as-you-go token billing",
                    lastVerifiedDate = LAST_VERIFIED_DATE
                )
            ),
            quotaDisclaimer = "Paid usage-billed API. Requires funded OpenAI API account.",
            lastVerifiedDate = LAST_VERIFIED_DATE
        )
    )
}
