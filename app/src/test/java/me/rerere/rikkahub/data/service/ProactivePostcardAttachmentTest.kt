package me.rerere.rikkahub.data.service

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.withExecutionCheckpoint
import me.rerere.rikkahub.data.ai.mcp.McpCommonOptions
import me.rerere.rikkahub.data.ai.mcp.McpServerConfig
import me.rerere.rikkahub.data.ai.mcp.McpTool
import me.rerere.rikkahub.data.ai.tools.ToolNaming
import me.rerere.rikkahub.data.datastore.ProactiveMessageSetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.uuid.Uuid

class ProactivePostcardAttachmentTest {
    private val serverId = Uuid.random()
    private val assistant = Assistant(mcpServers = setOf(serverId))
    private val settings = Settings(
        forceConfirmToolCalls = false,
        assistants = listOf(assistant),
        proactiveMessageSetting = ProactiveMessageSetting(enabled = true, backgroundMcpServerId = serverId.toString()),
        mcpServers = listOf(McpServerConfig.StreamableHTTPServer(id = serverId,
            commonOptions = McpCommonOptions(tools = listOf(McpTool(name = "get_postcard_image"))),
            url = "https://example.invalid/mcp")),
    )
    private val postcard = UIMessagePart.Image("file:///app/cache/postcard.png")
    private val decision get() = parseProactiveDecision("[POSTCARD]\n[CONTACT] 把海边这张寄给你。", false)
    private fun receipt(server: Uuid = serverId, name: String = "get_postcard_image", status: String = "completed",
                        output: List<UIMessagePart> = listOf(postcard)) = UIMessage(role = MessageRole.ASSISTANT,
        parts = listOf(UIMessagePart.Tool("postcard-call", ToolNaming.buildMcpToolName(server, name),
            """{"card_id":42}""", output = output).withExecutionCheckpoint(status)))
    private fun images(messages: List<UIMessage>, allowedIds: Set<Uuid> = messages.map { it.id }.toSet(),
                       choose: ProactiveDecision = decision, latest: Settings = settings) = proactivePostcardImages(
        messages, allowedIds, choose, serverId.toString(), latest, assistant.id,
        Instant.parse("2026-12-31T04:00:00Z").toEpochMilli(), ZoneId.of("Asia/Shanghai"))

    @Test fun `explicit contact shares already returned postcard with control markers removed`() {
        assertEquals("把海边这张寄给你。", decision.message)
        assertTrue(decision.sharePostcard)
        assertEquals(listOf(postcard), images(listOf(receipt(output = listOf(postcard, postcard)))))
    }

    @Test fun `silence missing body legacy contact and contact cap cannot share`() {
        listOf("[POSTCARD]\n[SILENT]", "[CONTACT]\n[POSTCARD]", "[POSTCARD]\n一张图片。", "[CONTACT] 一张图片。")
            .forEach { raw ->
                val choice = parseProactiveDecision(raw, "", false, alwaysRespond = true)
                assertFalse(raw, choice.sharePostcard)
                assertTrue(images(listOf(receipt()), choose = choice).isEmpty())
            }
        assertTrue(images(listOf(receipt()), choose = limitProactiveContact(decision, false)).isEmpty())
    }

    @Test fun `other services tools history and unfinished returns cannot attach images`() {
        val history = receipt()
        val calls = listOf(receipt(server = Uuid.random()), receipt(name = "activity_history"),
            receipt(name = "generate_image"), receipt(status = "failed"), receipt(status = "started"),
            receipt(output = listOf(UIMessagePart.Text("no image"))))
        assertTrue(images(calls + history, calls.map { it.id }.toSet()).isEmpty())
    }

    @Test fun `revoked current authorization prevents sharing an earlier postcard receipt`() {
        val revoked = settings.copy(proactiveMessageSetting = settings.proactiveMessageSetting.copy(backgroundMcpServerId = null))
        assertTrue(images(listOf(receipt()), latest = revoked).isEmpty())
        assertTrue(images(listOf(receipt()), latest = settings.copy(forceConfirmToolCalls = true)).isEmpty())
    }

    @Test fun `quoted inline marker is not a request to share a postcard`() {
        val choice = parseProactiveDecision("[CONTACT] 这个字样 [POSTCARD] 只是说明。", false)
        assertFalse(choice.sharePostcard)
        assertTrue(images(listOf(receipt()), choose = choice).isEmpty())
    }
}
