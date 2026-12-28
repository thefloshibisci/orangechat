/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools
 
import me.rerere.rikkahub.service.createChatInteraction
import kotlinx.serialization.encodeToString
import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import com.whl.quickjs.wrapper.QuickJSContext
import com.whl.quickjs.wrapper.QuickJSObject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.flow.first
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.ImageEditParams
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.ImageGenerationQuality
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.event.AppEvent
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.plugin.imagehub.ImageHubProducers
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.provider.PluginChatImages
import me.rerere.rikkahub.plugin.provider.PluginHubImages
import me.rerere.rikkahub.plugin.provider.TurnImageScope
import java.security.MessageDigest
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.utils.readClipboardText
import me.rerere.rikkahub.utils.writeClipboardText
import me.rerere.rikkahub.data.datastore.getSelectedTTSProvider
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.files.SafeFileResolver
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
 
@Serializable
sealed class LocalToolOption {
    @Serializable
    @SerialName("chart_display")
    data object ChartDisplay : LocalToolOption()

    @Serializable
    @SerialName("javascript_engine")
    data object JavascriptEngine : LocalToolOption()
 
    @Serializable
    @SerialName("time_info")
    data object TimeInfo : LocalToolOption()
 
    @Serializable
    @SerialName("clipboard")
    data object Clipboard : LocalToolOption()
 
    @Serializable
    @SerialName("tts")
    data object Tts : LocalToolOption()
 
    /**
     * AI 主动发起语音通话 (聊着聊着想打就打).
     * 开启后 AI 可在合适时机调用 request_voice_call, 弹出来电界面邀请用户接听.
     */
    @Serializable
    @SerialName("request_voice_call")
    data object RequestVoiceCall : LocalToolOption()
 
    @Serializable
    @SerialName("ask_user")
    data object AskUser : LocalToolOption()
 
    /**
     * 已废弃: 本地短信工具与系统工具(SystemToolOption.Sms)都注册成同名 read_sms,
     * 同时启用会让某些模型因同名工具报错发不出消息。短信读取统一改由系统工具侧提供
     * (设置 → 系统工具 → 启用短信读取工具)。
     *
     * 保留此 sealed 子类仅为向后兼容: 存量助手的 localTools JSON 里可能含 {"type":"sms"},
     * 若删除会导致 Settings 反序列化失败使应用无法启动。它不再出现在 UI, 也不再注册工具。
     */
    @Serializable
    @SerialName("sms")
    data object Sms : LocalToolOption()
 
    @Serializable
    @SerialName("calendar")
    data object Calendar : LocalToolOption()
 
    @Serializable
    @SerialName("web_fetch")
    data object WebFetch : LocalToolOption()
 
    @Serializable
    @SerialName("list_zip_contents")
    data object ListZipContents : LocalToolOption()
 
    /**
     * 已废弃: check_token_usage 工具是个空壳(只返回占位字符串),
     * 已完整删除工具实现和UI卡片。保留此 sealed 子类仅为向后兼容:
     * 存量助手的 localTools JSON 里可能含 {"type":"check_token_usage"},
     * 若删除会导致 Settings 反序列化失败使应用无法启动。它不再出现在 UI, 也不再注册工具。
     */
    @Serializable
    @SerialName("check_token_usage")
    data object CheckTokenUsage : LocalToolOption()
 
    @Serializable
    @SerialName("allow_skip_reply")
    data object AllowSkipReply : LocalToolOption()

    /**
     * 工作流 (Tasker 风格自动化). 开启后向 AI 注册 7 个 workflow_* 工具,
     * AI 可创建/管理事件驱动的工作流 (触发器 + 条件 -> 动作).
     */
    @Serializable
    @SerialName("workflows")
    data object Workflows : LocalToolOption()

    /**
     * 屏幕自动化. 开启后注册 tap/long_press/swipe/scroll/read_window_tree/find_node/
     * click_node/set_text/global_action/take_screenshot 等无障碍服务工具, AI 可控制屏幕.
     * 需用户在系统设置->无障碍中启用西瓜瓣.
     */
    @Serializable
    @SerialName("screen_automation")
    data object ScreenAutomation : LocalToolOption()

    /**
     * SSH 远程连接. 开启后注册 ssh_exec/ssh_exec_saved/save_ssh_host/list_ssh_hosts/
     * delete_ssh_host/ssh_upload/ssh_download/ssh_forget_host_key 工具, AI 可远程执行命令和传文件.
     */
    @Serializable
    @SerialName("ssh")
    data object Ssh : LocalToolOption()
}
 
internal fun imageGenerationInputSchema(
    availableFaceLockRoles: List<ImagePersonaSlot> = emptyList(),
    supportsImageHub: Boolean = false,
) = InputSchema.Obj(
    properties = buildJsonObject {
        put("prompt", buildJsonObject {
            put("type", "string")
            put("description", "Detailed image description")
        })
        put("aspect_ratio", buildJsonObject {
            put("type", "string")
            put("enum", buildJsonArray { IMAGE_ASPECT_RATIO_ARGS.keys.forEach { add(it) } })
            put(
                "description",
                "Optional aspect ratio: 1:1, 3:4, 4:3, 2:3, 3:2, 4:5, 5:4, 16:9, 9:16, or 21:9. " +
                    "Omit to use the default ratio set in Image Generation settings."
            )
        })
        put("quality", buildJsonObject {
            put("type", "string")
            put("enum", buildJsonArray {
                add("auto")
                add("low")
                add("medium")
                add("high")
            })
            put(
                "description",
                "Optional image quality tier: auto, low, medium, or high. Omit to use the default setting."
            )
        })
        put("face_lock_roles", buildJsonObject {
            put("type", "array")
            put("items", buildJsonObject { put("type", "string") })
            put(
                "description",
                buildFaceLockRolesDescription(availableFaceLockRoles)
            )
        })
        put("reference_attachment_ids", buildJsonObject {
            put("type", "array")
            put("items", buildJsonObject { put("type", "string") })
            put(
                "description",
                "Optional list of attachment_id values from this chat branch (e.g. from chat_images or earlier tool results) " +
                    "to attach as reference images for image-to-image editing."
            )
        })
        if (supportsImageHub) {
            put("hub_image_ids", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put(
                    "description",
                    "Optional list of hub_image_id values from the shared ImageHub workbench (returned by image_hub) " +
                        "to attach as reference images for image-to-image editing."
                )
            })
        }
    },
    required = listOf("prompt"),
)

