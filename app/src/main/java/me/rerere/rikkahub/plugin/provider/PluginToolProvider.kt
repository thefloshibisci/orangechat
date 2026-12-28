/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.plugin.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.ai.tools.ToolNaming
import me.rerere.rikkahub.plugin.imagehub.ImageHubException
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.plugin.loader.PluginLoader
import me.rerere.rikkahub.plugin.manager.PluginManager
import me.rerere.rikkahub.plugin.model.PluginToolDefinition
import java.util.UUID

/**
 * 插件工具提供者
 * 将插件工具转换为AI可用的Tool对象
 */
class PluginToolProvider(
    private val pluginLoader: PluginLoader,
    private val pluginManager: PluginManager,
    private val imageResults: PluginImageResults,
    private val chatImages: PluginChatImages,
    private val imageHubService: ImageHubService? = null,
) {
    private val hubImages: PluginHubImages? = imageHubService?.let { PluginHubImages(it) }
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * 获取所有插件提供的工具
     * 会等待插件初始化完成，确保竞态条件下不会返回空列表
     */
    suspend fun getTools(
        recentMessages: List<UIMessage> = emptyList(),
        conversationId: String? = null,
        turnImageScope: TurnImageScope? = null,
    ): List<Tool> {
        // 等待插件初始化完成，避免竞态条件导致工具列表为空
        pluginManager.awaitInitialization()
        val plugins = availablePlugins()
        val scope = when {
            turnImageScope != null -> turnImageScope
            !conversationId.isNullOrBlank() -> TurnImageScope.create(
                conversationId = conversationId,
                messages = recentMessages,
                allowedRoots = chatImages.attachmentRootDirs(),
            )
            else -> null
        }
        val exposeChatImages = scope != null && plugins.any {
            "conversation_sync" in it.manifest.permissions &&
                it.manifest.tools.any { tool -> tool.parameters.any { parameter -> parameter.source in CHAT_IMAGE_SOURCES } }
        }
        val exposeImageHub = hubImages != null && plugins.any { plugin ->
            hubImages.isAuthorizedForRead(plugin) && plugin.manifest.tools.any { tool ->
                tool.parameters.any { parameter -> parameter.source in HUB_IMAGE_SOURCES || parameter.name == "hub_image_id" }
            }
        }
        return plugins.flatMap { plugin ->
            plugin.manifest.tools.filterNot { plugin.manifest.id == "com.orangechat.plugin.ledger" && it.name == "chat_payment" }.map { toolDef ->
                createTool(plugin, toolDef, recentMessages, conversationId, scope)
            }
        } + buildList {
            if (exposeChatImages) add(chatImages.browserTool(requireNotNull(scope)))
            if (exposeImageHub) add(requireNotNull(hubImages).browserTool { availablePlugins() })
        }
    }

    /**
     * 获取指定插件的工具
     */
    suspend fun getPluginTools(pluginId: String): List<Tool> {
        pluginManager.awaitInitialization()
        val plugin = availablePlugins().find { it.manifest.id == pluginId } ?: return emptyList()
        return plugin.manifest.tools.filterNot { plugin.manifest.id == "com.orangechat.plugin.ledger" && it.name == "chat_payment" }.map { toolDef ->
            createTool(plugin, toolDef)
        }
    }

    /**
     * 创建Tool对象
     */
    private fun availablePlugins(): List<PluginInfo> = pluginManager.plugins.value.filter {
        it.isEnabled && it.loadError == null
    }

    suspend fun callChatWallet(params: JsonObject): JsonObject {
        pluginManager.awaitInitialization()
        val wallet = availablePlugins().firstOrNull { it.manifest.id == "com.orangechat.plugin.ledger" }
            ?: error("请先安装并启用南枳的小钱包插件")
        check(wallet.manifest.tools.any { it.name == "chat_payment" }) {
            "关联红包需要钱包 3.3.0 和随包的数据库升级脚本"
        }
        return pluginLoader.callTool(wallet.manifest.id, "chat_payment", params).getOrThrow() as? JsonObject
            ?: error("钱包返回了无法识别的回执")
    }

    private fun createTool(
        plugin: PluginInfo,
        toolDef: PluginToolDefinition,
        recentMessages: List<UIMessage> = emptyList(),
        conversationId: String? = null,
        turnImageScope: TurnImageScope? = null,
    ): Tool {
        // Capture this call surface, never a global/currently displayed conversation.
        val attachments = if (!conversationId.isNullOrBlank() && "conversation_sync" in plugin.manifest.permissions) {
            recentMessages.map { it.copy(parts = it.parts.toList()) }
        } else emptyList()
        return Tool(
            name = ToolNaming.buildPluginToolName(plugin.manifest.id, toolDef.name),
            description = buildDescription(plugin, toolDef),
            legacyNames = ToolNaming.legacyPluginToolNames(plugin.manifest.id, toolDef.name),
            needsApproval = true,
            parameters = {
                InputSchema.Obj(
                    properties = buildParameters(toolDef),
                    required = toolDef.parameters.filter { it.required && it.source == null }.map { it.name }
                )
            },
            execute = { params ->
                if (plugin.manifest.id == "com.nanzhi.naistudio" && toolDef.name == "nai_chat_image") {
                    listOf(UIMessagePart.Text(chatImages.execute(plugin.manifest.id, params, attachments, conversationId.orEmpty()).toString()))
                } else if (toolDef.parameters.any { it.source != null }) {
                    // Generic host-filled parameters declared in the manifest, so any plugin can
                    // consume chat images or shared ImageHub items without a per-plugin app change.
                    try {
                        val unsupported = toolDef.parameters.firstOrNull {
                            it.source != null && it.source !in ALL_HOST_IMAGE_SOURCES
                        }
                        require(unsupported == null) { "Unsupported host parameter source: ${unsupported?.source}" }

                        var currentParams: JsonElement = params
                        val receipts = mutableListOf<UIMessagePart>()

                        if (toolDef.parameters.any { it.source in CHAT_IMAGE_SOURCES }) {
                            val chatParams = toolDef.parameters.filter { it.source == null || it.source in CHAT_IMAGE_SOURCES }
                            var imageReceipt: JsonObject? = null
                            currentParams = if (turnImageScope != null) {
                                chatImages.resolveToolParameters(
                                    chatParams, currentParams, turnImageScope, plugin.manifest.permissions,
                                    onImageResolved = { imageReceipt = it },
                                )
                            } else {
                                chatImages.resolveToolParameters(
                                    chatParams, currentParams, attachments, conversationId.orEmpty(), plugin.manifest.permissions,
                                    onImageResolved = { imageReceipt = it },
                                )
                            }
                            imageReceipt?.let {
                                receipts.add(UIMessagePart.Text(buildJsonObject { put("chat_image_input", it) }.toString()))
                            }
                        }

                        if (toolDef.parameters.any { it.source in HUB_IMAGE_SOURCES }) {
                            val resolver = hubImages ?: error("Shared ImageHub service is unavailable")
                            val hubParams = toolDef.parameters.filter { it.source == null || it.source in HUB_IMAGE_SOURCES }
                            var hubReceipt: JsonObject? = null
                            currentParams = resolver.resolveToolParameters(
                                pluginId = plugin.manifest.id,
                                permissions = plugin.manifest.permissions,
                                parameters = hubParams,
                                params = currentParams,
                                onImageResolved = { hubReceipt = it },
                            )
                            hubReceipt?.let {
                                receipts.add(UIMessagePart.Text(buildJsonObject { put("hub_image_input", it) }.toString()))
                            }
                        }

                        executeTool(plugin, toolDef, currentParams, turnImageScope) + receipts
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (error: ImageHubException) {
                        listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false)
                            put("code", error.errorCode.code)
                            put("error", error.message ?: error.errorCode.code)
                        }.toString()))
                    } catch (error: Exception) {
                        listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", error.message ?: "Import failed")
                        }.toString()))
                    }
                } else {
                    executeTool(plugin, toolDef, params, turnImageScope)
                }
            }
        )
    }

    /**
     * 构建工具描述
     */
    private fun buildDescription(plugin: PluginInfo, toolDef: PluginToolDefinition): String {
        val sb = StringBuilder()
        sb.appendLine(toolDef.description)
        if (toolDef.parameters.any { it.source in IMAGE_VALUE_SOURCES }) {
            sb.appendLine("使用 chat_images 列出或预览当前分支图片，传 attachment_id 精确选图。多张图片时不可省略编号；选图错误会失败，不会改用其他图片。")
        }
        if (toolDef.parameters.any { it.source in HUB_IMAGE_VALUE_SOURCES }) {
            sb.appendLine("使用 image_hub 列出或预览图片工作台已共享图片，传 hub_image_id 精确选图；选图缺失或失效会失败，不会改用最近一张。")
        }
        sb.appendLine()
        sb.appendLine("Provided by plugin: ${plugin.manifest.name} (${plugin.manifest.id})")
        return sb.toString().trim()
    }

    /**
     * 构建参数定义
     */
    private fun buildParameters(toolDef: PluginToolDefinition): JsonObject = pluginToolParameters(toolDef)

    /**
     * 执行工具
     */
    private suspend fun executeTool(
        plugin: PluginInfo,
        toolDef: PluginToolDefinition,
        params: JsonElement,
        turnImageScope: TurnImageScope? = null,
    ): List<UIMessagePart> {
        val result = pluginLoader.callTool(
            pluginId = plugin.manifest.id,
            toolName = toolDef.name,
            params = params
        )

        return result.fold(
            onSuccess = { jsonElement ->
                val outcome = imageResults.convertDetailed(plugin.manifest.id, jsonElement, toolName = toolDef.name)
                if (turnImageScope == null || outcome.images.isEmpty()) {
                    return@fold outcome.parts
                }
                val fallbackCallKey = UUID.randomUUID().toString()
                val registered = outcome.images.mapIndexedNotNull { index, img ->
                    runCatching {
                        turnImageScope.registerToolImage(
                            pluginId = plugin.manifest.id,
                            toolName = toolDef.name,
                            callKey = img.assetKey.ifBlank { fallbackCallKey },
                            imageIndex = index,
                            file = img.file,
                            width = img.width,
                            height = img.height,
                            mime = img.mime,
                            sha256 = img.sha256,
                        )
                    }.getOrNull()
                }
                enrichTurnImageReceipt(outcome.parts, outcome.images, registered)
            },
            onFailure = { error ->
                val errorObj = buildJsonObject {
                    put("success", false)
                    put("error", error.message ?: "Unknown error")
                }
                listOf(UIMessagePart.Text(errorObj.toString()))
            }
        )
    }

    /**
     * Attaches opaque turn attachment ID and verified dimensions to the JSON text receipt.
     * Registration failures only report reuse unavailability; they never flip a paid success to error.
     */
    private fun enrichTurnImageReceipt(
        parts: List<UIMessagePart>,
        converted: List<PluginImageResults.ConvertedImage>,
        registered: List<TurnImageScope.DynamicEntry>,
    ): List<UIMessagePart> {
        val firstTextIndex = parts.indexOfFirst { it is UIMessagePart.Text }
        if (firstTextIndex < 0) return parts
        val textPart = parts[firstTextIndex] as UIMessagePart.Text
        val parsed = runCatching { json.parseToJsonElement(textPart.text).jsonObject }.getOrNull() ?: return parts
        val updated = parsed.toMutableMap()
        if (registered.isNotEmpty()) {
            val primary = registered.first()
            updated["attachment_id"] = JsonPrimitive(primary.id)
            updated["image_width"] = JsonPrimitive(primary.width)
            updated["image_height"] = JsonPrimitive(primary.height)
            updated["image_mime"] = JsonPrimitive(primary.mime)
            if (registered.size > 1) {
                updated["attachment_ids"] = JsonArray(registered.map { JsonPrimitive(it.id) })
            }
        } else if (converted.isNotEmpty()) {
            updated["image_reuse_available"] = JsonPrimitive(false)
        }
        return parts.toMutableList().apply {
            this[firstTextIndex] = UIMessagePart.Text(JsonObject(updated).toString())
        }
    }

    /**
     * 获取插件的提示词注入
     *
     * 第一个元素: 自动生成的"插件能力总览"(当存在声明了工具的插件时),
     *             让模型不仅"看见"插件工具, 还被明确提醒要主动使用.
     * 后续元素: 各插件 manifest.promptTemplate 中开启了 inject_as_prompt 的模板(保留原机制).
     */
    suspend fun getPluginPromptInjections(): List<String> {
        // 等待插件初始化完成，避免竞态条件
        pluginManager.awaitInitialization()

        val pluginsWithTools = availablePlugins().filter { it.manifest.tools.isNotEmpty() }

        // 只保留"主动性引导"这句话 + 插件名字列表,
        // 不再逐条重复每个工具的 name/description——完整的工具定义
        // (含 name/description/参数 schema) 已独立存在于发给模型的 tools 参数里,
        // 在这里重复列一遍是纯粹的体积浪费。
        val overview = if (pluginsWithTools.isNotEmpty()) {
            val pluginNames = pluginsWithTools.joinToString("、") { it.manifest.name }
            "你当前装载了以下插件提供的工具（完整工具列表和参数见 tools 定义）：${pluginNames}。" +
                "不要只在用户明确点名某个工具时才使用——只要对话场景与某个工具的用途相关，就应该主动考虑调用它，而不是被动等待用户指示。" +
                "部分工具绑定的是持续性的人设/系统状态（例如经营、社交、记录类），更需要你自己记得在合适的时机调用，而不是等用户提醒。"
        } else {
            null
        }

        val manualTemplates = availablePlugins().mapNotNull { plugin ->
            val manifest = plugin.manifest
            val promptTemplate = manifest.promptTemplate ?: return@mapNotNull null
            // 检查 inject_as_prompt 配置是否开启
            val injectConfig = plugin.config["inject_as_prompt"]
            val shouldInject = when (injectConfig) {
                is kotlinx.serialization.json.JsonPrimitive -> {
                    injectConfig.content == "true"
                }
                else -> false
            }
            if (shouldInject) promptTemplate else null
        }

        return buildList {
            if (overview != null) add(overview)
            addAll(manualTemplates)
        }
    }

    /**
     * 获取工具统计信息
     */
    fun getToolStats(): ToolStats {
        val plugins = availablePlugins()
        val totalTools = plugins.sumOf { it.manifest.tools.size }

        return ToolStats(
            totalPlugins = plugins.size,
            totalTools = totalTools,
            pluginDetails = plugins.map { plugin ->
                PluginToolDetail(
                    pluginId = plugin.manifest.id,
                    pluginName = plugin.manifest.name,
                    toolCount = plugin.manifest.tools.size,
                    toolNames = plugin.manifest.tools.map { it.name }
                )
            }
        )
    }

    /**
     * 工具统计信息
     */
    data class ToolStats(
        val totalPlugins: Int,
        val totalTools: Int,
        val pluginDetails: List<PluginToolDetail>
    )

    /**
     * 插件工具详情
     */
    data class PluginToolDetail(
        val pluginId: String,
        val pluginName: String,
        val toolCount: Int,
        val toolNames: List<String>
    )
}
