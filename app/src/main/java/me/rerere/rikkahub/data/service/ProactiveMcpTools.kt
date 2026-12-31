package me.rerere.rikkahub.data.service

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.mcp.McpTool
import me.rerere.rikkahub.data.ai.mcp.normalizeMcpArguments
import me.rerere.rikkahub.data.ai.tools.ToolNaming
import me.rerere.rikkahub.data.datastore.Settings
import java.time.ZoneId
import kotlin.uuid.Uuid

/** A single selected service is an additional opt-in, never inferred from its display name. */
internal fun authorizedProactiveMcpTool(
    settings: Settings,
    assistantId: Uuid,
    serverId: Uuid,
    toolName: String,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): McpTool? {
    val proactive = settings.proactiveMessageSetting
    if (!proactive.enabled || proactive.globalPolicy.paused ||
        proactive.backgroundMcpServerId != serverId.toString() ||
        !isProactiveActiveTime(proactive, now, zone)
    ) return null
    val assistant = settings.assistants.singleOrNull { it.id == assistantId } ?: return null
    if (serverId !in assistant.mcpServers) return null
    val server = settings.mcpServers.singleOrNull { it.id == serverId && it.commonOptions.enable } ?: return null
    return server.commonOptions.tools.singleOrNull { it.name == toolName && it.enable }
        ?.takeIf { canExecuteProactiveTool(it.needsApproval, settings.forceConfirmToolCalls, settings.autoApproveAllTools) }
}

/** Seams exercise the same wrapper used in production, including revocation after discovery. */
internal fun buildProactiveMcpTools(
    settings: Settings,
    assistantId: Uuid,
    availableTools: List<Pair<Uuid, McpTool>>,
    currentSettings: suspend () -> Settings,
    call: suspend (Uuid, String, JsonObject) -> List<UIMessagePart>,
    now: () -> Long = System::currentTimeMillis,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Tool> = availableTools.mapNotNull { (serverId, discovered) ->
    val tool = authorizedProactiveMcpTool(settings, assistantId, serverId, discovered.name, now(), zone)
        ?: return@mapNotNull null
    Tool(
        name = ToolNaming.buildMcpToolName(serverId, tool.name),
        description = tool.description.orEmpty(),
        legacyNames = ToolNaming.legacyMcpToolNames(serverId, tool.name),
        parameters = { tool.inputSchema },
        needsApproval = tool.needsApproval,
        execute = { args ->
            currentCoroutineContext().ensureActive()
            check(authorizedProactiveMcpTool(currentSettings(), assistantId, serverId, tool.name, now(), zone) != null) {
                "后台 MCP 授权已关闭、工具不可用或已进入安静时段；未执行。"
            }
            currentCoroutineContext().ensureActive()
            call(serverId, tool.name, if (args is JsonObject) args else normalizeMcpArguments(args))
        },
    )
}.distinctBy { it.name }

internal const val MAX_PROACTIVE_TOOL_ACTIONS = 8

/** Counts calls, including multiple calls in one model response, rather than only model rounds. */
internal class ProactiveToolActionBudget {
    private var used = 0
    val exhausted: Boolean get() = used >= MAX_PROACTIVE_TOOL_ACTIONS
    fun tryAcquire(): Boolean = if (exhausted) false else { used++; true }
}

internal fun selectProactiveTools(candidates: List<Tool>, authorizedMcp: List<Tool>): List<Tool> =
    (candidates.filterNot {
        it.name == "generate_image" || it.name == "text_to_speech" ||
            it.name.startsWith("plg_") || it.name.startsWith("mcp_")
    } + authorizedMcp).distinctBy { it.name }
