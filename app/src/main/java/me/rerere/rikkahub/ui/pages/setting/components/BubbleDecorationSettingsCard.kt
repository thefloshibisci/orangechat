package me.rerere.rikkahub.ui.pages.setting.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import me.rerere.rikkahub.ui.components.ui.AppModalSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.BubbleDecorationSetting
import me.rerere.rikkahub.data.datastore.BubbleImageRenderMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.message.BubbleDecorationSurface
import me.rerere.rikkahub.ui.components.message.BubbleSurface
import me.rerere.rikkahub.ui.components.message.BUBBLE_DECORATION_PRESETS
import me.rerere.rikkahub.ui.components.message.BubbleStyleCodeParser
import me.rerere.rikkahub.ui.components.message.ChatBubbleVisualTokens
import me.rerere.rikkahub.ui.components.message.rememberChatBubbleTextStyle
import me.rerere.rikkahub.ui.components.message.rememberChatBubbleVisualTokens
import me.rerere.rikkahub.ui.components.message.toEditableCss
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CommitSlider
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BubbleDecorationEditorSheet(
    isUser: Boolean,
    decoration: BubbleDecorationSetting,
    fallbackColor: Color,
    fallbackCornerRadius: Dp,
    fallbackAlpha: Float,
    displaySetting: DisplaySetting? = null,
    onChange: (BubbleDecorationSetting) -> Unit,
    onDismiss: () -> Unit,
) {
    AppModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            BubbleDecorationSettingsCard(
                isUser = isUser,
                decoration = decoration,
                fallbackColor = fallbackColor,
                fallbackCornerRadius = fallbackCornerRadius,
                fallbackAlpha = fallbackAlpha,
                displaySetting = displaySetting,
                onChange = onChange,
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun BubbleDecorationSettingsCard(
    isUser: Boolean,
    decoration: BubbleDecorationSetting,
    fallbackColor: Color,
    fallbackCornerRadius: Dp,
    fallbackAlpha: Float,
    displaySetting: DisplaySetting? = null,
    onChange: (BubbleDecorationSetting) -> Unit,
) {
    // Dispose the old role with its own callback before the next editor starts receiving events.
    key(isUser) {
        val context = LocalContext.current
        val clipboard = LocalClipboardManager.current
        val scope = rememberCoroutineScope()
        val publish by rememberUpdatedState(onChange)
        var draft by remember(isUser) { mutableStateOf(decoration.normalized()) }
        var codeDraft by remember(isUser) { mutableStateOf(decoration.customCode) }
        var importing by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        var focused by remember { mutableStateOf(false) }
        var showCodeEditor by remember(isUser) { mutableStateOf(false) }
        var preview by remember { mutableStateOf<BubbleDecorationSetting?>(null) }
        val latestDraft = rememberUpdatedState(draft)
        val latestCode = rememberUpdatedState(codeDraft)
        val pending = remember { mutableListOf<BubbleDecorationSetting>() }

        fun commit(value: BubbleDecorationSetting) {
            preview = null
            val next = value.copy(customCode = codeDraft).normalized()
            if (draft == next) return
            draft = next
            if (pending.size >= 8) pending.removeAt(0)
            pending.add(next)
            publish(next)
        }
        fun flushCode() {
            if (draft.customCode != codeDraft) commit(draft)
        }
        LaunchedEffect(decoration) {
            val incoming = decoration.normalized()
            // Coalesced or delayed writes must not replace newer keystrokes or slider gestures.
            val acknowledged = pending.indexOfLast { it == incoming }
            if (acknowledged >= 0) pending.subList(0, acknowledged + 1).clear()
            if (pending.isEmpty() && incoming != draft && !focused && codeDraft == draft.customCode) {
                draft = incoming
                codeDraft = incoming.customCode
            }
        }
        LaunchedEffect(codeDraft) {
            if (codeDraft != draft.customCode) {
                delay(300)
                flushCode()
            }
        }
        DisposableEffect(isUser) {
            onDispose {
                val latest = latestDraft.value
                val code = latestCode.value
                if (latest.customCode != code) publish(latest.copy(customCode = code))
            }
        }

        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                importing = true
                error = null
                try {
                    val path = withContext(Dispatchers.IO) { copyBubbleFrame(context, uri) }
                    val updatedPadding = if (draft.contentPaddingTopDp == 10f && draft.contentPaddingBottomDp == 10f) {
                        draft.copy(
                            enabled = true,
                            imagePath = path,
                            contentPaddingTopDp = 15f,
                            contentPaddingBottomDp = 15f,
                        )
                    } else {
                        draft.copy(enabled = true, imagePath = path)
                    }
                    commit(updatedPadding)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    error = "请选择 32 MB 以内、宽高各为 4–16384 像素的 PNG、WebP 或 JPG 图片"
                } finally {
                    importing = false
                }
            }
        }
        val result = remember(codeDraft) { BubbleStyleCodeParser.parse(codeDraft) }
        val style = result.style
        val currentDraft = (preview ?: draft).copy(customCode = codeDraft).normalized()
        val resolvedTokens = displaySetting?.let { rememberChatBubbleVisualTokens(it, isUser) }
            ?: ChatBubbleVisualTokens(
                color = fallbackColor,
                cornerRadius = fallbackCornerRadius,
                alpha = fallbackAlpha,
                borderColor = null,
                borderWidth = 0.dp,
                shadowColor = null,
                shadowElevation = 0.dp,
                textColor = null,
            )
        CardGroup(
            modifier = Modifier.padding(horizontal = 8.dp),
            title = { Text(if (isUser) "用户气泡装扮" else "AI 气泡装扮") },
        ) {
            item(
                headlineContent = { Text("启用自定义气泡装扮") },
                supportingContent = { Text(if (draft.enabled) "图片和代码可叠加使用" else "当前仅预览，启用后应用到聊天") },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = !importing, onClick = {
                            preview = null
                            codeDraft = ""
                            error = null
                            pending.clear()
                            val reset = BubbleDecorationSetting()
                            draft = reset
                            pending.add(reset)
                            publish(reset)
                        }) { Text("重置") }
                        Switch(checked = draft.enabled, onCheckedChange = { commit(draft.copy(enabled = it)) })
                    }
                },
            )
            item(headlineContent = { Text("实时预览") }, supportingContent = {
                BubbleDecorationPreview(
                    decoration = currentDraft,
                    tokens = resolvedTokens,
                    displaySetting = displaySetting,
                    isUser = isUser,
                )
            })
            item(headlineContent = { Text("导入气泡图片（支持免扣 PNG / 九宫格）") }, supportingContent = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = !importing, onClick = {
                            picker.launch(arrayOf("image/png", "image/webp", "image/jpeg"))
                        }) { Text(if (importing) "读取中…" else "选择图片") }
                        TextButton(enabled = !importing && draft.imagePath.isNotBlank(), onClick = {
                            error = null
                            commit(draft.copy(imagePath = ""))
                        }) { Text("清除图片") }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    val mode = style.imageMode ?: draft.imageMode
                    if (style.imageMode != null || style.sliceLeft != null || style.paddingStartDp != null ||
                        style.imageOpacity != null || style.frameOutsetHorizontalDp != null
                    ) {
                        Text("灰色项目由代码控制，删除对应属性即可手动调整。", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                        for (option in BubbleImageRenderMode.entries) {
                            val label = when (option) {
                                BubbleImageRenderMode.NINE_SLICE -> "九宫格框"
                                BubbleImageRenderMode.STRETCH -> "整图拉伸"
                                BubbleImageRenderMode.CROP -> "裁剪铺满"
                            }
                            FilterChip(
                                selected = mode == option, enabled = style.imageMode == null,
                                onClick = { commit(draft.copy(imageMode = option)) }, label = { Text(label) },
                            )
                        }
                    }
                    val update: (BubbleDecorationSetting, Boolean) -> Unit = { value, finished ->
                        if (finished) commit(value) else preview = value
                    }
                    if (mode == BubbleImageRenderMode.NINE_SLICE) {
                        DecorationSlider("左右留边比例", draft.sliceLeft, 0.05f..0.48f, style.sliceLeft) { v, done ->
                            update(draft.copy(sliceLeft = v, sliceRight = v), done)
                        }
                        DecorationSlider("上下留边比例", draft.sliceTop, 0.05f..0.48f, style.sliceTop) { v, done ->
                            update(draft.copy(sliceTop = v, sliceBottom = v), done)
                        }
                    }
                    DecorationSlider(
                        "图片透明度", 1f - draft.imageOpacity, 0f..1f, style.imageOpacity?.let { 1f - it },
                    ) { v, done -> update(draft.copy(imageOpacity = 1f - v), done) }
                    DecorationSlider("内容左右边距", draft.contentPaddingStartDp, 4f..48f, style.paddingStartDp) { v, done ->
                        update(draft.copy(contentPaddingStartDp = v, contentPaddingEndDp = v), done)
                    }
                    DecorationSlider("内容上下边距", draft.contentPaddingTopDp, 4f..36f, style.paddingTopDp) { v, done ->
                        update(draft.copy(contentPaddingTopDp = v, contentPaddingBottomDp = v), done)
                    }
                    DecorationSlider(
                        "气泡框水平外扩", draft.frameOutsetHorizontalDp, 0f..16f, style.frameOutsetHorizontalDp,
                    ) { v, done -> update(draft.copy(frameOutsetHorizontalDp = v), done) }
                    DecorationSlider(
                        "气泡框垂直外扩", draft.frameOutsetVerticalDp, 0f..16f, style.frameOutsetVerticalDp,
                    ) { v, done -> update(draft.copy(frameOutsetVerticalDp = v), done) }
                }
            })
            item(
                onClick = if (!showCodeEditor) { { showCodeEditor = true } } else null,
                headlineContent = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "自定义样式代码 (CSS / JSON)",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { showCodeEditor = !showCodeEditor },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) {
                                Text(if (showCodeEditor) "收起" else "展开")
                            }
                        }
                        if (!showCodeEditor) {
                            Text(
                                if (codeDraft.isNotBlank()) "已配置 ${result.appliedPropertyCount} 项样式，点击展开编辑"
                                else "默认折叠，点击展开预设模板或编辑代码",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                TextButton(onClick = {
                                    clipboard.getText()?.text?.let {
                                        codeDraft = it
                                        if (!draft.enabled && it.isNotBlank()) commit(draft.copy(enabled = true))
                                    }
                                }) { Text("粘贴") }
                                TextButton(enabled = codeDraft.isNotEmpty(), onClick = {
                                    clipboard.setText(AnnotatedString(codeDraft))
                                }) { Text("复制") }
                                TextButton(onClick = { codeDraft = toEditableCss(draft) }) { Text("生成代码") }
                                TextButton(onClick = { codeDraft = "" }) { Text("清空") }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (preset in BUBBLE_DECORATION_PRESETS) {
                                    FilterChip(
                                        selected = codeDraft == preset.code,
                                        onClick = {
                                            codeDraft = preset.code
                                            if (!draft.enabled) commit(draft.copy(enabled = true))
                                        },
                                        label = { Text(preset.name) },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = codeDraft,
                                onValueChange = { codeDraft = it },
                                modifier = Modifier.fillMaxWidth().onFocusChanged {
                                    if (focused && !it.isFocused) flushCode()
                                    focused = it.isFocused
                                },
                                label = { Text("CSS 声明或 JSON 对象") },
                                placeholder = { Text(".bubble { background: #F5EDFF; border-radius: 18px; }") },
                                minLines = 4,
                                maxLines = 10,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                            if (codeDraft.isNotBlank()) {
                                val valid = result.warnings.isEmpty()
                                val tint = if (valid) Color(0xFF349969) else Color(0xFFDA9323)
                                val message = if (valid) "代码生效中（已应用 ${result.appliedPropertyCount} 项样式）"
                                else "已应用 ${result.appliedPropertyCount} 项样式，以下内容未生效\n" +
                                    result.warnings.joinToString("\n", limit = 6, truncated = "…")
                                Text(
                                    message, style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.fillMaxWidth()
                                        .background(tint.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                                        .padding(10.dp),
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}

private fun copyBubbleFrame(context: Context, uri: Uri): String {
    val directory = File(context.filesDir, "upload").apply { mkdirs() }
    // Keep the original bytes, including alpha. BitmapFactory and Coil identify the format from the header.
    val file = File(directory, "bubble_deco_${UUID.randomUUID()}.png")
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= 32L * 1024 * 1024)
                    output.write(buffer, 0, read)
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        require(bounds.outMimeType in listOf("image/png", "image/webp", "image/jpeg"))
        require(bounds.outWidth in 4..16384 && bounds.outHeight in 4..16384)
        return file.absolutePath
    } catch (error: Exception) {
        file.delete()
        throw error
    }
}

@Composable
private fun DecorationSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    overrideValue: Float?,
    update: (Float, Boolean) -> Unit,
) {
    Column {
        CommitSlider(
            value = overrideValue ?: value,
            enabled = overrideValue == null,
            valueRange = range,
            onValuePreview = { update(it, false) },
            onValueChange = { update(it, true) },
        ) { draft, slider ->
            val amount = overrideValue ?: draft
            val unit = if (range.endInclusive <= 1f) "${(amount * 100).roundToInt()}%" else "${amount.roundToInt()} dp"
            Text("$label  $unit", style = MaterialTheme.typography.bodySmall)
            slider()
        }
    }
}

@Composable
private fun BubbleDecorationPreview(
    decoration: BubbleDecorationSetting,
    tokens: ChatBubbleVisualTokens,
    displaySetting: DisplaySetting?,
    isUser: Boolean,
) {
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    val tileColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
    val chatTextStyle = displaySetting?.let { rememberChatBubbleTextStyle(it) } ?: MaterialTheme.typography.bodyLarge
    val hasCustomDecoration = decoration.imagePath.isNotBlank() || decoration.customCode.isNotBlank()
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(14.dp)).drawBehind {
            drawRect(base)
            val tile = 12.dp.toPx()
            for (row in 0..(size.height / tile).toInt()) {
                for (col in 0..(size.width / tile).toInt()) {
                    if ((row + col) % 2 == 0) drawRect(tileColor, Offset(col * tile, row * tile), Size(tile, tile))
                }
            }
        }.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        ProvideTextStyle(chatTextStyle) {
            for (message in listOf("晚安呀~", "导入免扣气泡图或粘贴自定义代码后，长短消息都会实时预览效果。")) {
                if (hasCustomDecoration) {
                    BubbleDecorationSurface(
                        decoration = decoration.copy(enabled = true),
                        fallbackColor = tokens.color,
                        fallbackCornerRadius = tokens.cornerRadius,
                        fallbackAlpha = displaySetting?.let {
                            (1f - it.chatBubbleTransparency / 100f).coerceIn(0f, 1f)
                        } ?: tokens.alpha,
                        fallbackTextColor = tokens.textColor ?: MaterialTheme.colorScheme.onSurface,
                        mirrorHorizontally = !isUser,
                    ) {
                        MarkdownBlock(content = message)
                    }
                } else {
                    BubbleSurface(
                        imagePath = "",
                        cornerRadius = tokens.cornerRadius,
                        color = tokens.color,
                        overlayEnabled = false,
                        bubbleAlpha = tokens.alpha,
                        themeBorderColor = tokens.borderColor,
                        themeBorderWidth = tokens.borderWidth,
                        themeShadowColor = tokens.shadowColor,
                        themeShadowElevation = tokens.shadowElevation,
                        themeTextColor = tokens.textColor,
                    ) {
                        MarkdownBlock(content = message)
                    }
                }
            }
        }
    }
}
