/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.ArrowDownDouble
import me.rerere.hugeicons.stroke.ArrowUpDouble
import me.rerere.hugeicons.stroke.CursorPointer01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Cancel01
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import com.dokar.sonner.ToastType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.interaction.MessageReaction
import me.rerere.rikkahub.data.interaction.avatarInteraction
import me.rerere.rikkahub.data.interaction.withoutVideoCallCardMessages
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.service.ToolCallDeleteResult
import me.rerere.rikkahub.ui.components.message.ChatMessage
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.utils.repliedUserMessageIds
import me.rerere.rikkahub.utils.readAssistantMessageIds
import me.rerere.rikkahub.utils.visibleAssistantMessageIds
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import me.rerere.rikkahub.utils.ChatReadMarks
import me.rerere.rikkahub.ui.components.ui.materialGlassSurface
import me.rerere.rikkahub.ui.components.ui.optionalHazeSource
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.components.ui.ErrorCardsDisplay
import me.rerere.rikkahub.ui.components.ui.ListSelectableItem
import me.rerere.rikkahub.ui.components.ui.RabbitLoadingIndicator
import me.rerere.rikkahub.ui.components.ui.Tooltip
import me.rerere.rikkahub.ui.hooks.ImeLazyListAutoScroller
import me.rerere.rikkahub.utils.plus
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

private const val TAG = "ChatList"
private const val LoadingIndicatorKey = "LoadingIndicator"
private const val ScrollBottomKey = "ScrollBottomKey"

/** Plain holder (not snapshot state) so tracking the previous list never triggers recomposition. */
private class CompressedHistoryToggleAnchor(var show: Boolean, var nodes: List<MessageNode>)

internal data class ChatDisplayListData(
    val historySource: me.rerere.rikkahub.ui.pages.voice.CallHistorySource,
    val inlineCards: Map<String, me.rerere.ai.ui.UIMessageAnnotation.ChatInteraction>,
    val videoCallCovered: Set<Uuid>,
    val displayNodes: List<MessageNode>,
)

/**
 * Single source of truth for the exact items rendered in [ChatListNormal]'s LazyColumn.
 * Shared by normal list, preview list, and jump-target index resolution so preview/search
 * jumps always land on the exact rendered row.
 */
internal fun computeChatDisplayListData(
    conversation: Conversation,
    showCompressedHistory: Boolean,
): ChatDisplayListData {
    val historySource = me.rerere.rikkahub.ui.pages.voice.CallHistorySource(
        conversation.id,
        conversation.currentMessages,
    )
    val sourceNodes = if (showCompressedHistory) {
        conversation.messageNodes
    } else {
        conversation.visibleMessageNodes
    }
    val sourceMessages = sourceNodes.map { it.currentMessage }
    val inlineCards = me.rerere.rikkahub.data.interaction.inlineInteractionCards(sourceMessages)
    val videoCallCovered = me.rerere.rikkahub.data.interaction.videoCallCoveredMessageIds(
        sourceMessages,
        historySource.messages,
        historySource.conversationId,
    )
    val legacyGiftFollowups = me.rerere.rikkahub.data.interaction.legacyGiftFollowupIds(
        conversation.currentMessages,
    )
    val displayNodes = me.rerere.rikkahub.data.interaction.interactionDisplayNodes(sourceNodes)
        // 视频通话卡吸收的纯文字气泡：只在显示层去掉，上下文原文一个字节都不动。
        .withoutVideoCallCardMessages(videoCallCovered)
        .filter { node ->
            val msg = node.currentMessage
            val text = msg.toText().trim()
            msg.id !in legacyGiftFollowups &&
                msg.annotations
                    .filterIsInstance<me.rerere.ai.ui.UIMessageAnnotation.ChatInteraction>()
                    .none { it.id in inlineCards } &&
                !(msg.role == MessageRole.ASSISTANT && text == "[SKIP]") &&
                !(msg.role == MessageRole.USER && text.contains("[主动消息上下文]"))
        }
    return ChatDisplayListData(
        historySource = historySource,
        inlineCards = inlineCards,
        videoCallCovered = videoCallCovered,
        displayNodes = displayNodes,
    )
}