internal fun buildFaceLockRolesDescription(availableFaceLockRoles: List<ImagePersonaSlot>): String {
    val configured = availableFaceLockRoles.filter { it.storedImagePaths.isNotEmpty() }
    if (configured.isEmpty()) {
        return "Optional character roles for face-lock reference images. No character portraits are currently uploaded in Image Generation settings."
    }
    val roleSummary = configured.joinToString("; ") { slot ->
        val aliases = buildList {
            if (slot.isUser) add("user")
            if (slot.isCurrentAssistant) add("self")
            add(slot.roleKey)
        }.distinct().joinToString(" / ")
        val count = slot.storedImagePaths.size
        val noteHint = slot.appearanceNote.takeIf { it.isNotBlank() }?.let { ", note: ${it.take(40)}" }.orEmpty()
        "$aliases (${slot.displayName}, $count photo${if (count > 1) "s" else ""}$noteHint)"
    }
    return "Optional list of character roles whose saved face-lock reference portraits should be attached to keep their face/appearance consistent. " +
        "Pass one or more role keys or names (e.g. [\"self\"], [\"user\"], or [\"user\", \"self\"] for a group photo). " +
        "Configured roles: $roleSummary."
}

internal val IMAGE_ASPECT_RATIO_ARGS = linkedMapOf(
    "1:1" to ImageAspectRatio.SQUARE,
    "3:4" to ImageAspectRatio.PORTRAIT_3_4,
    "4:3" to ImageAspectRatio.LANDSCAPE_4_3,
    "2:3" to ImageAspectRatio.PORTRAIT_2_3,
    "3:2" to ImageAspectRatio.LANDSCAPE_3_2,
    "4:5" to ImageAspectRatio.PORTRAIT_4_5,
    "5:4" to ImageAspectRatio.LANDSCAPE_5_4,
    "16:9" to ImageAspectRatio.LANDSCAPE,
    "9:16" to ImageAspectRatio.PORTRAIT,
    "21:9" to ImageAspectRatio.ULTRAWIDE_21_9,
)

/** Model-chosen ratio wins; unknown or missing values fall back to the saved default. */
internal fun resolveImageAspectRatio(arg: String?, default: ImageAspectRatio): ImageAspectRatio =
    when (val value = arg?.trim()?.lowercase()?.replace('x', ':')) {
        null, "" -> default
        "square" -> ImageAspectRatio.SQUARE
        "landscape" -> ImageAspectRatio.LANDSCAPE
        "portrait" -> ImageAspectRatio.PORTRAIT
        else -> IMAGE_ASPECT_RATIO_ARGS[value] ?: default
    }

