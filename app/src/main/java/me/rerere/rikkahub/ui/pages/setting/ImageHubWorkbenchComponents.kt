/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import me.rerere.rikkahub.ui.theme.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Image02
import me.rerere.rikkahub.data.db.entity.ManagedFileEntity
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.plugin.imagehub.GeneratedImageItem
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode
import me.rerere.rikkahub.plugin.imagehub.ImageHubException
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrant
import me.rerere.rikkahub.plugin.imagehub.ImageHubItem
import me.rerere.rikkahub.plugin.imagehub.ImageHubItemState
import me.rerere.rikkahub.plugin.imagehub.ImageHubProducers
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.imagehub.ImageHubSourceType
import me.rerere.rikkahub.plugin.imagehub.ImageHubStorageMode
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.theme.CustomColors
import java.io.File

internal sealed class WorkbenchImage(val name: String, val mime: String, val size: Long) {
    class Upload(val row: ManagedFileEntity, val file: File) :
        WorkbenchImage(row.displayName, row.mimeType, row.sizeBytes)

    class Generated(val item: GeneratedImageItem) :
        WorkbenchImage(item.fileName, item.mimeType, item.byteSize)

    class Shared(val item: ImageHubItem) :
        WorkbenchImage(item.displayName, item.mimeType, item.byteSize)

    suspend fun publish(service: ImageHubService, mode: String): ImageHubItem = when (this) {
        is Upload -> service.publishFromManagedFile(row.id, mode)
        is Generated -> service.publishFromGeneratedFile(item.fileName, mode)
        is Shared -> item
    }
}

private fun List<PluginInfo>.producer(id: String?): String {
    if (id.isNullOrBlank()) return "未知来源"
    if (id == ImageHubProducers.NATIVE_IMGGEN) return "原生生图"
    return firstOrNull { it.manifest.id == id }?.manifest?.name?.takeIf { it.isNotBlank() } ?: id
}

private fun ImageHubItem.source(plugins: List<PluginInfo>) = when (sourceType) {
    ImageHubSourceType.UPLOAD -> "上传文件"
    ImageHubSourceType.GENERATED -> "生成图片 · ${plugins.producer(producerId)}"
    else -> plugins.producer(producerId)
}

private val ImageHubItem.modeLabel get() = if (isCopy) "独立副本" else "跟随原图"

private val ImageHubItem.problem get() = when (effectiveState) {
    ImageHubItemState.ACTIVE -> null
    ImageHubItemState.SOURCE_CHANGED -> "原图已变更"
    else -> "原图已失效"
}

private fun Exception.imageMessage(): String {
    if (this is CancellationException) throw this
    return when ((this as? ImageHubException)?.errorCode) {
        ImageHubErrorCode.SOURCE_CHANGED -> "原图已变更"
        ImageHubErrorCode.NOT_FOUND_OR_DENIED -> "原图已失效"
        ImageHubErrorCode.TOO_LARGE -> "图片过大"
        ImageHubErrorCode.DISK_FULL -> "存储空间不足"
        ImageHubErrorCode.INVALID_IMAGE, ImageHubErrorCode.UNSUPPORTED -> "无法识别图片格式"
        else -> "图片操作失败，请重试"
    }
}

@Composable
internal fun GeneratedImages(
    service: ImageHubService,
    plugins: List<PluginInfo>,
    openPlugin: (String, String) -> Unit,
) {
    var refresh by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var images by remember { mutableStateOf(emptyList<GeneratedImageItem>()) }
    var selected by remember { mutableStateOf<GeneratedImageItem?>(null) }
    val toaster = LocalToaster.current
    LaunchedEffect(service, refresh) {
        loading = true
        try {
            images = service.listGeneratedImages()
        } catch (e: Exception) {
            toaster.show(e.imageMessage())
        } finally {
            loading = false
        }
    }
    TextButton(onClick = { refresh++ }, enabled = !loading, modifier = Modifier.padding(start = 8.dp)) {
        Text("刷新")
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (!loading && images.isEmpty()) Text("暂无生成图片", Modifier.padding(16.dp))
    ImageGrid(images, { it.fileName }) { item ->
        ImageCard(
            item.file, item.fileName, "生成图片 · ${plugins.producer(item.producerPluginId)}",
            item.width, item.height, item.byteSize,
            onClick = { selected = item },
        )
    }
    selected?.let {
        WorkbenchDetails(WorkbenchImage.Generated(it), service, plugins, openPlugin) { selected = null }
    }
}

@Composable
private fun <T> ImageGrid(entries: List<T>, id: (T) -> String, card: @Composable (T) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries, key = id) { card(it) }
    }
}