/**
 * Map a target [MessageNode.id] (from preview, FTS search, or favorites) to its exact item index
 * inside [displayNodes]. If the raw node was absorbed/merged into another rendered card (e.g.
 * video call card or inline interaction), fall back to the nearest surviving display node.
 */
internal fun resolveJumpDisplayIndex(
    conversation: Conversation,
    displayNodes: List<MessageNode>,
    targetNodeId: Uuid,
): Int {
    val exactIndex = displayNodes.indexOfFirst { it.id == targetNodeId }
    if (exactIndex >= 0) return exactIndex
    val rawIndex = conversation.messageNodes.indexOfFirst { it.id == targetNodeId }
    if (rawIndex < 0 || displayNodes.isEmpty()) return -1
    val targetMessageId = conversation.messageNodes[rawIndex].currentMessage.id
    val byMessageId = displayNodes.indexOfFirst { it.currentMessage.id == targetMessageId }
    if (byMessageId >= 0) return byMessageId
    val rawIndexById = conversation.messageNodes.withIndex().associate { (i, node) -> node.id to i }
    val closestBefore = displayNodes.indexOfLast { node ->
        val idx = rawIndexById[node.id]
        idx != null && idx <= rawIndex
    }
    if (closestBefore >= 0) return closestBefore
    return displayNodes.indexOfFirst { node ->
        val idx = rawIndexById[node.id]
        idx != null && idx > rawIndex
    }
}

private enum class ChatMultiSelectMode {
    EXPORT,
    DELETE_TOOL_CALLS,
}

@Composable
fun ChatList(
    showCompressedHistory: Boolean = false,
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    processingStatus: String? = null,
    previewMode: Boolean,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError> = emptyList(),
    onDismissError: (Uuid) -> Unit = {},
    onClearAllErrors: () -> Unit = {},
    onRegenerate: (UIMessage) -> Unit = {},
    onEdit: (UIMessage) -> Unit = {},
    onQuote: ((String) -> Unit)? = null,
    onForkMessage: (UIMessage) -> Unit = {},
    onDelete: (UIMessage) -> Unit = {},
    onDeleteToolCallsFromNodes: (suspend (Set<Uuid>) -> ToolCallDeleteResult)? = null,
    onUpdateMessage: (MessageNode) -> Unit = {},
    onClickSuggestion: (String) -> Unit = {},
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    onJumpToMessage: (Int) -> Unit = {},
    onJumpToNode: ((Uuid) -> Unit)? = null,
    pendingJumpNodeId: Uuid? = null,
    onJumpConsumed: () -> Unit = {},
    onRevealCompressedHistory: () -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
    reactions: List<MessageReaction> = emptyList(),
    reactionPresets: List<String> = emptyList(),
    onReact: ((UIMessage, String, String) -> Unit)? = null,
    onAvatarInteraction: ((UIMessage) -> Unit)? = null,
    modifier: Modifier = Modifier,
    fixedTopInset: Dp? = null,
) {
    if (previewMode) {
        ChatListPreview(
            innerPadding = innerPadding,
            conversation = conversation,
            showCompressedHistory = showCompressedHistory,
            settings = settings,
            hazeState = hazeState,
            onJumpToMessage = onJumpToMessage,
            onJumpToNode = onJumpToNode,
        )
    } else {
        ChatListNormal(
            fixedTopInset = fixedTopInset,
            innerPadding = innerPadding,
            conversation = conversation,
            showCompressedHistory = showCompressedHistory,
            state = state,
            loading = loading,
            processingStatus = processingStatus,
            settings = settings,
            hazeState = hazeState,
            errors = errors,
            onDismissError = onDismissError,
            onClearAllErrors = onClearAllErrors,
            onRegenerate = onRegenerate,
            onEdit = onEdit,
            onQuote = onQuote,
            onForkMessage = onForkMessage,
            onDelete = onDelete,
            onDeleteToolCallsFromNodes = onDeleteToolCallsFromNodes,
            onUpdateMessage = onUpdateMessage,
            onClickSuggestion = onClickSuggestion,
            onTranslate = onTranslate,
            onClearTranslation = onClearTranslation,
            pendingJumpNodeId = pendingJumpNodeId,
            onJumpConsumed = onJumpConsumed,
            onRevealCompressedHistory = onRevealCompressedHistory,
            onToolApproval = onToolApproval,
            onToolAnswer = onToolAnswer,
            onToggleFavorite = onToggleFavorite,
            onConversationSystemPromptChange = onConversationSystemPromptChange,
            reactions = reactions,
            reactionPresets = reactionPresets,
            onReact = onReact,
            onAvatarInteraction = onAvatarInteraction,
        )
    }
}

