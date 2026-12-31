package me.rerere.rikkahub.data.service

import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.executionCheckpointState
import me.rerere.rikkahub.data.ai.tools.ToolNaming
import me.rerere.rikkahub.data.datastore.Settings
import java.time.ZoneId
import kotlin.uuid.Uuid

/** Share only a deliberately selected postcard already returned by this wake's authorized service. */
internal fun proactivePostcardImages(
    messages: List<UIMessage>,
    runMessageIds: Set<Uuid>,
    decision: ProactiveDecision,
    selectedServerId: String?,
    currentSettings: Settings,
    assistantId: Uuid,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<UIMessagePart.Image> {
    if (!decision.shouldSend || decision.silentActivity || !decision.sharePostcard || decision.message.isBlank()) return emptyList()
    val serverId = selectedServerId?.let { runCatching { Uuid.parse(it) }.getOrNull() } ?: return emptyList()
    if (authorizedProactiveMcpTool(currentSettings, assistantId, serverId, "get_postcard_image", now, zone) == null) return emptyList()
    val names = ToolNaming.legacyMcpToolNames(serverId, "get_postcard_image") +
        ToolNaming.buildMcpToolName(serverId, "get_postcard_image")
    return messages.asSequence().filter { it.id in runMessageIds }.flatMap { it.getTools() }
        .filter { it.toolName in names && it.isExecuted && it.executionCheckpointState == "completed" }
        .flatMap { it.output.filterIsInstance<UIMessagePart.Image>() }
        .filter { it.url.isNotBlank() }.distinctBy { it.url }.take(4).toList()
}
