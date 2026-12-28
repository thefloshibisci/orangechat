/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.ai

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.dokar.sonner.ToastType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.plugin.loader.PluginLoader
import me.rerere.rikkahub.ui.context.LocalToaster
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

private const val STICKER_PLUGIN_ID = "com.orangechat.plugin.sticker"
private const val MAX_STICKER_IMAGE_BYTES = 12 * 1024 * 1024

private data class StickerItem(
    val id: String,
    val name: String,
    val url: String,
    val category: String,
)

/**
 * Inspects image magic bytes (falling back to content type) so GIF/WebP/PNG/JPG stickers
 * are persisted with the exact format intact.
 */
internal fun detectStickerImageFormat(
    bytes: ByteArray,
    contentTypeHeader: String? = null,
): Pair<String, String>? {
    if (bytes.size < 4) return null
    val header = String(bytes, 0, minOf(12, bytes.size), Charsets.ISO_8859_1)
    return when {
        header.startsWith("\u0089PNG\r\n\u001a\n") -> "image/png" to "png"
        header.startsWith("\u00ff\u00d8\u00ff") -> "image/jpeg" to "jpg"
        header.startsWith("GIF87a") || header.startsWith("GIF89a") -> "image/gif" to "gif"
        bytes.size >= 12 && header.startsWith("RIFF") && header.endsWith("WEBP") -> "image/webp" to "webp"
        else -> {
            val normalized = contentTypeHeader?.substringBefore(';')?.trim()?.lowercase()
            when (normalized) {
                "image/png" -> "image/png" to "png"
                "image/jpeg", "image/jpg" -> "image/jpeg" to "jpg"
                "image/gif" -> "image/gif" to "gif"
                "image/webp" -> "image/webp" to "webp"
                else -> null
            }
        }
    }
}

private fun readStreamBounded(stream: InputStream, maxBytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val count = stream.read(buffer)
        if (count < 0) break
        total += count
        require(total <= maxBytes) { "表情包图片过大" }
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

internal suspend fun importStickerImageAsLocalFile(
    stickerName: String,
    stickerUrl: String,
    context: Context,
    filesManager: FilesManager,
    okHttpClient: OkHttpClient,
): String = withContext(Dispatchers.IO) {
    val trimmed = stickerUrl.trim()
    require(trimmed.isNotEmpty()) { "表情包地址为空" }

    val (bytes, headerMime) = when {
        trimmed.startsWith("data:", ignoreCase = true) -> {
            val comma = trimmed.indexOf(',')
            require(comma > 0) { "无效的表情包数据" }
            val meta = trimmed.substring(5, comma)
            require(meta.contains(";base64", ignoreCase = true)) { "不支持的表情包编码" }
            val mime = meta.substringBefore(';').trim().lowercase()
            val decoded = Base64.decode(trimmed.substring(comma + 1), Base64.DEFAULT)
            require(decoded.size <= MAX_STICKER_IMAGE_BYTES) { "表情包图片过大" }
            decoded to mime
        }
        trimmed.startsWith("file://", ignoreCase = true) -> {
            val file = File(requireNotNull(Uri.parse(trimmed).path) { "无效的本地路径" })
            require(file.isFile && file.length() > 0L) { "表情包本地文件不存在" }
            file.inputStream().use { readStreamBounded(it, MAX_STICKER_IMAGE_BYTES) } to null
        }
        trimmed.startsWith("content://", ignoreCase = true) -> {
            val uri = Uri.parse(trimmed)
            val mime = context.contentResolver.getType(uri)
            val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "无法读取表情包文件" }
            input.use { readStreamBounded(it, MAX_STICKER_IMAGE_BYTES) } to mime
        }
        trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> {
            val request = Request.Builder().url(trimmed).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                require(response.isSuccessful) { "表情包下载失败 (${response.code})" }
                val body = requireNotNull(response.body) { "表情包响应为空" }
                val mime = response.header("Content-Type")
                body.byteStream().use { readStreamBounded(it, MAX_STICKER_IMAGE_BYTES) } to mime
            }
        }
        else -> {
            val file = File(trimmed)
            require(file.isFile && file.length() > 0L) { "不支持的表情包地址" }
            file.inputStream().use { readStreamBounded(it, MAX_STICKER_IMAGE_BYTES) } to null
        }
    }

    val (mime, ext) = detectStickerImageFormat(bytes, headerMime)
        ?: throw IllegalArgumentException("无法识别的表情包图片格式")
    val safeBase = stickerName
        .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
        .trim('_')
        .take(40)
        .ifBlank { "sticker" }
    val entity = filesManager.saveManagedFromBytes(
        folder = FileFolders.UPLOAD,
        bytes = bytes,
        displayName = "$safeBase.$ext",
        mimeType = mime,
    )
    filesManager.getFile(entity).toUri().toString()
}

