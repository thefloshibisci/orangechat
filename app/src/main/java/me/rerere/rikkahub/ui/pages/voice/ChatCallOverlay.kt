package me.rerere.rikkahub.ui.pages.voice

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.interaction.ChatInteraction
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.service.respondChatInteraction
import me.rerere.rikkahub.ui.components.ui.permission.PermissionRecordAudio
import me.rerere.rikkahub.ui.components.ui.permission.rememberPermissionState
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.rikkahub.ui.context.LocalToaster
import kotlin.uuid.Uuid

internal data class ChatCallOverlayTarget(
    val activeConversationId: String?,
    val pending: ChatInteraction?,
) {
    val targetId: String? get() = activeConversationId ?: pending?.conversationId
    val incoming: Boolean get() = activeConversationId == null && pending != null
}

/** Shared call discovery for the legacy overlay and the unified session deck. */
@Composable
internal fun rememberChatCallOverlayTarget(conversation: Conversation): ChatCallOverlayTarget {
    val service: ChatService = org.koin.compose.koinInject()
    val activeId by VoiceCallService.activeConversationId.collectAsStateWithLifecycle()
    val rememberedInvite by service.pendingIncomingCall.collectAsStateWithLifecycle()
    val localInvite = conversation.currentMessages.flatMap { it.annotations }
        .filterIsInstance<ChatInteraction>()
        .lastOrNull {
            it.kind == "call" && it.actor == "assistant" && it.status == "pending" &&
                it.conversationId == conversation.id.toString()
        }
    // Persisted card state is authoritative when this conversation is visible.
    val pending = if (rememberedInvite?.conversationId == conversation.id.toString()) {
        localInvite
    } else {
        rememberedInvite ?: localInvite
    }
    return remember(activeId, pending) { ChatCallOverlayTarget(activeId, pending) }
}

@Composable
internal fun ChatCallOverlay(
    conversation: Conversation,
    glass: HazeState? = null,
    inDeck: Boolean = false,
) {
    val service: ChatService = org.koin.compose.koinInject()
    val settings = LocalSettings.current
    val nav = LocalNavController.current
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val tts = LocalTTSState.current
    val permission = rememberPermissionState(PermissionRecordAudio)
    val scope = rememberCoroutineScope()
    val callTarget = rememberChatCallOverlayTarget(conversation)
    val targetId = callTarget.targetId ?: return
    val pending = callTarget.pending
    val targetUuid = runCatching { Uuid.parse(targetId) }.getOrNull() ?: return
    val target by remember(targetUuid) { service.getConversationFlow(targetUuid) }.collectAsStateWithLifecycle()
    LaunchedEffect(targetUuid) { service.initializeConversation(targetUuid, updateSelectedAssistant = false) }
    val assistant = settings.getAssistantById(target.assistantId)
    var busy by remember(targetId, pending?.id) { mutableStateOf(false) }
    fun respond(action: String) {
        val card = pending ?: return
        if (busy) return
        if (action == "accept" && !permission.allRequiredPermissionsGranted) {
            permission.requestPermissions()
            return
        }
        busy = true
        scope.launch {
            try {
                val result = service.respondChatInteraction(targetUuid, card.id, "user", action)
                if (action == "accept" && result.status == "connecting") {
                    tts.stop()
                    VoiceCallService.start(context, targetId)
                    nav.navigate(Screen.VoiceCall(targetId)) { launchSingleTop = true }
                } else if (action == "decline" && result.status == "declined") {
                    service.notifyVoiceCallDeclined(targetUuid)
                }
            } catch (e: Exception) {
                toaster.show(e.message ?: "Call operation failed")
            } finally {
                busy = false
            }
        }
    }
    FloatingCallPill(
        theme = assistant?.chatInteractionTheme ?: pending?.theme ?: "ice",
        name = assistant?.name?.ifBlank { "\u5BF9\u65B9" } ?: "\u5BF9\u65B9",
        incoming = callTarget.incoming,
        busy = busy,
        onAccept = { respond("accept") },
        onOpen = {
            val destination = when {
                callTarget.activeConversationId != null && VoiceCallService.isVideoCall() -> Screen.VideoCall(targetId)
                callTarget.activeConversationId != null -> Screen.VoiceCall(targetId)
                else -> Screen.IncomingCall(targetId, pending?.id)
            }
            nav.navigate(destination) { launchSingleTop = true }
        },
        onEnd = { if (callTarget.activeConversationId != null) VoiceCallService.stop(context) else respond("decline") },
        glass = glass,
        inDeck = inDeck,
    )
}
