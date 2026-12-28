/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.ai.provider.providers.google

import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.registry.ModelRegistry

private val GEMINI_THINKING_LEVEL_REGEX = Regex(
    "gemini-(?:[3-9]|\\d{2,})(?:[.\\-_]|$)",
    RegexOption.IGNORE_CASE,
)

internal fun usesGeminiThinkingLevel(modelId: String): Boolean =
    ModelRegistry.GEMINI_3_SERIES.match(modelId.lowercase()) ||
        GEMINI_THINKING_LEVEL_REGEX.containsMatchIn(modelId)

internal fun geminiThinkingLevel(modelId: String, level: ReasoningLevel): String? = when (level) {
    ReasoningLevel.AUTO -> null
    ReasoningLevel.OFF -> if ("flash" in modelId.lowercase()) "minimal" else "low"
    ReasoningLevel.LOW -> "low"
    ReasoningLevel.MEDIUM -> "medium"
    ReasoningLevel.HIGH, ReasoningLevel.XHIGH -> "high"
}
