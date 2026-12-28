package me.rerere.ai.provider.providers.openai

import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.TextGenerationParams
import java.util.UUID

internal fun codexCacheKey(params: TextGenerationParams): String? = params.conversationId
    ?.takeIf { it.isNotBlank() }
    ?.let { UUID.nameUUIDFromBytes("orangechat:codex:$it".toByteArray(Charsets.UTF_8)).toString() }

internal fun codexReasoningEffort(params: TextGenerationParams): String? {
    if (params.reasoningLevel == ReasoningLevel.AUTO) return null
    val requested = params.reasoningLevel.effort
    val supported = params.model.codexReasoningEfforts.ifEmpty {
        // Capability constraint, not a fallback model catalog. Astra cannot use none/minimal.
        if (params.model.modelId == "gpt-6-astra" || params.model.modelId.startsWith("gpt-6-astra-")) {
            listOf("low", "medium", "high", "xhigh", "max")
        } else emptyList()
    }
    if (supported.isEmpty() || requested in supported) return requested
    val order = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")
    val levels = order.filter { it in supported }
    // Raise unsupported OFF to the lowest supported effort, clamp higher levels downward.
    return levels.lastOrNull { order.indexOf(it) <= order.indexOf(requested) } ?: levels.firstOrNull()
}

/**
 * Resolves the `reasoning.effort` value for the OpenAI Responses API.
 * Many reasoning models (`o1`, `o3`, `o4-mini`, `gpt-5`, `*-codex`, `gpt-6-*`, and third-party
 * reasoning relays) reject `effort: "none"` with HTTP 400. When [ReasoningLevel.OFF] is requested
 * for a model not known to accept `"none"`, omit `effort` rather than sending an invalid value.
 */
private val RESPONSE_NO_XHIGH_REGEX = Regex("(?:^|/)o[134](?:$|[-._])|gpt-5(?:\\.1)?(?![.\\d])")

internal fun resolveResponseReasoningEffort(params: TextGenerationParams): String? {
    if (params.reasoningLevel == ReasoningLevel.AUTO) return null
    if (params.model.codexReasoningEfforts.isNotEmpty()) {
        return codexReasoningEffort(params)
    }
    val requested = params.reasoningLevel.effort
    if (requested == "none" && !supportsResponsesNoneEffort(params.model.modelId)) {
        return null
    }
    if (requested == "xhigh" && RESPONSE_NO_XHIGH_REGEX.containsMatchIn(params.model.modelId.lowercase())) {
        return "high"
    }
    return requested
}

internal fun supportsResponsesNoneEffort(modelId: String): Boolean {
    val lower = modelId.trim().lowercase()
    if (lower.isEmpty()) return false
    if ("codex" in lower || "pro" in lower || "mini" in lower || "nano" in lower) return false
    return lower.startsWith("gpt-5.1") ||
        lower.startsWith("gpt-5.2") ||
        lower.startsWith("gpt-5.4")
}
