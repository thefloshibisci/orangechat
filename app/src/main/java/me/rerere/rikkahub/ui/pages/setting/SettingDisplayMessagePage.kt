/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.ChatDisplayMode
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CommitSlider
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LargeFlexibleTopAppBar
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel
import java.io.File

@Composable
fun SettingDisplayMessagePage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var displaySetting by remember(settings.displaySetting) { mutableStateOf(settings.displaySetting) }
    val context = LocalContext.current

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateDisplaySetting(setting)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val fontDir = remember { File(context.filesDir, "custom_fonts").apply { mkdirs() } }
    val fontPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val destFile = File(fontDir, "custom_font_${System.currentTimeMillis()}.ttf")
            context.contentResolver.openInputStream(it)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            updateDisplaySetting(
                displaySetting.copy(
                    chatFontFamily = ChatFontFamily.CUSTOM,
                    customFontPath = destFile.absolutePath,
                )
            )
        }
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("消息与排版") },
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
            item("chatMode") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("聊天样式") },
                ) {
                    item(
                        headlineContent = { Text("日常聊天模式") },
                        supportingContent = { Text("气泡旁显示头像，长按引用，双击打开菜单") },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.chatDisplayMode == ChatDisplayMode.EVERYDAY,
                                onCheckedChange = {
                                    updateDisplaySetting(
                                        displaySetting.copy(
                                            chatDisplayMode = if (it) ChatDisplayMode.EVERYDAY else ChatDisplayMode.STANDARD,
                                        )
                                    )
                                },
                            )
                        },
                    )
                }
            }

            item("standardMessageMeta") {
                AnimatedVisibility(visible = displaySetting.chatDisplayMode == ChatDisplayMode.STANDARD) {
                    CardGroup(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        title = { Text("消息元素") },
                    ) {
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_show_user_avatar_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.showUserAvatar,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(showUserAvatar = it)) },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_show_assistant_bubble_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.showAssistantBubble,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(showAssistantBubble = it)) },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_chat_list_model_icon_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.showModelIcon,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(showModelIcon = it)) },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_show_model_name_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.showModelName,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(showModelName = it)) },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_show_date_below_name_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.showDateBelowName,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(showDateBelowName = it)) },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_show_token_usage_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.showTokenUsage,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(showTokenUsage = it)) },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_show_thinking_content_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.showThinkingContent,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(showThinkingContent = it)) },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_auto_collapse_thinking_title)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.autoCloseThinking,
                                    onCheckedChange = { updateDisplaySetting(displaySetting.copy(autoCloseThinking = it)) },
                                )
                            },
                        )
                    }
                }
            }

            item("typography") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("字体与排版") },
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_enable_latex_rendering_title)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.enableLatexRendering,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(enableLatexRendering = it)) },
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_chat_font_family_title)) },
                        supportingContent = {
                            val chatFontFamilyOptions = listOf(
                                ChatFontFamily.DEFAULT to stringResource(R.string.setting_display_page_chat_font_family_default),
                                ChatFontFamily.SERIF to stringResource(R.string.setting_display_page_chat_font_family_serif),
                                ChatFontFamily.MONOSPACE to stringResource(R.string.setting_display_page_chat_font_family_monospace),
                            )
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .fillMaxWidth()
                            ) {
                                chatFontFamilyOptions.forEachIndexed { index, (family, label) ->
                                    SegmentedButton(
                                        selected = displaySetting.chatFontFamily == family,
                                        onClick = { updateDisplaySetting(displaySetting.copy(chatFontFamily = family)) },
                                        shape = SegmentedButtonDefaults.itemShape(index, chatFontFamilyOptions.size),
                                    ) {
                                        Text(
                                            text = label,
                                            fontFamily = when (family) {
                                                ChatFontFamily.DEFAULT -> FontFamily.Default
                                                ChatFontFamily.SERIF -> FontFamily.Serif
                                                ChatFontFamily.MONOSPACE -> FontFamily.Monospace
                                                ChatFontFamily.CUSTOM -> FontFamily.Default
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                    item(
                        headlineContent = { Text("自定义字体") },
                        supportingContent = {
                            if (displaySetting.customFontPath.isNotBlank() && File(displaySetting.customFontPath).exists()) {
                                val customFont = remember(displaySetting.customFontPath) {
                                    runCatching { FontFamily(Font(File(displaySetting.customFontPath))) }
                                        .getOrDefault(FontFamily.Default)
                                }
                                Text(
                                    text = "你好世界 123456 · ${File(displaySetting.customFontPath).name}",
                                    fontFamily = customFont,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            } else {
                                Text("支持 .ttf / .otf")
                            }
                        },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (displaySetting.customFontPath.isNotBlank()) {
                                    TextButton(onClick = {
                                        File(displaySetting.customFontPath).delete()
                                        updateDisplaySetting(
                                            displaySetting.copy(
                                                customFontPath = "",
                                                chatFontFamily = ChatFontFamily.DEFAULT,
                                            )
                                        )
                                    }) { Text("清除") }
                                }
                                TextButton(onClick = { fontPickerLauncher.launch(arrayOf("*/*")) }) {
                                    Text("选择")
                                }
                            }
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_font_size_title)) },
                        supportingContent = {
                            Column {
                                CommitSlider(
                                    value = displaySetting.fontSizeRatio,
                                    onValuePreview = { displaySetting = displaySetting.copy(fontSizeRatio = it) },
                                    onValueChange = { updateDisplaySetting(displaySetting.copy(fontSizeRatio = it)) },
                                    valueRange = 0.5f..2f,
                                    steps = 11,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { draft, slider ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) { slider() }
                                        Text(text = "${(draft * 100).toInt()}%")
                                    }
                                    MarkdownBlock(
                                        content = stringResource(R.string.setting_display_page_font_size_preview),
                                        style = LocalTextStyle.current.copy(
                                            fontSize = LocalTextStyle.current.fontSize * draft,
                                            lineHeight = LocalTextStyle.current.lineHeight * draft,
                                            fontFamily = when (displaySetting.chatFontFamily) {
                                                ChatFontFamily.DEFAULT -> FontFamily.Default
                                                ChatFontFamily.SERIF -> FontFamily.Serif
                                                ChatFontFamily.MONOSPACE -> FontFamily.Monospace
                                                ChatFontFamily.CUSTOM -> FontFamily.Default
                                            },
                                        ),
                                    )
                                }
                            }
                        },
                    )
                    item(
                        headlineContent = { Text("思维链字体大小") },
                        supportingContent = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CommitSlider(
                                    value = displaySetting.thinkingFontSizeRatio,
                                    onValuePreview = { displaySetting = displaySetting.copy(thinkingFontSizeRatio = it) },
                                    onValueChange = { updateDisplaySetting(displaySetting.copy(thinkingFontSizeRatio = it)) },
                                    valueRange = 0.5f..2.0f,
                                    steps = 5,
                                    modifier = Modifier.weight(1f),
                                ) { draft, slider ->
                                    slider()
                                    Text(text = "${(draft * 100).toInt()}%")
                                }
                            }
                        },
                    )
                }
            }

            item("codeDisplay") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text(stringResource(R.string.setting_page_code_display_settings)) },
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_code_block_auto_wrap_title)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.codeBlockAutoWrap,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(codeBlockAutoWrap = it)) },
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_code_block_auto_collapse_title)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.codeBlockAutoCollapse,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(codeBlockAutoCollapse = it)) },
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_line_numbers_title)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.showLineNumbers,
                                onCheckedChange = { updateDisplaySetting(displaySetting.copy(showLineNumbers = it)) },
                            )
                        },
                    )
                }
            }
        }
    }
}