@Composable
private fun ChatListNormal(
    fixedTopInset: Dp?,
    showCompressedHistory: Boolean,
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    processingStatus: String? = null,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
    onRegenerate: (UIMessage) -> Unit,
    onEdit: (UIMessage) -> Unit,
    onQuote: ((String) -> Unit)? = null,
    onForkMessage: (UIMessage) -> Unit,
    onDelete: (UIMessage) -> Unit,
    onDeleteToolCallsFromNodes: (suspend (Set<Uuid>) -> ToolCallDeleteResult)? = null,
    onUpdateMessage: (MessageNode) -> Unit,
    onClickSuggestion: (String) -> Unit,
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)?,
    onClearTranslation: (UIMessage) -> Unit,
    pendingJumpNodeId: Uuid? = null,
    onJumpConsumed: () -> Unit = {},
    onRevealCompressedHistory: () -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
    reactions: List<MessageReaction> = emptyList(),
    reactionPresets: List<String> = emptyList(),
    onReact: ((UIMessage, String, String) -> Unit)? = null,
    onAvatarInteraction: ((UIMessage) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val loadingState by rememberUpdatedState(loading)
    var isRecentScroll by remember { mutableStateOf(false) }
    val conversationUpdated by rememberUpdatedState(conversation)
    val density = LocalDensity.current
    val activity = LocalActivity.current as? me.rerere.rikkahub.RouteActivity

    DisposableEffect(Unit) {
        val listener: (Boolean) -> Boolean = { isVolumeUp ->
            if (settings.displaySetting.enableVolumeKeyScroll) {
                val bottomPaddingPx = with(density) { 16.dp.toPx() }
                val scrollAmount = (state.layoutInfo.viewportSize.height - bottomPaddingPx) *
                    settings.displaySetting.volumeKeyScrollRatio
                scope.launch { state.scrollBy(if (isVolumeUp) -scrollAmount else scrollAmount) }
                true
            } else false
        }
        activity?.volumeKeyListeners?.add(listener)
        onDispose {
            activity?.volumeKeyListeners?.remove(listener)
        }
    }

    fun List<LazyListItemInfo>.isAtBottom(): Boolean {
        val lastItem = lastOrNull() ?: return false
        val lastPos = lastItem.offset + lastItem.size
        return lastPos <= state.layoutInfo.viewportEndOffset + 8
    }

    // 聊天选择（分享导出 / 删除工具调用记录共用）
    val toaster = LocalToaster.current
    val selectedItems = remember { mutableStateListOf<Uuid>() }
    var selectionMode by remember { mutableStateOf<ChatMultiSelectMode?>(null) }
    val selecting = selectionMode != null
    var showExportSheet by remember { mutableStateOf(false) }
    var pendingToolDeleteIds by remember { mutableStateOf<Set<Uuid>?>(null) }

    // 自动跟随键盘滚动
    ImeLazyListAutoScroller(lazyListState = state)

    // 对话大小警告对话框
    val sizeInfo = rememberConversationSizeInfo(conversation)
    var showSizeWarningDialog by rememberSaveable(conversation.id) { mutableStateOf(true) }
    if (sizeInfo.showWarning && showSizeWarningDialog) {
        ConversationSizeWarningDialog(
            sizeInfo = sizeInfo,
            onDismiss = { showSizeWarningDialog = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize(),
    ) {
        // 自动滚动到底部
        if (settings.displaySetting.enableAutoScroll) {
            LaunchedEffect(state) {
                snapshotFlow { state.layoutInfo.visibleItemsInfo }.collect { visibleItemsInfo ->
                    // println("is bottom = ${visibleItemsInfo.isAtBottom()}, scroll = ${state.isScrollInProgress}, can_scroll = ${state.canScrollForward}, loading = $loading")
                    if (!state.isScrollInProgress && loadingState) {
                        if (visibleItemsInfo.isAtBottom()) {
                            state.requestScrollToItem(conversationUpdated.messageNodes.lastIndex + 10)
                            // Log.i(TAG, "ChatList: scroll to ${conversationUpdated.messageNodes.lastIndex}")
                        }
                    }
                }
            }
        }

        // 判断最近是否滚动
        LaunchedEffect(state.isScrollInProgress) {
            if (state.isScrollInProgress) {
                isRecentScroll = true
                delay(1500)
                isRecentScroll = false
            } else {
                delay(1500)
                isRecentScroll = false
            }
        }

        val displayData = remember(
            conversation.id,
            conversation.messageNodes,
            conversation.compressionRevision,
            showCompressedHistory,
        ) {
            computeChatDisplayListData(conversation, showCompressedHistory)
        }
        val historySource = displayData.historySource
        val inlineCards = displayData.inlineCards
        val videoCallCovered = displayData.videoCallCovered
        val displayNodes = displayData.displayNodes

        val onJumpConsumedLatest by rememberUpdatedState(onJumpConsumed)
        val onRevealCompressedLatest by rememberUpdatedState(onRevealCompressedHistory)
        LaunchedEffect(pendingJumpNodeId, displayNodes, showCompressedHistory) {
            val jumpId = pendingJumpNodeId ?: return@LaunchedEffect
            if (conversation.messageNodes.isEmpty()) return@LaunchedEffect
            val existsInConversation = conversation.messageNodes.any { it.id == jumpId }
            if (!existsInConversation) {
                onJumpConsumedLatest()
                return@LaunchedEffect
            }
            val needsCompressedReveal = !showCompressedHistory &&
                conversation.visibleMessageNodes.none { it.id == jumpId }
            if (needsCompressedReveal) {
                onRevealCompressedLatest()
                return@LaunchedEffect
            }
            val targetIndex = resolveJumpDisplayIndex(conversation, displayNodes, jumpId)
            if (targetIndex < 0) {
                onJumpConsumedLatest()
                return@LaunchedEffect
            }
            // Wait until LazyColumn is actually attached and populated after AnimatedContent / Room load.
            withFrameNanos {}
            snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > targetIndex }
            state.scrollToItem(targetIndex)
            onJumpConsumedLatest()
        }

        val compressionDividers = remember(conversation, displayNodes, showCompressedHistory) {
            conversation.compressionDividerLabels(displayNodes, showCompressedHistory)
        }
        val repliedUserIds = remember(conversation.messageNodes) {
            repliedUserMessageIds(conversation.messageNodes.map { it.currentMessage })
        }
        val repliedAssistantIds = remember(conversation.messageNodes) {
            readAssistantMessageIds(conversation.messageNodes.map { it.currentMessage })
        }
        val readContext = LocalContext.current
        var seenMessageIds by remember(conversation.id) { mutableStateOf(ChatReadMarks.get(readContext, conversation.id)) }
        val lifecycleOwner = LocalLifecycleOwner.current
        val displayNodesById = remember(displayNodes) { displayNodes.associate { it.id to it.currentMessage } }
        val currentDisplayNodesById by rememberUpdatedState(displayNodesById)
        LaunchedEffect(conversation.id, lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                snapshotFlow {
                    visibleAssistantMessageIds(currentDisplayNodesById, state.layoutInfo.visibleItemsInfo.map { it.key })
                }.collect { visibleIds ->
                    if (!seenMessageIds.containsAll(visibleIds)) {
                        seenMessageIds = ChatReadMarks.record(readContext, conversation.id, visibleIds)
                    }
                }
            }
        }
        // Read = shown on screen in the foreground, or already followed by a real user turn.
        val readAssistantIds = remember(repliedAssistantIds, displayNodes, seenMessageIds) {
            repliedAssistantIds + displayNodes.map { it.currentMessage }.filter {
                it.role == MessageRole.ASSISTANT && it.id.toString() in seenMessageIds
            }.map { it.id }
        }
        val avatarEvent = conversation.currentMessages.lastOrNull { it.avatarInteraction() != null }
        val avatarTargetRole = if (avatarEvent?.avatarInteraction()?.target == "user") {
            MessageRole.USER
        } else {
            MessageRole.ASSISTANT
        }
        val avatarTargetId = avatarEvent?.avatarInteraction()?.targetMessageId ?: displayNodes.lastOrNull {
            it.currentMessage.role == avatarTargetRole && it.currentMessage.avatarInteraction() == null
        }?.currentMessage?.id?.toString()
        val interactionAssistant = settings.getAssistantById(conversation.assistantId)
        val reactionsByMessageId = remember(reactions) {
            reactions.groupBy { it.messageId }
        }
        val compressedNodeIds = remember(conversation.messageNodes, conversation.compressedMessageNodeIds) {
            conversation.activeCompressedMessageNodeIds
        }
        // Toggling the eye must not jump: keep the message on screen. If that message is an original
        // that just got hidden, land on the first message after the latest compression instead.
        // Never override an explicit jump target from search/preview.
        val toggleAnchor = remember { CompressedHistoryToggleAnchor(showCompressedHistory, displayNodes) }
        if (toggleAnchor.show != showCompressedHistory) {
            if (pendingJumpNodeId == null) {
                val anchorId = toggleAnchor.nodes.getOrNull(state.firstVisibleItemIndex)?.id
                if (anchorId != null) {
                    val target = displayNodes.indexOfFirst { it.id == anchorId }
                    if (target >= 0) state.requestScrollToItem(target, state.firstVisibleItemScrollOffset)
                    else state.requestScrollToItem(0)
                }
            }
            toggleAnchor.show = showCompressedHistory
        }
        toggleAnchor.nodes = displayNodes

        val topInset = innerPadding.calculateTopPadding()
        val viewportTop = fixedTopInset?.coerceAtMost(topInset) ?: topInset
        val viewportBottom = innerPadding.calculateBottomPadding()
        val captureProgress = LocalScrollCaptureInProgress.current
        // Keep hazeSource completely off the LazyColumn subtree and constrain the list cleanly
        // above the bottom input bar so Android and OEM (MIUI/HyperOS) scrolling screenshots
        // discover, scroll, and stitch both Glass and Flat chats without stalling or overlapping.
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(16.dp) + PaddingValues(
                top = topInset - viewportTop,
                bottom = 16.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(top = viewportTop, bottom = viewportBottom),
        ) {
            itemsIndexed(
                items = displayNodes,
                key = { index, item -> item.id },
            ) { index, node ->
                Column {
                    ListSelectableItem(
                        key = node.id,
                        onSelectChange = {
                            if (!selectedItems.contains(node.id)) {
                                selectedItems.add(node.id)
                            } else {
                                selectedItems.remove(node.id)
                            }
                        },
                        selectedKeys = selectedItems,
                        enabled = selecting,
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            me.rerere.rikkahub.ui.pages.voice.LocalCallHistorySource provides historySource
                        ) {
                            ChatMessage(
                                node = node,
                                hideVideoCallTranscriptText = node.currentMessage.id in videoCallCovered,
                                inlineCards = inlineCards,
                                conversationId = conversation.id,
                                hasAssistantResponse = node.currentMessage.id in repliedUserIds,
                                hasUserRead = node.currentMessage.id in readAssistantIds,
                                onQuote = onQuote,
                                reactions = reactionsByMessageId[node.currentMessage.id.toString()].orEmpty(),
                                reactionPresets = reactionPresets,
                                onReact = if (interactionAssistant?.enableMessageReactions == true &&
                                    !(loading && index == displayNodes.lastIndex)
                                ) {
                                    onReact?.let { callback ->
                                        { emoji, quote -> callback(node.currentMessage, emoji, quote) }
                                    }
                                } else {
                                    null
                                },
                                onAvatarInteraction = if (!loading && interactionAssistant?.enableAvatarInteractions == true) {
                                    onAvatarInteraction
                                } else {
                                    null
                                },
                                avatarPulse = if (node.currentMessage.id.toString() == avatarTargetId) {
                                    avatarEvent?.id?.toString()
                                } else {
                                    null
                                },
                                readOnly = node.id in compressedNodeIds,
                                model = node.currentMessage.modelId?.let { settings.findModelById(it) },
                                assistant = interactionAssistant,
                                loading = loading && index == displayNodes.lastIndex,
                                onRegenerate = {
                                    onRegenerate(node.currentMessage)
                                },
                                onEdit = {
                                    onEdit(node.currentMessage)
                                },
                                onFork = {
                                    onForkMessage(node.currentMessage)
                                },
                                onDelete = {
                                    onDelete(node.currentMessage)
                                },
                                onShare = {
                                    selectionMode = ChatMultiSelectMode.EXPORT
                                    selectedItems.clear()
                                    val targetIdx = conversation.messageNodes.indexOf(node)
                                    if (targetIdx >= 0) {
                                        selectedItems.addAll(
                                            conversation.messageNodes.subList(0, targetIdx + 1).map { it.id }
                                        )
                                    }
                                },
                                onDeleteToolCalls = if (onDeleteToolCallsFromNodes != null) {
                                    {
                                        if (loading) {
                                            toaster.show("请先停止生成再删除工具调用记录", type = ToastType.Warning)
                                        } else {
                                            selectionMode = ChatMultiSelectMode.DELETE_TOOL_CALLS
                                            selectedItems.clear()
                                            val targetIdx = conversation.messageNodes.indexOf(node)
                                            if (targetIdx >= 0) {
                                                selectedItems.addAll(
                                                    conversation.messageNodes
                                                        .subList(0, targetIdx + 1)
                                                        .filterNot { it.id in compressedNodeIds }
                                                        .map { it.id }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    null
                                },
                                onUpdate = {
                                    onUpdateMessage(it)
                                },
                                isFavorite = node.isFavorite,
                                onToggleFavorite = {
                                    onToggleFavorite?.invoke(node)
                                },
                                onTranslate = onTranslate,
                                onClearTranslation = onClearTranslation,
                                onToolApproval = onToolApproval,
                                onToolAnswer = onToolAnswer,
                                lastMessage = index == displayNodes.lastIndex,
                            )
                        }
                    }
                    compressionDividers[node.id].orEmpty().forEach { text ->
                        CompressionHistoryDivider(text)
                    }
                }
            }

            val assistant = settings.getAssistantById(conversation.assistantId)
            if (!loading && assistant?.allowConversationSystemPrompt == true && onConversationSystemPromptChange != null) {
                item(key = "ConversationSystemPrompt") {
                    ConversationSystemPromptButton(
                        customSystemPrompt = conversation.customSystemPrompt,
                        onSystemPromptChange = onConversationSystemPromptChange,
                    )
                }
            }

            if (loading) {
                item(LoadingIndicatorKey) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RabbitLoadingIndicator(
                            modifier = Modifier.size(28.dp)
                        )
                        AnimatedVisibility(
                            visible = processingStatus != null,
                        ) {
                            Text(
                                text = processingStatus ?: "",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 为了能正确滚动到这
            item(ScrollBottomKey) {
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // 错误消息卡片
            ErrorCardsDisplay(
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(5f)
            )

            // 完成选择（分享导出 / 批量删除工具调用记录）
            AnimatedVisibility(
                visible = selecting,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = -(48).dp),
                enter = slideInVertically(
                    initialOffsetY = { it * 2 },
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it * 2 },
                ),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val modeLabel = when (selectionMode) {
                        ChatMultiSelectMode.DELETE_TOOL_CALLS -> "删除工具调用记录 · 已选 ${selectedItems.size} 条"
                        else -> "分享 · 已选 ${selectedItems.size} 条"
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f),
                        shadowElevation = 2.dp,
                    ) {
                        Text(
                            text = modeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                    HorizontalFloatingToolbar(
                        expanded = true,
                    ) {
                        Tooltip(
                            tooltip = {
                                Text("取消选择")
                            }
                        ) {
                            IconButton(
                                onClick = {
                                    selectionMode = null
                                    selectedItems.clear()
                                }
                            ) {
                                Icon(HugeIcons.Cancel01, "取消选择")
                            }
                        }
                        Tooltip(
                            tooltip = {
                                Text(if (selectedItems.isNotEmpty()) "取消全选" else "全选")
                            }
                        ) {
                            IconButton(
                                onClick = {
                                    if (selectedItems.isNotEmpty()) {
                                        selectedItems.clear()
                                    } else {
                                        val eligible = if (selectionMode == ChatMultiSelectMode.DELETE_TOOL_CALLS) {
                                            conversation.messageNodes.filterNot { it.id in compressedNodeIds }
                                        } else {
                                            conversation.messageNodes
                                        }
                                        selectedItems.addAll(eligible.map { it.id })
                                    }
                                }
                            ) {
                                Icon(HugeIcons.CursorPointer01, if (selectedItems.isNotEmpty()) "取消全选" else "全选")
                            }
                        }
                        Tooltip(
                            tooltip = {
                                Text("确认")
                            }
                        ) {
                            FilledIconButton(
                                onClick = {
                                    val activeMode = selectionMode
                                    val chosenIds = selectedItems.toSet()
                                    when (activeMode) {
                                        ChatMultiSelectMode.EXPORT -> {
                                            selectionMode = null
                                            val messages = conversation.messageNodes.filter { it.id in chosenIds }
                                            if (messages.isNotEmpty()) {
                                                showExportSheet = true
                                            }
                                        }
                                        ChatMultiSelectMode.DELETE_TOOL_CALLS -> {
                                            val toolCount = conversation.messageNodes
                                                .filter { it.id in chosenIds && it.id !in compressedNodeIds }
                                                .sumOf { n -> n.currentMessage.parts.count { it is UIMessagePart.Tool } }
                                            if (chosenIds.isEmpty()) {
                                                toaster.show("请先选择至少一条消息", type = ToastType.Warning)
                                            } else if (toolCount == 0) {
                                                toaster.show("所选消息中没有可删除的工具调用记录", type = ToastType.Info)
                                            } else {
                                                pendingToolDeleteIds = chosenIds
                                            }
                                        }
                                        null -> Unit
                                    }
                                }
                            ) {
                                Icon(HugeIcons.Tick01, "确认")
                            }
                        }
                    }
                }
            }

            pendingToolDeleteIds?.let { targetIds ->
                val targetNodes = conversation.messageNodes.filter {
                    it.id in targetIds && it.id !in compressedNodeIds
                }
                val totalTools = targetNodes.sumOf { n ->
                    n.currentMessage.parts.count { it is UIMessagePart.Tool }
                }
                AlertDialog(
                    onDismissRequest = { pendingToolDeleteIds = null },
                    title = { Text("删除工具调用记录") },
                    text = {
                        Text("确认从所选 ${targetNodes.size} 条消息中删除 $totalTools 条工具调用记录？消息正文与其他附件将会保留。")
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val ids = targetIds
                                pendingToolDeleteIds = null
                                selectionMode = null
                                selectedItems.clear()
                                scope.launch {
                                    runCatching {
                                        onDeleteToolCallsFromNodes?.invoke(ids)
                                    }.onSuccess { result ->
                                        if (result != null && result.removedToolCallCount > 0) {
                                            toaster.show(
                                                "已删除 ${result.affectedMessageCount} 条消息中的 ${result.removedToolCallCount} 条工具调用记录",
                                                type = ToastType.Success,
                                            )
                                        }
                                    }.onFailure { err ->
                                        toaster.show(
                                            err.message ?: "删除工具调用记录失败",
                                            type = ToastType.Error,
                                        )
                                    }
                                }
                            }
                        ) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingToolDeleteIds = null }) {
                            Text("取消")
                        }
                    },
                )
            }

            // 导出对话框
            ChatExportSheet(
                visible = showExportSheet,
                onDismissRequest = {
                    showExportSheet = false
                    selectedItems.clear()
                },
                conversation = conversation,
                selectedMessages = conversation.messageNodes.filter { it.id in selectedItems }
                    .map { it.currentMessage }
            )

            // 消息快速跳转
            MessageJumper(
                show = isRecentScroll && !state.isScrollInProgress && settings.displaySetting.showMessageJumper && !captureProgress,
                onLeft = settings.displaySetting.messageJumperOnLeft,
                scope = scope,
                state = state
            )

            // Suggestion
            if (conversation.chatSuggestions.isNotEmpty() && !captureProgress) {
                ChatSuggestionsRow(
                    conversation = conversation,
                    onClickSuggestion = onClickSuggestion,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}
