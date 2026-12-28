/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.interaction.effectiveChatReactionPresets
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.reading.ReadRepository
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.ai.MessageQueuePanel
import me.rerere.rikkahub.ui.components.ui.optionalHazeSource
import me.rerere.rikkahub.ui.components.workspace.LocalWorkspaceDownloadHandler
import me.rerere.rikkahub.ui.components.workspace.rememberWorkspaceDownloadHandler
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.hooks.recordedVoicePart
import me.rerere.rikkahub.ui.theme.currentGlassRenderPolicy
import me.rerere.rikkahub.utils.base64Decode
import me.rerere.rikkahub.utils.navigateToChatPage
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null, autoStartVoice: Boolean = false) {
    val vm: ChatVM = koinViewModel(
        parameters = { parametersOf(id.toString()) }
    )
    val doorbellChat = koinInject<me.rerere.rikkahub.service.ChatService>().visibleDoorbellChat
    if (androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused) {
        androidx.lifecycle.compose.LifecycleResumeEffect(id) {
            doorbellChat.value = id
            onPauseOrDispose { doorbellChat.compareAndSet(id, null) }
        }
    }
    val filesManager: FilesManager = koinInject()
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    vm.summaryDialogConversation?.let { snapshot ->
        ConversationSummaryDialog(
            conversation = snapshot,
            onDismiss = { vm.summaryDialogConversation = null },
            onSave = { summaries, enabled, undo -> vm.saveSummary(snapshot, summaries, enabled, undo) },
            onMerge = { summaries, enabled, prompt, tokens ->
                vm.mergeSummaries(snapshot, summaries, enabled, prompt, tokens)
            },
        )
    }
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val enableWebSearch by vm.enableWebSearch.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val hazeState = rememberHazeState()
    val softwareKeyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            softwareKeyboardController?.hide()
        }
    }

    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    val inputState = vm.inputState

    LaunchedEffect(files, text) {
        if (files.isNotEmpty()) {
            val parts = withContext(Dispatchers.IO) {
                files.mapNotNull { source ->
                    val file = filesManager.createChatFilesByContents(listOf(source)).firstOrNull()
                        ?: return@mapNotNull null
                    val type = filesManager.getFileMimeType(source)
                    when {
                        type?.startsWith("image/") == true -> UIMessagePart.Image(url = file.toString())
                        type?.startsWith("video/") == true -> UIMessagePart.Video(url = file.toString())
                        type?.startsWith("audio/") == true -> UIMessagePart.Audio(url = file.toString())
                        else -> null
                    }
                }
            }
            inputState.messageContent = parts
        }
        text?.base64Decode()?.let { decodedText ->
            if (decodedText.isNotEmpty()) {
                inputState.setMessageText(decodedText)
            }
        }
    }

    val initialScrollIndex = remember(id, nodeId) {
        val initialConv = vm.conversation.value
        if (!initialConv.messageNodesLoaded || initialConv.messageNodes.isEmpty() || nodeId != null) {
            0
        } else {
            initialConv.messageNodes.size
        }
    }
    val chatListState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollIndex)
    val initialBottomSnap = remember(id, nodeId) {
        object {
            var snapped = initialScrollIndex > 0
        }
    }
    if (!initialBottomSnap.snapped &&
        nodeId == null &&
        !vm.chatListInitialized &&
        conversation.messageNodesLoaded &&
        conversation.messageNodes.isNotEmpty()
    ) {
        chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
        initialBottomSnap.snapped = true
    }
    var pendingJumpNodeId by remember(id, nodeId) { mutableStateOf(nodeId) }
    LaunchedEffect(nodeId, conversation.messageNodesLoaded, conversation.messageNodes.size) {
        if (!vm.chatListInitialized && conversation.messageNodesLoaded && conversation.messageNodes.isNotEmpty()) {
            if (nodeId == null && !initialBottomSnap.snapped) {
                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                initialBottomSnap.snapped = true
            }
            vm.chatListInitialized = true
        }
    }

    val drawerContent: @Composable () -> Unit = {
        ChatDrawerContent(
            navController = navController,
            current = conversation,
            onCloseDrawer = { scope.launch { drawerState.close() } },
            vm = vm,
            settings = setting,
        )
    }

    val pageBody: @Composable (Boolean) -> Unit = { bigScreen ->
        ChatPageContent(
            inputState = inputState,
            loadingJob = loadingJob,
            processingStatus = processingStatus,
            setting = setting,
            conversation = conversation,
            drawerState = drawerState,
            navController = navController,
            vm = vm,
            chatListState = chatListState,
            pendingJumpNodeId = pendingJumpNodeId,
            onRequestJumpToNode = { pendingJumpNodeId = it },
            onJumpConsumed = { pendingJumpNodeId = null },
            enableWebSearch = enableWebSearch,
            currentChatModel = currentChatModel,
            bigScreen = bigScreen,
            autoStartVoice = autoStartVoice,
            hazeState = hazeState,
            errors = errors,
            onDismissError = { vm.dismissError(it) },
            onClearAllErrors = { vm.clearAllErrors() },
        )
    }

    if (isBigScreen) {
        PermanentNavigationDrawer(drawerContent = drawerContent) { pageBody(true) }
    } else {
        val drawerWidthPx = with(LocalDensity.current) { 300.dp.toPx() }
        val isDrawerVisible by remember(drawerState, drawerWidthPx) {
            derivedStateOf {
                if (drawerState.currentValue != DrawerValue.Closed ||
                    drawerState.targetValue != DrawerValue.Closed
                ) {
                    true
                } else {
                    val offset = drawerState.currentOffset
                    !offset.isNaN() && offset > -drawerWidthPx + 1f
                }
            }
        }
        ModalNavigationDrawer(
            drawerState = drawerState,
            scrimColor = Color.Transparent,
            drawerContent = {
                if (isDrawerVisible) {
                    drawerContent()
                } else {
                    Box(modifier = Modifier.width(300.dp).fillMaxHeight())
                }
            },
        ) {
            pageBody(false)
        }
        BackHandler(drawerState.isOpen) {
            scope.launch { drawerState.close() }
        }
    }
}

