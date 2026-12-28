/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.plugin.webview

import android.net.Uri
import android.util.Base64
import android.webkit.WebResourceResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.rerere.rikkahub.plugin.data.PluginDataStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode
import me.rerere.rikkahub.plugin.imagehub.ImageHubException
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrant
import me.rerere.rikkahub.plugin.imagehub.ImageHubItem
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.imagehub.ImageHubStorageMode
import me.rerere.rikkahub.plugin.model.PluginInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap

internal data class ImageHubHandoffRequest(
    val assetKey: String?,
    val hubImageId: String?,
    val storageMode: String,
    val callback: (JSONObject) -> Unit,
)

/**
 * Native WebView bridge & streaming media route (`https://imagehub.invalid/`) for ImageHub.
 *
 * Security invariants:
 * - Preview URLs carry a dedicated per-page `mediaPageToken`, never the `bridge://` `pageToken`.
 * - `/private/<mediaToken>/<assetKey>` only reads the calling plugin's own `PluginDataStore`.
 * - `/shared/<mediaToken>/<hubImageId>` requires either an active `imagehub.read` host grant OR
 *   a valid single-item transfer ticket bound to `(pluginId, hubImageId)`.
 * - Previewing a pending transfer ticket never consumes it, so subsequent `importImage` works.
 * - `importImage` defaults to `overwrite = false` (`slot_occupied` on collision), never triggers
 *   chat messages, remote fetches, model generation, or billing.
 */
