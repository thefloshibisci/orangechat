package me.rerere.rikkahub.data.files

import android.graphics.BitmapFactory
import androidx.core.net.toFile
import androidx.core.net.toUri
import me.rerere.ai.ui.UIMessagePart
import java.io.File

internal fun localAttachmentFile(url: String): File? = when {
    url.startsWith("file:") -> runCatching { url.toUri().toFile() }.getOrNull()
    url.startsWith("/") -> File(url)
    else -> null
}

/** Call on IO. Cache is scoped to one scan/request so deletion is noticed on the next request. */
internal class AttachmentValidator(private val forSending: Boolean = false) {
    private val results = mutableMapOf<Pair<String, Boolean>, Boolean>()

    fun isValid(part: UIMessagePart): Boolean {
        val url = part.attachmentUrl() ?: return true
        val file = localAttachmentFile(url) ?: return !url.startsWith("file:")
        return results.getOrPut(url to (part is UIMessagePart.Image)) {
            file.isFile && file.canRead() && file.length() > 0 &&
                (part !is UIMessagePart.Image ||
                    (!forSending && file.extension.equals("svg", ignoreCase = true)) || isDecodableImage(file))
        }
    }
}

private const val MAX_VALID_IMAGE_CACHE_ENTRIES = 512

private data class ValidImageStamp(val length: Long, val lastModified: Long)

private object ValidDecodableImageCache {
    private val entries = object : LinkedHashMap<String, ValidImageStamp>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ValidImageStamp>?): Boolean =
            size > MAX_VALID_IMAGE_CACHE_ENTRIES
    }

    @Synchronized
    fun isValidCached(path: String, length: Long, lastModified: Long): Boolean =
        entries[path]?.let { it.length == length && it.lastModified == lastModified } == true

    @Synchronized
    fun recordValid(path: String, length: Long, lastModified: Long) {
        entries[path] = ValidImageStamp(length, lastModified)
    }

    @Synchronized
    fun invalidate(path: String) {
        entries.remove(path)
    }
}

internal fun isDecodableImage(
    file: File,
    decode: (File) -> Boolean = ::decodeImageWithBitmapFactory,
): Boolean = runCatching {
    val length = file.length()
    if (!file.isFile || length <= 0L) {
        ValidDecodableImageCache.invalidate(file.path)
        return@runCatching false
    }
    val lastModified = file.lastModified()
    if (ValidDecodableImageCache.isValidCached(file.path, length, lastModified)) {
        return@runCatching true
    }
    if (decode(file)) {
        ValidDecodableImageCache.recordValid(file.path, length, lastModified)
        true
    } else {
        ValidDecodableImageCache.invalidate(file.path)
        false
    }
}.getOrElse {
    ValidDecodableImageCache.invalidate(file.path)
    false
}

private fun decodeImageWithBitmapFactory(file: File): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
    val options = BitmapFactory.Options().apply {
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 128) sample *= 2
        inSampleSize = sample
    }
    val decoded = BitmapFactory.decodeFile(file.path, options) ?: return false
    decoded.recycle()
    return true
}
