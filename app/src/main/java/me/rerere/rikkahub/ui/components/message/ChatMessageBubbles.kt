package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.utils.bubbleQuote
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.ai.core.MessageRole
import me.rerere.rikkahub.data.datastore.BubbleFrameSetting
import me.rerere.rikkahub.data.datastore.ChatDisplayMode
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.interaction.MessageReaction
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.utils.chatBubbleSegments

internal data class ChatBubbleVisualTokens(
    val color: Color,
    val cornerRadius: Dp,
    val alpha: Float,
    val borderColor: Color?,
    val borderWidth: Dp,
    val shadowColor: Color?,
    val shadowElevation: Dp,
    val textColor: Color?,
)

@Composable
internal fun rememberChatBubbleVisualTokens(
    display: DisplaySetting,
    isUser: Boolean,
): ChatBubbleVisualTokens {
    val scheme = MaterialTheme.colorScheme
    val orangeMode = me.rerere.rikkahub.ui.theme.LocalOrangeModeTokens.current
    val themeBubble = orangeMode?.let { if (isUser) it.bubbles.user else it.bubbles.assistant }
    val displayBubbleColor =
        if (isUser) display.userBubbleColor?.toComposeColor() else display.assistantBubbleColor?.toComposeColor()
    val useThemeBubbleStyle = themeBubble != null && displayBubbleColor == null
    val effectiveBubbleColor = displayBubbleColor
        ?: themeBubble?.background
        ?: if (isUser) scheme.secondaryContainer else scheme.surfaceContainerHigh
    val effectiveBubbleCorner = if (useThemeBubbleStyle && display.bubbleCornerRadius == 16f) {
        themeBubble!!.cornerRadiusDp.dp
    } else {
        display.bubbleCornerRadius.dp
    }
    val effectiveBubbleAlpha = if (useThemeBubbleStyle && display.chatBubbleTransparency <= 0f) {
        (themeBubble!!.opacity * themeBubble.background.alpha).coerceIn(0f, 1f)
    } else {
        1f - display.chatBubbleTransparency / 100f
    }
    val themeBubbleBorderColor =
        themeBubble?.takeIf { useThemeBubbleStyle && it.borderWidthDp > 0f && it.border.alpha > 0f }?.border
    val themeBubbleBorderWidth =
        themeBubble?.takeIf { useThemeBubbleStyle && it.borderWidthDp > 0f }?.borderWidthDp?.dp ?: 0.dp
    val themeBubbleShadowColor =
        themeBubble?.takeIf { useThemeBubbleStyle && it.shadow.elevationDp > 0f }?.shadow?.color
    val themeBubbleShadowElevation =
        themeBubble?.takeIf { useThemeBubbleStyle && it.shadow.elevationDp > 0f }?.shadow?.elevationDp?.dp ?: 0.dp
    val themeBubbleTextColor = themeBubble?.takeIf { useThemeBubbleStyle }?.text
    return ChatBubbleVisualTokens(
        color = effectiveBubbleColor,
        cornerRadius = effectiveBubbleCorner,
        alpha = effectiveBubbleAlpha,
        borderColor = themeBubbleBorderColor,
        borderWidth = themeBubbleBorderWidth,
        shadowColor = themeBubbleShadowColor,
        shadowElevation = themeBubbleShadowElevation,
        textColor = themeBubbleTextColor,
    )
}

@Composable
internal fun rememberChatBubbleTextStyle(display: DisplaySetting): TextStyle {
    val orangeMainFont = me.rerere.rikkahub.ui.theme.LocalOrangeThemeSpec.current?.typography?.mainFamily
    val base = MaterialTheme.typography.bodyLarge
    return base.copy(
        fontSize = base.fontSize * display.fontSizeRatio,
        color = display.chatTextColor?.let { it.toComposeColor() } ?: Color.Unspecified,
        lineHeight = base.lineHeight * display.fontSizeRatio,
        fontFamily = when (display.chatFontFamily) {
            ChatFontFamily.DEFAULT -> orangeMainFont ?: FontFamily.Default
            ChatFontFamily.SERIF -> FontFamily.Serif
            ChatFontFamily.MONOSPACE -> FontFamily.Monospace
            ChatFontFamily.CUSTOM -> {
                val fontPath = display.customFontPath
                if (fontPath.isNotBlank() && java.io.File(fontPath).exists()) {
                    FontFamily(Font(java.io.File(fontPath)))
                } else {
                    orangeMainFont ?: FontFamily.Default
                }
            }
        },
    )
}