internal class ImageHubWebBridge(
    private val pluginInfo: PluginInfo,
    private val dataStore: PluginDataStore,
    private val imageHubService: ImageHubService,
    private val scope: CoroutineScope,
    private val mediaPageTokenProvider: () -> String,
    private val pageEpochProvider: () -> Long = { 0L },
    private val isPageActive: () -> Boolean,
    private val onRequestConsent: (ImageHubGrant, (Boolean) -> Unit) -> Unit,
    private val onOpenWithPlugin: (ImageHubHandoffRequest) -> Unit,
    private val post: (String) -> Unit,
) {
    private val pluginId: String get() = pluginInfo.manifest.id
    private val permissions: List<String> get() = pluginInfo.manifest.permissions

    fun interceptMediaRequest(
        uri: Uri,
        method: String?,
        trustedPage: Boolean,
        trustedReferer: Boolean,
    ): WebResourceResponse {
        if (!isPageActive() || !trustedPage || !trustedReferer || !method.equals("GET", ignoreCase = true)) {
            return emptyResponse(403, "Forbidden")
        }
        val segments = uri.pathSegments
        if (segments.size != 3) {
            return emptyResponse(404, "Not Found")
        }
        val kind = segments[0]
        val token = segments[1]
        val targetId = segments[2]
        if (token != mediaPageTokenProvider() || token.isBlank()) {
            return emptyResponse(403, "Forbidden")
        }

        val maxEdgeParam = uri.getQueryParameter("maxEdge")?.toIntOrNull()
        val maxEdge = maxEdgeParam?.coerceIn(64, 2048)

        return try {
            when (kind) {
                "private" -> {
                    if (!KEY_REGEX.matches(targetId)) return emptyResponse(404, "Not Found")
                    if (maxEdge != null) {
                        val file = runBlocking(Dispatchers.IO) {
                            imageHubService.privateAssetThumbnailFile(pluginId, targetId, maxEdge)
                        }
                        WebResourceResponse(
                            "image/png", null, 200, "OK",
                            MEDIA_HEADERS,
                            FileInputStream(file),
                        )
                    } else {
                        val (bytes, mime) = runBlocking(Dispatchers.IO) {
                            imageHubService.readPluginPrivateAssetBytes(pluginId, targetId)
                        }
                        WebResourceResponse(
                            mime, null, 200, "OK",
                            MEDIA_HEADERS,
                            ByteArrayInputStream(bytes),
                        )
                    }
                }

                "shared" -> {
                    if (!targetId.startsWith("hub_") || !KEY_REGEX.matches(targetId)) {
                        return emptyResponse(404, "Not Found")
                    }
                    val ticketId = uri.getQueryParameter("ticket")?.takeIf { it.isNotBlank() }
                    val allowed = if (ticketId != null) {
                        ImageHubGrant.IMPORT.permission in permissions &&
                            runBlocking(Dispatchers.IO) {
                                imageHubService.validateTransferTicket(ticketId, pluginId, targetId) != null
                            }
                    } else {
                        ImageHubGrant.READ.permission in permissions &&
                            imageHubService.hasGrant(pluginId, ImageHubGrant.READ)
                    }
                    if (!allowed) return emptyResponse(403, "Forbidden")

                    if (maxEdge != null) {
                        val file = runBlocking(Dispatchers.IO) {
                            imageHubService.thumbnailFile(
                                hubImageId = targetId,
                                maxEdge = maxEdge,
                                callerPluginId = pluginId,
                                transferTicketId = ticketId,
                            )
                        }
                        WebResourceResponse(
                            "image/png", null, 200, "OK",
                            MEDIA_HEADERS,
                            FileInputStream(file),
                        )
                    } else {
                        val resolved = runBlocking(Dispatchers.IO) {
                            imageHubService.resolveOriginal(
                                hubImageId = targetId,
                                callerPluginId = pluginId,
                                transferTicketId = ticketId,
                                consumeTicket = false,
                            )
                        }
                        WebResourceResponse(
                            resolved.mimeType, null, 200, "OK",
                            MEDIA_HEADERS,
                            ByteArrayInputStream(resolved.bytes),
                        )
                    }
                }

                else -> emptyResponse(404, "Not Found")
            }
        } catch (e: ImageHubException) {
            when (e.errorCode) {
                ImageHubErrorCode.NOT_FOUND_OR_DENIED -> emptyResponse(404, "Not Found")
                ImageHubErrorCode.SOURCE_CHANGED -> emptyResponse(409, "Conflict")
                ImageHubErrorCode.TOO_LARGE -> emptyResponse(413, "Payload Too Large")
                else -> emptyResponse(422, "Unprocessable Entity")
            }
        } catch (_: Exception) {
            emptyResponse(500, "Error")
        }
    }

    fun handle(method: String, params: Map<String, String>): Boolean {
        if (!method.startsWith("imageHub")) return false
        val callbackId = params["callbackId"]
        val requestEpoch = pageEpochProvider()
        fun stillActive(): Boolean = isPageActive() && pageEpochProvider() == requestEpoch
        fun reply(payload: JSONObject) {
            if (!stillActive()) return
            post(pluginBridgeJsonJavascript(callbackId, payload.toString()))
        }

        when (method) {
            "imageHubCapabilities" -> scope.launch(Dispatchers.IO) {
                try {
                    val declared = ImageHubGrant.entries
                        .filter { it.permission in permissions }
                        .map { it.permission }
                    val granted = imageHubService.grantedPermissions(pluginId)
                        .filter { it.permission in permissions }
                        .map { it.permission }
                    val pending = if (ImageHubGrant.IMPORT.permission in permissions) {
                        imageHubService.peekPendingTransfer(pluginId) != null
                    } else false
                    reply(
                        JSONObject()
                            .put("ok", true)
                            .put("apiVersion", 1)
                            .put(
                                "capabilities",
                                JSONObject()
                                    .put("privatePreview", true)
                                    .put("sharedHub", true)
                                    .put("transferHandoff", true)
                                    .put("maxBytes", 12_000_000)
                                    .put("maxEdge", 8192)
                                    .put("supportedMimes", JSONArray(listOf("image/png", "image/jpeg", "image/webp"))),
                            )
                            .put("declaredPermissions", JSONArray(declared))
                            .put("grantedPermissions", JSONArray(granted))
                            .put("hasPendingTransfer", pending),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    reply(errorJson(ImageHubErrorCode.UNSUPPORTED, "Failed to query ImageHub capabilities"))
                }
            }

            "imageHubPrivatePreviewUrl" -> {
                val assetKey = params["assetKey"].orEmpty()
                if (!KEY_REGEX.matches(assetKey)) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid asset key"))
                    return true
                }
                val maxEdge = params["maxEdge"]?.toIntOrNull()?.coerceIn(64, 2048)
                reply(
                    JSONObject()
                        .put("ok", true)
                        .put("url", privatePreviewUrl(mediaPageTokenProvider(), assetKey, maxEdge)),
                )
            }

            "imageHubPublishAsset" -> {
                val assetKey = params["assetKey"].orEmpty()
                val storageMode = params["storageMode"]?.takeIf { it.isNotBlank() } ?: ImageHubStorageMode.COPY
                val idempotencyKey = params["idempotencyKey"]?.takeIf { it.isNotBlank() }
                if (!KEY_REGEX.matches(assetKey)) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid asset key"))
                    return true
                }
                requireGrant(ImageHubGrant.PUBLISH, ::stillActive, ::reply) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            val item = imageHubService.publishFromPluginAsset(
                                callerPluginId = pluginId,
                                assetKey = assetKey,
                                storageMode = storageMode,
                                idempotencyKey = idempotencyKey,
                            )
                            reply(
                                JSONObject()
                                    .put("ok", true)
                                    .put("item", itemToJson(item, mediaPageTokenProvider(), ticketId = null)),
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ImageHubException) {
                            reply(errorJson(e.errorCode, e.message ?: e.errorCode.code))
                        } catch (_: Exception) {
                            reply(errorJson(ImageHubErrorCode.INVALID_IMAGE, "Failed to publish asset"))
                        }
                    }
                }
            }

            "imageHubOpenWithPlugin" -> {
                val assetKey = params["assetKey"]?.takeIf { it.isNotBlank() }
                val hubImageId = params["hubImageId"]?.takeIf { it.isNotBlank() }
                val storageMode = params["storageMode"]?.takeIf { it.isNotBlank() } ?: ImageHubStorageMode.COPY
                if (assetKey == null && hubImageId == null) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "assetKey or hubImageId is required"))
                    return true
                }
                if (assetKey != null && !KEY_REGEX.matches(assetKey)) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid asset key"))
                    return true
                }
                if (hubImageId != null && (!hubImageId.startsWith("hub_") || !KEY_REGEX.matches(hubImageId))) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid hubImageId"))
                    return true
                }
                if (hubImageId != null &&
                    (ImageHubGrant.READ.permission !in permissions || !imageHubService.hasGrant(pluginId, ImageHubGrant.READ))
                ) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "imagehub.read grant is required"))
                    return true
                }
                onOpenWithPlugin(
                    ImageHubHandoffRequest(
                        assetKey = assetKey,
                        hubImageId = hubImageId,
                        storageMode = storageMode,
                        callback = ::reply,
                    )
                )
            }

            "imageHubList" -> {
                val cursor = params["cursor"]?.takeIf { it.isNotBlank() }
                val limit = (params["limit"]?.toIntOrNull() ?: 30).coerceIn(1, 100)
                val sourceType = params["sourceType"]?.takeIf { it.isNotBlank() }
                val storageMode = params["storageMode"]?.takeIf { it.isNotBlank() }
                val producerId = params["producerId"]?.takeIf { it.isNotBlank() }
                requireGrant(ImageHubGrant.READ, ::stillActive, ::reply) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            val page = imageHubService.listShared(
                                callerPluginId = pluginId,
                                cursor = cursor,
                                limit = limit,
                                sourceType = sourceType,
                                storageMode = storageMode,
                                producerId = producerId,
                            )
                            val token = mediaPageTokenProvider()
                            val items = JSONArray().apply {
                                page.items.forEach { put(itemToJson(it, token, ticketId = null)) }
                            }
                            reply(
                                JSONObject()
                                    .put("ok", true)
                                    .put("items", items)
                                    .put("nextCursor", page.nextCursor ?: JSONObject.NULL),
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ImageHubException) {
                            reply(errorJson(e.errorCode, e.message ?: e.errorCode.code))
                        } catch (_: Exception) {
                            reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Failed to list shared images"))
                        }
                    }
                }
            }

            "imageHubPreviewUrl" -> {
                val hubImageId = params["hubImageId"].orEmpty()
                val ticketId = params["ticketId"]?.takeIf { it.isNotBlank() }
                val maxEdge = params["maxEdge"]?.toIntOrNull()?.coerceIn(64, 2048)
                if (!hubImageId.startsWith("hub_") || !KEY_REGEX.matches(hubImageId)) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid hubImageId"))
                    return true
                }
                scope.launch(Dispatchers.IO) {
                    val allowed = if (ticketId != null) {
                        ImageHubGrant.IMPORT.permission in permissions &&
                            imageHubService.validateTransferTicket(ticketId, pluginId, hubImageId) != null
                    } else {
                        ImageHubGrant.READ.permission in permissions &&
                            imageHubService.hasGrant(pluginId, ImageHubGrant.READ)
                    }
                    if (!allowed) {
                        reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Access denied"))
                    } else {
                        reply(
                            JSONObject()
                                .put("ok", true)
                                .put("url", sharedPreviewUrl(mediaPageTokenProvider(), hubImageId, maxEdge, ticketId)),
                        )
                    }
                }
            }

            "imageHubPendingTransfer" -> {
                if (ImageHubGrant.IMPORT.permission !in permissions) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "imagehub.import permission not declared"))
                    return true
                }
                scope.launch(Dispatchers.IO) {
                    try {
                        val ticket = imageHubService.peekPendingTransfer(pluginId)
                        if (ticket == null) {
                            reply(JSONObject().put("ok", true).put("transfer", JSONObject.NULL))
                            return@launch
                        }
                        val item = imageHubService.getSharedItem(ticket.hubImageId)
                        if (item == null || !item.isAvailable) {
                            imageHubService.consumeTransferTicket(ticket.ticketId, pluginId)
                            reply(JSONObject().put("ok", true).put("transfer", JSONObject.NULL))
                            return@launch
                        }
                        val token = mediaPageTokenProvider()
                        val transfer = JSONObject()
                            .put("ticketId", ticket.ticketId)
                            .put("hubImageId", ticket.hubImageId)
                            .put("targetSlot", ticket.targetSlot)
                            .put("createdAt", ticket.createdAt)
                            .put("displayName", item.displayName)
                            .put("mimeType", item.mimeType)
                            .put("width", item.width)
                            .put("height", item.height)
                            .put("byteSize", item.byteSize)
                            .put("previewUrl", sharedPreviewUrl(token, ticket.hubImageId, 480, ticket.ticketId))
                        reply(JSONObject().put("ok", true).put("transfer", transfer))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Failed to inspect pending transfer"))
                    }
                }
            }

            "imageHubConsumeTransfer" -> {
                if (ImageHubGrant.IMPORT.permission !in permissions) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "imagehub.import permission not declared"))
                    return true
                }
                val ticketId = params["ticketId"].orEmpty()
                if (ticketId.isBlank()) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "ticketId is required"))
                    return true
                }
                scope.launch(Dispatchers.IO) {
                    val consumed = imageHubService.consumeTransferTicket(ticketId, pluginId) != null
                    reply(JSONObject().put("ok", true).put("consumed", consumed))
                }
            }

            "imageHubImportImage" -> {
                if (ImageHubGrant.IMPORT.permission !in permissions) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "imagehub.import permission not declared"))
                    return true
                }
                val hubImageId = params["hubImageId"].orEmpty()
                val targetSlot = params["targetSlot"]?.takeIf { it.isNotBlank() } ?: "input"
                val ticketId = params["ticketId"]?.takeIf { it.isNotBlank() }
                val requestId = params["requestId"]?.takeIf { it.isNotBlank() }
                val overwrite = params["overwrite"].equals("true", ignoreCase = true) || params["overwrite"] == "1"

                if (!hubImageId.startsWith("hub_") || !KEY_REGEX.matches(hubImageId)) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid hubImageId"))
                    return true
                }
                if (!SLOT_REGEX.matches(targetSlot)) {
                    reply(errorJson(ImageHubErrorCode.UNSUPPORTED, "Invalid targetSlot"))
                    return true
                }
                if (requestId != null && !KEY_REGEX.matches(requestId)) {
                    reply(errorJson(ImageHubErrorCode.UNSUPPORTED, "Invalid requestId"))
                    return true
                }

                val proceedImport: () -> Unit = {
                    scope.launch(Dispatchers.IO) {
                        try {
                            reply(
                                importIntoPluginDataStore(
                                    hubImageId = hubImageId,
                                    targetSlot = targetSlot,
                                    ticketId = ticketId,
                                    requestId = requestId,
                                    overwrite = overwrite,
                                )
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ImageHubException) {
                            reply(errorJson(e.errorCode, e.message ?: e.errorCode.code))
                        } catch (_: Exception) {
                            reply(errorJson(ImageHubErrorCode.INVALID_IMAGE, "Failed to import image"))
                        }
                    }
                }

                if (ticketId != null) {
                    // Single-item user handoff ticket does not require global imagehub.read grant.
                    proceedImport()
                } else {
                    requireGrant(ImageHubGrant.READ, ::stillActive, ::reply, proceedImport)
                }
            }

            "imageHubUnshare" -> {
                val hubImageId = params["hubImageId"].orEmpty()
                if (!hubImageId.startsWith("hub_") || !KEY_REGEX.matches(hubImageId)) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid hubImageId"))
                    return true
                }
                scope.launch(Dispatchers.IO) {
                    try {
                        val item = imageHubService.getSharedItem(hubImageId)
                        if (item == null || item.producerId != pluginId || !item.isRef) {
                            reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Item not owned or not a reference"))
                        } else {
                            val removed = imageHubService.unshare(hubImageId)
                            reply(JSONObject().put("ok", removed).put("hubImageId", hubImageId))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Failed to unshare item"))
                    }
                }
            }

            "imageHubRemoveCopy" -> {
                val hubImageId = params["hubImageId"].orEmpty()
                if (!hubImageId.startsWith("hub_") || !KEY_REGEX.matches(hubImageId)) {
                    reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Invalid hubImageId"))
                    return true
                }
                scope.launch(Dispatchers.IO) {
                    try {
                        val item = imageHubService.getSharedItem(hubImageId)
                        if (item == null || item.producerId != pluginId || !item.isCopy) {
                            reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Item not owned or not a copy"))
                        } else {
                            val removed = imageHubService.removeCopy(hubImageId)
                            reply(JSONObject().put("ok", removed).put("hubImageId", hubImageId))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Failed to remove copy"))
                    }
                }
            }

            else -> reply(errorJson(ImageHubErrorCode.UNSUPPORTED, "Unknown ImageHub method: $method"))
        }
        return true
    }

    internal suspend fun importIntoPluginDataStore(
        hubImageId: String,
        targetSlot: String,
        ticketId: String?,
        requestId: String?,
        overwrite: Boolean,
    ): JSONObject {
        val slotMutex = slotMutexes.computeIfAbsent("$pluginId:$targetSlot") { Mutex() }
        return slotMutex.withLock {
            // Idempotent replay when requestId already succeeded for the same (hubImageId, targetSlot).
            if (requestId != null) {
                val cached = dataStore.getData("imagehub.import_req.$requestId")
                if (cached != null) {
                    val parsed = runCatching { JSONObject(cached) }.getOrNull()
                    if (parsed != null &&
                        parsed.optString("hubImageId") == hubImageId &&
                        parsed.optString("targetSlot") == targetSlot &&
                        dataStore.getData(parsed.optString("assetKey")) != null
                    ) {
                        parsed.put(
                            "previewUrl",
                            privatePreviewUrl(mediaPageTokenProvider(), parsed.optString("assetKey"), 480),
                        )
                        return@withLock parsed
                    }
                }
            }

            // Verify authorization BEFORE checking slot occupancy so unauthorized callers cannot probe slots.
            val authorized = if (ticketId != null) {
                imageHubService.validateTransferTicket(ticketId, pluginId, hubImageId) != null
            } else {
                ImageHubGrant.READ.permission in permissions &&
                    imageHubService.hasGrant(pluginId, ImageHubGrant.READ)
            }
            if (!authorized) {
                throw ImageHubException(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "Access denied")
            }

            // Check slot occupancy WITHOUT consuming the transfer ticket so retry with overwrite=true succeeds.
            val slotKey = "imagehub.slot.$targetSlot"
            val existingAssetKey = dataStore.getData(slotKey)?.takeIf { it.isNotBlank() }
            val slotOccupied = existingAssetKey != null && dataStore.getData(existingAssetKey) != null
            if (slotOccupied && !overwrite) {
                return@withLock errorJson(ImageHubErrorCode.SLOT_OCCUPIED, "素材位已占用，请确认是否覆盖")
                    .put("targetSlot", targetSlot)
                    .put("existingAssetKey", existingAssetKey)
            }

            val resolved = imageHubService.resolveOriginal(
                hubImageId = hubImageId,
                callerPluginId = pluginId,
                transferTicketId = ticketId,
                consumeTicket = true,
            )

            val encoded = Base64.encodeToString(resolved.bytes, Base64.NO_WRAP)
            val chunks = encoded.chunked(24_000)
            val assetKey = "hub_import_${resolved.sha256.take(32)}"
            chunks.forEachIndexed { index, chunk ->
                dataStore.setData("$assetKey.$index", chunk)
            }
            dataStore.setData(
                assetKey,
                JSONObject()
                    .put("chunks", chunks.size)
                    .put("mime", resolved.mimeType)
                    .put("width", resolved.width)
                    .put("height", resolved.height)
                    .put("sha256", resolved.sha256)
                    .put("importedFromHubId", resolved.item.id)
                    .put("targetSlot", targetSlot)
                    .put("importedAt", System.currentTimeMillis())
                    .toString(),
            )
            dataStore.setData(slotKey, assetKey)

            val response = JSONObject()
                .put("ok", true)
                .put("assetKey", assetKey)
                .put("targetSlot", targetSlot)
                .put("hubImageId", resolved.item.id)
                .put("width", resolved.width)
                .put("height", resolved.height)
                .put("mimeType", resolved.mimeType)
                .put("sha256", resolved.sha256)
                .put("previewUrl", privatePreviewUrl(mediaPageTokenProvider(), assetKey, 480))
                .put("overwritten", slotOccupied)
                .put("generated", false)
                .put("billed", false)

            if (requestId != null) {
                dataStore.setData("imagehub.import_req.$requestId", response.toString())
            }
            response
        }
    }

    private fun requireGrant(
        grant: ImageHubGrant,
        stillActive: () -> Boolean,
        reply: (JSONObject) -> Unit,
        onGranted: () -> Unit,
    ) {
        if (grant.permission !in permissions) {
            reply(errorJson(ImageHubErrorCode.NOT_FOUND_OR_DENIED, "${grant.permission} permission not declared"))
            return
        }
        if (imageHubService.hasGrant(pluginId, grant)) {
            onGranted()
            return
        }
        onRequestConsent(grant) { approved ->
            if (!stillActive()) return@onRequestConsent
            if (approved) {
                imageHubService.setGrant(pluginId, grant, true)
                onGranted()
            } else {
                reply(errorJson(ImageHubErrorCode.CANCELLED, "Permission ${grant.permission} was declined"))
            }
        }
    }

    private fun itemToJson(item: ImageHubItem, mediaToken: String, ticketId: String?): JSONObject =
        JSONObject()
            .put("hubImageId", item.id)
            .put("sourceType", item.sourceType)
            .put("producerId", item.producerId)
            .put("storageMode", item.storageMode)
            .put("displayName", item.displayName)
            .put("mimeType", item.mimeType)
            .put("width", item.width)
            .put("height", item.height)
            .put("byteSize", item.byteSize)
            .put("digest", item.digest)
            .put("createdAt", item.createdAt)
            .put("updatedAt", item.updatedAt)
            .put("state", item.effectiveState)
            .put("available", item.isAvailable)
            .put("previewUrl", sharedPreviewUrl(mediaToken, item.id, 480, ticketId))

    private fun errorJson(code: ImageHubErrorCode, message: String): JSONObject = JSONObject()
        .put("ok", false)
        .put("code", code.code)
        .put("message", message)

    private fun emptyResponse(status: Int, reason: String): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        status,
        reason,
        MEDIA_HEADERS,
        ByteArrayInputStream(ByteArray(0)),
    )

    companion object {
        const val IMAGE_HUB_HOST = "imagehub.invalid"
        val KEY_REGEX = Regex("[A-Za-z0-9_.-]{1,160}")
        val SLOT_REGEX = Regex("[A-Za-z0-9_.-]{1,64}")
        private val slotMutexes = ConcurrentHashMap<String, Mutex>()

        private val MEDIA_HEADERS = mapOf(
            "Cache-Control" to "no-store",
            "X-Content-Type-Options" to "nosniff",
        )

        fun privatePreviewUrl(mediaPageToken: String, assetKey: String, maxEdge: Int? = null): String {
            val base = "https://$IMAGE_HUB_HOST/private/$mediaPageToken/$assetKey"
            return if (maxEdge != null) "$base?maxEdge=${maxEdge.coerceIn(64, 2048)}" else base
        }

        fun sharedPreviewUrl(
            mediaPageToken: String,
            hubImageId: String,
            maxEdge: Int? = null,
            ticketId: String? = null,
        ): String {
            val query = buildList {
                if (maxEdge != null) add("maxEdge=${maxEdge.coerceIn(64, 2048)}")
                if (!ticketId.isNullOrBlank()) add("ticket=${Uri.encode(ticketId)}")
            }
            val base = "https://$IMAGE_HUB_HOST/shared/$mediaPageToken/$hubImageId"
            return if (query.isEmpty()) base else "$base?${query.joinToString("&")}"
        }
    }
}
