/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.content.ClipData
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.serialization.json.Json
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.ColorPickerDialog
import me.rerere.rikkahub.ui.components.ui.CommitSlider
import me.rerere.rikkahub.ui.components.ui.Select
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.hooks.rememberColorMode
import me.rerere.rikkahub.ui.pages.setting.components.PresetThemeButtonGroup
import me.rerere.rikkahub.ui.theme.ColorMode
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.CustomTheme
import me.rerere.rikkahub.ui.theme.LargeFlexibleTopAppBar
import me.rerere.rikkahub.ui.theme.LocalOrangeThemeSpec
import me.rerere.rikkahub.ui.theme.PresetThemes
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

private val customThemeJson = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
}

@Composable
fun SettingDisplayThemePage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var displaySetting by remember(settings.displaySetting) { mutableStateOf(settings.displaySetting) }
    var colorMode by rememberColorMode()
    var amoledDarkMode by rememberAmoledDarkMode()
    val context = LocalContext.current
    val activeOrangeSpec = LocalOrangeThemeSpec.current
    val activeImportedThemeName = activeOrangeSpec?.name
        ?: settings.customThemes.firstOrNull { it.id == settings.themeId && it.packageTokens != null }?.name
        ?: settings.orangeThemeId?.takeIf { it.isNotBlank() }
    val hasImportedTheme = !settings.orangeThemeId.isNullOrBlank() || settings.themeId.startsWith("package:")

    val packageThemes = settings.customThemes.filter { it.packageTokens != null }
    val editableCustomThemes = settings.customThemes.filter { it.packageTokens == null }
    var editingTheme by remember { mutableStateOf<CustomTheme?>(null) }
    var showPrimaryPicker by remember { mutableStateOf(false) }
    var showSecondaryPicker by remember { mutableStateOf(false) }
    var showTertiaryPicker by remember { mutableStateOf(false) }

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateDisplaySetting(setting)
    }

    val unifiedLiveGlassEnabled =
        displaySetting.interfaceRealtimeRendering || displaySetting.enableBlurEffect
    val bubbleOpacityPercent = (100f - displaySetting.chatBubbleTransparency).coerceIn(0f, 100f)

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("主题与材质") },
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
            item("darkMode") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("浅色与深色") },
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_page_color_mode)) },
                        trailingContent = {
                            Select(
                                options = ColorMode.entries,
                                selectedOption = colorMode,
                                onOptionSelected = { colorMode = it },
                                optionToString = {
                                    when (it) {
                                        ColorMode.SYSTEM -> stringResource(R.string.setting_page_color_mode_system)
                                        ColorMode.LIGHT -> stringResource(R.string.setting_page_color_mode_light)
                                        ColorMode.DARK -> stringResource(R.string.setting_page_color_mode_dark)
                                    }
                                },
                                modifier = Modifier.width(140.dp),
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_amoled_dark_mode_title)) },
                        trailingContent = {
                            Switch(
                                checked = amoledDarkMode,
                                onCheckedChange = { amoledDarkMode = it },
                            )
                        },
                    )
                }
            }

            item("palette") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("配色方案") },
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_page_dynamic_color)) },
                        supportingContent = when {
                            hasImportedTheme -> {
                                {
                                    Text(
                                        if (settings.dynamicColor) {
                                            "已临时覆盖为系统动态色，关闭后恢复${activeImportedThemeName?.let { "「$it」" } ?: "主题包"}"
                                        } else {
                                            "开启后临时叠加系统动态色，不删除当前主题包"
                                        }
                                    )
                                }
                            }
                            settings.dynamicColor -> {
                                {
                                    Text("优先从聊天/侧边栏壁纸取色，未设置时跟随系统壁纸；点选下方预设配色会自动关闭动态色")
                                }
                            }
                            else -> null
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.dynamicColor,
                                onCheckedChange = { vm.updateDynamicColor(it) },
                            )
                        },
                    )
                    item(
                        headlineContent = {
                            PresetThemeButtonGroup(
                                themeId = if (hasImportedTheme || settings.dynamicColor) "" else settings.themeId,
                                modifier = Modifier.fillMaxWidth(),
                                onChangeTheme = {
                                    vm.updateSettings(
                                        settings.copy(
                                            themeId = it,
                                            orangeThemeId = null,
                                            dynamicColor = false,
                                        )
                                    )
                                },
                            )
                        },
                    )
                    item(
                        headlineContent = { Text("我的自定义配色") },
                        trailingContent = {
                            TextButton(onClick = { editingTheme = CustomTheme(name = "新配色") }) {
                                Text("新建")
                            }
                        },
                    )
                    editableCustomThemes.forEach { custom ->
                        val isSelected = !settings.dynamicColor &&
                            settings.orangeThemeId == null &&
                            settings.themeId == custom.id
                        item(
                            onClick = {
                                vm.updateSettings(
                                    settings.copy(
                                        themeId = custom.id,
                                        orangeThemeId = null,
                                        dynamicColor = false,
                                    )
                                )
                            },
                            leadingContent = {
                                val lightScheme = remember(custom) { custom.generateColorScheme(dark = false) }
                                Box(Modifier.width(46.dp)) {
                                    Box(Modifier.offset(x = 0.dp).size(18.dp).clip(CircleShape).background(lightScheme.primary).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape))
                                    Box(Modifier.offset(x = 12.dp).size(18.dp).clip(CircleShape).background(lightScheme.secondary).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape))
                                    Box(Modifier.offset(x = 24.dp).size(18.dp).clip(CircleShape).background(lightScheme.tertiary).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape))
                                }
                            },
                            headlineContent = {
                                Text(if (isSelected) "${custom.name} · 当前" else custom.name)
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = { editingTheme = custom },
                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                    ) { Text("编辑") }
                                    TextButton(
                                        onClick = {
                                            val json = customThemeJson.encodeToString(custom)
                                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("theme", json))
                                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                    ) { Text("导出") }
                                    TextButton(
                                        onClick = { vm.deleteCustomTheme(custom.id) },
                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                    ) { Text("删除", color = MaterialTheme.colorScheme.error) }
                                }
                            },
                        )
                    }
                }
            }

            item("themePackage") {
                OrangeThemeImportSection(modifier = Modifier.padding(horizontal = 8.dp))
            }

            if (packageThemes.isNotEmpty()) {
                item("legacyPackageThemes") {
                    CardGroup(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        title = { Text("已导入旧版主题包") },
                    ) {
                        packageThemes.forEach { theme ->
                            val selected = settings.orangeThemeId == null && settings.themeId == theme.id
                            item(
                                onClick = {
                                    vm.updateSettings(
                                        settings.copy(
                                            themeId = theme.id,
                                            orangeThemeId = null,
                                            dynamicColor = false,
                                        )
                                    )
                                },
                                leadingContent = {
                                    RadioButton(
                                        selected = selected,
                                        onClick = {
                                            vm.updateSettings(
                                                settings.copy(
                                                    themeId = theme.id,
                                                    orangeThemeId = null,
                                                    dynamicColor = false,
                                                )
                                            )
                                        },
                                    )
                                },
                                headlineContent = { Text(theme.name) },
                                trailingContent = {
                                    TextButton(
                                        onClick = {
                                            if (selected) {
                                                vm.updateSettings(
                                                    settings.copy(
                                                        themeId = PresetThemes.first().id,
                                                        orangeThemeId = null,
                                                    )
                                                )
                                            }
                                            vm.deleteCustomTheme(theme.id)
                                        },
                                    ) {
                                        Text("删除", color = MaterialTheme.colorScheme.error)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            item("materialAndOpacity") {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("材质与不透明度") },
                ) {
                    item(
                        headlineContent = { Text("材质模式") },
                        trailingContent = {
                            Select(
                                options = DisplayMaterialMode.entries,
                                selectedOption = displaySetting.materialMode,
                                onOptionSelected = {
                                    updateDisplaySetting(displaySetting.copy(materialMode = it))
                                },
                                optionToString = {
                                    when (it) {
                                        DisplayMaterialMode.FOLLOW_THEME -> "跟随主题"
                                        DisplayMaterialMode.FLAT -> "平面"
                                        DisplayMaterialMode.TRANSLUCENT -> "轻透"
                                        DisplayMaterialMode.GLASS -> "玻璃"
                                    }
                                },
                                modifier = Modifier.width(140.dp),
                            )
                        },
                    )
                    item(
                        headlineContent = { Text("实时毛玻璃") },
                        supportingContent = { Text("在玻璃模式下启用抽屉与输入框实时模糊") },
                        trailingContent = {
                            Switch(
                                checked = unifiedLiveGlassEnabled,
                                onCheckedChange = { enabled ->
                                    updateDisplaySetting(
                                        displaySetting.copy(
                                            interfaceRealtimeRendering = enabled,
                                            enableBlurEffect = enabled,
                                        )
                                    )
                                },
                            )
                        },
                    )
                    if (unifiedLiveGlassEnabled) {
                        item(
                            headlineContent = { Text("聊天气泡实时模糊") },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.chatBubbleRealtimeBlur,
                                    onCheckedChange = {
                                        updateDisplaySetting(displaySetting.copy(chatBubbleRealtimeBlur = it))
                                    },
                                )
                            },
                        )
                        item(
                            headlineContent = { Text("模糊强度") },
                            supportingContent = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CommitSlider(
                                        value = displaySetting.interfaceBlurRadius.coerceIn(3f, 20f),
                                        onValuePreview = { displaySetting = displaySetting.copy(interfaceBlurRadius = it) },
                                        onValueChange = {
                                            updateDisplaySetting(displaySetting.copy(interfaceBlurRadius = it))
                                        },
                                        valueRange = 3f..20f,
                                        modifier = Modifier.weight(1f),
                                    ) { draft, slider ->
                                        slider()
                                        Text("${draft.roundToInt()} dp")
                                    }
                                }
                            },
                        )
                    }
                    item(
                        headlineContent = { Text("界面材质不透明度") },
                        supportingContent = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CommitSlider(
                                    value = displaySetting.interfaceSurfaceOpacity.coerceIn(0f, 95f),
                                    onValuePreview = { displaySetting = displaySetting.copy(interfaceSurfaceOpacity = it) },
                                    onValueChange = {
                                        updateDisplaySetting(displaySetting.copy(interfaceSurfaceOpacity = it))
                                    },
                                    valueRange = 0f..95f,
                                    modifier = Modifier.weight(1f),
                                ) { draft, slider ->
                                    slider()
                                    Text("${draft.roundToInt()}%")
                                }
                            }
                        },
                    )
                    item(
                        headlineContent = { Text("聊天气泡不透明度") },
                        supportingContent = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CommitSlider(
                                    value = bubbleOpacityPercent,
                                    onValuePreview = { opacity ->
                                        val transparency = (100f - opacity).coerceIn(0f, 100f)
                                        displaySetting = displaySetting.copy(
                                            chatBubbleTransparency = transparency,
                                            thinkingChainTransparency = transparency,
                                        )
                                    },
                                    onValueChange = { opacity ->
                                        val transparency = (100f - opacity).coerceIn(0f, 100f)
                                        updateDisplaySetting(
                                            displaySetting.copy(
                                                chatBubbleTransparency = transparency,
                                                thinkingChainTransparency = transparency,
                                            )
                                        )
                                    },
                                    valueRange = 0f..100f,
                                    modifier = Modifier.weight(1f),
                                ) { draft, slider ->
                                    slider()
                                    Text("${draft.roundToInt()}%")
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    editingTheme?.let { theme ->
        AlertDialog(
            onDismissRequest = { editingTheme = null },
            title = { Text(if (settings.customThemes.any { it.id == theme.id }) "编辑配色" else "新建配色") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = theme.name,
                        onValueChange = { editingTheme = theme.copy(name = it) },
                        label = { Text("配色名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("主色", Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.primaryColorArgb.toComposeColor())
                                .clickable { showPrimaryPicker = true }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("次色", Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.secondaryColorArgb?.toComposeColor() ?: Color.Gray.copy(alpha = 0.3f))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                .clickable { showSecondaryPicker = true }
                        )
                        if (theme.secondaryColorArgb != null) {
                            TextButton(onClick = { editingTheme = theme.copy(secondaryColorArgb = null) }) { Text("重置") }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("点缀色", Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.tertiaryColorArgb?.toComposeColor() ?: Color.Gray.copy(alpha = 0.3f))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                .clickable { showTertiaryPicker = true }
                        )
                        if (theme.tertiaryColorArgb != null) {
                            TextButton(onClick = { editingTheme = theme.copy(tertiaryColorArgb = null) }) { Text("重置") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val t = editingTheme!!
                    if (settings.customThemes.any { it.id == t.id }) vm.updateCustomTheme(t) else vm.addCustomTheme(t)
                    editingTheme = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingTheme = null }) { Text("取消") }
            },
        )
    }

    if (showPrimaryPicker) {
        editingTheme?.let { theme ->
            ColorPickerDialog(
                initialColor = theme.primaryColorArgb,
                defaultColor = MaterialTheme.colorScheme.primary,
                onConfirm = { color -> editingTheme = theme.copy(primaryColorArgb = color ?: 0xFF6750A4L) },
                onDismiss = { showPrimaryPicker = false },
            )
        }
    }
    if (showSecondaryPicker) {
        editingTheme?.let { theme ->
            ColorPickerDialog(
                initialColor = theme.secondaryColorArgb,
                defaultColor = MaterialTheme.colorScheme.secondary,
                onConfirm = { color -> editingTheme = theme.copy(secondaryColorArgb = color) },
                onDismiss = { showSecondaryPicker = false },
            )
        }
    }
    if (showTertiaryPicker) {
        editingTheme?.let { theme ->
            ColorPickerDialog(
                initialColor = theme.tertiaryColorArgb,
                defaultColor = MaterialTheme.colorScheme.tertiary,
                onConfirm = { color -> editingTheme = theme.copy(tertiaryColorArgb = color) },
                onDismiss = { showTertiaryPicker = false },
            )
        }
    }
}
