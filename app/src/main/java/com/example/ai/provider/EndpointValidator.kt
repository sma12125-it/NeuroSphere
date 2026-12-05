package com.example.ai.provider

import java.net.URI

sealed interface EndpointValidationResult {
    data class Valid(val normalizedUrl: String, val isLocalNetwork: Boolean) : EndpointValidationResult
    data class Invalid(val reason: String) : EndpointValidationResult
}

/**
 * Validates AI provider URLs.
 * Remote endpoints require HTTPS; HTTP cleartext is restricted strictly to local/LAN hosts
 * (e.g. Ollama on the user's home Wi-Fi or emulator host).
 */
object EndpointValidator {

    fun validate(rawUrl: String, allowLocalHttp: Boolean = true): EndpointValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return EndpointValidationResult.Invalid("Base URL cannot be empty.")
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return EndpointValidationResult.Invalid("Malformed URL syntax.")
        }

        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) {
            return EndpointValidationResult.Invalid("URL must include a valid host.")
        }

        val isLocal = isLocalOrLanHost(host)

        return when (scheme) {
            "https" -> EndpointValidationResult.Valid(trimmed, isLocal)
            "http" -> {
                if (allowLocalHttp && isLocal) {
                    EndpointValidationResult.Valid(trimmed, true)
                } else {
                    EndpointValidationResult.Invalid(
                        "Remote endpoints must use HTTPS. HTTP is only allowed for local LAN servers."
                    )
                }
            }
            else -> EndpointValidationResult.Invalid("Unsupported URL scheme '$scheme'. Use https:// (or http:// on local LAN).")
        }
    }

    fun isLocalOrLanHost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h == "127.0.0.1" || h == "10.0.2.2" || h.endsWith(".local")) {
            return true
        }
        val parts = h.split('.')
        if (parts.size == 4) {
            val octets = parts.mapNotNull { it.toIntOrNull() }
            if (octets.size == 4 && octets.all { it in 0..255 }) {
                val a = octets[0]
                val b = octets[1]
                if (a == 10) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
                if (a == 127) return true
            }
        }
        return false
    }
}