@Composable
private fun ImageCard(
    file: File?,
    name: String,
    source: String,
    width: Int,
    height: Int,
    size: Long,
    badge: String? = null,
    problem: String? = null,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = CustomColors.listItemColors.containerColor),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f), contentAlignment = Alignment.Center) {
            if (file != null && problem == null) {
                AsyncImage(file, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(HugeIcons.Image02, contentDescription = null)
            }
            if (badge != null) {
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(badge, Modifier.padding(5.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(source, style = MaterialTheme.typography.bodySmall)
            Text("$width×$height · ${formatBytes(size)}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SharedCard(item: ImageHubItem, plugins: List<PluginInfo>, onClick: () -> Unit, service: ImageHubService) {
    var file by remember(item.id, item.digest, item.state) { mutableStateOf<File?>(null) }
    var error by remember(item.id, item.digest, item.state) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.id, item.digest, item.state) {
        if (item.isAvailable) {
            try {
                file = service.thumbnailFile(item.id, maxEdge = 480)
            } catch (e: Exception) {
                error = e.imageMessage()
            }
        }
    }
    ImageCard(
        file, item.displayName, item.source(plugins), item.width, item.height, item.byteSize,
        item.modeLabel, item.problem ?: error, onClick,
    )
}

private data class SourceFilter(val label: String, val type: String? = null, val producer: String? = null) {
    fun matches(item: ImageHubItem) =
        (type == null || item.sourceType == type) && (producer == null || item.producerId == producer)
}

@Composable
internal fun SharedImages(
    service: ImageHubService,
    plugins: List<PluginInfo>,
    openPlugin: (String, String) -> Unit,
) {
    val items by remember(service) { service.observeSharedItems() }.collectAsState(initial = emptyList())
    var mode by remember { mutableStateOf<String?>(null) }
    var source by remember { mutableStateOf<SourceFilter?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(false) }
    val sources = remember(items, plugins) {
        buildList<SourceFilter> {
            if (items.any { it.sourceType == ImageHubSourceType.UPLOAD }) {
                add(SourceFilter("上传文件", ImageHubSourceType.UPLOAD))
            }
            if (items.any { it.sourceType == ImageHubSourceType.GENERATED }) {
                add(SourceFilter("生成图片", ImageHubSourceType.GENERATED))
            }
            items.map { it.producerId }.filter { it.isNotBlank() }.distinct().forEach {
                add(SourceFilter(plugins.producer(it), producer = it))
            }
        }
    }
    val activeSource = source?.takeIf { sources.size > 1 && it in sources }
    LaunchedEffect(activeSource) { source = activeSource }
    ChipStrip {
        listOf(null to "全部", ImageHubStorageMode.COPY to "独立保存", ImageHubStorageMode.REF to "跟随原图")
            .forEach { (value, label) ->
                FilterChip(mode == value, { mode = value }, { Text(label) }, Modifier.testTag("mode-$value"))
            }
    }
    if (sources.size > 1) {
        ChipStrip {
            FilterChip(activeSource == null, { source = null }, { Text("全部来源") })
            sources.forEach { filter ->
                FilterChip(activeSource == filter, { source = filter }, { Text(filter.label) })
            }
        }
    }
    TextButton(onClick = { settings = true }, modifier = Modifier.padding(start = 8.dp)) {
        Text("自动共享设置")
    }
    val visible = remember(items, mode, activeSource) {
        items.filter { (mode == null || it.storageMode == mode) && activeSource?.matches(it) != false }
    }
    if (visible.isEmpty()) Text("暂无符合条件的共享图片", Modifier.padding(16.dp))
    ImageGrid(visible, { it.id }) { item ->
        SharedCard(item, plugins, { selectedId = item.id }, service)
    }
    items.firstOrNull { it.id == selectedId }?.let {
        WorkbenchDetails(WorkbenchImage.Shared(it), service, plugins, openPlugin) { selectedId = null }
    }
    if (settings) AutoShareSettings(service, plugins, items) { settings = false }
}

@Composable
private fun ChipStrip(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun AutoShareSettings(
    service: ImageHubService,
    plugins: List<PluginInfo>,
    items: List<ImageHubItem>,
    onDismiss: () -> Unit,
) {
    val toaster = LocalToaster.current
    var generated by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(service) {
        try {
            generated = service.listGeneratedImages().mapNotNull { it.producerPluginId }.distinct()
        } catch (e: Exception) {
            toaster.show(e.imageMessage())
        }
    }
    val ids = listOf(ImageHubProducers.NATIVE_IMGGEN) +
        plugins.filter { it.isEnabled }.map { it.manifest.id } +
        items.map { it.producerId } +
        generated
    ImageSheet(onDismiss) {
        Text("自动共享设置", style = MaterialTheme.typography.titleLarge)
        Text("开启后，新生成的图片会跟随原图共享。关闭后不会追溯删除已有共享条目。")
        if (ids.none { it.isNotBlank() }) Text("暂无已知来源")
        ids.filter { it.isNotBlank() }.distinct().forEach { id ->
            key(id) {
                var enabled by remember { mutableStateOf(service.isAutoShareEnabled(id)) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(plugins.producer(id), Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = {
                        service.setAutoShareEnabled(id, it)
                        enabled = service.isAutoShareEnabled(id)
                    })
                }
            }
        }
    }
}

private suspend fun WorkbenchImage.save(context: Context, service: ImageHubService, uri: Uri) {
    withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        fun openLocal(source: File, folder: String): java.io.InputStream {
            val root = File(context.filesDir.canonicalFile, folder)
            val expected = File(root, source.name)
            require(source.canonicalFile == expected && expected.isFile)
            return expected.inputStream()
        }
        val input = when (this@save) {
            is WorkbenchImage.Shared -> service.resolveOriginal(item.id).bytes.inputStream()
            is WorkbenchImage.Upload -> openLocal(file, FileFolders.UPLOAD)
            is WorkbenchImage.Generated -> openLocal(item.file, "images")
        }
        input.use { original ->
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { original.copyTo(it) }
        }
    }
}

@Composable
internal fun WorkbenchDetails(
    image: WorkbenchImage,
    service: ImageHubService,
    plugins: List<PluginInfo>,
    openPlugin: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    val shared = (image as? WorkbenchImage.Shared)?.item
    val targets = plugins.filter {
        it.isEnabled && ImageHubGrant.IMPORT.permission in it.manifest.permissions &&
            it.manifest.customPageWebView != null
    }
    var choosing by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var original by remember(shared) { mutableStateOf<ByteArray?>(null) }
    var problem by remember(shared) { mutableStateOf(shared?.problem) }
    LaunchedEffect(shared) {
        if (shared != null && shared.isAvailable) {
            try {
                original = service.resolveOriginal(shared.id).bytes
            } catch (e: Exception) {
                problem = e.imageMessage()
            }
        }
    }

    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
                onDismiss()
            } catch (e: Exception) {
                toaster.show(e.imageMessage())
            } finally {
                busy = false
            }
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { uri ->
        if (uri != null) perform {
            image.save(context, service, uri)
            toaster.show("原图已保存")
        }
    }
    val available = shared == null || (shared.isAvailable && original != null && problem == null)
    ImageSheet(onDismiss = { if (!busy) onDismiss() }) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (choosing && targets.isNotEmpty() && available) {
            TransferPicker(targets, busy, onBack = { choosing = false }) { target, slot ->
                perform {
                    val entry = requireNotNull(target.manifest.customPageWebView).entry
                    val item = image.publish(service, ImageHubStorageMode.REF)
                    service.createTransferTicket(item.id, target.manifest.id, slot, replacePending = true)
                    openPlugin(target.manifest.id, entry)
                }
            }
        } else {
            Text(image.name, style = MaterialTheme.typography.titleMedium)
            val preview = when (image) {
                is WorkbenchImage.Upload -> image.file
                is WorkbenchImage.Generated -> image.item.file
                is WorkbenchImage.Shared -> original
            }
            if (preview != null && problem == null) {
                AsyncImage(
                    model = preview,
                    contentDescription = "原图预览",
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            when (image) {
                is WorkbenchImage.Upload -> Text("上传文件")
                is WorkbenchImage.Generated -> with(image.item) {
                    Text("生成图片 · ${plugins.producer(producerPluginId)}")
                    Text("工具　${toolName?.takeIf { it.isNotBlank() } ?: "未知"}")
                    Text("$width×$height")
                }
                is WorkbenchImage.Shared -> with(image.item) {
                    Text(source(plugins))
                    Text("$modeLabel · $width×$height · $byteSize 字节")
                    val issue = problem
                    if (issue != null) Text(issue, color = MaterialTheme.colorScheme.error)
                    else Text(if (available) "状态　可用" else "正在检查原图…")
                }
            }
            Text("${image.mime} · ${formatBytes(image.size)}", style = MaterialTheme.typography.bodySmall)
            if (shared == null) {
                TextButton(enabled = !busy, onClick = {
                    perform {
                        image.publish(service, ImageHubStorageMode.REF)
                        toaster.show("已共享，跟随原图")
                    }
                }) { Text("共享到工作台") }
                TextButton(enabled = !busy, onClick = {
                    perform {
                        image.publish(service, ImageHubStorageMode.COPY)
                        toaster.show("已保存独立副本")
                    }
                }) { Text("另存独立副本") }
            }
            if (available) {
                if (targets.isEmpty()) {
                    Text("暂无兼容插件", style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = !busy, onClick = {
                        try {
                            save.launch(image.name.substringAfterLast('/').substringAfterLast('\\'))
                        } catch (_: Exception) {
                            toaster.show("无法打开系统保存窗口")
                        }
                    }) { Text("保存原图") }
                } else {
                    TextButton(enabled = !busy, onClick = { choosing = true }) { Text("用其他插件打开") }
                }
            }
            if (shared != null && (shared.isRef || shared.isCopy)) {
                TextButton(enabled = !busy, onClick = { confirming = true }) {
                    Text(if (shared.isRef) "移出共享" else "删除工作台副本", color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(enabled = !busy, onClick = onDismiss) { Text("关闭") }
        }
    }

    if (confirming && shared != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(if (shared.isRef) "移出共享？" else "删除工作台副本？") },
            text = {
                Text(if (shared.isRef) "仅移出工作台共享列表，不会删除原文件。" else "删除工作台独立副本，不影响来源原图。")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    perform {
                        check(if (shared.isRef) service.unshare(shared.id) else service.removeCopy(shared.id))
                    }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun TransferPicker(
    targets: List<PluginInfo>,
    busy: Boolean,
    onBack: () -> Unit,
    onTransfer: (PluginInfo, String) -> Unit,
) {
    var selected by remember { mutableStateOf<String?>(null) }
    Text("选择目标插件", style = MaterialTheme.typography.titleLarge)
    Text("只交付这张图片。图片会保留在共享列表中，并替换该素材位待接收的图片。")
    targets.forEach { plugin ->
        FilterChip(
            selected = selected == plugin.manifest.id,
            onClick = { selected = plugin.manifest.id },
            enabled = !busy,
            label = { Text(plugin.manifest.name) },
        )
    }
    targets.firstOrNull { it.manifest.id == selected }?.let { target ->
        Text("选择素材位并打开", style = MaterialTheme.typography.titleMedium)
        listOf("first_frame" to "首帧", "last_frame" to "尾帧", "reference" to "参考图", "input" to "通用输入")
            .forEach { (slot, label) ->
                TextButton(enabled = !busy, onClick = { onTransfer(target, slot) }) { Text(label) }
            }
    }
    TextButton(enabled = !busy, onClick = onBack) { Text("返回详情") }
}