/** One row per visible bubble; never share an avatar between segments. */
@Composable
internal fun ChatBubbleRow(
    enabled: Boolean,
    isUser: Boolean,
    avatar: @Composable () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    timestamp: String? = null,
    avatarFrameClearance: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .then(
                    if (onLongClick == null && onDoubleClick == null) Modifier
                    else Modifier.combinedClickable(onClick = {}, onLongClick = onLongClick, onDoubleClick = onDoubleClick)
                ),
        horizontalArrangement =
            Arrangement.spacedBy(8.dp + avatarFrameClearance, if (isUser) Alignment.End else Alignment.Start),
        verticalAlignment = Alignment.Top,
    ) {
        if (isUser) Spacer(Modifier.width(32.dp)) else avatar()
        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        ) {
            content()
            if (timestamp != null) {
                Text(timestamp, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp))
            }
        }
        if (isUser) avatar() else Spacer(Modifier.width(32.dp))
    }
}

@Composable
internal fun ChatMessageTextBubbles(
    text: String,
    role: MessageRole,
    assistant: Assistant?,
    reactions: List<MessageReaction>,
    reactionPresets: List<String>,
    onReact: ((String, String) -> Unit)?,
    onUserMessageClick: (() -> Unit)?,
    onClickCitation: (String) -> Unit,
    avatar: @Composable () -> Unit,
    onLongClick: (() -> Unit)?,
    onDoubleClick: (() -> Unit)? = null,
    onQuote: ((String) -> Unit)? = null,
    onSegmentLongClick: ((String) -> Unit)? = null,
    timestamp: String? = null,
) {
    val haptic = LocalHapticFeedback.current
    val display = LocalDisplaySettings.current
    val everyday = display.chatDisplayMode == ChatDisplayMode.EVERYDAY
    val isUser = role == MessageRole.USER
    val split =
        (if (isUser) assistant?.splitUserBubbleByLine else assistant?.splitBubbleByLine) == true
    val segments =
        remember(text, display.chatDisplayMode, split) {
            text.chatBubbleSegments(display.chatDisplayMode, split).let { segments ->
                if (everyday) segments.filter { it.isNotBlank() } else segments
            }
        }
    val showBubble = isUser || everyday || display.showAssistantBubble
    val inlineReactions = showBubble && !everyday && !split
    val bubbleTokens = rememberChatBubbleVisualTokens(display, isUser)
    val effectiveBubbleColor = bubbleTokens.color
    val effectiveBubbleCorner = bubbleTokens.cornerRadius
    val effectiveBubbleAlpha = bubbleTokens.alpha
    val themeBubbleBorderColor = bubbleTokens.borderColor
    val themeBubbleBorderWidth = bubbleTokens.borderWidth
    val themeBubbleShadowColor = bubbleTokens.shadowColor
    val themeBubbleShadowElevation = bubbleTokens.shadowElevation
    val themeBubbleTextColor = bubbleTokens.textColor
    Column(
        verticalArrangement = Arrangement.spacedBy(if (everyday) 6.dp else 4.dp),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        segments.forEachIndexed { index, segment ->
            key(index) {
                val segmentLongPressAction: (() -> Unit)? = when {
                    onSegmentLongClick != null -> {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSegmentLongClick(segment)
                        }
                    }
                    everyday && onQuote != null -> {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onQuote(segment)
                        }
                    }
                    onLongClick != null -> {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        }
                    }
                    else -> null
                }
                val avatarFrameClearance = avatarFrameHorizontalClearance(
                    framePath = if (isUser) display.userAvatarFramePath else display.aiAvatarFramePath,
                    scale = if (isUser) display.userAvatarFrameScale else display.aiAvatarFrameScale,
                    offsetX = if (isUser) display.userAvatarFrameOffsetX else display.aiAvatarFrameOffsetX,
                    baseSize = 32f,
                )
                ChatBubbleRow(everyday, isUser, avatar, timestamp = timestamp, avatarFrameClearance = avatarFrameClearance) {
                    val rendered = segment.replaceRegexes(
                        assistant = assistant,
                        scope = if (isUser) AssistantAffectScope.USER else AssistantAffectScope.ASSISTANT,
                        visual = true,
                    )
                    val quote = rendered.bubbleQuote()
                    val bubbleDecoration = if (isUser) display.userBubbleDecoration else display.assistantBubbleDecoration
                    if (showBubble) {
                        BubbleFrame(if (isUser) BubbleFrameSetting() else display.assistantBubbleFrame, isUser = isUser) {
                            val bubbleInnerContent: @Composable () -> Unit = {
                                if (quote != null) {
                                    BubbleQuoteCard(quote.author ?: "引用", quote.text)
                                    if (quote.reply.isNotBlank()) {
                                        MarkdownBlock(
                                            content = quote.reply,
                                            onClickCitation = onClickCitation,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                } else {
                                    MarkdownBlock(content = rendered, onClickCitation = onClickCitation)
                                }
                                if (inlineReactions) MessageReactionBar(segment, reactions, reactionPresets, onReact)
                            }
                            if (bubbleDecoration.isActive()) {
                                BubbleDecorationSurface(
                                    decoration = bubbleDecoration,
                                    fallbackColor = effectiveBubbleColor,
                                    fallbackCornerRadius = effectiveBubbleCorner,
                                    fallbackAlpha = (1f - display.chatBubbleTransparency / 100f).coerceIn(0f, 1f),
                                    fallbackTextColor = themeBubbleTextColor ?: MaterialTheme.colorScheme.onSurface,
                                    mirrorHorizontally = !isUser,
                                    onClick = if (isUser && !everyday) onUserMessageClick else null,
                                    onLongClick = segmentLongPressAction,
                                    onDoubleClick = if (everyday) onDoubleClick else null,
                                    content = bubbleInnerContent,
                                )
                            } else {
                                BubbleSurface(
                                    imagePath = "",
                                    cornerRadius = effectiveBubbleCorner,
                                    color = effectiveBubbleColor,
                                    overlayEnabled = false,
                                    bubbleAlpha = effectiveBubbleAlpha,
                                    themeBorderColor = themeBubbleBorderColor,
                                    themeBorderWidth = themeBubbleBorderWidth,
                                    themeShadowColor = themeBubbleShadowColor,
                                    themeShadowElevation = themeBubbleShadowElevation,
                                    themeTextColor = themeBubbleTextColor,
                                    onClick = if (isUser && !everyday) onUserMessageClick else null,
                                    onLongClick = segmentLongPressAction,
                                    onDoubleClick = if (everyday) onDoubleClick else null,
                                    enableLiveBubbleBlur = true,
                                    content = bubbleInnerContent,
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .animateContentSize()
                                .then(
                                    if (segmentLongPressAction != null) {
                                        Modifier.combinedClickable(
                                            onClick = {},
                                            onLongClick = segmentLongPressAction,
                                        )
                                    } else {
                                        Modifier
                                    }
                                ),
                        ) {
                            if (quote != null) {
                                BubbleQuoteCard(quote.author ?: "引用", quote.text)
                                if (quote.reply.isNotBlank()) {
                                    MarkdownBlock(
                                        content = quote.reply,
                                        onClickCitation = onClickCitation,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                            } else {
                                MarkdownBlock(
                                    content = rendered,
                                    onClickCitation = onClickCitation,
                                )
                            }
                        }
                    }
                    if (!inlineReactions) MessageReactionBar(segment, reactions, reactionPresets, onReact)
                }
            }
        }
    }
}

@Composable
private fun BubbleQuoteCard(author: String, text: String) {
    Column(
        modifier = Modifier.background(
            if (LocalDarkMode.current) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            else Color.White.copy(alpha = 0.5f), RoundedCornerShape(12.dp)
        ).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(author, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
        Text(text, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
}
