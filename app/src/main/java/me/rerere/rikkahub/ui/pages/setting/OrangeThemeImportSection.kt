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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.plugin.manager.PluginManager
import me.rerere.rikkahub.theme.orange.OrangeThemeManager
import me.rerere.rikkahub.theme.orange.OrangeThemeOpResult
import me.rerere.rikkahub.ui.context.LocalNavController
import org.koin.compose.koinInject

private const val THEME_MANAGER_PLUGIN_ID = "com.watermelonchat.theme.manager"
private const val THEME_MANAGER_ENTRY = "ui/index.html"

private const val LEGACY_THEME_MANAGER_ID = "com.orangechat.theme.manager"

internal enum class ThemeManagerAction(val hint: String?) {
    OPEN(null),
    ENABLE("请在插件管理中启用新版主题管理插件。"),
    MIGRATE("已安装旧版主题管理。请在插件管理中导入并启用 theme-manager-1.1.0.zip，确认可用后再移除旧版。"),
    INSTALL("请在插件管理中导入并启用 theme-manager-1.1.0.zip。"),
    REINSTALL("新版主题管理插件加载失败，请在插件管理中重新导入 theme-manager-1.1.0.zip。"),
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
 * 原生「主题设置」页的 OrangeChatTheme v2 入口：
 *  - 导入 `WatermelonChatTheme.zip`（安全校验、隔离存储；旧版 JSON 主题包入口保持不变）；
 *  - 导入后可直接应用或先取消；
 *  - 一键打开配套「主题管理」插件做完整预览/切换/删除；
 *  - 恢复原生默认主题。
 */
@Composable
internal fun OrangeThemeImportSection() {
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
        if (uri == null) return@rememberLauncherForActivityResult
        if (busy) return@rememberLauncherForActivityResult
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

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "WatermelonChat 主题包（新版 ZIP）",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "导入 WatermelonChatTheme.zip：整套配色、聊天气泡、思考链、代码块、聊天背景、字体与插图。旧版 JSON 主题包入口仍可继续使用；选择旧预设/旧主题包会自动退出当前 v2 主题包。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.activeSpec != null) {
                Text(
                    "当前生效：${state.activeSpec!!.name}（v${state.activeSpec!!.version}）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else if (!state.activeWarning.isNullOrBlank()) {
                Text(
                    state.activeWarning!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        runCatching { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
                            .onFailure { errorMessage = "无法打开文件选择器：${it.message ?: ""}" }
                    },
                    enabled = !busy,
                ) { Text(if (busy) "正在校验并安装…" else "导入 ZIP 主题包") }
                OutlinedButton(
                    onClick = {
                        if (action == ThemeManagerAction.OPEN) {
                            navController.navigate(Screen.PluginWebView(THEME_MANAGER_PLUGIN_ID, THEME_MANAGER_ENTRY))
                        } else {
                            navController.navigate(Screen.SettingPlugins)
                        }
                    },
                ) { Text(if (action == ThemeManagerAction.OPEN) "打开主题管理" else "前往插件管理") }
            }
            action.hint?.let { hint ->
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.activeSpec != null || !state.activeWarning.isNullOrBlank()) {
                TextButton(
                    onClick = {
                        scope.launch {
                            val result = runCatching { manager.restoreDefault() }
                                .getOrElse { error ->
                                    OrangeThemeOpResult(ok = false, code = "unexpected", message = error.message ?: "恢复默认失败")
                                }
                            Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text("恢复原生默认主题") }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                "安装位置：应用私有目录 themes/<主题id>/；删除/更新只影响该主题，不动聊天记录、模型配置和其他插件。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        "应用时会同时采用主题的整套聊天外观：清理旧的主题级单点覆盖（气泡色/背景色/文字色/输入框色/圆角/透明度/字体选择等）；助手自定义背景图、头像框等个性化设置不受影响。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (result.warnings.isNotEmpty()) {
                        Text("提示（${result.warnings.size} 条）：", style = MaterialTheme.typography.labelMedium)
                        result.warnings.take(6).forEach { warning ->
                            Text("· $warning", style = MaterialTheme.typography.bodySmall)
                        }
                        if (result.warnings.size > 6) {
                            Text("… 其余 ${result.warnings.size - 6} 条见主题管理插件", style = MaterialTheme.typography.bodySmall)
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
                                    OrangeThemeOpResult(ok = false, code = "unexpected", message = error.message ?: "应用主题失败")
                                }
                            Toast.makeText(context, applied.message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("立即应用") }
            },
            dismissButton = {
                TextButton(onClick = { pendingResult = null }) { Text("稍后在主题管理中应用") }
            },
        )
    }
}
