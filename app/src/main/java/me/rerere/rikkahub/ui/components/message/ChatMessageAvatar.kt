/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.datetime.toJavaLocalDateTime
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.isEmptyUIMessage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.AvatarDisplay
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.utils.toLocalString
import java.io.File

internal const val AVATAR_FRAME_PREVIEW_SIZE_DP = 80f

internal fun computeScaledAvatarFrameOffsetDp(
    offset: Float,
    avatarSizeDp: Float,
): Float = if (offset.isFinite() && avatarSizeDp.isFinite() && avatarSizeDp > 0f) {
    offset * (avatarSizeDp / AVATAR_FRAME_PREVIEW_SIZE_DP)
} else {
    0f
}

internal fun avatarFrameVerticalClearance(
    framePath: String,
    scale: Float,
    offsetY: Float,
    baseSize: Float,
): Pair<Dp, Dp> {
    if (framePath.isBlank()) return 0.dp to 0.dp
    val safeScale = scale.takeIf { it.isFinite() }?.coerceIn(0.5f, 2f) ?: 1f
    val halfOverflow = (baseSize * (safeScale - 1f) / 2f).coerceAtLeast(0f)
    val scaledY = computeScaledAvatarFrameOffsetDp(offsetY, baseSize)
    val extraTop = ((halfOverflow - scaledY).coerceIn(0f, 22f) * 0.7f).dp
    val extraBottom = ((halfOverflow + scaledY + 3f).coerceIn(0f, 22f) * 0.7f).dp
    return extraTop to extraBottom
}

internal fun avatarFrameHorizontalClearance(
    framePath: String,
    scale: Float,
    offsetX: Float,
    baseSize: Float,
): Dp {
    if (framePath.isBlank()) return 0.dp
    val safeScale = scale.takeIf { it.isFinite() }?.coerceIn(0.5f, 2f) ?: 1f
    val halfOverflow = (baseSize * (safeScale - 1f) / 2f).coerceAtLeast(0f)
    val scaledX = kotlin.math.abs(computeScaledAvatarFrameOffsetDp(offsetX, baseSize))
    return ((halfOverflow + scaledX).coerceIn(0f, 16f) * 0.7f).dp
}

@Composable
internal fun AvatarFrameOverlay(
    framePath: String,
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    baseSize: Float,
) {
    if (framePath.isNotBlank()) {
        val context = LocalContext.current
        val request = remember(context, framePath) {
            ImageRequest.Builder(context)
                .data(File(framePath))
                .crossfade(false)
                .build()
        }
        val safeScale = scale.takeIf { it.isFinite() }?.coerceIn(0.5f, 2f) ?: 1f
        val scaledX = computeScaledAvatarFrameOffsetDp(offsetX, baseSize)
        val scaledY = computeScaledAvatarFrameOffsetDp(offsetY, baseSize)
        AsyncImage(
            model = request,
            contentDescription = "Avatar Frame",
            modifier = Modifier
                .offset(x = scaledX.dp, y = scaledY.dp)
                .size((baseSize * safeScale).dp),
            contentScale = ContentScale.Fit,
            alpha = 1f,
        )
    }
}

/** Compact avatars are repeated beside every bubble, independent of standard-mode header toggles. */
@Composable
internal fun ChatBubbleAvatar(
    isUser: Boolean,
    model: Model?,
    assistant: Assistant?,
    interactionModifier: Modifier = Modifier,
) {
    val display = LocalDisplaySettings.current
    Box(modifier = interactionModifier.size(32.dp), contentAlignment = Alignment.Center) {
        when {
            isUser -> AvatarDisplay(
                name = display.userNickname,
                value = display.userAvatar,
                modifier = Modifier.size(32.dp),
                interactive = false,
            )
            assistant?.useAssistantAvatar == true || model == null -> AvatarDisplay(
                name = assistant?.name.orEmpty(),
                value = assistant?.avatar ?: Avatar.Dummy,
                modifier = Modifier.size(32.dp),
                interactive = false,
            )
            else -> AutoAIIcon(name = model.modelId, modifier = Modifier.size(32.dp), loading = false)
        }
        Box(Modifier.matchParentSize().wrapContentSize(unbounded = true)) {
            AvatarFrameOverlay(
                framePath = if (isUser) display.userAvatarFramePath else display.aiAvatarFramePath,
                offsetX = if (isUser) display.userAvatarFrameOffsetX else display.aiAvatarFrameOffsetX,
                offsetY = if (isUser) display.userAvatarFrameOffsetY else display.aiAvatarFrameOffsetY,
                scale = if (isUser) display.userAvatarFrameScale else display.aiAvatarFrameScale,
                baseSize = 32f,
            )
        }
    }
}

