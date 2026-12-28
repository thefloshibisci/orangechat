/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.ui.components.ui.AppModalSheet
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.theme.packageCardBackground

@Composable
internal fun DrawerPluginShortcuts(
    plugins: List<PluginInfo>,
    drawerItemAlpha: Float,
    modifier: Modifier = Modifier,
    onManage: () -> Unit,
    onOpen: (PluginInfo) -> Unit,
) {
    if (plugins.isEmpty()) {
        Column(
            modifier = modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("还没有快捷插件", style = MaterialTheme.typography.titleMedium)
            Text(
                "选择带管理页面的插件，它们就会出现在这里。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )
            TextButton(onClick = onManage) { Text("选择插件") }
        }
        return
    }

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(plugins, key = { it.manifest.id }) { plugin ->
            Surface(
                onClick = { onOpen(plugin) },
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(drawerItemAlpha),
                shape = RoundedCornerShape(18.dp),
                color = packageCardBackground(MaterialTheme.colorScheme.surfaceContainerLow)
                    .copy(alpha = 0.78f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = plugin.manifest.icon.ifBlank { "🧩" },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            plugin.manifest.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            plugin.manifest.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(HugeIcons.Sparkles, contentDescription = "打开")
                }
            }
        }
    }
}

@Composable
internal fun PluginShortcutPickerSheet(
    plugins: List<PluginInfo>,
    selectedIds: Set<String>,
    onDismiss: () -> Unit,
    onSelectionChange: (Set<String>) -> Unit,
) {
    AppModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text("侧边栏快捷插件", style = MaterialTheme.typography.titleLarge)
            Text(
                "这里只显示已启用并且带管理页面的插件。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            if (plugins.isEmpty()) {
                Text(
                    "当前没有符合条件的插件",
                    modifier = Modifier.padding(vertical = 28.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 430.dp)) {
                    items(plugins, key = { it.manifest.id }) { plugin ->
                        val checked = plugin.manifest.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectionChange(
                                        if (checked) selectedIds - plugin.manifest.id
                                        else selectedIds + plugin.manifest.id
                                    )
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                plugin.manifest.icon.ifBlank { "🧩" },
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(plugin.manifest.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    plugin.manifest.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    onSelectionChange(
                                        if (checked) selectedIds - plugin.manifest.id
                                        else selectedIds + plugin.manifest.id
                                    )
                                },
                            )
                        }
                    }
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End).padding(vertical = 8.dp),
            ) { Text("完成") }
        }
    }
}

internal fun openPluginPage(navigator: Navigator, plugin: PluginInfo, conversationId: String) {
    val manifest = plugin.manifest
    when {
        manifest.ui != null -> navigator.navigate(Screen.PluginDeclarativeUI(manifest.id))
        manifest.customPageWebView != null -> navigator.navigate(
            Screen.PluginWebView(manifest.id, manifest.customPageWebView.entry, conversationId)
        )
        else -> navigator.navigate(Screen.PluginDetail(manifest.id))
    }
}