internal fun parseToolStringListArg(element: JsonElement?): List<String> = when (element) {
    is JsonArray -> element.mapNotNull { item ->
        (item as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }
    is JsonPrimitive -> element.contentOrNull
        ?.split(',', '，')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()
    else -> emptyList()
}

class LocalTools(
    private val context: Context,
    private val eventBus: AppEventBus,
    private val workflowRepository: me.rerere.rikkahub.workflow.repository.WorkflowRepository,
    private val workflowEngine: me.rerere.rikkahub.workflow.execution.WorkflowEngine,
    private val sshHostRepository: me.rerere.rikkahub.data.repository.SshHostRepository,
    private val settingsStore: me.rerere.rikkahub.data.datastore.SettingsStore,
    private val providerManager: ProviderManager,
    private val filesManager: FilesManager,
    private val pluginManager: me.rerere.rikkahub.plugin.manager.PluginManager,
    private val imageHubService: ImageHubService? = null,
) {
    fun imageHubBrowserTool(): Tool? = imageHubService?.let { PluginHubImages(it).hostBrowserTool() }
    /**
     * Host-side plugin manager for native tool factories assembled by ChatService itself
     * (for example `moments_chat_draft`). Reusing this instance keeps one plugin registry and
     * avoids passing a second PluginManager into ChatService's constructor.
     */
    val hostPluginManager: me.rerere.rikkahub.plugin.manager.PluginManager
        get() = pluginManager

    suspend fun showIncomingChatCall(conversationId: String) {
        eventBus.emit(AppEvent.RequestVoiceCall(conversationId))
        // Notification opens the chat invitation; it never starts recording itself.
        val manager = androidx.core.app.NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled() && (android.os.Build.VERSION.SDK_INT < 33 ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(android.app.NotificationChannel("chat_call_invites", "语音来电邀请", android.app.NotificationManager.IMPORTANCE_HIGH))
            }
            val intent = android.content.Intent(context, me.rerere.rikkahub.RouteActivity::class.java).apply {
                putExtra("conversationId", conversationId)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = android.app.PendingIntent.getActivity(context, conversationId.hashCode(), intent,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            manager.notify(("invite:" + conversationId).hashCode(), androidx.core.app.NotificationCompat.Builder(context, "chat_call_invites")
                .setSmallIcon(me.rerere.rikkahub.R.drawable.small_icon).setContentTitle("收到语音通话邀请")
                .setContentText("点击查看来电，接听后开始通话").setContentIntent(pending).setAutoCancel(true)
                .setTimeoutAfter(60000).build())
        }
    }

    fun imageGenerationTool(
        settingsSnapshot: Settings? = null,
        assistant: Assistant? = null,
        conversationId: Uuid? = null,
        conversation: Conversation? = null,
        turnImageScope: TurnImageScope? = null,
    ): Tool {
        val snapshotRoles = settingsSnapshot
            ?.let { ImageFaceLockPrompt.listPersonaSlots(it, assistant?.id) }
            .orEmpty()
            .filter { slot -> slot.storedImagePaths.any { filesManager.resolvePersonaReferenceFile(it) != null } }
        val toolDescription = buildString {
            append(
                "Generate an image from a prompt using the image model configured in Image Generation settings. " +
                    "Use when the person asks for a picture, illustration, portrait, or edit."
            )
            if (snapshotRoles.isNotEmpty()) {
                val names = snapshotRoles.joinToString(", ") { it.displayName }
                append(
                    " Supports face-lock character consistency via `face_lock_roles` (configured: $names)."
                )
            }
            if (imageHubService != null) {
                append(
                    " Supports referencing shared ImageHub workbench images via `hub_image_ids` (discover IDs with `image_hub`)."
                )
            }
        }
        return Tool(
            name = "generate_image",
            description = toolDescription,
            parameters = { imageGenerationInputSchema(snapshotRoles, supportsImageHub = imageHubService != null) },
            execute = { args ->
                val prompt = args.jsonObject["prompt"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (prompt.isBlank()) {
                    listOf(UIMessagePart.Text("Image prompt is empty"))
                } else {
                    val tempHubFiles = mutableListOf<File>()
                    try {
                        runCatching {
                    val settings = settingsStore.settingsFlow.first()
                    val model = settings.findModelById(settings.imageGenerationModelId)
                        ?: error("No image model configured")
                    val provider = model.findProvider(settings.providers)
                        ?: error("Image provider not found")
                    val providerSetting = settings.providers.first { it.id == provider.id }
                    val aspectRatio = resolveImageAspectRatio(
                        args.jsonObject["aspect_ratio"]?.jsonPrimitive?.contentOrNull,
                        settings.imageGenerationAspectRatio,
                    )
                    val quality = ImageGenerationQuality.fromArgOrNull(
                        args.jsonObject["quality"]?.jsonPrimitive?.contentOrNull
                    ) ?: settings.imageGenerationQuality

                    val requestedFaceLockRoles = parseToolStringListArg(args.jsonObject["face_lock_roles"])
                    val allSlots = ImageFaceLockPrompt.listPersonaSlots(settings, assistant?.id)
                    val faceLock = ImageFaceLockPrompt.resolveSelection(
                        requestedRoles = requestedFaceLockRoles,
                        slots = allSlots,
                        resolveFile = filesManager::resolvePersonaReferenceFile,
                    )

                    val requestedAttachmentIds = parseToolStringListArg(
                        args.jsonObject["reference_attachment_ids"]
                    ).take(4)
                    val (chatRefFiles, unresolvedAttachments) = resolveChatReferenceImageFiles(
                        requestedIds = requestedAttachmentIds,
                        conversationId = conversationId,
                        conversation = conversation,
                        turnImageScope = turnImageScope,
                    )

                    val requestedHubIds = parseToolStringListArg(
                        args.jsonObject["hub_image_ids"]
                    ).take(4)
                    val (hubRefFiles, unresolvedHubIds) = resolveHubReferenceImageFiles(
                        requestedIds = requestedHubIds,
                        tempFilesOut = tempHubFiles,
                    )

                    val combinedRefFiles = (faceLock.allImageFiles + chatRefFiles + hubRefFiles)
                        .distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
                        .take(8)
                    val extraRefCount = (combinedRefFiles.size - faceLock.allImageFiles.size).coerceAtLeast(0)
                    val effectivePrompt = ImageFaceLockPrompt.buildFaceLockPrompt(
                        userPrompt = prompt,
                        resolvedSlots = faceLock.resolvedSlots,
                        extraReferenceCount = extraRefCount,
                    )

                    val providerImpl = providerManager.getProviderByType(provider)
                    val result = if (combinedRefFiles.isNotEmpty()) {
                        providerImpl.editImage(
                            providerSetting,
                            ImageEditParams(
                                model = model,
                                prompt = effectivePrompt,
                                images = combinedRefFiles.map { it.absolutePath },
                                numOfImages = 1,
                                aspectRatio = aspectRatio,
                                quality = quality,
                                customHeaders = model.customHeaders,
                                customBody = model.customBodies,
                            ),
                        )
                    } else {
                        providerImpl.generateImage(
                            providerSetting,
                            ImageGenerationParams(
                                model = model,
                                prompt = effectivePrompt,
                                numOfImages = 1,
                                aspectRatio = aspectRatio,
                                quality = quality,
                                customHeaders = model.customHeaders,
                                customBody = model.customBodies,
                            ),
                        )
                    }
                    check(result.items.isNotEmpty()) { "Image provider returned no images" }

                    val callKey = Uuid.random().toString()
                    val registeredAttachmentIds = mutableListOf<String>()
                    val sharedHubImageIds = mutableListOf<String>()
                    val images = result.items.mapIndexed { index, item ->
                        val ext = when (item.mimeType.lowercase().substringBefore(';').trim()) {
                            "image/jpeg", "image/jpg" -> "jpg"
                            "image/webp" -> "webp"
                            else -> "png"
                        }
                        val file = File(filesManager.getImagesDir(), "chat_${Uuid.random()}.$ext")
                        filesManager.createImageFileFromBase64(
                            item.data.filterNot(Char::isWhitespace),
                            file.absolutePath,
                        )
                        registerGeneratedImageInTurnScope(
                            turnImageScope = turnImageScope,
                            file = file,
                            mimeType = item.mimeType,
                            callKey = callKey,
                            imageIndex = index,
                        )?.let { registeredAttachmentIds.add(it.id) }
                        runCatching {
                            imageHubService?.registerGeneratedFile(
                                fileName = file.name,
                                producerPluginId = ImageHubProducers.NATIVE_IMGGEN,
                                toolName = "generate_image",
                            )
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                        }.getOrNull()?.let { hubId ->
                            sharedHubImageIds.add(hubId)
                        }
                        UIMessagePart.Image(file.toUri().toString())
                    }

                    val summary = buildString {
                        append("Generated ${images.size} image(s) (${aspectRatio.ratio}).")
                        if (faceLock.usedRoleLabels.isNotEmpty()) {
                            append(" Face-lock roles used: ${faceLock.usedRoleLabels.joinToString(", ")}.")
                        }
                        if (combinedRefFiles.isNotEmpty()) {
                            append(" Reference images attached: ${combinedRefFiles.size}.")
                        }
                        if (registeredAttachmentIds.isNotEmpty()) {
                            append(" Same-turn attachment_id: ${registeredAttachmentIds.joinToString(", ")}.")
                        }
                        if (sharedHubImageIds.isNotEmpty()) {
                            append(" Shared hub_image_id: ${sharedHubImageIds.joinToString(", ")}.")
                        }
                        if (faceLock.unresolvedRoles.isNotEmpty()) {
                            append(" Note: no reference portrait found for: ${faceLock.unresolvedRoles.joinToString(", ")}.")
                        }
                        if (unresolvedAttachments.isNotEmpty()) {
                            append(" Note: ignored unavailable reference_attachment_ids: ${unresolvedAttachments.joinToString(", ")}.")
                        }
                        if (unresolvedHubIds.isNotEmpty()) {
                            append(" Note: ignored unavailable hub_image_ids: ${unresolvedHubIds.joinToString(", ")}.")
                        }
                    }
                    listOf(UIMessagePart.Text(summary)) + images
                        }.getOrElse {
                    if (it is CancellationException) throw it
                    val detail = it.message
                        ?.replace(Regex("(?i)bearer\\s+\\S+"), "Bearer [REDACTED]")
                        ?.replace(Regex("sk-[A-Za-z0-9_-]{8,}"), "[REDACTED]")
                        ?.trim()
                        ?.take(200)
                        ?.takeIf { msg -> msg.isNotEmpty() }
                    val suffix = detail?.let { msg -> " ($msg)" }.orEmpty()
                    listOf(
                        UIMessagePart.Text(
                            "Image generation failed$suffix. Check the image model in Image Generation settings; do not claim an image was generated."
                        )
                    )
                        }
                    } finally {
                        tempHubFiles.forEach { file -> runCatching { file.delete() } }
                    }
                }
            },
        )
    }

    private suspend fun resolveHubReferenceImageFiles(
        requestedIds: List<String>,
        tempFilesOut: MutableList<File>,
    ): Pair<List<File>, List<String>> {
        if (requestedIds.isEmpty()) return emptyList<File>() to emptyList()
        val service = imageHubService ?: return emptyList<File>() to requestedIds
        val dir = File(context.cacheDir, "imggen_hub_refs").apply { mkdirs() }
        val resolved = mutableListOf<File>()
        val unresolved = mutableListOf<String>()
        for (id in requestedIds) {
            val item = runCatching {
                service.resolveOriginal(hubImageId = id, callerPluginId = null)
            }.onFailure { err ->
                if (err is CancellationException) throw err
            }.getOrNull()
            if (item == null) {
                unresolved.add(id)
                continue
            }
            val ext = when (item.mimeType.lowercase()) {
                "image/jpeg", "image/jpg" -> "jpg"
                "image/webp" -> "webp"
                else -> "png"
            }
            val tempFile = File(dir, "hub_ref_${Uuid.random()}.$ext")
            val wrote = runCatching {
                tempFile.writeBytes(item.bytes)
                tempFile.isFile && tempFile.length() > 0L
            }.getOrDefault(false)
            if (wrote) {
                tempFilesOut.add(tempFile)
                resolved.add(tempFile)
            } else {
                runCatching { tempFile.delete() }
                unresolved.add(id)
            }
        }
        return resolved to unresolved
    }

    private fun resolveChatReferenceImageFiles(
        requestedIds: List<String>,
        conversationId: Uuid?,
        conversation: Conversation?,
        turnImageScope: TurnImageScope?,
    ): Pair<List<File>, List<String>> {
        if (requestedIds.isEmpty()) return emptyList<File>() to emptyList()
        val allowedRoots = listOf("images", "upload").mapNotNull {
            runCatching { File(context.filesDir, it).canonicalFile }.getOrNull()
        }
        val supportedExtensions = setOf("png", "jpg", "jpeg", "webp")
        val galleryById = if (conversationId != null && conversation != null) {
            PluginChatImages(context)
                .gallerySources(conversation.currentMessages, conversationId.toString())
                .associateBy { it.id }
        } else {
            emptyMap()
        }
        val resolved = mutableListOf<File>()
        val unresolved = mutableListOf<String>()
        requestedIds.forEach { id ->
            val rawPath = turnImageScope?.resolveDynamicEntryById(id)?.canonicalPath
                ?: galleryById[id]?.uri?.let { TurnImageScope.canonicalFilePath(it) }
            val canonical = rawPath?.let { runCatching { File(it).canonicalFile }.getOrNull() }
            val valid = canonical != null &&
                canonical.isFile &&
                canonical.length() > 0L &&
                canonical.extension.lowercase() in supportedExtensions &&
                allowedRoots.any { root -> canonical.path.startsWith(root.path + File.separator) }
            if (valid) {
                resolved.add(requireNotNull(canonical))
            } else {
                unresolved.add(id)
            }
        }
        return resolved to unresolved
    }

    private fun registerGeneratedImageInTurnScope(
        turnImageScope: TurnImageScope?,
        file: File,
        mimeType: String,
        callKey: String,
        imageIndex: Int,
    ): TurnImageScope.DynamicEntry? {
        if (turnImageScope == null || !file.isFile || file.length() <= 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        val width = bounds.outWidth.takeIf { it > 0 } ?: 1024
        val height = bounds.outHeight.takeIf { it > 0 } ?: 1024
        val sha256 = runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes())
                .joinToString("") { "%02x".format(it) }
        }.getOrNull() ?: return null
        return turnImageScope.registerToolImage(
            pluginId = "builtin",
            toolName = "generate_image",
            callKey = callKey,
            imageIndex = imageIndex,
            file = file,
            width = width,
            height = height,
            mime = mimeType.substringBefore(';').ifBlank { "image/png" },
            sha256 = sha256,
            name = file.name,
        )
    }
    val javascriptTool by lazy {
        Tool(
            name = "eval_javascript",
            needsApproval = true,
            description = """
                Execute JavaScript code using QuickJS engine (ES2020).
                The result is the value of the last expression in the code.
                For calculations with decimals, use toFixed() to control precision.
                Console output (log/info/warn/error) is captured and returned in 'logs' field.
                No DOM or Node.js APIs available.
                Example: '1 + 2' returns 3; 'const x = 5; x * 2' returns 10.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("code", buildJsonObject {
                            put("type", "string")
                            put("description", "The JavaScript code to execute")
                        })
                    },
                    required = listOf("code")
                )
            },
            execute = {
                me.rerere.rikkahub.utils.QuickJsRuntime.ensureInitialized()
                val logs = arrayListOf<String>()
                val context = QuickJSContext.create()
                context.setConsole(object : QuickJSContext.Console {
                    override fun log(info: String?) {
                        logs.add("[LOG] $info")
                    }
 
                    override fun info(info: String?) {
                        logs.add("[INFO] $info")
                    }
 
                    override fun warn(info: String?) {
                        logs.add("[WARN] $info")
                    }
 
                    override fun error(info: String?) {
                        logs.add("[ERROR] $info")
                    }
                })
                val code = it.jsonObject["code"]?.jsonPrimitive?.contentOrNull
                val result = context.evaluate(code)
                val payload = buildJsonObject {
                    if (logs.isNotEmpty()) {
                        put("logs", JsonPrimitive(logs.joinToString("\n")))
                    }
                    put(
                        key = "result",
                        element = when (result) {
                            null -> JsonNull
                            is QuickJSObject -> JsonPrimitive(result.stringify())
                            else -> JsonPrimitive(result.toString())
                        }
                    )
                }
                listOf(UIMessagePart.Text(payload.toString()))
            }
        )
    }
 
    val timeTool by lazy {
        Tool(
            name = "get_time_info",
            description = """
                Get the current local date and time info from the device.
                Returns year/month/day, weekday, ISO date/time strings, timezone, and timestamp.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject { }
                )
            },
            execute = {
                val now = ZonedDateTime.now()
                val date = now.toLocalDate()
                val time = now.toLocalTime().withNano(0)
                val weekday = now.dayOfWeek
                val payload = buildJsonObject {
                    put("year", date.year)
                    put("month", date.monthValue)
                    put("day", date.dayOfMonth)
                    put("weekday", weekday.getDisplayName(TextStyle.FULL, Locale.getDefault()))
                    put("weekday_en", weekday.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                    put("weekday_index", weekday.value)
                    put("date", date.toString())
                    put("time", time.toString())
                    put("datetime", now.withNano(0).toString())
                    put("timezone", now.zone.id)
                    put("utc_offset", now.offset.id)
                    put("timestamp_ms", now.toInstant().toEpochMilli())
                }
                listOf(UIMessagePart.Text(payload.toString()))
            }
        )
    }
 
    val clipboardTool by lazy {
        Tool(
            name = "clipboard_tool",
            description = """
                Read or write plain text from the device clipboard.
                Use action: read or write. For write, provide text.
                Do NOT write to the clipboard unless the user has explicitly requested it.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "string")
                            put(
                                "enum",
                                kotlinx.serialization.json.buildJsonArray {
                                    add("read")
                                    add("write")
                                }
                            )
                            put("description", "Operation to perform: read or write")
                        })
                        put("text", buildJsonObject {
                            put("type", "string")
                            put("description", "Text to write to the clipboard (required for write)")
                        })
                    },
                    required = listOf("action")
                )
            },
            execute = {
                val params = it.jsonObject
                val action = params["action"]?.jsonPrimitive?.contentOrNull ?: error("action is required")
                when (action) {
                    "read" -> {
                        val payload = buildJsonObject {
                            put("text", context.readClipboardText())
                        }
                        listOf(UIMessagePart.Text(payload.toString()))
                    }
 
                    "write" -> {
                        val text = params["text"]?.jsonPrimitive?.contentOrNull ?: error("text is required")
                        context.writeClipboardText(text)
                        val payload = buildJsonObject {
                            put("success", true)
                            put("text", text)
                        }
                        listOf(UIMessagePart.Text(payload.toString()))
                    }
 
                    else -> error("unknown action: $action, must be one of [read, write]")
                }
            }
        )
    }
 
    private val savedSpeechGenerator by lazy { SavedSpeechGenerator(context, filesManager) }

    val ttsTool: Tool
        get() = speechMessageTool(
            selectedProvider = { settingsStore.settingsFlow.value.getSelectedTTSProvider() },
            generate = savedSpeechGenerator::generate,
        )

    val askUserTool by lazy {
        Tool(
            name = "ask_user",
            description = """
                Ask the user one or more questions when you need clarification, additional information, or confirmation.
                Each question can optionally provide a list of suggested options for the user to choose from.
                The user may select an option or provide their own free-text answer for each question.
                The answers will be returned as a JSON object mapping question IDs to the user's responses.
            """.trimIndent().replace("\n", " "),
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("questions", buildJsonObject {
                            put("type", "array")
                            put("description", "List of questions to ask the user")
                            put("items", buildJsonObject {
                                put("type", "object")
                                put("properties", buildJsonObject {
                                    put("id", buildJsonObject {
                                        put("type", "string")
                                        put("description", "Unique identifier for this question")
                                    })
                                    put("question", buildJsonObject {
                                        put("type", "string")
                                        put("description", "The question text to display to the user")
                                    })
                                    put("options", buildJsonObject {
                                        put("type", "array")
                                        put(
                                            "description",
                                            "Optional list of suggested options for the user to choose from"
                                        )
                                        put("items", buildJsonObject {
                                            put("type", "string")
                                        })
                                    })
                                    put("selection_type", buildJsonObject {
                                        put("type", "string")
                                        put(
                                            "enum",
                                            kotlinx.serialization.json.buildJsonArray {
                                                add("text")
                                                add("single")
                                                add("multi")
                                            }
                                        )
                                        put(
                                            "description",
                                            "Answer type: text (free text input, default), single (select exactly one option), multi (select one or more options)"
                                        )
                                    })
                                })
                                put("required", kotlinx.serialization.json.buildJsonArray {
                                    add("id")
                                    add("question")
                                })
                            })
                        })
                    },
                    required = listOf("questions")
                )
            },
            needsApproval = true,
            execute = {
                error("ask_user tool should be handled by HITL flow")
            }
        )
    }
 
    /**
     * AI 主动发起语音通话工具.
     * conversationId 在工具构建时闭包捕获 (execute 拿不到上下文),
     * 由 ChatService 在组装工具列表时传入当前会话 id.
     */
    private fun createRequestVoiceCallTool(conversationId: String) = Tool(
        name = "request_voice_call",
        description = """
            Proactively initiate a voice call to the user, like making a phone call.
            The user will see an incoming-call screen and can choose to answer or decline.
            Use this when a voice conversation would be more natural than text — for example
            when the topic is emotional, complex, or the user seems to want real-time back-and-forth.
            Do NOT overuse this; typically at most once per conversation unless the user asks.
            The tool returns whether the call was successfully requested (does not indicate whether the user answered).
        """.trimIndent().replace("\n", " "),
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("reason", buildJsonObject {
                        put("type", "string")
                        put(
                            "description",
                            "A short reason why a voice call is being initiated now (shown briefly to the user). Optional."
                        )
                    })
                },
                required = emptyList()
            )
        },
        execute = {
            val service = org.koin.core.context.GlobalContext.get().get<me.rerere.rikkahub.service.ChatService>()
            val id = Uuid.parse(conversationId)
            val assistantId = service.getConversationFlow(id).value.assistantId
            val card = service.createChatInteraction(id, assistantId, "assistant", "call",
                note = it.jsonObject["reason"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                requestId = Uuid.random().toString())
            if (card.status == "pending") showIncomingChatCall(conversationId)
            listOf(UIMessagePart.Text(kotlinx.serialization.json.Json.encodeToString(card)))
        }
    )
 
    val webFetchTool by lazy {
        Tool(
            name = "web_fetch",
            description = "Fetch the content of a web page and return clean readable text. Automatically strips HTML tags, scripts, styles and extracts the main text content. Useful for reading articles, news, documentation, or any web page. Supports timeout and max length limits.",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("url", buildJsonObject { put("type", "string"); put("description", "URL to fetch") })
                        put("max_length", buildJsonObject { put("type", "integer"); put("description", "Max content length in chars (default 10000)") })
                        put("raw", buildJsonObject { put("type", "boolean"); put("description", "If true, return raw HTML instead of cleaned text (default false)") })
                    },
                    required = listOf("url")
                )
            },
            execute = {
                val url = it.jsonObject["url"]?.jsonPrimitive?.contentOrNull ?: error("url is required")
                val maxLen = (it.jsonObject["max_length"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 10000)
                    .coerceIn(1, 200_000)
                val raw = it.jsonObject["raw"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                try {
                    val (code, body, finalUrl) = fetchPublicUrlBounded(url, MAX_WEB_FETCH_BYTES)
                    val content = if (raw || !body.contains("<")) body else HtmlToText.convert(body)
                    val truncated = if (content.length > maxLen) content.take(maxLen) + "...[truncated]" else content
                    listOf(UIMessagePart.Text(buildJsonObject {
                        put("success", code in 200..299); put("status_code", code); put("url", finalUrl)
                        put("content", truncated); put("content_length", content.length)
                    }.toString()))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    listOf(UIMessagePart.Text(buildJsonObject { put("success", false); put("error", e.message ?: "") }.toString()))
                }
            }
        )
    }

    val listZipContentsTool by lazy {
        Tool(
            name = "list_zip_contents",
            description = "List the contents of a ZIP file. Returns file names, sizes, and compressed sizes. Supports local file paths or content URIs.",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        put("path", buildJsonObject { put("type", "string"); put("description", "File path or content URI of the ZIP file") })
                    },
                    required = listOf("path")
                )
            },
            execute = {
                val path = it.jsonObject["path"]?.jsonPrimitive?.contentOrNull ?: error("path is required")
                try {
                    val inputStream = if (path.startsWith("content://")) {
                        context.contentResolver.openInputStream(android.net.Uri.parse(path))
                    } else {
                        val allowedRoots = listOfNotNull(
                            File(context.filesDir, FileFolders.UPLOAD),
                            File(context.filesDir, FileFolders.SKILLS),
                            context.cacheDir,
                            context.getExternalFilesDir(null),
                        )
                        val resolved = allowedRoots.firstNotNullOfOrNull { root ->
                            SafeFileResolver.resolveInside(root, path)
                        } ?: error("Access denied: path is outside allowed directories")
                        require(resolved.isFile) { "File does not exist" }
                        resolved.inputStream()
                    }
                    inputStream?.use { stream ->
                        java.util.zip.ZipInputStream(stream).use { zis ->
                            val entries = mutableListOf<Map<String, Any>>()
                            var truncated = false
                            var entry = zis.nextEntry
                            while (entry != null) {
                                if (entries.size >= MAX_ZIP_LIST_ENTRIES) {
                                    truncated = true
                                    zis.closeEntry()
                                    break
                                }
                                entries.add(mapOf("name" to entry.name, "size" to entry.size, "compressed_size" to entry.compressedSize))
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                            listOf(UIMessagePart.Text(buildJsonObject {
                                put("success", true); put("count", entries.size)
                                put("truncated", truncated)
                                put("entries", kotlinx.serialization.json.buildJsonArray {
                                    entries.forEach { e ->
                                        add(buildJsonObject {
                                            put("name", e["name"].toString())
                                            put("size", e["size"] as Long)
                                            put("compressed_size", e["compressed_size"] as Long)
                                        })
                                    }
                                })
                            }.toString()))
                        }
                    } ?: listOf(UIMessagePart.Text(buildJsonObject { put("success", false); put("error", "Cannot open file") }.toString()))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    listOf(UIMessagePart.Text(buildJsonObject { put("success", false); put("error", e.message ?: "") }.toString()))
                }
            }
        )
    }

    private fun fetchPublicUrlBounded(rawUrl: String, maxBytes: Int): Triple<Int, String, String> {
        var current = validatePublicFetchUrl(rawUrl)
        var redirects = 0
        while (true) {
            val connection = (current.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; AI Assistant)")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml,text/plain,application/json,*/*")
                instanceFollowRedirects = false
            }
            try {
                val code = connection.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Redirect missing Location header")
                    redirects++
                    if (redirects > 3) throw IOException("Too many redirects")
                    current = validatePublicFetchUrl(URL(current, location).toString())
                    continue
                }
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = if (stream != null) {
                    readBoundedText(stream, maxBytes)
                } else {
                    if (code in 200..299) "" else "HTTP $code"
                }
                return Triple(code, body, current.toString())
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun validatePublicFetchUrl(rawUrl: String): URL {
        val url = URL(rawUrl)
        val protocol = url.protocol.lowercase(Locale.ROOT)
        require(protocol == "http" || protocol == "https") { "Unsupported URL scheme: $protocol" }
        val host = url.host
        require(!host.isNullOrBlank()) { "URL host is missing" }
        val addresses = InetAddress.getAllByName(host)
        require(addresses.isNotEmpty() && addresses.none(::isBlockedFetchAddress)) {
            "Access to private or local addresses is blocked"
        }
        return url
    }

    private fun isBlockedFetchAddress(address: InetAddress): Boolean {
        if (
            address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0 || (b0 == 100 && b1 in 64..127)) {
                return true
            }
        } else if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            if ((first and 0xFE) == 0xFC) {
                return true
            }
        }
        return false
    }

    private fun readBoundedText(stream: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                val remaining = maxBytes - total
                if (remaining <= 0) break
                val toWrite = minOf(read, remaining)
                output.write(buffer, 0, toWrite)
                total += toWrite
                if (toWrite < read) break
            }
        }
        return output.toByteArray().toString(Charsets.UTF_8)
    }

    private companion object {
        const val MAX_WEB_FETCH_BYTES = 2 * 1024 * 1024
        const val MAX_ZIP_LIST_ENTRIES = 2_000
    }
 
    fun getTools(
        options: List<LocalToolOption>,
        conversationId: String? = null,
    ): List<Tool> = buildTools(options, conversationId, ToolInvocationContext.EMPTY)

    /**
     * 工具调用上下文重载 - 供工作流引擎等无头调用方使用. 在基础工具之上额外注册
     * workflow_* 工具 (当助手开启了 Workflows 选项时), 以便 AI 能创建/管理工作流.
     *
     * [momentsBudgetRegistry] is the registry for user-turn scoped LocalMoments reads. ChatService
     * passes its process-owned registry plus the current user-message anchor, so approval rebuilds
     * resolve the same budget in buildLocalMomentsTools. Headless/legacy callers may omit them.
     */
    fun getTools(
        options: List<LocalToolOption>,
        invocationContext: ToolInvocationContext,
        momentsBudgetRegistry: LocalMomentsBudgetRegistry? = null,
        momentsBudgetAnchorUserId: String? = null,
    ): List<Tool> {
        val tools = buildTools(
            options,
            invocationContext.callerConversationId,
            invocationContext,
            momentsBudgetRegistry,
            momentsBudgetAnchorUserId,
        )
        if (options.contains(LocalToolOption.Workflows)) {
            // knownToolNamesProvider 返回空集 = 跳过创建时的工具名校验, 改在触发时由
            // ToolSurfaceBuilder 构建的完整工具面 (含 system/MCP/plugin) 校验. 这样 AI
            // 能在动作里引用 post_notification/set_torch/mcp_*/plg_* 等非本地工具.
            tools.add(me.rerere.rikkahub.workflow.tools.workflowCreateTool(
                workflowRepository,
                knownToolNamesProvider = { emptyList() },
                callerContext = invocationContext,
            ))
            tools.add(me.rerere.rikkahub.workflow.tools.workflowListTool(workflowRepository))
            tools.add(me.rerere.rikkahub.workflow.tools.workflowGetTool(workflowRepository))
            tools.add(me.rerere.rikkahub.workflow.tools.workflowUpdateTool(
                workflowRepository,
                knownToolNamesProvider = { emptyList() },
                callerContext = invocationContext,
            ))
            tools.add(me.rerere.rikkahub.workflow.tools.workflowDeleteTool(workflowRepository))
            tools.add(me.rerere.rikkahub.workflow.tools.workflowSetEnabledTool(workflowRepository))
            tools.add(me.rerere.rikkahub.workflow.tools.workflowRunTool(workflowEngine, workflowRepository))
        }
        return tools
    }

    private fun buildTools(
        options: List<LocalToolOption>,
        conversationId: String? = null,
        invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
        momentsBudgetRegistry: LocalMomentsBudgetRegistry? = null,
        momentsBudgetAnchorUserId: String? = null,
    ): MutableList<Tool> {
        val tools = mutableListOf<Tool>()
        if (options.contains(LocalToolOption.ChartDisplay)) {
            tools.add(me.rerere.rikkahub.data.ai.tools.local.buildChartDisplayTool())
        }
        if (options.contains(LocalToolOption.JavascriptEngine)) {
            tools.add(javascriptTool)
        }
        if (options.contains(LocalToolOption.TimeInfo)) {
            tools.add(timeTool)
        }
        if (options.contains(LocalToolOption.Clipboard)) {
            tools.add(clipboardTool)
        }
        if (options.contains(LocalToolOption.Tts)) {
            tools.add(ttsTool)
        }
        if (options.contains(LocalToolOption.RequestVoiceCall) && conversationId != null) {
            tools.add(createRequestVoiceCallTool(conversationId))
        }
        if (options.contains(LocalToolOption.AskUser)) {
            tools.add(askUserTool)
        }
        // 注: 本地短信工具已废弃, 与系统工具同名冲突。改由系统工具侧提供。
        if (options.contains(LocalToolOption.Calendar)) {
            tools.add(createCalendarTool(context))
        }
        if (options.contains(LocalToolOption.Calendar)) {
            tools.add(createAnniversaryManageTool(settingsStore))
        }
        if (options.contains(LocalToolOption.WebFetch)) {
            tools.add(webFetchTool)
        }
        if (options.contains(LocalToolOption.ListZipContents)) {
            tools.add(listZipContentsTool)
        }
        if (options.contains(LocalToolOption.ScreenAutomation)) {
            // 屏幕自动化工具 - 需无障碍服务. wake_screen 已由 SystemTools 提供, 不重复注册.
            tools.add(me.rerere.rikkahub.data.ai.tools.local.tapTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.longPressTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.swipeTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.readWindowTreeTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.findNodeTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.clickNodeTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.setTextTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.scrollTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.globalActionTool(invocationContext))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.takeScreenshotTool(context))
        }
        if (options.contains(LocalToolOption.Ssh)) {
            tools.add(me.rerere.rikkahub.data.ai.tools.local.sshExecTool(context))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.saveSshHostTool(sshHostRepository))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.listSshHostsTool(sshHostRepository))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.deleteSshHostTool(sshHostRepository))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.sshExecSavedTool(context, sshHostRepository))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.sshUploadTool(context, sshHostRepository))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.sshDownloadTool(context, sshHostRepository))
            tools.add(me.rerere.rikkahub.data.ai.tools.local.forgetSshHostKeyTool(context))
        }
        // 朋友圈助手读取工具。是否真正注册由宿主原生门槛决定（插件安装并启用、localdata read
        // 授权、LocalTaskSettings 参与助手、非 headless 的正常聊天），模型无法自证身份。
        if (!invocationContext.isHeadless && invocationContext.callerAssistantId != null) {
            tools.addAll(
                buildLocalMomentsTools(
                    context = context,
                    settingsStore = settingsStore,
                    pluginManager = pluginManager,
                    filesManager = filesManager,
                    invocationContext = invocationContext,
                    budgetRegistry = momentsBudgetRegistry,
                    budgetAnchorUserId = momentsBudgetAnchorUserId,
                ),
            )
        }
        return tools
    }
}