@Composable
internal fun StickerPickerSheet(
    onDismiss: () -> Unit,
    onStickerSelected: (imageUri: String) -> Unit,
) {
    val pluginLoader: PluginLoader = koinInject()
    val filesManager: FilesManager = koinInject()
    val koin = getKoin()
    val okHttpClient = remember(koin) {
        koin.getOrNull<OkHttpClient>() ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var stickers by remember { mutableStateOf<List<StickerItem>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var sendingStickerId by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(retryKey) {
        loading = true
        errorMessage = null

        pluginLoader.callTool(
            pluginId = STICKER_PLUGIN_ID,
            toolName = "list_stickers",
            params = buildJsonObject {},
        ).fold(
            onSuccess = { result ->
                val root = result as? JsonObject
                val error = root?.get("error")?.jsonPrimitive?.contentOrNull
                val data = root?.get("data") as? JsonObject

                if (data == null) {
                    errorMessage = error ?: "没有读取到表情包，请检查插件是否已启用并完成配置"
                } else {
                    stickers = data.flatMap { (category, value) ->
                        value.jsonArray.mapNotNull { element ->
                            val item = element.jsonObject
                            val name = item["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                            val url = item["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                            StickerItem(
                                id = item["id"]?.jsonPrimitive?.contentOrNull ?: "$category-$name-$url",
                                name = name,
                                url = url,
                                category = category,
                            )
                        }
                    }
                }
                loading = false
            },
            onFailure = { error ->
                errorMessage = error.message ?: "表情包插件调用失败"
                loading = false
            },
        )
    }

    me.rerere.rikkahub.ui.components.ui.AppModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = 620.dp)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "选择表情包",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 12.dp),
            )

            when {
                loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                errorMessage != null -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = { retryKey++ }) {
                            Text("重新加载")
                        }
                    }
                }

                stickers.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("表情包库还是空的，请先在插件页面上传表情包")
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = stickers,
                            key = { "${it.category}-${it.id}" },
                        ) { sticker ->
                            val isSendingThis = sendingStickerId == sticker.id
                            Surface(
                                onClick = {
                                    if (sendingStickerId != null) return@Surface
                                    sendingStickerId = sticker.id
                                    scope.launch {
                                        try {
                                            val localUri = importStickerImageAsLocalFile(
                                                stickerName = sticker.name,
                                                stickerUrl = sticker.url,
                                                context = context,
                                                filesManager = filesManager,
                                                okHttpClient = okHttpClient,
                                            )
                                            onStickerSelected(localUri)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            toaster.show(
                                                error.message ?: "表情包图片加载失败，请重试",
                                                type = ToastType.Error,
                                            )
                                        } finally {
                                            sendingStickerId = null
                                        }
                                    }
                                },
                                enabled = sendingStickerId == null || isSendingThis,
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Box {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(8.dp),
                                    ) {
                                        AsyncImage(
                                            model = sticker.url,
                                            contentDescription = sticker.name,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Fit,
                                        )
                                        Text(
                                            text = sticker.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                    if (isSendingThis) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
