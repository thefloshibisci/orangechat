/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Camera01
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.InLove
import me.rerere.hugeicons.stroke.Message01
import me.rerere.hugeicons.stroke.Mic01
import me.rerere.hugeicons.stroke.PlayCircle
import me.rerere.hugeicons.stroke.TextSelection
import me.rerere.hugeicons.stroke.Time02
import me.rerere.hugeicons.stroke.Video01
import me.rerere.rikkahub.data.video.VIDEO_GIFT_EFFECT_DURATION_MS
import me.rerere.rikkahub.data.video.VideoCallPrompts
import me.rerere.rikkahub.data.video.VideoCallSetting
import me.rerere.rikkahub.data.video.VideoFrameCaptureMode
import me.rerere.rikkahub.data.video.VideoFrameQuality
import me.rerere.rikkahub.data.video.VideoGift
import me.rerere.rikkahub.data.video.VideoGiftCatalog
import me.rerere.rikkahub.data.video.VideoGiftCustomization
import me.rerere.rikkahub.data.video.VideoGiftEffect
import me.rerere.rikkahub.data.video.VideoGiftEffectRequest
import me.rerere.rikkahub.data.video.VideoVoiceInputMode
import me.rerere.rikkahub.data.video.isFullScreen
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupScope
import me.rerere.rikkahub.ui.pages.video.VIDEO_GIFT_BUBBLE_PREVIEW_MS
import me.rerere.rikkahub.ui.pages.video.VideoGiftBubblePreview
import me.rerere.rikkahub.ui.pages.video.VideoGiftBubblePreviewState
import me.rerere.rikkahub.ui.pages.video.VideoGiftEffectOverlay
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LargeFlexibleTopAppBar

private enum class VideoPage(val title: String, val icon: ImageVector) {
    HOME("视频通话", HugeIcons.Video01),
    VOICE("语音输入", HugeIcons.Mic01),
    TEXT("文字显示", HugeIcons.Message01),
    CAPTURE("自动抓帧", HugeIcons.Camera01),
    COUNT("连续画面帧数", HugeIcons.Time02),
    QUALITY("抓帧画质", HugeIcons.Image02),
    GIFTS("视频通话礼物", HugeIcons.InLove),
    PREVIEW("礼物与特效预览", HugeIcons.PlayCircle),
    NAMES("礼物名称与文案", HugeIcons.Edit01),
    PROMPT("送礼提示词", HugeIcons.TextSelection),
}

private fun CardGroupScope.destination(page: VideoPage, summary: String, open: (VideoPage) -> Unit) {
    item(
        onClick = { open(page) },
        leadingContent = { Icon(page.icon, null) },
        headlineContent = { Text(page.title) },
        supportingContent = { Text(summary) },
        trailingContent = { Icon(HugeIcons.ArrowRight01, null) },
    )
}

@Composable
internal fun VideoCallSettingsSection(setting: VideoCallSetting, onOpen: () -> Unit) {
    CardGroup(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        destination(VideoPage.HOME, "${setting.voiceInputMode.displayName()} · ${setting.frameCaptureMode.displayName}") {
            onOpen()
        }
    }
}

@Composable
private fun VideoMenu(setting: VideoCallSetting, open: (VideoPage) -> Unit) {
    CardGroup(title = { Text("通话") }) {
        destination(VideoPage.VOICE, setting.voiceInputMode.displayName(), open)
        destination(VideoPage.TEXT, if (setting.showUserDanmaku) "显示我打的字" else "隐藏我打的字", open)
    }
    CardGroup(title = { Text("画面") }) {
        destination(VideoPage.CAPTURE, setting.frameCaptureMode.displayName, open)
        if (setting.frameCaptureMode.sequenceDriven) {
            destination(VideoPage.COUNT, "最近 ${setting.rollingFrameCount.coerceIn(1, 9)} 张", open)
        }
        destination(VideoPage.QUALITY, setting.frameQuality.displayName, open)
    }
    CardGroup(title = { Text("虚拟礼物") }) {
        destination(VideoPage.GIFTS, if (setting.giftsEnabled) "已开启" else "已关闭", open)
        destination(VideoPage.PREVIEW, "在本机查看气泡和全屏动画", open)
        destination(VideoPage.NAMES, "自定义显示名和文案偏好", open)
        destination(VideoPage.PROMPT, if (setting.giftPrompt.isBlank()) "默认" else "自定义", open)
    }
}

@Composable
private fun VideoToggle(title: String, description: String, checked: Boolean, change: (Boolean) -> Unit) {
    CardGroup {
        item(
            modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = change),
            headlineContent = { Text(title) },
            supportingContent = { Text(description) },
            trailingContent = { Switch(checked, onCheckedChange = null) },
        )
    }
}

