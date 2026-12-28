/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dokar.sonner.ToastType
import com.dokar.sonner.ToasterState
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.pages.gongdu.GongduListenRoom
import me.rerere.rikkahub.ui.pages.gongdu.GongduReadRoom
import me.rerere.rikkahub.ui.pages.gongdu.ListenIslandDialog

@Composable
internal fun ChatRoomOverlays(
    conversationId: String,
    showListenRoom: Boolean,
    onDismissListenRoom: () -> Unit,
    requestedReadBookId: String?,
    onDismissReadRoom: () -> Unit,
    inputState: ChatInputState,
    toaster: ToasterState,
) {
    if (showListenRoom) {
        ListenIslandDialog(onDismiss = onDismissListenRoom) {
            GongduListenRoom(
                conversationId = conversationId,
                onNavigateBack = onDismissListenRoom,
                onShare = { text ->
                    when {
                        inputState.isEditing() -> toaster.show("请先完成当前消息的编辑，再分享歌曲", type = ToastType.Warning)
                        !inputState.trySetSharedMessageText(text) -> toaster.show("歌曲内容无效，请返回后重试", type = ToastType.Warning)
                        else -> onDismissListenRoom()
                    }
                },
            )
        }
    }

    requestedReadBookId?.let { bookId ->
        Dialog(
            onDismissRequest = onDismissReadRoom,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            GongduReadRoom(
                conversationId = conversationId,
                onNavigateBack = onDismissReadRoom,
                onShare = { text ->
                    val shared = when {
                        inputState.isEditing() -> {
                            toaster.show("请先完成当前消息的编辑，再分享书摘", type = ToastType.Warning)
                            false
                        }
                        !inputState.trySetSharedMessageText(text) -> {
                            toaster.show("书摘内容无效，请返回后重试", type = ToastType.Warning)
                            false
                        }
                        else -> true
                    }
                    if (shared) onDismissReadRoom()
                },
                initialBookId = bookId,
            )
        }
    }
}
