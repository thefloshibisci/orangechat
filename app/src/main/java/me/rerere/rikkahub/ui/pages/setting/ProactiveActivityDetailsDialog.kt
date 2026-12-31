package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import me.rerere.rikkahub.data.service.ProactiveActivity
import me.rerere.rikkahub.ui.theme.AlertDialog

@Composable
internal fun ProactiveActivityDetailsDialog(record: ProactiveActivity, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("这次醒来做了什么") },
        text = {
            SelectionContainer {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    Text(record.outcome)
                    if (record.note.isNotBlank()) Text(record.note)
                    record.toolDetails.forEachIndexed { index, detail ->
                        Column(Modifier.padding(top = 16.dp)) {
                            Text("${index + 1}. ${detail.name}", style = MaterialTheme.typography.titleSmall)
                            Text("状态：${detail.status}")
                            Text("参数\n${detail.input}")
                            Text("返回\n${detail.output}")
                            detail.images.forEach { url ->
                                AsyncImage(model = url, contentDescription = "工具返回的图片",
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp))
                            }
                        }
                    }
                    Text("这里只预览参数前2000字、文字结果前4000字；完整保留内容可通过活动历史回查。", modifier = Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
