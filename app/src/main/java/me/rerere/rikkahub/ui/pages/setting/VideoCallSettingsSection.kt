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
import androidx.compose.foundation.layout.heightIn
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
import kotlin.math.roundToInt
import me.rerere.rikkahub.ui.components.ui.CommitSlider
import me.rerere.rikkahub.ui.components.ui.buildCardGroupItems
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import me.rerere.rikkahub.ui.context.LocalNavController
import org.koin.androidx.compose.koinViewModel
import me.rerere.rikkahub.ui.pages.video.VIDEO_GIFT_BUBBLE_PREVIEW_MS
import me.rerere.rikkahub.ui.pages.video.VideoGiftBubblePreview
import me.rerere.rikkahub.ui.pages.video.VideoGiftBubblePreviewState
import me.rerere.rikkahub.ui.pages.video.VideoGiftEffectOverlay
import me.rerere.rikkahub.ui.pages.video.GiftIcon
import me.rerere.rikkahub.ui.pages.video.giftPoster
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LargeFlexibleTopAppBar

private enum class VideoPage(val title: String, val icon: ImageVector) {
    HOME("视频设置", HugeIcons.Video01),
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
fun SettingVideoPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    VideoCallSettingsScreen(
        setting = settings.videoCallSetting,
        onUpdate = { updated -> vm.updateSettings(settings.copy(videoCallSetting = updated)) },
        onBack = { navController.popBackStack() },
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
        destination(VideoPage.PREVIEW, "气泡与透明特效", open)
        destination(VideoPage.NAMES, "自定义显示名和文案偏好", open)
        destination(VideoPage.PROMPT, if (setting.giftPrompt.isBlank()) "默认" else "自定义", open)
    }
}