@Composable
private fun ChatPageContent(
    modifier: Modifier = Modifier,
    inputState: ChatInputState,
    loadingJob: Job?,
    processingStatus: String? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    drawerState: DrawerState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    pendingJumpNodeId: Uuid? = null,
    onRequestJumpToNode: (Uuid) -> Unit = {},
    onJumpConsumed: () -> Unit = {},
    enableWebSearch: Boolean,
    currentChatModel: Model?,
    autoStartVoice: Boolean = false,
    hazeState: HazeState,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
) {
    val reactions by vm.reactions.collectAsStateWithLifecycle()
    val messageQueue by vm.messageQueue.collectAsStateWithLifecycle()
    val reactionPresets = remember(setting.customReactionPresets, setting.reactionUsageCounts) {
        effectiveChatReactionPresets(setting.customReactionPresets, setting.reactionUsageCounts)
    }
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val density = LocalDensity.current
    var previewMode by rememberSaveable { mutableStateOf(false) }
    var showConversationSettings by rememberSaveable(conversation.id) { mutableStateOf(false) }
    if (showConversationSettings) {
        ConversationSettingsDialog(
            conversation = conversation,
            assistant = setting.getAssistantById(conversation.assistantId) ?: setting.getCurrentAssistant(),
            onSave = vm::updateAssistant,
            onReset = vm::resetConversationConfig,
            onDismiss = { showConversationSettings = false },
        )
    }

    val workspaceHandler = rememberWorkspaceDownloadHandler(
        setting.getAssistantById(conversation.assistantId)?.let { assistant ->
            (assistant.workspaceIds + listOfNotNull(assistant.workspaceId)).singleOrNull()?.toString()
        }
    )
    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)

    val glassPolicy = currentGlassRenderPolicy(setting.displaySetting)
    val chatBackgroundVisuals = rememberChatBackgroundVisuals(setting)

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
    ) {
        ChatLiveBlurHost(
            setting = setting,
            glassPolicy = glassPolicy,
            chatBackgroundVisuals = chatBackgroundVisuals,
            drawerState = drawerState,
            bigScreen = bigScreen,
        ) {
            CompositionLocalProvider(
                LocalUriHandler provides workspaceHandler,
                LocalWorkspaceDownloadHandler provides workspaceHandler,
            ) {
                val reading = koinInject<ReadRepository>()
                val readSession by reading.session.collectAsStateWithLifecycle()
                val readBook by reading.currentBook.collectAsStateWithLifecycle()
                val showReading = readSession.conversationId == conversation.id.toString() &&
                    readBook?.id == readSession.bookId
                var deckHasAny by remember(conversation.id) { mutableStateOf(false) }
                var deckHasReading by remember(conversation.id) { mutableStateOf(false) }
                var deckHasListening by remember(conversation.id) { mutableStateOf(false) }
                var showListenRoom by remember(conversation.id) { mutableStateOf(false) }
                var requestedReadBookId by remember(conversation.id) { mutableStateOf<String?>(null) }
                val showSessionCapsule = showReading || deckHasAny
                val sessionGlass = if (showSessionCapsule && glassPolicy.sessionCapsuleHazeEnabled) {
                    rememberHazeState()
                } else {
                    null
                }
                val useChatInputBlur = glassPolicy.inputAndBarHazeEnabled
                var titleHeightPx by remember { mutableIntStateOf(0) }

                AssistantBackground(
                    setting = setting,
                    modifier = Modifier
                        .optionalHazeSource(hazeState, enabled = useChatInputBlur, zIndex = -2f)
                        .optionalHazeSource(sessionGlass, enabled = sessionGlass != null, zIndex = -1f),
                )

                ChatRoomOverlays(
                    conversationId = conversation.id.toString(),
                    showListenRoom = showListenRoom,
                    onDismissListenRoom = { showListenRoom = false },
                    requestedReadBookId = requestedReadBookId,
                    onDismissReadRoom = { requestedReadBookId = null },
                    inputState = inputState,
                    toaster = toaster,
                )

                Scaffold(
                    topBar = {
                        Column {
                            ChatTopBar(
                                modifier = Modifier.onSizeChanged { titleHeightPx = it.height },
                                settings = setting,
                                conversation = conversation,
                                bigScreen = bigScreen,
                                drawerState = drawerState,
                                previewMode = previewMode,
                                onNewChat = { navigateToChatPage(navController) },
                                onClickMenu = { previewMode = !previewMode },
                                onUpdateTitle = { vm.updateTitle(it) },
                                onConversationSettings = { showConversationSettings = true },
                                showReading = showReading || deckHasReading,
                                compactForListening = deckHasListening || deckHasAny,
                            )
                            SessionFloatingCardDeck(
                                conversation = conversation,
                                glass = sessionGlass,
                                backdropColor = chatBackgroundVisuals.baseColor,
                                onOpenListenRoom = { showListenRoom = true },
                                onOpenReadBook = { requestedReadBookId = it },
                                onActiveFlagsChanged = { hasAny, hasReading, hasListening ->
                                    deckHasAny = hasAny
                                    deckHasReading = hasReading
                                    deckHasListening = hasListening
                                },
                            )
                        }
                    },
                    bottomBar = {
                        Column {
                            key(conversation.id) {
                                MessageQueuePanel(
                                    state = messageQueue,
                                    onRemove = vm::removeQueuedMessage,
                                    onBeginEdit = vm::beginQueuedMessageEdit,
                                    onFinishEdit = vm::finishQueuedMessageEdit,
                                    onPause = vm::pauseMessageQueue,
                                    onResume = vm::resumeMessageQueue,
                                )
                            }
                            ChatInput(
                                state = inputState,
                                loading = loadingJob != null,
                                settings = setting,
                                conversation = conversation,
                                mcpManager = vm.mcpManager,
                                hazeState = hazeState,
                                autoStartVoice = autoStartVoice,
                                onCancelClick = { vm.stopGeneration() },
                                enableSearch = enableWebSearch,
                                onToggleSearch = {
                                    vm.updateSettings(setting, setting.copy(enableWebSearch = it))
                                },
                                onSendClick = {
                                    if (currentChatModel == null) {
                                        toaster.show("请先选择模型", type = ToastType.Error)
                                        return@ChatInput
                                    }
                                    if (inputState.isEditing()) {
                                        if (loadingJob != null) {
                                            toaster.show("请先停止当前回复，再保存历史消息的编辑", type = ToastType.Warning)
                                            return@ChatInput
                                        }
                                        vm.handleMessageEdit(
                                            parts = inputState.getContents(),
                                            messageId = inputState.editingMessage!!,
                                        )
                                    } else {
                                        if (!vm.handleMessageSend(inputState.getContents())) {
                                            toaster.show("消息未发送，输入内容已保留，请稍后重试", type = ToastType.Error)
                                            return@ChatInput
                                        }
                                        scope.launch {
                                            chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                        }
                                    }
                                    inputState.clearInput()
                                },
                                onStickerSend = { imageUri ->
                                    if (currentChatModel == null) {
                                        toaster.show("请先选择模型", type = ToastType.Error)
                                        return@ChatInput
                                    }
                                    if (!vm.handleMessageSend(listOf(UIMessagePart.Image(imageUri)))) {
                                        toaster.show("表情包未能发送，请稍后重试", type = ToastType.Error)
                                        return@ChatInput
                                    }
                                    scope.launch {
                                        chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                    }
                                },
                                onVoiceMessage = { url, duration, transcript, sendAudio ->
                                    if (currentChatModel == null) {
                                        toaster.show("请先选择模型", type = ToastType.Error)
                                        return@ChatInput
                                    }
                                    vm.handleMessageSend(
                                        listOf(recordedVoicePart(url, duration, transcript, sendAudio))
                                    )
                                    scope.launch {
                                        chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                    }
                                },
                                onLongSendClick = {
                                    if (inputState.isEditing()) {
                                        if (loadingJob != null) {
                                            toaster.show("请先停止当前回复，再保存历史消息的编辑", type = ToastType.Warning)
                                            return@ChatInput
                                        }
                                        vm.handleMessageEdit(
                                            parts = inputState.getContents(),
                                            messageId = inputState.editingMessage!!,
                                        )
                                    } else {
                                        if (!vm.handleMessageSend(content = inputState.getContents(), answer = false)) {
                                            toaster.show("消息未发送，输入内容已保留，请稍后重试", type = ToastType.Error)
                                            return@ChatInput
                                        }
                                        scope.launch {
                                            chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                        }
                                    }
                                    inputState.clearInput()
                                },
                                onUpdateChatModel = {
                                    vm.setChatModel(
                                        assistant = setting.getAssistantById(conversation.assistantId) ?: setting.getCurrentAssistant(),
                                        model = it,
                                    )
                                },
                                onUpdateAssistant = { updated ->
                                    setting.assistants.find { it.id == updated.id }?.let { previous ->
                                        vm.updateAssistant(previous, updated)
                                    }
                                },
                                onUpdateSetting = { vm.updateSettings(setting, it) },
                                onUpdateSearchService = { index ->
                                    vm.updateSettings(setting, setting.copy(searchServiceSelected = index))
                                },
                                onCompressContext = { additionalPrompt, targetTokens, keepRecentMessages, mergeWithPrevious, onProgress ->
                                    vm.handleCompressContext(additionalPrompt, targetTokens, keepRecentMessages, mergeWithPrevious, onProgress)
                                },
                            )
                        }
                    },
                    containerColor = Color.Transparent,
                ) { innerPadding ->
                    ChatList(
                        fixedTopInset = if (showSessionCapsule && titleHeightPx > 0) with(density) { titleHeightPx.toDp() } else null,
                        showCompressedHistory = vm.showCompressedHistory,
                        innerPadding = innerPadding,
                        conversation = conversation,
                        reactions = reactions,
                        reactionPresets = reactionPresets,
                        onReact = vm::toggleReaction,
                        onAvatarInteraction = vm::interactWithAvatar,
                        state = chatListState,
                        loading = loadingJob != null,
                        processingStatus = processingStatus,
                        previewMode = previewMode,
                        settings = setting,
                        hazeState = hazeState,
                        errors = errors,
                        onDismissError = onDismissError,
                        onClearAllErrors = onClearAllErrors,
                        onRegenerate = { vm.regenerateAtMessage(it) },
                        onEdit = {
                            inputState.editingMessage = it.id
                            inputState.setContents(it.parts)
                        },
                        onForkMessage = {
                            scope.launch {
                                val fork = vm.forkMessage(message = it)
                                navigateToChatPage(navController, chatId = fork.id)
                            }
                        },
                        onDelete = {
                            if (loadingJob != null) {
                                vm.showDeleteBlockedWhileGeneratingError()
                            } else {
                                vm.deleteMessage(it)
                            }
                        },
                        onDeleteToolCallsFromNodes = { ids -> vm.deleteToolCallsFromNodes(ids) },
                        onUpdateMessage = { newNode ->
                            vm.updateConversation(
                                conversation.copy(
                                    messageNodes = conversation.messageNodes.map { node ->
                                        if (node.id == newNode.id) newNode else node
                                    }
                                )
                            )
                            vm.saveConversationAsync()
                        },
                        onQuote = { quote ->
                            if (!inputState.quoteText(quote)) {
                                toaster.show("请先完成当前消息的编辑", type = ToastType.Warning)
                            }
                        },
                        onClickSuggestion = { suggestion ->
                            inputState.editingMessage = null
                            inputState.setMessageText(suggestion)
                        },
                        onTranslate = { message, locale -> vm.translateMessage(message, locale) },
                        onClearTranslation = { message -> vm.clearTranslationField(message.id) },
                        onJumpToMessage = { index ->
                            conversation.messageNodes.getOrNull(index)?.id?.let { targetId ->
                                onRequestJumpToNode(targetId)
                            }
                            previewMode = false
                        },
                        onJumpToNode = { targetId ->
                            onRequestJumpToNode(targetId)
                            previewMode = false
                        },
                        pendingJumpNodeId = pendingJumpNodeId,
                        onJumpConsumed = onJumpConsumed,
                        onRevealCompressedHistory = { vm.revealCompressedHistoryTemporarily() },
                        onToolApproval = { toolCallId, approved, reason ->
                            vm.handleToolApproval(toolCallId, approved, reason)
                        },
                        onToolAnswer = { toolCallId, answer ->
                            vm.handleToolAnswer(toolCallId, answer)
                        },
                        onToggleFavorite = { node -> vm.toggleMessageFavorite(node) },
                        onConversationSystemPromptChange = { newPrompt ->
                            vm.updateConversation(conversation.copy(customSystemPrompt = newPrompt))
                            vm.saveConversationAsync()
                        },
                    )
                }
                ChatBottomFadeOverlay(Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}
