/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.plugin.provider

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode
import me.rerere.rikkahub.plugin.imagehub.ImageHubException
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrant
import me.rerere.rikkahub.plugin.imagehub.ImageHubItem
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.imagehub.ResolvedHubImage
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.plugin.model.PluginToolParameter
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * Host-managed ImageHub tool (`image_hub`) and `hub_image_*` tool parameter resolver.
 * Strictly isolated from `chat_images` / `attachment_id` and plugin-private `image_id`.
 */
internal class PluginHubImages(
    private val imageHubService: ImageHubService,
) {
    data class EncodedHubPayload(
        val base64: String,
        val mime: String,
        val width: Int,
        val height: Int,
        val originalSha256: String,
        val sha256: String,
        val item: ImageHubItem,
    )

    fun isAuthorizedForRead(plugin: PluginInfo): Boolean =
        ImageHubGrant.READ.permission in plugin.manifest.permissions &&
            imageHubService.hasGrant(plugin.manifest.id, ImageHubGrant.READ)

    fun browserTool(authorizedPluginsProvider: () -> List<PluginInfo>): Tool =
        buildBrowserTool(allowHostAccess = false, authorizedPluginsProvider = authorizedPluginsProvider)

    fun hostBrowserTool(): Tool =
        buildBrowserTool(allowHostAccess = true, authorizedPluginsProvider = { emptyList() })

    private fun buildBrowserTool(
        allowHostAccess: Boolean,
        authorizedPluginsProvider: () -> List<PluginInfo>,
    ): Tool = Tool(
        name = "image_hub",
        description = "列出或预览图片工作台中用户已显式共享的跨窗口图片（独立于当前分支的 chat_images）。" +
            "action=list 支持分页与筛选并返回不透明 hub_image_id；action=preview 需明确传 hub_image_id，" +
            "返回最长边 640px 预览附件及原图 SHA256。严禁猜测或回退到最近一张。",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    putJsonObject("action") {
                        put("type", "string")
                        putJsonArray("enum") { add("list"); add("preview") }
                    }
                    putJsonObject("hub_image_id") {
                        put("type", "string")
                        put("description", "要预览的共享图片不透明编号（action=preview 时必传）。")
                    }
                    putJsonObject("cursor") {
                        put("type", "string")
                        put("description", "上一页返回的 next_cursor。")
                    }
                    putJsonObject("limit") {
                        put("type", "integer")
                        put("description", "每页条数，1..50，默认 20。")
                    }
                    putJsonObject("source_type") {
                        put("type", "string")
                        put("description", "可选来源筛选：upload / generated / plugin_asset。")
                    }
                    putJsonObject("storage_mode") {
                        put("type", "string")
                        put("description", "可选存储模式筛选：ref / copy。")
                    }
                    putJsonObject("producer_id") {
                        put("type", "string")
                        put("description", "可选来源插件 ID 筛选。")
                    }
                },
                required = listOf("action"),
            )
        },
        execute = { params -> browse(params, authorizedPluginsProvider, allowHostAccess) },
    )

    internal suspend fun browse(
        params: JsonElement,
        authorizedPluginsProvider: () -> List<PluginInfo>,
        allowHostAccess: Boolean = false,
    ): List<UIMessagePart> = withContext(Dispatchers.IO) {
        try {
            val callerPluginId: String? = if (allowHostAccess) {
                null
            } else {
                val authorized = authorizedPluginsProvider().firstOrNull { isAuthorizedForRead(it) }
                    ?: throw ImageHubException(
                        ImageHubErrorCode.NOT_FOUND_OR_DENIED,
                        "No enabled plugin currently holds imagehub.read grant.",
                    )
                authorized.manifest.id
            }
            val p = params as? JsonObject ?: throw ImageHubException(
                ImageHubErrorCode.UNSUPPORTED,
                "Tool parameters must be an object",
            )
            when ((p["action"] as? JsonPrimitive)?.contentOrNull) {
                "list" -> {
                    val cursor = (p["cursor"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val limit = ((p["limit"] as? JsonPrimitive)?.intOrNull ?: 20).coerceIn(1, 50)
                    val sourceType = (p["source_type"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val storageMode = (p["storage_mode"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val producerId = (p["producer_id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val page = imageHubService.listShared(
                        callerPluginId = callerPluginId,
                        cursor = cursor,
                        limit = limit,
                        sourceType = sourceType,
                        storageMode = storageMode,
                        producerId = producerId,
                    )
                    listOf(
                        UIMessagePart.Text(
                            buildJsonObject {
                                put("success", true)
                                put("items", JsonArray(page.items.map { itemToJson(it) }))
                                if (page.nextCursor != null) {
                                    put("next_cursor", page.nextCursor)
                                }
                            }.toString()
                        )
                    )
                }

                "preview" -> {
                    val idPrimitive = p["hub_image_id"] as? JsonPrimitive
                    val hubImageId = idPrimitive?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
                        ?: throw ImageHubException(
                            ImageHubErrorCode.NOT_FOUND_OR_DENIED,
                            "preview requires hub_image_id",
                        )
                    val resolved = imageHubService.resolveOriginal(
                        hubImageId = hubImageId,
                        callerPluginId = callerPluginId,
                    )
                    val thumbFile = imageHubService.thumbnailForResolved(resolved, maxEdge = 640)
                    val previewBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(thumbFile.absolutePath, previewBounds)
                    val previewWidth = previewBounds.outWidth.coerceAtLeast(1)
                    val previewHeight = previewBounds.outHeight.coerceAtLeast(1)
                    listOf(
                        UIMessagePart.Text(
                            buildJsonObject {
                                put("success", true)
                                put("hub_image_id", resolved.item.id)
                                put("display_name", resolved.item.displayName)
                                put("source_type", resolved.item.sourceType)
                                if (resolved.item.producerId.isNotBlank()) {
                                    put("producer_id", resolved.item.producerId)
                                }
                                put("storage_mode", resolved.item.storageMode)
                                put("width", resolved.width)
                                put("height", resolved.height)
                                put("mime", resolved.mimeType)
                                put("original_sha256", resolved.sha256)
                                put("preview_width", previewWidth)
                                put("preview_height", previewHeight)
                            }.toString()
                        ),
                        UIMessagePart.Image(thumbFile.toUri().toString()),
                    )
                }

                else -> throw ImageHubException(
                    ImageHubErrorCode.UNSUPPORTED,
                    "action must be list or preview",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImageHubException) {
            listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("success", false)
                        put("code", e.errorCode.code)
                        put("error", e.message ?: e.errorCode.code)
                    }.toString()
                )
            )
        } catch (e: Exception) {
            listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("success", false)
                        put("code", ImageHubErrorCode.NOT_FOUND_OR_DENIED.code)
                        put("error", e.message ?: "Cannot read shared image hub")
                    }.toString()
                )
            )
        }
    }

    internal suspend fun resolveToolParameters(
        pluginId: String,
        permissions: List<String>,
        parameters: List<PluginToolParameter>,
        params: JsonElement,
        onImageResolved: ((JsonObject) -> Unit)? = null,
    ): JsonObject = withContext(Dispatchers.IO) {
        val supplied = params as? JsonObject ?: throw ImageHubException(
            ImageHubErrorCode.UNSUPPORTED,
            "Tool parameters must be an object",
        )
        val hostParameters = parameters.filter { it.source in HUB_IMAGE_SOURCES }
        hostParameters.forEach { parameter ->
            require(parameter.name != "hub_image_id" && parameter.name != "attachment_id") {
                "${parameter.name} is reserved for host image selection"
            }
            val expectedType = when (parameter.source) {
                "hub_image_base64", "hub_image_mime" -> "string"
                "hub_images_list" -> "array"
                else -> error("Unsupported hub parameter source: ${parameter.source}")
            }
            require(parameter.type == expectedType) {
                "Host parameter ${parameter.name} must have type $expectedType"
            }
        }
        if (ImageHubGrant.READ.permission !in permissions ||
            !imageHubService.hasGrant(pluginId, ImageHubGrant.READ)
        ) {
            throw ImageHubException(
                ImageHubErrorCode.NOT_FOUND_OR_DENIED,
                "Shared image parameters require imagehub.read permission and host grant",
            )
        }

        val selector = supplied["hub_image_id"]
        if (selector != null && selector != JsonNull && !(selector is JsonPrimitive && selector.isString)) {
            throw ImageHubException(ImageHubErrorCode.UNSUPPORTED, "hub_image_id must be a string")
        }
        val hubImageId = (selector as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

        var encodedPayload: EncodedHubPayload? = null
        val values = hostParameters.associate { parameter ->
            parameter.name to when (parameter.source) {
                "hub_images_list" -> {
                    val page = imageHubService.listShared(callerPluginId = pluginId, limit = 30)
                    JsonArray(page.items.map { itemToJson(it) })
                }

                else -> {
                    val id = hubImageId ?: throw ImageHubException(
                        ImageHubErrorCode.NOT_FOUND_OR_DENIED,
                        "hub_image_id is required. Use image_hub to list/preview shared images first.",
                    )
                    val resolved = encodedPayload ?: encodePayload(
                        imageHubService.resolveOriginal(hubImageId = id, callerPluginId = pluginId)
                    ).also { encodedPayload = it }
                    JsonPrimitive(if (parameter.source == "hub_image_base64") resolved.base64 else resolved.mime)
                }
            }
        }

        encodedPayload?.let { payload ->
            onImageResolved?.invoke(
                buildJsonObject {
                    put("hub_image_id", payload.item.id)
                    put("display_name", payload.item.displayName)
                    put("source_type", payload.item.sourceType)
                    if (payload.item.producerId.isNotBlank()) {
                        put("producer_id", payload.item.producerId)
                    }
                    put("storage_mode", payload.item.storageMode)
                    put("width", payload.width)
                    put("height", payload.height)
                    put("mime", payload.mime)
                    put("original_sha256", payload.originalSha256)
                    put("sha256", payload.sha256)
                }
            )
        }

        // Model-supplied values cannot override host-owned fields.
        JsonObject(supplied + values)
    }

    private fun encodePayload(resolved: ResolvedHubImage): EncodedHubPayload {
        val longest = maxOf(resolved.width, resolved.height)
        if (longest <= 1600 && resolved.bytes.size <= 4_000_000) {
            return EncodedHubPayload(
                base64 = Base64.encodeToString(resolved.bytes, Base64.NO_WRAP),
                mime = resolved.mimeType,
                width = resolved.width,
                height = resolved.height,
                originalSha256 = resolved.sha256,
                sha256 = resolved.sha256,
                item = resolved.item,
            )
        }
        val scale = minOf(1f, 1600f / longest)
        val width = (resolved.width * scale).toInt().coerceAtLeast(1)
        val height = (resolved.height * scale).toInt().coerceAtLeast(1)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (longest / (inSampleSize * 2) >= 1600) {
                inSampleSize *= 2
            }
        }
        val decoded = BitmapFactory.decodeByteArray(resolved.bytes, 0, resolved.bytes.size, options)
            ?: throw ImageHubException(ImageHubErrorCode.INVALID_IMAGE, "Image decode failed")
        var scaled = decoded
        return try {
            if (decoded.width != width || decoded.height != height) {
                scaled = Bitmap.createScaledBitmap(decoded, width, height, true)
            }
            val keepPng = resolved.mimeType == "image/png" && scaled.hasAlpha()
            val out = ByteArrayOutputStream()
            check(
                scaled.compress(
                    if (keepPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                    if (keepPng) 100 else 85,
                    out,
                )
            )
            val encodedBytes = out.toByteArray()
            EncodedHubPayload(
                base64 = Base64.encodeToString(encodedBytes, Base64.NO_WRAP),
                mime = if (keepPng) "image/png" else "image/jpeg",
                width = width,
                height = height,
                originalSha256 = resolved.sha256,
                sha256 = sha256(encodedBytes),
                item = resolved.item,
            )
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    private fun itemToJson(item: ImageHubItem): JsonObject = buildJsonObject {
        put("hub_image_id", item.id)
        put("display_name", item.displayName)
        put("source_type", item.sourceType)
        if (item.producerId.isNotBlank()) {
            put("producer_id", item.producerId)
        }
        put("storage_mode", item.storageMode)
        put("mime", item.mimeType)
        put("width", item.width)
        put("height", item.height)
        put("byte_size", item.byteSize)
        put("state", item.effectiveState)
        put("available", item.isAvailable)
        put("created_at", item.createdAt)
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
