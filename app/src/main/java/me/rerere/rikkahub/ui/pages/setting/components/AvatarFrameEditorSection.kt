/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.message.AVATAR_FRAME_PREVIEW_SIZE_DP
import me.rerere.rikkahub.ui.components.message.AvatarFrameOverlay
import me.rerere.rikkahub.ui.components.ui.AvatarDisplay
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CommitSlider
import java.io.File

@Composable
internal fun AvatarFrameEditorSection(
    settings: Settings,
    displaySetting: DisplaySetting,
    onPreview: (DisplaySetting) -> Unit,
    onCommit: (DisplaySetting) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var editingUser by remember { mutableStateOf(true) }
    val frameDir = remember { File(context.filesDir, "avatar_frames").apply { mkdirs() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            val prefix = if (editingUser) "user_frame" else "ai_frame"
            val destFile = File(frameDir, "${prefix}_${System.currentTimeMillis()}.png")
            context.contentResolver.openInputStream(it)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            val next = if (editingUser) {
                displaySetting.copy(userAvatarFramePath = destFile.absolutePath)
            } else {
                displaySetting.copy(aiAvatarFramePath = destFile.absolutePath)
            }
            onCommit(next)
        }
    }

    val currentAssistant = settings.getCurrentAssistant()
    val framePath = if (editingUser) displaySetting.userAvatarFramePath else displaySetting.aiAvatarFramePath
    val hasFrame = framePath.isNotBlank() && File(framePath).exists()
    val offsetX = if (editingUser) displaySetting.userAvatarFrameOffsetX else displaySetting.aiAvatarFrameOffsetX
    val offsetY = if (editingUser) displaySetting.userAvatarFrameOffsetY else displaySetting.aiAvatarFrameOffsetY
    val scale = if (editingUser) displaySetting.userAvatarFrameScale else displaySetting.aiAvatarFrameScale

    fun withPosition(x: Float = offsetX, y: Float = offsetY, s: Float = scale): DisplaySetting =
        if (editingUser) {
            displaySetting.copy(
                userAvatarFrameOffsetX = x,
                userAvatarFrameOffsetY = y,
                userAvatarFrameScale = s,
            )
        } else {
            displaySetting.copy(
                aiAvatarFrameOffsetX = x,
                aiAvatarFrameOffsetY = y,
                aiAvatarFrameScale = s,
            )
        }

    CardGroup(
        modifier = modifier,
        title = { Text("头像挂件") },
    ) {
        item(
            headlineContent = {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = editingUser,
                        onClick = { editingUser = true },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("用户头像") }
                    SegmentedButton(
                        selected = !editingUser,
                        onClick = { editingUser = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("AI 头像") }
                }
            },
        )
        item(
            headlineContent = { Text(if (editingUser) "用户挂件图片" else "AI 挂件图片") },
            trailingContent = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (framePath.isNotBlank()) {
                        TextButton(onClick = {
                            File(framePath).delete()
                            onCommit(
                                if (editingUser) displaySetting.copy(userAvatarFramePath = "")
                                else displaySetting.copy(aiAvatarFramePath = "")
                            )
                        }) { Text("清除") }
                    }
                    TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text("选择") }
                }
            },
        )
        if (hasFrame) {
            item(
                headlineContent = { Text("拖动校准") },
                supportingContent = {
                    AvatarFramePreviewStage(
                        avatarName = if (editingUser) displaySetting.userNickname.ifBlank { "我" } else currentAssistant.name.ifBlank { "AI" },
                        avatarValue = if (editingUser) displaySetting.userAvatar else currentAssistant.avatar,
                        framePath = framePath,
                        offsetX = offsetX,
                        offsetY = offsetY,
                        scale = scale,
                        realChatAvatarSizeDp = if (editingUser) 36f else 32f,
                        onDragPreview = { nx, ny -> onPreview(withPosition(x = nx, y = ny)) },
                        onDragCommit = { nx, ny -> onCommit(withPosition(x = nx, y = ny)) },
                    )
                },
            )
            item(
                headlineContent = { Text("偏移 X") },
                supportingContent = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CommitSlider(
                            value = offsetX,
                            onValuePreview = { onPreview(withPosition(x = it)) },
                            onValueChange = { onCommit(withPosition(x = it)) },
                            valueRange = -100f..100f,
                            modifier = Modifier.weight(1f),
                        ) { draft, slider ->
                            slider()
                            Text("${draft.toInt()}")
                        }
                    }
                },
            )
            item(
                headlineContent = { Text("偏移 Y") },
                supportingContent = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CommitSlider(
                            value = offsetY,
                            onValuePreview = { onPreview(withPosition(y = it)) },
                            onValueChange = { onCommit(withPosition(y = it)) },
                            valueRange = -100f..100f,
                            modifier = Modifier.weight(1f),
                        ) { draft, slider ->
                            slider()
                            Text("${draft.toInt()}")
                        }
                    }
                },
            )
            item(
                headlineContent = { Text("缩放") },
                supportingContent = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CommitSlider(
                            value = scale,
                            onValuePreview = { onPreview(withPosition(s = it)) },
                            onValueChange = { onCommit(withPosition(s = it)) },
                            valueRange = 0.5f..2f,
                            modifier = Modifier.weight(1f),
                        ) { draft, slider ->
                            slider()
                            Text("${(draft * 100).toInt()}%")
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun AvatarFramePreviewStage(
    avatarName: String,
    avatarValue: Avatar,
    framePath: String,
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    realChatAvatarSizeDp: Float,
    onDragPreview: (Float, Float) -> Unit,
    onDragCommit: (Float, Float) -> Unit,
) {
    val density = LocalDensity.current
    var dragX by remember(offsetX) { mutableStateOf(offsetX) }
    var dragY by remember(offsetY) { mutableStateOf(offsetY) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .pointerInput(framePath) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dxDp = with(density) { dragAmount.x.toDp().value }
                                val dyDp = with(density) { dragAmount.y.toDp().value }
                                dragX = (dragX + dxDp).coerceIn(-100f, 100f)
                                dragY = (dragY + dyDp).coerceIn(-100f, 100f)
                                onDragPreview(dragX, dragY)
                            },
                            onDragEnd = { onDragCommit(dragX, dragY) },
                            onDragCancel = { onDragCommit(dragX, dragY) },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(AVATAR_FRAME_PREVIEW_SIZE_DP.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AvatarDisplay(
                        name = avatarName,
                        value = avatarValue,
                        modifier = Modifier.size(AVATAR_FRAME_PREVIEW_SIZE_DP.dp),
                        interactive = false,
                    )
                    Box(Modifier.matchParentSize().wrapContentSize(unbounded = true)) {
                        AvatarFrameOverlay(
                            framePath = framePath,
                            offsetX = dragX,
                            offsetY = dragY,
                            scale = scale,
                            baseSize = AVATAR_FRAME_PREVIEW_SIZE_DP,
                        )
                    }
                }
            }
            Text(
                text = "放大校准",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(realChatAvatarSizeDp.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AvatarDisplay(
                        name = avatarName,
                        value = avatarValue,
                        modifier = Modifier.size(realChatAvatarSizeDp.dp),
                        interactive = false,
                    )
                    Box(Modifier.matchParentSize().wrapContentSize(unbounded = true)) {
                        AvatarFrameOverlay(
                            framePath = framePath,
                            offsetX = dragX,
                            offsetY = dragY,
                            scale = scale,
                            baseSize = realChatAvatarSizeDp,
                        )
                    }
                }
            }
            Text(
                text = "聊天尺寸",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
