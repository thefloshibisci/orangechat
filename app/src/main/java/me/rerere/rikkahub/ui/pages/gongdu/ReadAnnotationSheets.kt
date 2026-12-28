/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.gongdu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import me.rerere.rikkahub.ui.theme.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.rikkahub.data.reading.ReadAnnotation
import me.rerere.rikkahub.data.reading.ReadBook
import me.rerere.rikkahub.data.reading.readTake
import me.rerere.rikkahub.ui.components.ui.AppModalSheet
import me.rerere.rikkahub.ui.components.ui.rememberExpandableSheetMetrics

@Composable
internal fun ReadConsent(
    authorized: Boolean,
    enabled: Boolean,
    allowReadAhead: Boolean = false,
    assistantName: String = "当前助手",
    onAllowReadAhead: ((Boolean) -> Unit)? = null,
    onAuthorize: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReadSettingSwitchRow(
            "让当前助手陪我读",
            "让当前助手陪我读",
            authorized,
            supportingText = "按助手绑定，切换该助手的其他聊天窗口也无需重新开启。",
            enabled = enabled,
            onChange = onAuthorize,
        )
        if (authorized && onAllowReadAhead != null) {
            ReadSettingSwitchRow(
                "允许助手自己往前翻书",
                "允许助手自己往前翻书",
                allowReadAhead,
                supportingText = null,
                enabled = enabled,
                onChange = onAllowReadAhead,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadSheet(
    onDismiss: () -> Unit,
    error: String? = null,
    annotations: Boolean = false,
    statistics: Boolean = false,
    editing: Boolean = false,
    fullScreen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val metrics = rememberExpandableSheetMetrics(
        fullScreen = fullScreen,
        collapsedMaxHeightRatio = when {
            statistics -> .78f
            annotations -> .86f
            else -> .85f
        },
    )
    AppModalSheet(
        onDismissRequest = onDismiss,
        modifier = when {
            annotations -> Modifier.testTag("read-annotation-sheet")
            statistics -> Modifier.testTag("read-statistics-sheet")
            else -> Modifier.testTag(if (fullScreen) "read-sheet-fullscreen" else "read-sheet")
        },
        fullScreen = fullScreen,
        showDragHandle = !fullScreen,
        dragHandleTag = "read-sheet-drag-handle",
        sheetGesturesEnabled = !editing,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        containerColor = if (annotations && MaterialTheme.colorScheme.surface.luminance() > .5f) Color(0xFFFFFCF4)
        else MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .heightIn(min = metrics.minHeight, max = metrics.maxHeight)
                .imePadding()
                .padding(
                    top = metrics.topPadding,
                    start = if (annotations) 20.dp else 22.dp,
                    end = if (annotations) 20.dp else 22.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (annotations) 0.dp else 12.dp),
        ) {
            if (error != null) Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("read-sheet-error"),
            )
            content()
        }
    }
}

@Composable
internal fun ReadAnnotationEditor(
    selected: ReadParagraphSelection,
    busy: Boolean,
    onSave: (Int, Int, String) -> Unit,
    onShare: (Int, Int, String) -> Unit,
    onDismiss: () -> Unit = {},
    lockSelection: Boolean = false,
) {
    var quote by remember(selected) { mutableStateOf(TextRange(selected.selectionStart, selected.selectionEnd)) }
    var note by rememberSaveable(selected.bookId, selected.chapter, selected.paragraph, selected.selectionStart, selected.selectionEnd) {
        mutableStateOf("")
    }
    val start = if (lockSelection) selected.selectionStart else quote.min
    val end = if (lockSelection) selected.selectionEnd else quote.max
    val fullText = selected.selectionText
    val valid = start >= 0 && end <= fullText.length && start < end && fullText.substring(start, end).isNotBlank()
    val hasMultiParagraph = selected.segments.size > 1
    val details = readSettingColors()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("read-annotation-editor"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ReadSheetHeading("在书页边，留一句话", onDismiss)
        Text(selected.chapterTitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lockSelection && valid) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = details.paper,
                border = BorderStroke(.75.dp, details.edge),
                modifier = Modifier.fillMaxWidth().testTag("read-locked-quote-card"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(details.ink.copy(alpha = 0.65f)),
                    )
                    Text(
                        text = fullText.substring(start, end),
                        style = MaterialTheme.typography.bodyLarge,
                        lineHeight = 24.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        } else {
            ReadQuoteSelection(fullText, quote) { quote = it }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (hasMultiParagraph) "拖动两端圆点自由调整范围，支持跨段选择。" else "拖动原文两端的圆点，调整划线和分享范围。",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (hasMultiParagraph) {
                    Surface(
                        onClick = { quote = selected.paragraphRange },
                        shape = RoundedCornerShape(999.dp),
                        color = if (quote == selected.paragraphRange) details.wash else Color.Transparent,
                        border = BorderStroke(.75.dp, details.edge),
                        modifier = Modifier.testTag("read-select-paragraph"),
                    ) {
                        Text(
                            "本段",
                            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            fontSize = 11.5.sp,
                            color = details.ink,
                        )
                    }
                    val fullRange = TextRange(0, fullText.length)
                    Surface(
                        onClick = { quote = fullRange },
                        shape = RoundedCornerShape(999.dp),
                        color = if (quote == fullRange) details.wash else Color.Transparent,
                        border = BorderStroke(.75.dp, details.edge),
                        modifier = Modifier.testTag("read-select-all-visible"),
                    ) {
                        Text(
                            "整页",
                            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            fontSize = 11.5.sp,
                            color = details.ink,
                        )
                    }
                }
            }
        }
        OutlinedTextField(
            note,
            { note = it.readTake(4000) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("我的想法（可留空）") },
            minLines = 3,
            maxLines = 7,
            supportingText = { Text("${note.length} / 4000") },
            enabled = !busy,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(start, end, note) }, enabled = valid && !busy) { Text("保存划线与批注") }
            OutlinedButton(onClick = { onShare(start, end, note) }, enabled = valid && !busy) {
                Text("和助手聊这句")
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun ReadAnnotationList(
    annotations: List<ReadAnnotation>,
    busy: Boolean,
    onLocate: (ReadAnnotation) -> Unit,
    onDelete: (ReadAnnotation) -> Unit,
    onShare: (ReadAnnotation) -> Unit,
    assistantName: String = "助手",
    book: ReadBook? = null,
    onDismiss: () -> Unit = {},
    listModifier: Modifier = Modifier.heightIn(max = 640.dp),
    onReply: ((ReadAnnotation, String, () -> Unit) -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (book != null) ReadBookImage(book.coverImageId?.let { book.images[it] }, Modifier.size(28.dp, 40.dp), cover = true)
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("全部批注", fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Text(
                "${annotations.size} 条",
                Modifier.align(Alignment.CenterVertically),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDismiss) { Icon(HugeIcons.Cancel01, "关闭批注", Modifier.size(21.dp)) }
    }
    Spacer(Modifier.height(10.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        Modifier.fillMaxWidth().then(listModifier).testTag("read-annotations"),
        contentPadding = PaddingValues(bottom = 16.dp + navBottom),
    ) {
        if (annotations.isEmpty()) item {
            Text(
                "还没有批注。长按正文的一段，选出想留下的句子，也可以让${assistantName}自己翻书后在页边留言。",
                Modifier.padding(vertical = 24.dp),
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(annotations, key = { it.id }) { annotation ->
            var expanded by rememberSaveable(annotation.id) { mutableStateOf(false) }
            var replying by rememberSaveable(annotation.id) { mutableStateOf(false) }
            var replyDraft by rememberSaveable(annotation.id) { mutableStateOf("") }
            var menu by remember { mutableStateOf(false) }
            val author = if (annotation.author == "assistant") assistantName else "我"
            val tag = when {
                annotation.author == "assistant" -> "页边话"
                annotation.note.isBlank() -> "划线"
                else -> "页边话"
            }
            Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                            Text(author.take(1), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Text("$author · $tag", Modifier.weight(1f).padding(start = 8.dp), fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    Text(
                        java.text.SimpleDateFormat("M月d日", java.util.Locale.CHINA).format(java.util.Date(annotation.createdAt)),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                            Icon(HugeIcons.MoreVertical, "批注操作", Modifier.size(18.dp))
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("回到原文") }, onClick = { menu = false; onLocate(annotation) })
                            DropdownMenuItem(text = { Text("聊这则批注") }, onClick = { menu = false; onShare(annotation) })
                            DropdownMenuItem(
                                text = { Text("删除批注") },
                                enabled = !busy,
                                onClick = { menu = false; onDelete(annotation) },
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .55f))
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.width(2.5.dp).height(18.dp).padding(top = 2.dp)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = .45f), CircleShape)
                    )
                    Text(
                        annotation.quote,
                        fontSize = 13.5.sp,
                        lineHeight = 21.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (annotation.note.isNotBlank()) Text(
                    annotation.note,
                    fontSize = 15.sp,
                    lineHeight = 24.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { expanded = !expanded },
                )
                if (annotation.replies.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 10.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .42f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        annotation.replies.forEach { reply ->
                            val replyAuthor = if (reply.author == "human") "我" else assistantName
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "$replyAuthor · 回应",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(reply.text, fontSize = 14.5.sp, lineHeight = 23.sp)
                            }
                        }
                    }
                }
                if (onReply != null) {
                    if (replying) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = replyDraft,
                                onValueChange = { replyDraft = it.readTake(4000) },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("在页边接一句…", fontSize = 13.sp) },
                                singleLine = false,
                                maxLines = 3,
                                enabled = !busy,
                            )
                            TextButton(
                                enabled = !busy && replyDraft.isNotBlank(),
                                onClick = {
                                    val text = replyDraft.trim()
                                    if (text.isNotEmpty()) {
                                        onReply(annotation, text) {
                                            replyDraft = ""
                                            replying = false
                                        }
                                    }
                                },
                            ) { Text("发送") }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(
                                onClick = { replying = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            ) { Text("回一句", fontSize = 12.5.sp) }
                        }
                    }
                }
            }
            if (annotation != annotations.last()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f))
        }
    }
}
