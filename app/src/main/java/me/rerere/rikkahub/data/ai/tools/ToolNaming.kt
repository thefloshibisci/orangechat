/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import java.security.MessageDigest
import kotlin.uuid.Uuid
import me.rerere.ai.core.Tool

/**
 * 工具命名工具
 *
 * 给来自不同 MCP server / 插件 的同名工具加上来源命名空间,
 * 防止发给模型 Provider 的 tools 数组里出现重复 name(会触发 400 "Tool names must be unique")。
 *
 * 为什么用 16 位来源摘要而不是完整 UUID/pluginId:
 * - Anthropic / OpenAI 兼容接口对 tool name 有 64 字符上限
 * - pluginId(反向域名)可能很长且包含工具名不允许的字符
 * - 16 位十六进制来源摘要保留足够的工具名空间，并显著降低不同 server/plugin 的前缀碰撞
 */
object ToolNaming {
    private const val MCP_PREFIX = "mcp_"
    private const val PLUGIN_PREFIX = "plg_"
    private const val SOURCE_KEY_LENGTH = 16
    // 前缀(4) + 来源摘要(16) + 分隔符(1) = 21
    private const val HEADER_LENGTH = MCP_PREFIX.length + SOURCE_KEY_LENGTH + 1
    private const val MAX_TOOL_NAME_LENGTH = 64
    private const val MAX_TOOL_SUFFIX_LENGTH = MAX_TOOL_NAME_LENGTH - HEADER_LENGTH
    private const val DISAMBIGUATOR_LENGTH = 12
    private const val DISAMBIGUATOR_SEPARATOR_LENGTH = 1
    private const val MAX_NORMALIZED_SUFFIX_LENGTH =
        MAX_TOOL_SUFFIX_LENGTH - DISAMBIGUATOR_LENGTH - DISAMBIGUATOR_SEPARATOR_LENGTH
    private val TOOL_NAME_INVALID_CHARS = Regex("[^a-zA-Z0-9_-]+")
    private val sourceHeader = Regex("^(?:mcp|plg)_(?:[0-9a-f]{8}|[0-9a-f]{16})_")

    private fun sourceKey(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .take(SOURCE_KEY_LENGTH / 2)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun legacySourceKey(value: String): String = String.format("%08x", value.hashCode())

    private fun normalizedToolSuffix(raw: String, maxLength: Int = MAX_TOOL_SUFFIX_LENGTH): String = raw
        .trim()
        .replace(TOOL_NAME_INVALID_CHARS, "_")
        .trim('_')
        .take(maxLength)
        .trimEnd('_')
        .ifBlank { "tool" }

    private fun toolSuffix(raw: String): String {
        val normalized = normalizedToolSuffix(raw)
        if (raw == normalized) return normalized
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .take(DISAMBIGUATOR_LENGTH / 2)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "${normalized.take(MAX_NORMALIZED_SUFFIX_LENGTH).trimEnd('_')}_$digest"
    }

    /**
     * 构造 MCP 工具最终名字
     *
     * 格式: mcp_ + 16位来源摘要 + _ + 原始工具名
     *
     * @param serverId MCP server 的唯一 id
     * @param toolName MCP 工具原始名字
     */
    fun buildMcpToolName(serverId: Uuid, toolName: String): String {
        val shortKey = sourceKey(serverId.toString())
        // Callers such as GongduToolResultPolicy pass "" to construct the server's prefix.
        val suffix = if (toolName.isEmpty()) "" else toolSuffix(toolName)
        return "$MCP_PREFIX${shortKey}_$suffix"
    }

    fun legacyMcpToolNames(serverId: Uuid, toolName: String): Set<String> =
        legacyToolNames(MCP_PREFIX, serverId.toString(), toolName)

    fun mcpToolPrefixes(serverId: Uuid): List<String> = listOf(
        buildMcpToolName(serverId, ""),
        "${MCP_PREFIX}${legacySourceKey(serverId.toString())}_",
    )

    /**
     * 构造插件工具最终名字
     *
     * 格式: plg_ + 16位来源摘要 + _ + 原始工具名
     *
     * @param pluginId 插件 id(反向域名格式,如 com.orangechat.plugin.marketplace)
     * @param toolName 插件工具原始名字
     */
    fun buildPluginToolName(pluginId: String, toolName: String): String {
        val shortKey = sourceKey(pluginId)
        return "$PLUGIN_PREFIX${shortKey}_${toolSuffix(toolName)}"
    }

    fun legacyPluginToolNames(pluginId: String, toolName: String): Set<String> =
        legacyToolNames(PLUGIN_PREFIX, pluginId, toolName)

    private fun legacyToolNames(prefix: String, sourceId: String, toolName: String): Set<String> {
        val header = "${prefix}${legacySourceKey(sourceId)}_"
        // 2.2.10 persisted the raw name. Early 2.2.11 builds normalized it within the old 64-character budget.
        val normalized = normalizedToolSuffix(toolName, MAX_TOOL_NAME_LENGTH - header.length)
        return setOf(header + toolName, header + normalized)
    }

    /**
     * 还原显示名
     *
     * 去掉当前或历史 MCP/插件来源头，返回工具后缀；本地/系统/技能工具原样返回。
     *
     * @param name 工具最终名字(可能带命名空间前缀)
     * @return 给用户看的干净工具名
     */
    fun toDisplayName(name: String): String {
        val match = sourceHeader.find(name) ?: return name
        return name.substring(match.range.last + 1)
    }
}

internal fun resolveToolName(name: String, availableTools: List<Tool>): Tool? {
    val exact = availableTools.filter { it.name == name }
    if (exact.isNotEmpty()) return exact.singleOrNull()
    return availableTools.filter { name in it.legacyNames }.singleOrNull()
}
