/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.utils

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

private const val TAG = "ContextUtil"

/**
 * Read clipboard data as text
 */
fun Context.readClipboardText(): String {
    val clipboardManager =
        getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    val clip = clipboardManager.primaryClip ?: return ""
    val item = clip.getItemAt(0) ?: return ""
    return item.text.toString()
}

/**
 * 发起添加群流程
 *
 * @param key 由官网生成的key
 * @return 返回true表示呼起手Q成功，返回false表示呼起失败
 */
fun Context.joinQQGroup(key: String?): Boolean {
    val intent = Intent(Intent.ACTION_VIEW)
    intent.setData(("mqqopensdkapi://bizAgent/qm/qr?url=http%3A%2F%2Fqm.qq.com%2Fcgi-bin%2Fqm%2Fqr%3Ffrom%3Dapp%26p%3Dandroid%26jump_from%3Dwebapi%26k%3D$key").toUri())
    // 此Flag可根据具体产品需要自定义，如设置，则在加群界面按返回，返回手Q主界面，不设置，按返回会返回到呼起产品界面    //intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
        return true
    } catch (e: java.lang.Exception) {
        // 未安装手Q或安装的版本不支持
        return false
    }
}

/**
 * Write text into clipboard
 */
fun Context.writeClipboardText(text: String) {
    val clipboardManager =
        getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    runCatching {
        clipboardManager.setPrimaryClip(android.content.ClipData.newPlainText("text", text))
        Log.i(TAG, "writeClipboardText: $text")
    }.onFailure {
        Log.e(TAG, "writeClipboardText: $text", it)
        Toast.makeText(this, "Failed to write text into clipboard", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Open a url
 */
fun Context.openUrl(url: String) {
    Log.i(TAG, "openUrl: $url")
    runCatching {
        val intent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        intent.launchUrl(this, url.toUri())
    }.onFailure {
        it.printStackTrace()
        Toast.makeText(this, "Failed to open URL: $url", Toast.LENGTH_SHORT).show()
    }
}

fun Context.getActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) {
            return context
        }
        context = context.baseContext
    }
    return null
}

fun Context.getComponentActivity(): ComponentActivity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is ComponentActivity) {
            return context
        }
        context = context.baseContext
    }
    return null
}

internal fun detectGalleryImageFormat(file: File, requestedName: String): Pair<String, String> {
    val headerBytes = ByteArray(12)
    val count = runCatching { file.inputStream().use { it.read(headerBytes) } }.getOrDefault(0)
    if (count >= 4) {
        val header = String(headerBytes, 0, count, Charsets.ISO_8859_1)
        when {
            header.startsWith("\u0089PNG\r\n\u001a\n") -> return "image/png" to "png"
            header.startsWith("\u00ff\u00d8\u00ff") -> return "image/jpeg" to "jpg"
            header.startsWith("GIF87a") || header.startsWith("GIF89a") -> return "image/gif" to "gif"
            count >= 12 && header.startsWith("RIFF") && header.endsWith("WEBP") -> return "image/webp" to "webp"
        }
    }
    return when (requestedName.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg" to "jpg"
        "webp" -> "image/webp" to "webp"
        "gif" -> "image/gif" to "gif"
        else -> "image/png" to "png"
    }
}

internal fun normalizeGalleryFileName(fileName: String, ext: String): String {
    val base = fileName
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .substringBeforeLast('.')
        .ifBlank { "WatermelonChat_${System.currentTimeMillis()}" }
    return "$base.$ext"
}

private fun Context.ensureLegacyGalleryPermission(activity: Activity?): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        == PackageManager.PERMISSION_GRANTED
    ) {
        return true
    }
    if (activity != null) {
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            1,
        )
    }
    return false
}

private fun Context.writeBytesToSystemGallery(
    activity: Activity?,
    displayName: String,
    mimeType: String,
    writer: (OutputStream) -> Unit,
): Uri {
    check(ensureLegacyGalleryPermission(activity)) { "保存图片需要存储权限，请授权后重试" }
    val nowMs = System.currentTimeMillis()
    val nowSec = nowMs / 1000L
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/WatermelonChat",
            )
            put(MediaStore.MediaColumns.DATE_ADDED, nowSec)
            put(MediaStore.MediaColumns.DATE_MODIFIED, nowSec)
            put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
            // Keep row pending until bytes are completely flushed so MediaStore never indexes an empty file.
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(
            contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
        ) { "无法在系统相册中创建图片文件" }
        try {
            val stream = checkNotNull(contentResolver.openOutputStream(uri)) { "无法写入系统相册图片" }
            stream.use { output ->
                writer(output)
                output.flush()
            }
            val publishValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            contentResolver.update(uri, publishValues, null, null)
            Log.i(TAG, "Image published to gallery: $displayName ($mimeType)")
            return uri
        } catch (error: Throwable) {
            runCatching { contentResolver.delete(uri, null, null) }
            throw error
        }
    } else {
        @Suppress("DEPRECATION")
        val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        val appDir = File(picturesDir, "WatermelonChat")
        check(appDir.isDirectory || appDir.mkdirs()) { "无法创建相册目录" }
        val image = File(appDir, displayName)
        try {
            FileOutputStream(image).use { output ->
                writer(output)
                output.flush()
            }
            MediaScannerConnection.scanFile(
                this,
                arrayOf(image.absolutePath),
                arrayOf(mimeType),
                null,
            )
            Log.i(TAG, "Image saved to legacy gallery: ${image.absolutePath}")
            return Uri.fromFile(image)
        } catch (error: Throwable) {
            runCatching { if (image.exists()) image.delete() }
            throw error
        }
    }
}

fun Context.saveImageFileToGallery(
    activity: Activity?,
    file: File,
    fileName: String = "WatermelonChat_${System.currentTimeMillis()}.png",
): Uri {
    require(file.isFile && file.length() > 0L) { "源图片文件不存在或为空" }
    val (mime, ext) = detectGalleryImageFormat(file, fileName)
    val safeName = normalizeGalleryFileName(fileName, ext)
    return writeBytesToSystemGallery(activity, safeName, mime) { output ->
        file.inputStream().use { input -> input.copyTo(output) }
    }
}

fun Context.exportImage(
    activity: Activity,
    bitmap: Bitmap,
    fileName: String = "WatermelonChat_${System.currentTimeMillis()}.png",
) {
    val safeName = normalizeGalleryFileName(fileName, "png")
    writeBytesToSystemGallery(activity, safeName, "image/png") { output ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "图片编码失败" }
    }
}

fun Context.exportImageFile(
    activity: Activity,
    file: File,
    fileName: String = "WatermelonChat_${System.currentTimeMillis()}.png",
) {
    saveImageFileToGallery(activity, file, fileName)
}
