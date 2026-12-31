package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.ai.mcp.McpServerConfig
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.buildCardGroupItems

@Composable
internal fun ProactiveMcpSettingsCard(
    selectedServerId: String?,
    servers: List<McpServerConfig>,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
) {
    val choices = servers.filter { it.commonOptions.enable }
    CardGroup(
        modifier = Modifier.padding(horizontal = 8.dp),
        title = { Text("后台旅行与 MCP") },
        items = buildCardGroupItems {
            item(
                headlineContent = { Text("关闭后台 MCP") },
                supportingContent = {
                    Text("可选择一个已配置服务，例如乌有乡。仅使用该服务已对角色启用的工具，遵守活跃时段、审批和每轮8次行动上限。服务自身的收费不计入聊天模型预算。")
                },
                enabled = enabled,
                onClick = { onSelect(null) },
                trailingContent = {
                    RadioButton(selected = selectedServerId == null, enabled = enabled, onClick = { onSelect(null) })
                },
            )
            choices.forEach { server ->
                val id = server.id.toString()
                item(
                    headlineContent = { Text(server.commonOptions.name.ifBlank { "未命名 MCP 服务" }) },
                    enabled = enabled,
                    onClick = { onSelect(id) },
                    trailingContent = {
                        RadioButton(selected = selectedServerId == id, enabled = enabled, onClick = { onSelect(id) })
                    },
                )
            }
            if (selectedServerId != null && choices.none { it.id.toString() == selectedServerId }) {
                item(
                    headlineContent = { Text("所选服务已停用或移除") },
                    supportingContent = { Text("后台 MCP 当前不可用，请重新选择或关闭。") },
                )
            }
        },
    )
}