@Composable
private fun VideoToggle(title: String, description: String, checked: Boolean, change: (Boolean) -> Unit) {
    CardGroup(items = buildCardGroupItems {
        item(
            modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = change),
            headlineContent = { Text(title) },
            supportingContent = { Text(description) },
            trailingContent = { Switch(checked, onCheckedChange = null) },
        )
    })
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
    var draftPrompt by rememberSaveable(setting.giftPrompt) {
        mutableStateOf(VideoCallPrompts.effectiveGiftPrompt(setting))
    }
    var savedNotice by remember { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf(VideoPage.HOME) }
    val states = rememberSaveableStateHolder()
    val back: () -> Unit = {
        if (previewEffect != null) {
            previewEffect = null
        } else if (page == VideoPage.HOME) {
            onBack()
        } else {
            bubblePreview = null
            savedNotice = null
            showGiftPrompt = false
            page = VideoPage.HOME
        }
    }
    BackHandler(onBack = back)
    LaunchedEffect(previewEffect) {
        val current = previewEffect ?: return@LaunchedEffect
        delay(VIDEO_GIFT_EFFECT_DURATION_MS)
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

    // The gallery leaves composition while previewing so no hidden row can receive a tap.
    // Only the local preview stage paints a twilight-glass studio backdrop so translucent
    // light effects stay legible without affecting the transparent live-camera overlay.
    previewEffect?.let { current ->
        VideoGiftEffectOverlay(
            current,
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF121A30), Color(0xFF1F2F50), Color(0xFF18223C)),
                    ),
                )
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            0f to Color(0x22CBEBFF),
                            0.55f to Color(0x10B9B5F5),
                            1f to Color.Transparent,
                            center = center,
                            radius = size.maxDimension * 0.62f,
                        ),
                    )
                },
            setting.giftSoundGain,
        ) { key ->
            if (previewEffect?.key == key) previewEffect = null
        }
        return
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
                        VideoPage.GIFTS -> {
                            VideoToggle(
                                "允许 AI 送礼", "每条回复最多送一件。礼物免费，通话后可在聊天中回看记录。", setting.giftsEnabled,
                            ) { onUpdate(setting.copy(giftsEnabled = it)) }
                            VideoToggle(
                                "礼物音效", "烟火、流星雨和列车会播放声音。", setting.giftSoundEnabled,
                            ) { onUpdate(setting.copy(giftSoundEnabled = it)) }
                            if (setting.giftSoundEnabled) {
                                CardGroup(items = buildCardGroupItems {
                                    item(headlineContent = {
                                        CommitSlider(
                                            value = setting.giftSoundVolume.toFloat(),
                                            valueRange = 0f..100f,
                                            steps = 19,
                                            onValueChange = { onUpdate(setting.copy(giftSoundVolume = it.roundToInt())) },
                                        ) { volume, slider ->
                                            Column {
                                                Text("音效音量  ${volume.roundToInt()}%")
                                                slider()
                                            }
                                        }
                                    })
                                })
                            }
                        }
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
                            hasUnsavedNameDraft = draftNames != VideoGiftCustomization.sanitizedNames(setting),
                            onPreview = { gift ->
                                previewEffect = if (!gift.isFullScreen) null else VideoGiftEffectRequest(
                                    key = "preview-${gift.id}-${System.nanoTime()}",
                                    eventId = "preview",
                                    gift = gift,
                                )
                                bubblePreview = if (gift.isFullScreen) null else VideoGiftBubblePreviewState(
                                    key = "preview-bubble-${gift.id}-${System.nanoTime()}",
                                    gift = gift,
                                    label = VideoGiftCustomization.nameOf(draftNames, gift),
                                )
                            },
                        )

                        VideoPage.NAMES -> Column {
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
                                        savedNotice = "已保存，过往记录保留原名。"
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) { Text("保存") }
                                OutlinedButton(
                                    onClick = {
                                        draftNames = VideoGiftCustomization.sanitizedNames(setting)
                                        draftMessage = VideoGiftCustomization.sanitizedMessage(setting)
                                        savedNotice = "已取消修改。"
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) { Text("取消") }
                                OutlinedButton(
                                    onClick = {
                                        onUpdate(VideoGiftCustomization.withDefaults(setting))
                                        draftNames = emptyMap()
                                        draftMessage = ""
                                        savedNotice = "已恢复默认设置。"
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) { Text("恢复默认") }
                            }
                        }

                        VideoPage.PROMPT -> Column {
                            Text(
                                "留空使用默认内容，保存后下轮生效。",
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
                                text = if (showGiftPrompt) "收起送礼提示词" else "查看生效中的提示词",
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
        GiftIcon(gift, 42.dp)
        Column(Modifier.weight(1f)) {
            Text(gift.displayName, style = MaterialTheme.typography.bodySmall,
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
        Text("送礼时说的话（可选）", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            minLines = 2,
            maxLines = 4,
            placeholder = { Text("例如，送花时说一句晚安") },
            supportingText = {
                Text("${value.length}/${VideoGiftCustomization.MAX_GIFT_MESSAGE_LENGTH}")
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GiftPreviewGroup(
    nameOf: (VideoGift) -> String,
    hasUnsavedNameDraft: Boolean = false,
    onPreview: (VideoGift) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Text("气泡", style = MaterialTheme.typography.titleSmall, color = colors.primary)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VideoGiftCatalog.all.filterNot { it.isFullScreen }.forEach { gift ->
            val tint = if (gift == VideoGift.HEART) colors.tertiaryContainer else colors.secondaryContainer
            Column(
                Modifier.weight(1f).clip(shape)
                    .background(Brush.linearGradient(listOf(colors.surfaceBright, tint.copy(alpha = 0.72f))))
                    .border(1.dp, colors.outlineVariant.copy(alpha = 0.36f), shape)
                    .clickable(role = Role.Button, onClickLabel = "预览") { onPreview(gift) }
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GiftIcon(gift, 64.dp)
                Text(nameOf(gift), color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
    Text("透明特效", style = MaterialTheme.typography.titleSmall, color = colors.primary)
    VideoGiftCatalog.all.filter { it.isFullScreen }.forEach { gift ->
        val frame = when (gift.effect) {
            VideoGiftEffect.Fireworks -> .52f
            VideoGiftEffect.GalaxyTrain -> .64f
            else -> .44f
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 110.dp).clip(shape)
                .drawBehind {
                    giftPoster(gift.effect, frame)
                    drawRect(Brush.horizontalGradient(
                        0f to Color(0xCC11182E), .44f to Color(0x7817223E), .78f to Color.Transparent,
                    ))
                }
                .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
                .clickable(role = Role.Button, onClickLabel = "预览") { onPreview(gift) }
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            GiftIcon(gift, 38.dp)
            Text(nameOf(gift), color = Color(0xFFF9FBFF), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(.53f))
        }
    }
    Text(
        if (hasUnsavedNameDraft) "当前正按未保存的礼物名称草稿预览；点按礼物预览，不会发送到聊天。"
        else "点按礼物预览，不会发送到聊天。",
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
    )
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
