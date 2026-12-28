/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import me.rerere.rikkahub.service.createChatInteraction
import me.rerere.rikkahub.service.respondChatInteraction
import kotlinx.serialization.json.JsonObject
import me.rerere.rikkahub.data.ai.mcp.normalizeMcpArguments

import android.content.Context
import kotlinx.serialization.json.Json
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.files.SkillManager
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.plugin.provider.PluginToolProvider
import me.rerere.rikkahub.plugin.provider.TurnImageScope

/**
 * Builds the full tool surface for an assistant: search + local + system + workspace + skill
 * + MCP + plugin tools. This is the single source of truth shared by [me.rerere.rikkahub.service.ChatService]
 * (interactive) and [me.rerere.rikkahub.workflow.execution.WorkflowEngine] (headless fire), so a
 * workflow action can reference any tool the assistant actually has registered - not just the
 * local-tool subset. Without this, workflow_create would reject system/MCP/plugin tool names as
 * "unknown_tool" and the engine couldn't execute them at fire time.
 *
 * Headless callers (workflow fire) pass an empty [recentMessages] list and a null/assistant-default
 * [workspaceCwd]; the read-only context tools that consult recent messages simply see no history.
 */
class ToolSurfaceBuilder(
    private val context: Context,
    private val localTools: LocalTools,
    private val mcpManager: McpManager,
    private val filesManager: FilesManager,
    private val skillManager: SkillManager,
    private val pluginToolProvider: PluginToolProvider,
    private val workspaceRepository: WorkspaceRepository,
    private val json: Json,
    private val memoryRepository: MemoryRepository,
    private val localScenes: me.rerere.rikkahub.data.serein.LocalSceneRepository,
    private val localSceneSettings: me.rerere.rikkahub.data.datastore.SettingsStore,
) {
    suspend fun build(
        assistant: me.rerere.rikkahub.data.model.Assistant,
        settings: Settings,
        invocationContext: ToolInvocationContext,
        recentMessages: List<UIMessage> = emptyList(),
        workspaceCwd: String? = null,
        turnImageScope: TurnImageScope? = null,
        suppressAppWebSearch: Boolean = false,
    ): List<Tool> = buildList {
        addAll(me.rerere.rikkahub.data.gongdu.gongduTools(settings, assistant.id))
        addAll(me.rerere.rikkahub.data.listen.listenTools(invocationContext))
        addAll(me.rerere.rikkahub.data.reading.readingTools(invocationContext))
        if (!localSceneSettings.settingsFlow.value.sereinHook.usableBy(assistant.id.toString())) addAll(me.rerere.rikkahub.data.serein.buildLocalSceneTools(assistant, localScenes) {
            localSceneSettings.settingsFlow.value.let { live ->
                !live.sereinHook.usableBy(assistant.id.toString()) &&
                    live.assistants.any { it.id == assistant.id && it.enableLocalSceneTools }
            }
        })
        // Memory tools - mirror GenerationHandler: only when the assistant has memory enabled.
        if (assistant.enableMemory) {
            val memoryAssistantId = if (assistant.useGlobalMemory) {
                MemoryRepository.GLOBAL_MEMORY_ID
            } else {
                assistant.id.toString()
            }
            addAll(buildMemoryTools(
                json = json,
                onCreation = { content -> memoryRepository.addMemory(memoryAssistantId, content) },
                onUpdate = { id, content -> memoryRepository.updateContent(id, content) },
                onDelete = { id -> memoryRepository.deleteMemory(id) },
            ))
        }
        if (settings.enableWebSearch && !suppressAppWebSearch) {
            addAll(createSearchTools(settings))
        }
        addAll(localTools.getTools(assistant.localTools.filterNot { it is LocalToolOption.RequestVoiceCall }, invocationContext))
        val systemToolsOptions = settings.systemToolsSetting.getEnabledOptions()
        if (systemToolsOptions.isNotEmpty()) {
            addAll(SystemTools(context, settings).getTools(systemToolsOptions, recentMessages, filesManager))
        }
        addAll(createWorkspaceTools(assistant.workspaceId?.toString(), workspaceRepository, assistantId = assistant.id.toString()))
        if (assistant.enabledSkills.isNotEmpty()) {
            addAll(createSkillTools(assistant.enabledSkills, skillManager.listSkills(), skillManager))
        }
        mcpManager.getAllAvailableTools(assistant).forEach { (serverId, tool) ->
            add(
                Tool(
                    name = ToolNaming.buildMcpToolName(serverId, tool.name),
                    description = tool.description ?: "",
                    legacyNames = ToolNaming.legacyMcpToolNames(serverId, tool.name),
                    parameters = { tool.inputSchema },
                    needsApproval = tool.needsApproval,
                    execute = {
                        mcpManager.callToolForModel(
                            serverId, tool.name, if (it is JsonObject) it else normalizeMcpArguments(it), assistant.id,
                        )
                    },
                )
            )
        }
        addAll(
            pluginToolProvider.getTools(
                recentMessages = turnImageScope?.baseMessages ?: recentMessages,
                conversationId = if (invocationContext.isHeadless) null else invocationContext.callerConversationId,
                turnImageScope = if (invocationContext.isHeadless) null else turnImageScope,
            )
        )
        invocationContext.callerConversationId?.let { conversationId ->
            addAll(me.rerere.rikkahub.data.interaction.buildRichChatTools(assistant.allowIncomingVoiceCalls,
                pretendRich = assistant.pretendRich,
                create = { kind, amount, note, requestId ->
                    val service = org.koin.core.context.GlobalContext.get().get<me.rerere.rikkahub.service.ChatService>()
                    service.createChatInteraction(kotlin.uuid.Uuid.parse(conversationId), assistant.id, "assistant", kind, amount, note, requestId,
                        walletLinked = if (kind == "call") null else !assistant.pretendRich).also {
                        if (kind == "call" && it.status == "pending") localTools.showIncomingChatCall(conversationId)
                    }
                },
                respond = { id, action ->
                    org.koin.core.context.GlobalContext.get().get<me.rerere.rikkahub.service.ChatService>()
                        .respondChatInteraction(kotlin.uuid.Uuid.parse(conversationId), id, "assistant", action)
                }))
        }

    }
}