@Composable
fun ChatMessageUserAvatar(
    message: UIMessage,
    avatar: Avatar,
    nickname: String,
    modifier: Modifier = Modifier,
    interactionModifier: Modifier = Modifier,
) {
    val settings = LocalSettings.current
    if (message.role == MessageRole.USER && !message.parts.isEmptyUIMessage() && settings.displaySetting.showUserAvatar) {
        val (extraTop, extraBottom) = avatarFrameVerticalClearance(
            framePath = settings.displaySetting.userAvatarFramePath,
            scale = settings.displaySetting.userAvatarFrameScale,
            offsetY = settings.displaySetting.userAvatarFrameOffsetY,
            baseSize = 36f,
        )
        Row(
            modifier = modifier.padding(top = extraTop, bottom = extraBottom),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier,
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = nickname.ifEmpty { stringResource(R.string.user_default_name) },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    color = LocalContentColor.current.copy(alpha = 0.85f),
                )
                if (settings.displaySetting.showDateBelowName) {
                    Text(
                        text = message.createdAt.toJavaLocalDateTime().toLocalString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalContentColor.current.copy(alpha = 0.6f),
                        maxLines = 1,
                    )
                }
            }
            Box(modifier = interactionModifier.size(36.dp), contentAlignment = Alignment.Center) {
                UIAvatar(
                    name = nickname,
                    modifier = Modifier.size(36.dp),
                    value = avatar,
                    interactive = false,
                    loading = false,
                )
                Box(Modifier.matchParentSize().wrapContentSize(unbounded = true)) {
                    AvatarFrameOverlay(
                        framePath = settings.displaySetting.userAvatarFramePath,
                        offsetX = settings.displaySetting.userAvatarFrameOffsetX,
                        offsetY = settings.displaySetting.userAvatarFrameOffsetY,
                        scale = settings.displaySetting.userAvatarFrameScale,
                        baseSize = 36f,
                    )
                }
            }
        }
    }
}

@Composable
fun ChatMessageAssistantAvatar(
    message: UIMessage,
    loading: Boolean,
    model: Model?,
    assistant: Assistant?,
    modifier: Modifier = Modifier,
    interactionModifier: Modifier = Modifier,
) {
    val settings = LocalSettings.current
    val showIcon = settings.displaySetting.showModelIcon
    val useAssistantAvatar = assistant?.useAssistantAvatar == true
    if (message.role == MessageRole.ASSISTANT && (model != null || useAssistantAvatar)) {
        val (extraTop, extraBottom) = if (showIcon) {
            avatarFrameVerticalClearance(
                framePath = settings.displaySetting.aiAvatarFramePath,
                scale = settings.displaySetting.aiAvatarFrameScale,
                offsetY = settings.displaySetting.aiAvatarFrameOffsetY,
                baseSize = 32f,
            )
        } else {
            0.dp to 0.dp
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier.padding(top = extraTop, bottom = extraBottom),
        ) {
            if (useAssistantAvatar) {
                if (showIcon) {
                    Box(modifier = interactionModifier.size(32.dp), contentAlignment = Alignment.Center) {
                        UIAvatar(
                            name = assistant.name,
                            modifier = Modifier.size(32.dp),
                            value = assistant.avatar,
                            interactive = false,
                            loading = loading,
                        )
                        Box(Modifier.matchParentSize().wrapContentSize(unbounded = true)) {
                            AvatarFrameOverlay(
                                framePath = settings.displaySetting.aiAvatarFramePath,
                                offsetX = settings.displaySetting.aiAvatarFrameOffsetX,
                                offsetY = settings.displaySetting.aiAvatarFrameOffsetY,
                                scale = settings.displaySetting.aiAvatarFrameScale,
                                baseSize = 32f,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    if(settings.displaySetting.showModelName) {
                        Text(
                            text = assistant.name.ifEmpty { stringResource(R.string.assistant_page_default_assistant) },
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                        )
                        if (settings.displaySetting.showDateBelowName) {
                            Text(
                                text = message.createdAt.toJavaLocalDateTime().toLocalString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalContentColor.current.copy(alpha = 0.6f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            } else if (model != null) {
                if (showIcon) {
                    Box(modifier = interactionModifier.size(32.dp), contentAlignment = Alignment.Center) {
                        AutoAIIcon(
                            name = model.modelId,
                            modifier = Modifier.size(32.dp),
                            loading = loading
                        )
                        Box(Modifier.matchParentSize().wrapContentSize(unbounded = true)) {
                            AvatarFrameOverlay(
                                framePath = settings.displaySetting.aiAvatarFramePath,
                                offsetX = settings.displaySetting.aiAvatarFrameOffsetX,
                                offsetY = settings.displaySetting.aiAvatarFrameOffsetY,
                                scale = settings.displaySetting.aiAvatarFrameScale,
                                baseSize = 32f,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    if(settings.displaySetting.showModelName) {
                        Text(
                            text = model.displayName,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                        if (settings.displaySetting.showDateBelowName) {
                            Text(
                                text = message.createdAt.toJavaLocalDateTime().toLocalString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalContentColor.current.copy(alpha = 0.6f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