@Composable
internal fun VideoCallSettingsScreen(
    setting: VideoCallSetting,
    onUpdate: (VideoCallSetting) -> Unit,
    onBack: () -> Unit,
) {
    var showGiftPrompt by remember { mutableStateOf(false) }
    // 本地预览：只在本页播一次动画。不伪造模型送过礼、不进历史、不计数、不请求模型。
    var previewEffect by remember { mutableStateOf<VideoGiftEffectRequest?>(null) }
    // 心心/花束这类"只出气泡"的礼物也要有可见预览（全屏 overlay 对它们是空操作）。
    var bubblePreview by remember { mutableStateOf<VideoGiftBubblePreviewState?>(null) }
    // 礼物名字/文案的**草稿**：只有点"保存"才写回设置，点"取消"丢弃。
    var draftNames by rememberSaveable(setting.giftDisplayNames) {
        mutableStateOf(VideoGiftCustomization.sanitizedNames(setting))
    }
    var draftMessage by rememberSaveable(setting.giftMessage) {
        mutableStateOf(VideoGiftCustomization.sanitizedMessage(setting))
    }
    var draftPrompt by remember(setting.giftPrompt) {
        mutableStateOf(VideoCallPrompts.effectiveGiftPrompt(setting))
    }
    var savedNotice by remember { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf(VideoPage.HOME) }
    val states = rememberSaveableStateHolder()
    val back: () -> Unit = {
        if (page == VideoPage.HOME) {
            onBack()
        } else {
            previewEffect = null
            bubblePreview = null
            savedNotice = null
            showGiftPrompt = false
            page = VideoPage.HOME
        }
    }
    BackHandler(onBack = back)
    LaunchedEffect(previewEffect) {
        val current = previewEffect ?: return@LaunchedEffect
        delay(VIDEO_GIFT_EFFECT_DURATION_MS + 600L)
        if (previewEffect?.key == current.key) previewEffect = null
    }
    LaunchedEffect(bubblePreview) {
        val current = bubblePreview ?: return@LaunchedEffect
        delay(VIDEO_GIFT_BUBBLE_PREVIEW_MS + 400L)
        if (bubblePreview?.key == current.key) bubblePreview = null
    }
    LaunchedEffect(savedNotice) {
        val current = savedNotice ?: return@LaunchedEffect
        delay(2_000L)
        if (savedNotice == current) savedNotice = null
    }

    Box(Modifier.fillMaxSize()) {
        states.SaveableStateProvider(page.name) {
            val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
            Scaffold(
                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                topBar = {
                    LargeFlexibleTopAppBar(
                        title = { Text(page.title) },
                        navigationIcon = { BackButton(onClick = back) },
                        colors = CustomColors.topBarColors,
                        scrollBehavior = scrollBehavior,
                    )
                },
                containerColor = settingsScaffoldContainerColor(CustomColors.topBarColors.containerColor),
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (page) {
                        VideoPage.HOME -> VideoMenu(setting) { page = it }
                        VideoPage.TEXT -> VideoToggle(
                            "显示我打的字", "在通话画面上显示自己发送的文字。", setting.showUserDanmaku,
                        ) { onUpdate(setting.copy(showUserDanmaku = it)) }
                        VideoPage.GIFTS -> VideoToggle(
                            "允许 AI 送礼", "回复时可送出虚拟礼物，显示气泡或全屏动画。不会扣费。", setting.giftsEnabled,
                        ) { onUpdate(setting.copy(giftsEnabled = it)) }
                        VideoPage.VOICE -> CardGroup {
                            VideoVoiceInputMode.entries.forEach { mode ->
                                choice(mode.displayName(), mode.subtitle(), setting.voiceInputMode == mode) {
                                    onUpdate(setting.copy(voiceInputMode = mode))
                                }
                            }
                        }
                        VideoPage.CAPTURE -> CardGroup {
                            VideoFrameCaptureMode.entries.forEach { mode ->
                                choice(
                                    mode.displayName,
                                    when (mode) {
                                        VideoFrameCaptureMode.OFF -> "不自动附带画面"
                                        VideoFrameCaptureMode.CONTINUOUS_SEQUENCE ->
                                            "每秒采样一次，每轮发送最近几张画面的拼图"
                                        VideoFrameCaptureMode.EVERY_REPLY ->
                                            "兼容旧设置，每秒采样一次，发送时拼成一张图"
                                        VideoFrameCaptureMode.EVERY_30S,
                                        VideoFrameCaptureMode.EVERY_60S ->
                                            "按间隔更新画面，下次发送时只附带最近一张"
                                    },
                                    setting.frameCaptureMode == mode,
                                ) { onUpdate(setting.copy(frameCaptureMode = mode)) }
                            }
                        }
                        VideoPage.COUNT -> CardGroup(title = { Text("每轮将最近的画面拼成一张图发送") }) {
                            (1..9).forEach { count ->
                                choice(
                                    "$count 张",
                                    null,
                                    setting.rollingFrameCount.coerceIn(1, 9) == count,
                                ) { onUpdate(setting.copy(rollingFrameCount = count)) }
                            }
                        }
                        VideoPage.QUALITY -> CardGroup(title = { Text("按最长边等比缩放，使用 JPEG 格式") }) {
                            VideoFrameQuality.entries.forEach { quality ->
                                choice(quality.displayName, null, setting.frameQuality == quality) {
                                    onUpdate(setting.copy(frameQuality = quality))
                                }
                            }
                        }
                        VideoPage.PREVIEW -> GiftPreviewGroup(
                            nameOf = { gift -> VideoGiftCustomization.nameOf(draftNames, gift) },
                            onPreview = { gift ->
                                // 高档礼物：全屏原创 Canvas 动画。
                                previewEffect = VideoGiftEffectRequest(
                                    key = "preview-${gift.id}-${System.nanoTime()}",
                                    eventId = "preview",
                                    gift = gift,
                                )
                                // 低档礼物：只有 Emoji 气泡，单独给一个可见的气泡预览。
                                bubblePreview = if (gift.isFullScreen) null else VideoGiftBubblePreviewState(
                                    key = "preview-bubble-${gift.id}-${System.nanoTime()}",
                                    gift = gift,
                                    label = VideoGiftCustomization.nameOf(draftNames, gift),
                                )
                            },
                        )

                        VideoPage.NAMES -> Column {
                            Text(
                                "每条回复最多送一件礼物。修改名称不会改变特效。" +
                                    "名称最多 ${VideoGiftCustomization.MAX_DISPLAY_NAME_LENGTH} 字，" +
                                    "文案最多 ${VideoGiftCustomization.MAX_GIFT_MESSAGE_LENGTH} 字。",
                                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            VideoGiftCatalog.all.forEach { gift ->
                                GiftNameField(
                                    gift = gift,
                                    value = draftNames[gift.id].orEmpty(),
                                    placeholder = gift.displayName,
                                    onValueChange = { raw ->
                                        val clean = VideoGiftCustomization.sanitizeDisplayName(raw)
                                        draftNames = if (clean.isEmpty()) draftNames - gift.id
                                        else draftNames + (gift.id to clean)
                                    },
                                )
                            }
                            GiftMessageField(
                                value = draftMessage,
                                onValueChange = { draftMessage = VideoGiftCustomization.sanitizeGiftMessage(it) },
                            )
                            FlowRow(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        onUpdate(
                                            VideoGiftCustomization.withDisplayNames(setting, draftNames, draftMessage),
                                        )
                                        savedNotice = "已保存。之后的通话与提示词按新名字生效，历史记录不会回改。"
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) { Text("保存") }
                                OutlinedButton(
                                    onClick = {
                                        draftNames = VideoGiftCustomization.sanitizedNames(setting)
                                        draftMessage = VideoGiftCustomization.sanitizedMessage(setting)
                                        savedNotice = "已取消，恢复成上次保存的内容。"
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) { Text("取消") }
                                OutlinedButton(
                                    onClick = {
                                        onUpdate(VideoGiftCustomization.withDefaults(setting))
                                        draftNames = emptyMap()
                                        draftMessage = ""
                                        savedNotice = "已恢复默认名字与空文案。"
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) { Text("恢复默认") }
                            }
                        }

                        VideoPage.PROMPT -> Column {
                            Text(
                                "留空使用默认提示词。" +
                                    "保存后下一轮生效，礼物 ID、标签格式和数量限制保持不变。",
                                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedTextField(
                                value = draftPrompt,
                                onValueChange = { draftPrompt = it },
                                minLines = 8,
                                maxLines = 16,
                                label = { Text("完整提示词") },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            )
                            FlowRow(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(onClick = {
                                    onUpdate(setting.copy(giftPrompt = draftPrompt.takeIf { it.isNotBlank() }.orEmpty()))
                                    savedNotice = "完整提示词已保存，下一轮请求生效。"
                                }) { Text("保存提示词") }
                                OutlinedButton(onClick = {
                                    draftPrompt = VideoCallPrompts.effectiveGiftPrompt(setting)
                                }) { Text("取消") }
                                OutlinedButton(onClick = {
                                    onUpdate(setting.copy(giftPrompt = ""))
                                    draftPrompt = VideoCallPrompts.effectiveGiftPrompt(setting.copy(giftPrompt = ""))
                                    savedNotice = "已恢复默认完整提示词。"
                                }) { Text("恢复默认") }
                            }
                            Text(
                                VideoCallPrompts.giftProtocolBoundary(VideoGiftCustomization.sanitizedNames(setting)),
                                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )

                            Text(
                                text = if (showGiftPrompt) "收起送礼提示词" else "查看送礼提示词（模型实际收到的原文）",
                                modifier = Modifier.padding(horizontal = 16.dp).clickable { showGiftPrompt = !showGiftPrompt }
                                    .padding(vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (showGiftPrompt) {
                                Text(
                                    // 这里显示的是**已保存**配置生成的真实提示词（草稿要点保存才会生效）。
                                    text = if (setting.giftsEnabled) {
                                        VideoCallPrompts.effectiveGiftPrompt(setting) + "\n\n" +
                                            VideoCallPrompts.giftProtocolBoundary(VideoGiftCustomization.sanitizedNames(setting))
                                    } else {
                                        VideoCallPrompts.GIFT_DISABLED_NOTE
                                    },
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                        .padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    lineHeight = 18.sp,
                                )
                            }

                        }
                    }
                    savedNotice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
        if (page == VideoPage.PREVIEW) {
            // 预览只提供显式跳过按钮，其余区域不拦截设置页操作；旧 key 不能跳过新的预览。
            VideoGiftEffectOverlay(previewEffect, Modifier.fillMaxSize(), onSkip = { key ->
                if (previewEffect?.key == key) previewEffect = null
            })
            VideoGiftBubblePreview(bubblePreview, Modifier.fillMaxSize())
        }
    }
}

/** 单个礼物的展示名字段（只改显示名，id 与特效固定）。 */
@Composable
private fun GiftNameField(
    gift: VideoGift,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(gift.emoji, fontSize = 18.sp)
        Column(Modifier.weight(1f)) {
            Text("${gift.displayName} · ${gift.id}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                placeholder = { Text(placeholder) },
                supportingText = {
                    Text("${value.length}/${VideoGiftCustomization.MAX_DISPLAY_NAME_LENGTH}")
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 赠礼文案偏好输入框（只是措辞，不改变协议规则）。 */
@Composable
private fun GiftMessageField(value: String, onValueChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text("赠礼文案偏好（可选）", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            minLines = 2,
            maxLines = 4,
            placeholder = { Text("例如：送礼的时候说一句甜甜的话，不要长篇大论") },
            supportingText = {
                Text("只是措辞偏好，不能改变规则（每条最多一件、只用合法 id、没有真实金额）。" +
                    "${value.length}/${VideoGiftCustomization.MAX_GIFT_MESSAGE_LENGTH}")
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 礼物清单 + 预览。
 *
 * 事实核对（写进 UI，免得再被当成"外部素材"）：`heart`/`bouquet` 是 Emoji 气泡，
 * `fireworks`/`meteor`/`galaxy_train` 是本项目原创的 Compose Canvas 动画，没有外部贴图。
 */
@Composable
private fun GiftPreviewGroup(nameOf: (VideoGift) -> String, onPreview: (VideoGift) -> Unit) {
    CardGroup {
        VideoGiftCatalog.all.forEach { gift ->
            item(
                onClick = { onPreview(gift) },
                leadingContent = { Text(gift.emoji, fontSize = 24.sp) },
                headlineContent = { Text(nameOf(gift)) },
                supportingContent = { Text(effectDescription(gift.effect)) },
                trailingContent = { Text("预览", color = MaterialTheme.colorScheme.primary) },
            )
        }
    }
    Text(
        "预览只在本机播放，不会请求模型、写入聊天记录或计入赠礼次数。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun effectDescription(effect: VideoGiftEffect): String = when (effect) {
    VideoGiftEffect.Bubble -> "表情气泡"
    VideoGiftEffect.Fireworks -> "全屏动画 · 夏日烟火"
    VideoGiftEffect.MeteorShower -> "全屏动画 · 流星雨"
    VideoGiftEffect.GalaxyTrain -> "全屏动画 · 银河铁道之夜"
}

private fun VideoVoiceInputMode.displayName(): String = when (this) {
    VideoVoiceInputMode.AUTO -> "自动"
    VideoVoiceInputMode.DIRECT -> "直接发音频给模型"
    VideoVoiceInputMode.ASR -> "语音转文字"
}

private fun VideoVoiceInputMode.subtitle(): String = when (this) {
    VideoVoiceInputMode.AUTO ->
        "优先发送原始音频。模型不支持时，使用已配置的语音识别。"

    VideoVoiceInputMode.DIRECT ->
        "仅在本轮发送录音，之后不保留。需要模型支持音频输入。"

    VideoVoiceInputMode.ASR ->
        "只发送识别后的文字。需要先配置语音识别服务。"
}


private fun CardGroupScope.choice(title: String, subtitle: String?, selected: Boolean, onSelect: () -> Unit) {
    item(
        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onSelect),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
    )
}
