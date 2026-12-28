/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.plugin.manager.PluginManager
import me.rerere.rikkahub.theme.orange.OrangeThemeManager
import me.rerere.rikkahub.theme.orange.OrangeThemeOpResult
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.context.LocalNavController
import org.koin.compose.koinInject

private const val THEME_MANAGER_PLUGIN_ID = "com.watermelonchat.theme.manager"
private const val THEME_MANAGER_ENTRY = "ui/index.html"
private const val LEGACY_THEME_MANAGER_ID = "com.orangechat.theme.manager"

internal enum class ThemeManagerAction(val hint: String?) {
    OPEN(null),
    ENABLE("请在插件管理中启用主题管理插件。"),
    MIGRATE("检测到旧版主题管理，请升级为新版主题管理插件。"),
    INSTALL("如需完整预览与切换，可在插件管理中导入主题管理插件。"),
    REINSTALL("主题管理插件加载失败，请在插件管理中重新导入。"),
}

internal fun themeManagerAction(
    installed: Map<String, Boolean>,
    loadFailed: Boolean = false,
): ThemeManagerAction = when {
    THEME_MANAGER_PLUGIN_ID in installed && loadFailed -> ThemeManagerAction.REINSTALL
    installed[THEME_MANAGER_PLUGIN_ID] == true -> ThemeManagerAction.OPEN
    THEME_MANAGER_PLUGIN_ID in installed -> ThemeManagerAction.ENABLE
    LEGACY_THEME_MANAGER_ID in installed -> ThemeManagerAction.MIGRATE
    else -> ThemeManagerAction.INSTALL
}

/**
 * Compact ZIP theme package section integrated seamlessly into [SettingDisplayThemePage].
 */
@Composable
internal fun OrangeThemeImportSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val manager: OrangeThemeManager = koinInject()
    val navController = LocalNavController.current
    val state by manager.state.collectAsStateWithLifecycle()
    val pluginManager: PluginManager = koinInject()
    val plugins by pluginManager.plugins.collectAsStateWithLifecycle()
    val action = remember(plugins) {
        themeManagerAction(
            installed = plugins.associate { it.manifest.id to it.isEnabled },
            loadFailed = plugins.any { it.manifest.id == THEME_MANAGER_PLUGIN_ID && it.loadError != null },
        )
    }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pendingResult by remember { mutableStateOf<OrangeThemeOpResult?>(null) }
    var pendingThemeId by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = runCatching { manager.importZip(uri) }
                .getOrElse { error ->
                    OrangeThemeOpResult(ok = false, code = "unexpected", message = error.message ?: "导入失败")
                }
            busy = false
            if (result.ok) {
                pendingResult = result
                pendingThemeId = result.themeId
            } else {
                errorMessage = result.message.ifBlank { "主题包校验失败" }
            }
        }
    }

    CardGroup(
        modifier = modifier,
        title = { Text("主题包") },
    ) {
        item(
            headlineContent = {
                Text(
                    state.activeSpec?.let { "当前主题包：${it.name}" } ?: "导入 ZIP 主题包"
                )
            },
            supportingContent = {
                when {
                    !state.activeWarning.isNullOrBlank() -> Text(
                        state.activeWarning!!,
                        color = MaterialTheme.colorScheme.error,
                    )
                    state.activeSpec != null -> Text("切换预设或自定义配色时会自动退出主题包")
                    action.hint != null -> Text(action.hint)
                }
            },
            trailingContent = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            runCatching {
                                zipPicker.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "application/octet-stream",
                                    )
                                )
                            }.onFailure { errorMessage = "无法打开文件选择器：${it.message ?: ""}" }
                        },
                    ) {
                        Text(if (busy) "校验中…" else "导入")
                    }
                    TextButton(
                        onClick = {
                            if (action == ThemeManagerAction.OPEN) {
                                navController.navigate(Screen.PluginWebView(THEME_MANAGER_PLUGIN_ID, THEME_MANAGER_ENTRY))
                            } else {
                                navController.navigate(Screen.SettingPlugins)
                            }
                        },
                    ) {
                        Text(if (action == ThemeManagerAction.OPEN) "管理" else "插件")
                    }
                }
            },
        )
        if (state.activeSpec != null || !state.activeWarning.isNullOrBlank()) {
            item(
                headlineContent = { Text("恢复默认主题") },
                onClick = {
                    scope.launch {
                        val result = runCatching { manager.restoreDefault() }
                            .getOrElse { error ->
                                OrangeThemeOpResult(ok = false, code = "unexpected", message = error.message ?: "恢复失败")
                            }
                        Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }

    errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            title = { Text("主题包未导入") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { errorMessage = null }) { Text("知道了") } },
        )
    }

    pendingResult?.let { result ->
        val id = pendingThemeId
        AlertDialog(
            onDismissRequest = { pendingResult = null },
            title = { Text("主题包已安装") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(result.message.ifBlank { "已安装" })
                    Text(
                        "应用后会启用主题包整套聊天视觉，助手背景与头像挂件不受影响。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (result.warnings.isNotEmpty()) {
                        result.warnings.take(4).forEach { warning ->
                            Text("· $warning", style = MaterialTheme.typography.bodySmall)
                        }
                        if (result.warnings.size > 4) {
                            Text("… 其余 ${result.warnings.size - 4} 条见主题管理", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingResult = null
                    if (id != null) {
                        scope.launch {
                            val applied = runCatching { manager.apply(id) }
                                .getOrElse { error ->
                                    OrangeThemeOpResult(ok = false, code = "unexpected", message = error.message ?: "应用失败")
                                }
                            Toast.makeText(context, applied.message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("立即应用") }
            },
            dismissButton = {
                TextButton(onClick = { pendingResult = null }) { Text("稍后") }
            },
        )
    }
}
