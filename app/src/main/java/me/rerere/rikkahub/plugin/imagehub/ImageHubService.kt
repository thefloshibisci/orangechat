package me.rerere.rikkahub.plugin.imagehub

import android.content.Context
import android.database.sqlite.SQLiteFullException
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Base64InputStream
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.db.dao.ImageHubDAO
import me.rerere.rikkahub.data.db.entity.ImageHubItemEntity
import me.rerere.rikkahub.data.db.entity.ImageHubProvenanceEntity
import me.rerere.rikkahub.data.db.entity.ManagedFileEntity
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.plugin.data.PluginDataStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode.DISK_FULL
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode.INVALID_IMAGE
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode.NOT_FOUND_OR_DENIED
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode.SOURCE_CHANGED
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode.TOO_LARGE
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode.UNSUPPORTED
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Enumeration
import java.util.UUID

class ImageHubService(
    private val context: Context,
    private val filesManager: FilesManager,
    private val dao: ImageHubDAO,
    private val grantStore: ImageHubGrantStore = ImageHubGrantStore(context),
    private val thumbnailCache: ImageHubThumbnailCache = ImageHubThumbnailCache(context),
) {
    companion object {
        private const val MAX_BYTES = 12_000_000
        private val keyPattern = Regex("[A-Za-z0-9_.-]{1,160}")
        private val chunkPattern = Regex("[A-Za-z0-9+/=]+")
        private val mutations = Mutex()

        /** Coordinates DB snapshots with `imagehub/` copy packaging during full backups. */
        suspend fun <T> withBackupLock(block: suspend () -> T): T = mutations.withLock { block() }
    }

    private fun fail(code: ImageHubErrorCode): Nothing = throw ImageHubException(code)

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (_: SQLiteFullException) {
            fail(DISK_FULL)
        } catch (e: IOException) {
            fail(if (e.message?.contains("ENOSPC") == true) DISK_FULL else NOT_FOUND_OR_DENIED)
        }
    }

    private fun validKey(key: String) = keyPattern.matches(key) && key != "." && key != ".."

    private fun localFile(folder: String, name: String): File {
        if (name.isBlank() || name == "." || name == ".." || name.any { it in "/\\:\u0000" }) {
            fail(NOT_FOUND_OR_DENIED)
        }
        val root = File(context.filesDir.canonicalFile, folder)
        val file = File(root, name)
        if (root.canonicalFile != root || file.canonicalFile != file || !file.isFile) fail(NOT_FOUND_OR_DENIED)
        return file
    }

    private fun managedFile(row: ManagedFileEntity, folder: String): File {
        val name = row.relativePath.substringAfter('/')
        if (row.folder != folder || row.relativePath != "$folder/$name") fail(NOT_FOUND_OR_DENIED)
        return localFile(folder, name)
    }

    private fun read(file: File): ByteArray {
        val length = file.length()
        if (length > MAX_BYTES) fail(TOO_LARGE)
        val bytes = ByteArray(length.toInt())
        file.inputStream().use { stream ->
            java.io.DataInputStream(stream).readFully(bytes)
            if (stream.read() != -1) fail(SOURCE_CHANGED)
        }
        return bytes
    }

    private data class Image(val bytes: ByteArray, val mime: String, val width: Int, val height: Int, val hash: String)

    private fun inspect(bytes: ByteArray, hash: String = bytes.hubSha256()): Image {
        if (bytes.isEmpty()) fail(INVALID_IMAGE)
        if (bytes.size > MAX_BYTES) fail(TOO_LARGE)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width < 1 || height < 1) fail(INVALID_IMAGE)
        if (width > 8192 || height > 8192 || width.toLong() * height > 16_777_216) fail(TOO_LARGE)
        val header = String(bytes, 0, minOf(12, bytes.size), Charsets.ISO_8859_1)
        val mime = when {
            header.startsWith("\u0089PNG\r\n\u001a\n") -> "image/png"
            header.startsWith("\u00ff\u00d8\u00ff") -> "image/jpeg"
            header.startsWith("RIFF") && header.endsWith("WEBP") -> "image/webp"
            else -> fail(if (bounds.outMimeType == null) INVALID_IMAGE else UNSUPPORTED)
        }
        if (bounds.outMimeType != null && bounds.outMimeType != mime) fail(INVALID_IMAGE)
        return Image(bytes, mime, width, height, hash)
    }

    suspend fun registerGeneratedProvenance(
        fileName: String,
        producerPluginId: String,
        toolName: String,
        assetKey: String,
        mimeType: String,
        width: Int,
        height: Int,
        byteSize: Long,
        digest: String,
    ): Unit = io {
        if (!validKey(producerPluginId) || (assetKey.isNotEmpty() && !validKey(assetKey))) fail(INVALID_IMAGE)
        val image = inspect(read(localFile("images", fileName)))
        if (image.mime != mimeType || width != image.width || height != image.height ||
            byteSize != image.bytes.size.toLong() || digest != image.hash
        ) fail(SOURCE_CHANGED)
        dao.upsertProvenance(
            ImageHubProvenanceEntity(
                fileName, producerPluginId, toolName, assetKey, mimeType, width, height, byteSize, digest,
                System.currentTimeMillis(),
            )
        )
        if (grantStore.isAutoShareEnabled(producerPluginId)) {
            mutations.withLock {
                val ref = "images:$fileName"
                if (dao.findActiveBySourceRef(ref) == null) {
                    publish(image, ImageHubSourceType.GENERATED, producerPluginId, ref, fileName, null,
                        ImageHubStorageMode.REF, null)
                }
            }
        }
    }

    /**
     * Convenience entry point for host-generated images saved under `images/`:
     * inspects image metadata/hash once, records provenance, and triggers auto-share if enabled.
     * Returns the active shared `hub_image_id` when auto-shared (or already shared), otherwise null.
     */
    suspend fun registerGeneratedFile(
        fileName: String,
        producerPluginId: String,
        toolName: String,
        assetKey: String = "",
    ): String? = io {
        if (!validKey(producerPluginId) || (assetKey.isNotEmpty() && !validKey(assetKey))) fail(INVALID_IMAGE)
        val image = inspect(read(localFile("images", fileName)))
        dao.upsertProvenance(
            ImageHubProvenanceEntity(
                fileName, producerPluginId, toolName, assetKey, image.mime, image.width, image.height,
                image.bytes.size.toLong(), image.hash, System.currentTimeMillis(),
            )
        )
        val ref = "images:$fileName"
        if (grantStore.isAutoShareEnabled(producerPluginId)) {
            mutations.withLock {
                dao.findActiveBySourceRef(ref)?.id ?: publish(
                    image, ImageHubSourceType.GENERATED, producerPluginId, ref, fileName, null,
                    ImageHubStorageMode.REF, null,
                ).id
            }
        } else {
            dao.findActiveBySourceRef(ref)?.id
        }
    }

    private data class FileMeta(val mime: String, val width: Int, val height: Int, val byteSize: Long)

    private fun inspectFileMeta(file: File): FileMeta {
        val length = file.length()
        if (length <= 0L) fail(INVALID_IMAGE)
        if (length > MAX_BYTES) fail(TOO_LARGE)
        val headerBytes = ByteArray(12)
        val readCount = file.inputStream().use { it.read(headerBytes) }
        if (readCount <= 0) fail(INVALID_IMAGE)
        val header = String(headerBytes, 0, readCount, Charsets.ISO_8859_1)
        val mime = when {
            header.startsWith("\u0089PNG\r\n\u001a\n") -> "image/png"
            header.startsWith("\u00ff\u00d8\u00ff") -> "image/jpeg"
            readCount >= 12 && header.startsWith("RIFF") && header.endsWith("WEBP") -> "image/webp"
            else -> fail(UNSUPPORTED)
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width < 1 || height < 1) fail(INVALID_IMAGE)
        if (width > 8192 || height > 8192 || width.toLong() * height > 16_777_216) fail(TOO_LARGE)
        if (bounds.outMimeType != null && bounds.outMimeType != mime) fail(INVALID_IMAGE)
        return FileMeta(mime, width, height, length)
    }

    private fun streamSha256(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var total = 0L
        file.inputStream().use { stream ->
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_BYTES) fail(TOO_LARGE)
                md.update(buffer, 0, count)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun listGeneratedImages(): List<GeneratedImageItem> = io {
        val known = dao.getAllProvenance().associateBy { it.fileName }
        filesManager.listImageFiles().mapNotNull { candidate ->
            currentCoroutineContext().ensureActive()
            try {
                val file = localFile("images", candidate.name)
                val meta = inspectFileMeta(file)
                val prov = known[file.name]
                val producer = prov?.takeIf {
                    it.byteSize == meta.byteSize &&
                        it.width == meta.width &&
                        it.height == meta.height &&
                        it.mimeType == meta.mime &&
                        streamSha256(file) == it.digest
                }
                GeneratedImageItem(
                    file.name, file, file.toUri().toString(), meta.mime, meta.width, meta.height,
                    meta.byteSize, file.lastModified(), producer?.producerPluginId, producer?.toolName,
                )
            } catch (_: ImageHubException) {
                null
            } catch (_: IOException) {
                null
            }
        }.sortedByDescending { it.lastModified }
    }

    private fun ImageHubItemEntity.model() = ImageHubItem(
        id, sourceType, producerId, storageMode, displayName, mimeType, width, height, byteSize, digest,
        createdAt, updatedAt, state,
    )

    fun observeSharedItems(): Flow<List<ImageHubItem>> =
        dao.observeSharedItems().map { rows -> rows.map { it.model() } }.flowOn(Dispatchers.IO)

    suspend fun publishFromManagedFile(
        managedFileId: Long,
        storageMode: String = ImageHubStorageMode.REF,
        idempotencyKey: String? = null,
    ): ImageHubItem = io {
        mutations.withLock {
            val row = filesManager.get(managedFileId) ?: fail(NOT_FOUND_OR_DENIED)
            val image = inspect(read(managedFile(row, FileFolders.UPLOAD)))
            publish(image, ImageHubSourceType.UPLOAD, "", "managed:${row.relativePath}", row.displayName,
                row.id, storageMode, idempotencyKey)
        }
    }

    suspend fun publishFromGeneratedFile(
        fileName: String,
        storageMode: String = ImageHubStorageMode.REF,
        idempotencyKey: String? = null,
    ): ImageHubItem = io {
        mutations.withLock {
            val image = inspect(read(localFile("images", fileName)))
            val producer = dao.getProvenance(fileName)?.takeIf { it.digest == image.hash }
            publish(image, ImageHubSourceType.GENERATED, producer?.producerPluginId.orEmpty(),
                "images:$fileName", fileName, null, storageMode, idempotencyKey)
        }
    }

    suspend fun publishFromPluginAsset(
        callerPluginId: String,
        assetKey: String,
        storageMode: String = ImageHubStorageMode.COPY,
        idempotencyKey: String? = null,
    ): ImageHubItem = io {
        mutations.withLock {
            if (!grantStore.hasGrant(callerPluginId, ImageHubGrant.PUBLISH)) fail(NOT_FOUND_OR_DENIED)
            val image = inspect(assetBytes(callerPluginId, assetKey))
            publish(image, ImageHubSourceType.PLUGIN_ASSET, callerPluginId, "plugin_asset:$callerPluginId:$assetKey",
                "Image.${image.mime.substringAfter('/')}", null, storageMode, idempotencyKey)
        }
    }

    /** Host-confirmed single-item publish triggered explicitly from native UI without granting background publish rights. */
    suspend fun publishFromPluginAssetByHost(
        sourcePluginId: String,
        assetKey: String,
        storageMode: String = ImageHubStorageMode.COPY,
        idempotencyKey: String? = null,
    ): ImageHubItem = io {
        mutations.withLock {
            val image = inspect(assetBytes(sourcePluginId, assetKey))
            publish(image, ImageHubSourceType.PLUGIN_ASSET, sourcePluginId, "plugin_asset:$sourcePluginId:$assetKey",
                "Image.${image.mime.substringAfter('/')}", null, storageMode, idempotencyKey)
        }
    }

    private suspend fun publish(
        image: Image,
        type: String,
        producer: String,
        ref: String,
        name: String,
        managedId: Long?,
        mode: String,
        key: String?,
    ): ImageHubItem {
        if (mode != ImageHubStorageMode.REF && mode != ImageHubStorageMode.COPY) fail(UNSUPPORTED)
        if (key != null) {
            if (key.isBlank() || key.length > 512) fail(UNSUPPORTED)
            dao.getItemByIdempotencyKey(key)?.let {
                if (it.sourceType != type || it.producerId != producer || it.storageMode != mode ||
                    it.digest != image.hash || (mode == ImageHubStorageMode.REF && it.sourceRef != ref)
                ) fail(NOT_FOUND_OR_DENIED)
                return it.model()
            }
        }
        if (mode == ImageHubStorageMode.REF) {
            dao.findActiveBySourceRef(ref)?.let { existing ->
                if (existing.sourceType == type &&
                    existing.producerId == producer &&
                    existing.storageMode == ImageHubStorageMode.REF &&
                    existing.digest == image.hash &&
                    (key == null || existing.idempotencyKey == null || existing.idempotencyKey == key)
                ) {
                    return existing.model()
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return withContext(NonCancellable) {
            val copy = if (mode == ImageHubStorageMode.COPY) {
                filesManager.saveImageHubCopyFromBytes(image.bytes, name, image.mime)
            } else null
            val now = System.currentTimeMillis()
            val item = ImageHubItemEntity(
                id = "hub_${UUID.randomUUID()}",
                sourceType = type,
                producerId = producer,
                sourceRef = if (copy == null) ref else "copy:${copy.relativePath}",
                sourceRevision = image.hash,
                storageMode = mode,
                managedFileId = copy?.id ?: managedId,
                displayName = name,
                mimeType = image.mime,
                width = image.width,
                height = image.height,
                byteSize = image.bytes.size.toLong(),
                digest = image.hash,
                idempotencyKey = key,
                createdAt = now,
                updatedAt = now,
            )
            try {
                dao.insertItem(item)
            } catch (failure: Throwable) {
                if (copy != null) filesManager.deleteImageHubCopy(copy.id)
                throw failure
            }
            item.model()
        }
    }

    suspend fun listShared(
        callerPluginId: String? = null,
        cursor: String? = null,
        limit: Int = 30,
        sourceType: String? = null,
        storageMode: String? = null,
        producerId: String? = null,
    ): ImageHubPage = io {
        if (callerPluginId != null && !grantStore.hasGrant(callerPluginId, ImageHubGrant.READ)) {
            fail(NOT_FOUND_OR_DENIED)
        }
        val before = cursor?.let { it.substringBefore(':').toLongOrNull() ?: fail(UNSUPPORTED) }
        val id = cursor?.substringAfter(':', "")
        if (id != null && (!id.startsWith("hub_") || !validKey(id))) fail(UNSUPPORTED)
        val size = limit.coerceIn(1, 100)
        val rows = dao.listPage("shared", size + 1, before, id, sourceType, storageMode, producerId)
        val next = if (rows.size > size) rows[size - 1].let { "${it.createdAt}:${it.id}" } else null
        ImageHubPage(rows.take(size).map { it.model() }, next)
    }

    fun hasGrant(pluginId: String, grant: ImageHubGrant): Boolean = grantStore.hasGrant(pluginId, grant)

    fun setGrant(pluginId: String, grant: ImageHubGrant, enabled: Boolean) = grantStore.setGrant(pluginId, grant, enabled)

    fun grantedPermissions(pluginId: String): Set<ImageHubGrant> = grantStore.grantedPermissions(pluginId)

    fun isAutoShareEnabled(producerId: String): Boolean = grantStore.isAutoShareEnabled(producerId)

    fun setAutoShareEnabled(producerId: String, enabled: Boolean) = grantStore.setAutoShareEnabled(producerId, enabled)

    suspend fun getSharedItem(hubImageId: String): ImageHubItem? = io {
        dao.getItemById(hubImageId)?.takeIf {
            it.ownerScope == "shared" && it.state != ImageHubItemState.REMOVED
        }?.model()
    }

    suspend fun privateAssetThumbnailFile(
        callerPluginId: String,
        assetKey: String,
        maxEdge: Int = 480,
    ): File = io {
        if (!validKey(callerPluginId) || !validKey(assetKey)) fail(NOT_FOUND_OR_DENIED)
        val cacheId = "private:$callerPluginId:$assetKey"
        val rawMeta = PluginDataStore(context, callerPluginId).getData(assetKey)
        val metaSha = rawMeta?.takeIf { it.length <= 4096 }?.let { raw ->
            runCatching { Json.parseToJsonElement(raw).jsonObject["sha256"]?.jsonPrimitive?.content }.getOrNull()
        }?.takeIf { it.length == 64 }
        if (metaSha != null) {
            thumbnailCache.getCached(cacheId, metaSha, maxEdge)?.let { return@io it }
        }
        val image = inspect(assetBytes(callerPluginId, assetKey))
        thumbnailCache.renderBytes(
            cacheId = cacheId,
            bytes = image.bytes,
            width = image.width,
            height = image.height,
            sha256 = image.hash,
            maxEdge = maxEdge,
        )
    }

    suspend fun readPluginPrivateAssetBytes(
        callerPluginId: String,
        assetKey: String,
    ): Pair<ByteArray, String> = io {
        val image = inspect(assetBytes(callerPluginId, assetKey))
        image.bytes to image.mime
    }

    private fun assetBytes(plugin: String, key: String): ByteArray {
        if (!validKey(plugin) || !validKey(key)) fail(NOT_FOUND_OR_DENIED)
        val store = PluginDataStore(context, plugin)
        fun chunkValue(name: String) = try {
            store.getData(name)
        } catch (_: ClassCastException) {
            fail(INVALID_IMAGE)
        }
        val raw = chunkValue(key) ?: fail(NOT_FOUND_OR_DENIED)
        if (raw.length > 4096) fail(TOO_LARGE)
        val count = runCatching { Json.parseToJsonElement(raw).jsonObject["chunks"]?.jsonPrimitive?.intOrNull }
            .getOrNull() ?: fail(INVALID_IMAGE)
        if (count < 1) fail(INVALID_IMAGE)
        if (count > 700) fail(TOO_LARGE)
        // Chunk boundaries need not coincide with Base64 quartets. Only the final two characters may pad.
        var length = 0
        var padding = 0
        var index = 0
        val chunks = object : Enumeration<InputStream> {
            override fun hasMoreElements() = index < count
            override fun nextElement(): InputStream {
                val chunk = chunkValue("$key.${index++}") ?: fail(INVALID_IMAGE)
                if (chunk.length > 24_000 || length + chunk.length > 16_000_000) fail(TOO_LARGE)
                if (!chunkPattern.matches(chunk)) fail(INVALID_IMAGE)
                val bodyLength = chunk.indexOf('=').let { if (it < 0) chunk.length else it }
                if (padding > 0 && bodyLength != 0) fail(INVALID_IMAGE)
                padding += chunk.length - bodyLength
                if (padding > 2 || chunk.drop(bodyLength).any { it != '=' }) fail(INVALID_IMAGE)
                length += chunk.length
                return chunk.toByteArray(Charsets.US_ASCII).inputStream()
            }
        }
        val bytes = try {
            Base64InputStream(SequenceInputStream(chunks), Base64.DEFAULT).use { it.readBytes() }
        } catch (_: IOException) {
            fail(INVALID_IMAGE)
        }
        if ((padding > 0 && length % 4 != 0) || length % 4 == 1 ||
            bytes.size != (length - padding) * 3 / 4
        ) fail(INVALID_IMAGE)
        if (bytes.size > MAX_BYTES) fail(TOO_LARGE)
        return bytes
    }

    private suspend fun shared(id: String) = dao.getItemById(id)?.takeIf {
        it.ownerScope == "shared" && it.state != ImageHubItemState.REMOVED
    } ?: fail(NOT_FOUND_OR_DENIED)

    private suspend fun original(row: ImageHubItemEntity): ByteArray {
        val ref = row.sourceRef
        if (row.storageMode == ImageHubStorageMode.COPY || row.sourceType == ImageHubSourceType.UPLOAD) {
            val file = filesManager.get(row.managedFileId ?: fail(NOT_FOUND_OR_DENIED)) ?: fail(NOT_FOUND_OR_DENIED)
            val copy = row.storageMode == ImageHubStorageMode.COPY
            val prefix = if (copy) "copy:" else "managed:"
            if (ref != prefix + file.relativePath) fail(NOT_FOUND_OR_DENIED)
            return read(managedFile(file, if (copy) FileFolders.IMAGE_HUB else FileFolders.UPLOAD))
        }
        if (row.sourceType == ImageHubSourceType.GENERATED && ref.startsWith("images:")) {
            return read(localFile("images", ref.removePrefix("images:")))
        }
        val prefix = "plugin_asset:${row.producerId}:"
        if (row.sourceType == ImageHubSourceType.PLUGIN_ASSET && ref.startsWith(prefix)) {
            return assetBytes(row.producerId, ref.removePrefix(prefix))
        }
        fail(NOT_FOUND_OR_DENIED)
    }

    private suspend fun invalidate(row: ImageHubItemEntity, changed: Boolean): Nothing {
        val state = if (changed) ImageHubItemState.SOURCE_CHANGED else ImageHubItemState.SOURCE_MISSING
        dao.updateItem(row.copy(state = state, updatedAt = System.currentTimeMillis()))
        grantStore.forget(row.id)
        fail(if (changed) SOURCE_CHANGED else NOT_FOUND_OR_DENIED)
    }

    suspend fun resolveOriginal(
        hubImageId: String,
        callerPluginId: String? = null,
        transferTicketId: String? = null,
        consumeTicket: Boolean = true,
    ): ResolvedHubImage = io {
        mutations.withLock {
            if (transferTicketId != null) {
                val matched = if (callerPluginId == null) null
                else if (consumeTicket) grantStore.consume(transferTicketId, callerPluginId, hubImageId)
                else grantStore.validate(transferTicketId, callerPluginId, hubImageId)
                if (matched == null) fail(NOT_FOUND_OR_DENIED)
            } else if (callerPluginId != null && !grantStore.hasGrant(callerPluginId, ImageHubGrant.READ)) {
                fail(NOT_FOUND_OR_DENIED)
            }
            val row = shared(hubImageId)
            if (row.state == ImageHubItemState.SOURCE_CHANGED) fail(SOURCE_CHANGED)
            if (row.state != ImageHubItemState.ACTIVE) fail(NOT_FOUND_OR_DENIED)
            val bytes = try {
                original(row)
            } catch (e: ImageHubException) {
                invalidate(row, e.errorCode != NOT_FOUND_OR_DENIED)
            } catch (_: IOException) {
                invalidate(row, false)
            }
            val hash = bytes.hubSha256()
            if (hash != row.sourceRevision || hash != row.digest) invalidate(row, true)
            val image = inspect(bytes, hash)
            ResolvedHubImage(row.model(), bytes, image.mime, image.width, image.height, hash)
        }
    }

    suspend fun thumbnailFile(
        hubImageId: String,
        maxEdge: Int = 480,
        callerPluginId: String? = null,
        transferTicketId: String? = null,
    ): File = io {
        // Fast path for immutable host-managed copies: avoid re-reading full original bytes on cache hit.
        val cachedCopy = mutations.withLock {
            val allowed = when {
                transferTicketId != null -> callerPluginId != null &&
                    grantStore.validate(transferTicketId, callerPluginId, hubImageId) != null
                callerPluginId != null -> grantStore.hasGrant(callerPluginId, ImageHubGrant.READ)
                else -> true
            }
            if (!allowed) fail(NOT_FOUND_OR_DENIED)
            val row = dao.getItemById(hubImageId)
            if (row != null &&
                row.ownerScope == "shared" &&
                row.storageMode == ImageHubStorageMode.COPY &&
                row.state == ImageHubItemState.ACTIVE
            ) {
                val managed = row.managedFileId?.let { filesManager.get(it) }
                val file = managed?.let { runCatching { managedFile(it, FileFolders.IMAGE_HUB) }.getOrNull() }
                if (file != null && file.isFile && file.length() == row.byteSize) {
                    thumbnailCache.getCached(row.id, row.digest, maxEdge)
                } else null
            } else null
        }
        if (cachedCopy != null) return@io cachedCopy
        thumbnailCache.render(
            resolveOriginal(hubImageId, callerPluginId, transferTicketId, consumeTicket = false),
            maxEdge,
        )
    }

    internal suspend fun thumbnailForResolved(resolved: ResolvedHubImage, maxEdge: Int): File = io {
        thumbnailCache.render(resolved, maxEdge)
    }

    suspend fun validateTransferTicket(
        ticketId: String,
        targetPluginId: String,
        hubImageId: String? = null,
    ): ImageHubTransferTicket? = io { grantStore.validate(ticketId, targetPluginId, hubImageId) }

    suspend fun unshare(hubImageId: String): Boolean = remove(hubImageId, ImageHubStorageMode.REF)

    suspend fun removeCopy(hubImageId: String): Boolean = remove(hubImageId, ImageHubStorageMode.COPY)

    private suspend fun remove(id: String, mode: String): Boolean = io {
        mutations.withLock {
            val row = dao.getItemById(id) ?: return@withLock false
            if (row.ownerScope != "shared" || row.storageMode != mode) return@withLock false
            withContext(NonCancellable) {
                if (mode == ImageHubStorageMode.COPY) {
                    val file = row.managedFileId?.let { filesManager.get(it) }
                    if (file != null && (row.sourceRef != "copy:${file.relativePath}" ||
                            !filesManager.deleteImageHubCopy(file.id))
                    ) return@withContext false
                }
                grantStore.forget(id)
                dao.deleteItemById(id) > 0
            }
        }
    }

    suspend fun countSharedRefsForManagedFiles(managedFileIds: Set<Long>): Int = io {
        managedFileIds.chunked(900).sumOf { dao.countActiveRefsByManagedFileIds(it) }
    }

    suspend fun createTransferTicket(
        hubImageId: String,
        targetPluginId: String,
        targetSlot: String,
        replacePending: Boolean = false,
    ): ImageHubTransferTicket = io {
        mutations.withLock {
            if (!validKey(targetPluginId) || targetSlot.isBlank() || targetSlot.length > 160 ||
                shared(hubImageId).state != ImageHubItemState.ACTIVE
            ) fail(NOT_FOUND_OR_DENIED)
            grantStore.issue(hubImageId, targetPluginId, targetSlot, replacePending)
        }
    }

    suspend fun consumeTransferTicket(ticketId: String, targetPluginId: String): ImageHubTransferTicket? =
        io { grantStore.consume(ticketId, targetPluginId) }

    suspend fun peekPendingTransfer(targetPluginId: String): ImageHubTransferTicket? =
        io { grantStore.peek(targetPluginId) }

    suspend fun cleanupOrphansAndTempFiles(): Int = io {
        mutations.withLock {
            val root = filesManager.imageHubDirectory()
            val live = dao.listCopyManagedFileIds().toSet()
            val rows = filesManager.list(FileFolders.IMAGE_HUB)
            val known = rows.mapTo(hashSetOf()) { it.relativePath }
            var removed = 0
            for (row in rows) {
                if (row.id !in live && filesManager.deleteImageHubCopy(row.id)) removed++
            }
            val cutoff = System.currentTimeMillis() - 86_400_000L
            for (file in root.listFiles().orEmpty()) {
                if (!file.isFile || file.canonicalFile != file) continue
                if (file.name.endsWith(".tmp") && file.lastModified() >= cutoff) continue
                if ("${FileFolders.IMAGE_HUB}/${file.name}" !in known && file.delete()) removed++
            }
            removed
        }
    }

    suspend fun onPluginUninstalled(pluginId: String): Unit = io {
        mutations.withLock {
            grantStore.revokeAll(pluginId)
            for (row in dao.listByProducer(pluginId)) {
                if (row.sourceType == ImageHubSourceType.PLUGIN_ASSET &&
                    row.storageMode == ImageHubStorageMode.REF && row.state != ImageHubItemState.REMOVED
                ) {
                    grantStore.forget(row.id)
                    dao.updateItem(row.copy(state = ImageHubItemState.SOURCE_MISSING,
                        updatedAt = System.currentTimeMillis()))
                }
            }
        }
    }
}
