package me.rerere.rikkahub.plugin.imagehub

import java.io.File

enum class ImageHubErrorCode(val code: String) {
    NOT_FOUND_OR_DENIED("not_found_or_denied"),
    SOURCE_CHANGED("source_changed"),
    INVALID_IMAGE("invalid_image"),
    TOO_LARGE("too_large"),
    SLOT_OCCUPIED("slot_occupied"),
    DISK_FULL("disk_full"),
    UNSUPPORTED("unsupported"),
    CANCELLED("cancelled"),
}

class ImageHubException(
    val errorCode: ImageHubErrorCode,
    override val message: String = errorCode.code,
) : Exception(message)

object ImageHubStorageMode {
    const val REF = "ref"
    const val COPY = "copy"
}

object ImageHubSourceType {
    const val UPLOAD = "upload"
    const val GENERATED = "generated"
    const val PLUGIN_ASSET = "plugin_asset"
    const val COPY = "copy"
}

object ImageHubProducers {
    const val NATIVE_IMGGEN = "host.native.imggen"
}

object ImageHubItemState {
    const val ACTIVE = "active"
    const val SOURCE_MISSING = "source_missing"
    const val SOURCE_CHANGED = "source_changed"
    const val REMOVED = "removed"
}

// Internal locators, managed file IDs and idempotency keys never cross the bridge.
data class ImageHubItem(
    val id: String,
    val sourceType: String,
    val producerId: String,
    val storageMode: String,
    val displayName: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val byteSize: Long,
    val digest: String,
    val createdAt: Long,
    val updatedAt: Long,
    val state: String,
    val effectiveState: String = state,
) {
    val isAvailable get() = effectiveState == ImageHubItemState.ACTIVE
    val isCopy get() = storageMode == ImageHubStorageMode.COPY
    val isRef get() = storageMode == ImageHubStorageMode.REF
}

data class ImageHubPage(val items: List<ImageHubItem>, val nextCursor: String?)

data class GeneratedImageItem(
    val fileName: String,
    val file: File,
    val uri: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val byteSize: Long,
    val lastModified: Long,
    val producerPluginId: String?,
    val toolName: String?,
)

data class ResolvedHubImage(
    val item: ImageHubItem,
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val sha256: String,
)

data class ImageHubTransferTicket(
    val ticketId: String,
    val hubImageId: String,
    val targetPluginId: String,
    val targetSlot: String,
    val createdAt: Long,
)
