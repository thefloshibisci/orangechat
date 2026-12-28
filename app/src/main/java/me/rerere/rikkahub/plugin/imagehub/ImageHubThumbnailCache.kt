package me.rerere.rikkahub.plugin.imagehub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

internal fun ByteArray.hubSha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

class ImageHubThumbnailCache(context: Context, private val maxBytes: Long = 32L * 1024 * 1024) {
    private val directory = File(context.cacheDir, "imagehub-thumbs")

    @Synchronized
    internal fun getCached(cacheId: String, sha256: String, maxEdge: Int): File? {
        if (maxEdge !in 1..2048 || sha256.isBlank()) return null
        val key = "$cacheId:$sha256:$maxEdge".toByteArray().hubSha256()
        val target = File(directory, "$key.png")
        if (target.isFile && target.length() > 0) {
            target.setLastModified(System.currentTimeMillis())
            return target
        }
        return null
    }

    @Synchronized
    internal fun render(image: ResolvedHubImage, maxEdge: Int): File =
        renderBytes(image.item.id, image.bytes, image.width, image.height, image.sha256, maxEdge)

    @Synchronized
    internal fun renderBytes(
        cacheId: String,
        bytes: ByteArray,
        width: Int,
        height: Int,
        sha256: String,
        maxEdge: Int,
    ): File {
        if (maxEdge !in 1..2048) throw ImageHubException(ImageHubErrorCode.TOO_LARGE)
        val key = "$cacheId:$sha256:$maxEdge".toByteArray().hubSha256()
        directory.mkdirs()
        val target = File(directory, "$key.png")
        if (target.isFile && target.length() > 0) {
            target.setLastModified(System.currentTimeMillis())
            return target
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (max(width, height) / (inSampleSize * 2) >= maxEdge) inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw ImageHubException(ImageHubErrorCode.INVALID_IMAGE)
        val temp = File.createTempFile("thumb", ".tmp", directory)
        try {
            val scale = (maxEdge.toDouble() / max(bitmap.width, bitmap.height)).coerceAtMost(1.0)
            val scaled = Bitmap.createScaledBitmap(
                bitmap, max(1, (bitmap.width * scale).roundToInt()), max(1, (bitmap.height * scale).roundToInt()), true,
            )
            try {
                temp.outputStream().use {
                    if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, it)) {
                        throw IOException("Thumbnail write failed")
                    }
                }
            } finally {
                if (scaled !== bitmap) scaled.recycle()
            }
            if (temp.length() > maxBytes) throw ImageHubException(ImageHubErrorCode.TOO_LARGE)
            if (!temp.renameTo(target)) throw IOException("Thumbnail rename failed")
        } finally {
            bitmap.recycle()
            temp.delete()
        }
        var size = target.length()
        directory.listFiles()?.filter { it.isFile && it != target }
            ?.sortedByDescending { it.lastModified() }?.forEach {
                if (it.name.endsWith(".tmp") || size + it.length() > maxBytes) it.delete() else size += it.length()
            }
        return target
    }
}
