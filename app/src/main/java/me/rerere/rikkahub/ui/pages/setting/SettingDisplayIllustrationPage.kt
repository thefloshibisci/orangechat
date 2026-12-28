/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.ColorPickerDialog
import me.rerere.rikkahub.ui.components.ui.CommitSlider
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.pages.setting.components.AvatarFrameEditorSection
import me.rerere.rikkahub.ui.pages.setting.components.BubbleDecorationEditorSheet
import me.rerere.rikkahub.ui.pages.setting.components.BubbleFrameSettingsCard
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LargeFlexibleTopAppBar
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel
import java.io.File

private enum class ChatColorSlot {
    CHAT_TEXT,
    USER_BUBBLE,
    AI_BUBBLE,
    THINKING_BUBBLE,
    CHAT_BACKGROUND,
    INPUT_FIELD,
}

@Composable
fun SettingDisplayIllustrationPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var displaySetting by remember(settings.displaySetting) { mutableStateOf(settings.displaySetting) }
    val context = LocalContext.current

    var editingBubbleIsUser by remember { mutableStateOf(true) }
    var showBubbleDecorationSheet by remember { mutableStateOf(false) }
    var activeColorSlot by remember { mutableStateOf<ChatColorSlot?>(null) }

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateDisplaySetting(setting)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val settingsBgDir = remember { File(context.filesDir, "settings_backgrounds").apply { mkdirs() } }
    val bgDir = remember { File(context.filesDir, "input_backgrounds").apply { mkdirs() } }
    val drawerBgDir = remember { File(context.filesDir, "drawer_backgrounds").apply { mkdirs() } }

    val settingsBgPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val destFile = File(settingsBgDir, "settings_bg_${System.currentTimeMillis()}.png")
            context.contentResolver.openInputStream(it)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            val oldFile = File(displaySetting.settingsBackgroundPath)
            if (oldFile.isFile && oldFile.parentFile?.canonicalFile == settingsBgDir.canonicalFile) {
                oldFile.delete()
            }
            updateDisplaySetting(displaySetting.copy(settingsBackgroundPath = destFile.absolutePath))
        }
    }

    val bgPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val destFile = File(bgDir, "input_bg_${System.currentTimeMillis()}.png")
            context.contentResolver.openInputStream(it)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            updateDisplaySetting(displaySetting.copy(inputBackgroundPath = destFile.absolutePath))
        }
    }

    val drawerBgPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val destFile = File(drawerBgDir, "drawer_bg_${System.currentTimeMillis()}.png")
            context.contentResolver.openInputStream(it)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            updateDisplaySetting(displaySetting.copy(drawerBackgroundPath = destFile.absolutePath))
        }
    }

    activeColorSlot?.let { slot ->
        val (initial, defaultColor, applyColor) = when (slot) {
            ChatColorSlot.CHAT_TEXT -> Triple(
                displaySetting.chatTextColor,
                MaterialTheme.colorScheme.onSurface,
                { color: Long? -> updateDisplaySetting(displaySetting.copy(chatTextColor = color)) },
            )
            ChatColorSlot.USER_BUBBLE -> Triple(
                displaySetting.userBubbleColor,
                MaterialTheme.colorScheme.secondaryContainer,
                { color: Long? -> updateDisplaySetting(displaySetting.copy(userBubbleColor = color)) },
            )
            ChatColorSlot.AI_BUBBLE -> Triple(
                displaySetting.assistantBubbleColor,
                MaterialTheme.colorScheme.surfaceContainerHigh,
                { color: Long? -> updateDisplaySetting(displaySetting.copy(assistantBubbleColor = color)) },
            )
            ChatColorSlot.THINKING_BUBBLE -> Triple(
                displaySetting.thinkingBubbleColor,
                MaterialTheme.colorScheme.surfaceContainerHigh,
                { color: Long? -> updateDisplaySetting(displaySetting.copy(thinkingBubbleColor = color)) },
            )
            ChatColorSlot.CHAT_BACKGROUND -> Triple(
                displaySetting.chatBackgroundColor,
                MaterialTheme.colorScheme.background,
                { color: Long? -> updateDisplaySetting(displaySetting.copy(chatBackgroundColor = color)) },
            )
            ChatColorSlot.INPUT_FIELD -> Triple(
                displaySetting.inputFieldColor,
                MaterialTheme.colorScheme.surfaceContainerLowest,
                { color: Long? -> updateDisplaySetting(displaySetting.copy(inputFieldColor = color)) },
            )
        }
        ColorPickerDialog(
            initialColor = initial,
            defaultColor = defaultColor,
            onConfirm = applyColor,
            onDismiss = { activeColorSlot = null },
        )
    }

    if (showBubbleDecorationSheet) {
        val decoration = if (editingBubbleIsUser) {
            displaySetting.userBubbleDecoration
        } else {
            displaySetting.assistantBubbleDecoration
        }
        val fallbackColor = if (editingBubbleIsUser) {
            displaySetting.userBubbleColor?.toComposeColor() ?: MaterialTheme.colorScheme.secondaryContainer
        } else {
            displaySetting.assistantBubbleColor?.toComposeColor() ?: MaterialTheme.colorScheme.surfaceContainerHigh
        }
        BubbleDecorationEditorSheet(
            isUser = editingBubbleIsUser,
            decoration = decoration,
            fallbackColor = fallbackColor,
            fallbackCornerRadius = displaySetting.bubbleCornerRadius.dp,
            fallbackAlpha = (1f - displaySetting.chatBubbleTransparency / 100f).coerceIn(0f, 1f),
            displaySetting = displaySetting,
            onChange = { next ->
                updateDisplaySetting(
                    if (editingBubbleIsUser) displaySetting.copy(userBubbleDecoration = next)
                    else displaySetting.copy(assistantBubbleDecoration = next)
                )
            },
            onDismiss = { showBubbleDecorationSheet = false },
        )
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("气泡与装饰") },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = settingsScaffoldContainerColor(CustomColors.topBarColors.containerColor),
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("chatColors") {
                val colorScheme = MaterialTheme.colorScheme
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("聊天配色") },
                ) {
                    val colorRows = listOf(
                        Triple("聊天正文颜色", displaySetting.chatTextColor, ChatColorSlot.CHAT_TEXT to colorScheme.onSurface),
                        Triple("用户气泡颜色", displaySetting.userBubbleColor, ChatColorSlot.USER_BUBBLE to colorScheme.secondaryContainer),
                        Triple("AI 气泡颜色", displaySetting.assistantBubbleColor, ChatColorSlot.AI_BUBBLE to colorScheme.surfaceContainerHigh),
                        Triple("思维链气泡颜色", displaySetting.thinkingBubbleColor, ChatColorSlot.THINKING_BUBBLE to colorScheme.surfaceContainerHigh),
                        Triple("聊天背景色", displaySetting.chatBackgroundColor, ChatColorSlot.CHAT_BACKGROUND to colorScheme.background),
                        Triple("输入框背景色", displaySetting.inputFieldColor, ChatColorSlot.INPUT_FIELD to colorScheme.surfaceContainerLowest),
                    )
                    colorRows.forEach { (title, value, meta) ->
                        val (slot, fallback) = meta
                        item(
                            headlineContent = { Text(title) },
                            trailingContent = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .background(value?.toComposeColor() ?: fallback, CircleShape)
                                    )
                                    TextButton(onClick = { activeColorSlot = slot }) { Text("选择") }
                                    if (value != null) {
                                        TextButton(
                                            onClick = {
                                                updateDisplaySetting(
                                                    when (slot) {
                                                        ChatColorSlot.CHAT_TEXT -> displaySetting.copy(chatTextColor = null)
                                                        ChatColorSlot.USER_BUBBLE -> displaySetting.copy(userBubbleColor = null)
                                                        ChatColorSlot.AI_BUBBLE -> displaySetting.copy(assistantBubbleColor = null)
                                                        ChatColorSlot.THINKING_BUBBLE -> displaySetting.copy(thinkingBubbleColor = null)
                                                        ChatColorSlot.CHAT_BACKGROUND -> displaySetting.copy(chatBackgroundColor = null)
                                                        ChatColorSlot.INPUT_FIELD -> displaySetting.copy(inputFieldColor = null)
                                                    }
                                                )
                                            }
                                        ) { Text("重置") }
                                    }
                                }
                            },
                        )
                    }
                }
            }

            item("bubbleStyle") {
                val activeDecoration = if (editingBubbleIsUser) {
                    displaySetting.userBubbleDecoration
                } else {
                    displaySetting.assistantBubbleDecoration
                }
                val decorationSummary = when {
                    !activeDecoration.enabled -> "未启用"
                    activeDecoration.imagePath.isNotBlank() && activeDecoration.customCode.isNotBlank() -> "已启用 · 图片 + 代码"
                    activeDecoration.imagePath.isNotBlank() -> "已启用 · 自定义图片"
                    activeDecoration.customCode.isNotBlank() -> "已启用 · 自定义样式"
                    else -> "已启用"
                }
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("气泡装扮") },
                ) {
                    item(
                        headlineContent = { Text("气泡圆角") },
                        supportingContent = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CommitSlider(
                                    value = displaySetting.bubbleCornerRadius,
                                    onValuePreview = { displaySetting = displaySetting.copy(bubbleCornerRadius = it) },
                                    onValueChange = { updateDisplaySetting(displaySetting.copy(bubbleCornerRadius = it)) },
                                    valueRange = 0f..32f,
                                    modifier = Modifier.weight(1f),
                                ) { draft, slider ->
                                    slider()
                                    Text("${draft.toInt()} dp")
                                }
                            }
                        },
                    )
                    item(
                        headlineContent = {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = editingBubbleIsUser,
                                    onClick = { editingBubbleIsUser = true },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                                ) { Text("用户气泡") }
                                SegmentedButton(
                                    selected = !editingBubbleIsUser,
                                    onClick = { editingBubbleIsUser = false },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                                ) { Text("AI 气泡") }
                            }
                        },
                    )
                    item(
                        onClick = { showBubbleDecorationSheet = true },
                        headlineContent = { Text(if (editingBubbleIsUser) "用户气泡装扮" else "AI 气泡装扮") },
                        supportingContent = { Text(decorationSummary) },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(onClick = { showBubbleDecorationSheet = true }) { Text("编辑") }
                                Switch(
                                    checked = activeDecoration.enabled,
                                    onCheckedChange = { enabled ->
                                        val updated = activeDecoration.copy(enabled = enabled)
                                        updateDisplaySetting(
                                            if (editingBubbleIsUser) displaySetting.copy(userBubbleDecoration = updated)
                                            else displaySetting.copy(assistantBubbleDecoration = updated)
                                        )
                                    },
                                )
                            }
                        },
                    )
                }
            }

            item("bubbleSticker") {
                val frameSetting = if (editingBubbleIsUser) {
                    displaySetting.userBubbleFrame
                } else {
                    displaySetting.assistantBubbleFrame
                }
                BubbleFrameSettingsCard(editingBubbleIsUser, frameSetting) { updated ->
                    updateDisplaySetting(
                        if (editingBubbleIsUser) displaySetting.copy(userBubbleFrame = updated)
                        else displaySetting.copy(assistantBubbleFrame = updated)
                    )
                }
            }

            item("avatarFrames") {
                AvatarFrameEditorSection(
                    settings = settings,
                    displaySetting = displaySetting,
                    onPreview = { displaySetting = it },
                    onCommit = ::updateDisplaySetting,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            item("interfaceBackgrounds") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("界面背景图") },
                ) {
                    item(
                        headlineContent = { Text("设置页背景图") },
                        supportingContent = {
                            Text(
                                if (displaySetting.settingsBackgroundPath.isNotBlank() && File(displaySetting.settingsBackgroundPath).exists()) "已设置"
                                else "未设置"
                            )
                        },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (displaySetting.settingsBackgroundPath.isNotBlank()) {
                                    TextButton(onClick = {
                                        val oldFile = File(displaySetting.settingsBackgroundPath)
                                        if (oldFile.isFile && oldFile.parentFile?.canonicalFile == settingsBgDir.canonicalFile) {
                                            oldFile.delete()
                                        }
                                        updateDisplaySetting(displaySetting.copy(settingsBackgroundPath = ""))
                                    }) { Text("清除") }
                                }
                                TextButton(onClick = { settingsBgPickerLauncher.launch(arrayOf("image/*")) }) { Text("选择") }
                            }
                        },
                    )
                    item(
                        headlineContent = { Text("输入框背景图") },
                        supportingContent = {
                            Text(
                                if (displaySetting.inputBackgroundPath.isNotBlank() && File(displaySetting.inputBackgroundPath).exists()) "已设置"
                                else "未设置"
                            )
                        },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (displaySetting.inputBackgroundPath.isNotBlank()) {
                                    TextButton(onClick = {
                                        File(displaySetting.inputBackgroundPath).delete()
                                        updateDisplaySetting(displaySetting.copy(inputBackgroundPath = ""))
                                    }) { Text("清除") }
                                }
                                TextButton(onClick = { bgPickerLauncher.launch(arrayOf("image/*")) }) { Text("选择") }
                            }
                        },
                    )
                    item(
                        headlineContent = { Text("侧边栏背景图") },
                        supportingContent = {
                            Text(
                                if (displaySetting.drawerBackgroundPath.isNotBlank() && File(displaySetting.drawerBackgroundPath).exists()) "已设置"
                                else "未设置"
                            )
                        },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (displaySetting.drawerBackgroundPath.isNotBlank()) {
                                    TextButton(onClick = {
                                        File(displaySetting.drawerBackgroundPath).delete()
                                        updateDisplaySetting(displaySetting.copy(drawerBackgroundPath = ""))
                                    }) { Text("清除") }
                                }
                                TextButton(onClick = { drawerBgPickerLauncher.launch(arrayOf("image/*")) }) { Text("选择") }
                            }
                        },
                    )
                }
            }
        }
    }
}
