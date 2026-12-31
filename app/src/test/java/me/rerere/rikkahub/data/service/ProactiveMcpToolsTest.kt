package me.rerere.rikkahub.data.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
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

class ProactiveMcpToolsTest {
    private val serverId = Uuid.random()
    private val otherId = Uuid.random()
    private val assistant = Assistant(mcpServers = setOf(serverId, otherId))
    private val tool = McpTool(name = "travel_status")
    private val server = McpServerConfig.StreamableHTTPServer(
        id = serverId,
        commonOptions = McpCommonOptions(name = "乌有乡", tools = listOf(tool)),
        url = "https://example.invalid/mcp",
    )
    private val settings = Settings(
        forceConfirmToolCalls = false,
        assistants = listOf(assistant),
        mcpServers = listOf(server, server.copy(id = otherId)),
        proactiveMessageSetting = ProactiveMessageSetting(enabled = true, backgroundMcpServerId = serverId.toString()),
    )
    private val day = Instant.parse("2026-12-31T04:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun permitted(value: Settings = settings, now: Long = day) =
        authorizedProactiveMcpTool(value, assistant.id, serverId, tool.name, now, zone)

    @Test fun `old settings do not authorize any background service`() {
        val migrated = Json.decodeFromString<ProactiveMessageSetting>("""{"enabled":true}""")
        assertNull(migrated.backgroundMcpServerId)
        assertNull(permitted(settings.copy(proactiveMessageSetting = migrated)))
    }

    @Test fun `authorization intersects selected service assistant membership enabled tool and quiet hours`() {
        assertNotNull(permitted())
        assertNull(authorizedProactiveMcpTool(settings, assistant.id, otherId, tool.name, day, zone))
        assertNull(permitted(settings.copy(assistants = listOf(assistant.copy(mcpServers = emptySet())))))
        assertNull(permitted(settings.copy(assistants = emptyList())))
        assertNull(permitted(settings.copy(mcpServers = emptyList())))
        assertNull(permitted(settings.copy(mcpServers = listOf(server.copy(commonOptions = server.commonOptions.copy(enable = false))))))
        assertNull(permitted(settings.copy(mcpServers = listOf(server.copy(commonOptions = server.commonOptions.copy(tools = listOf(tool.copy(enable = false))))))))
        assertNull(permitted(now = Instant.parse("2026-12-31T18:00:00Z").toEpochMilli()))
        assertNull(permitted(settings.copy(proactiveMessageSetting = settings.proactiveMessageSetting.copy(enabled = false))))
        assertNull(permitted(settings.copy(proactiveMessageSetting = settings.proactiveMessageSetting.copy(
            globalPolicy = settings.proactiveMessageSetting.globalPolicy.copy(paused = true),
        ))))
    }

    @Test fun `foreground approval policy remains effective`() {
        val sensitive = settings.copy(mcpServers = listOf(server.copy(commonOptions = server.commonOptions.copy(
            tools = listOf(tool.copy(needsApproval = true)),
        ))))
        assertNull(permitted(sensitive))
        assertNull(permitted(settings.copy(forceConfirmToolCalls = true)))
        assertNotNull(permitted(sensitive.copy(autoApproveAllTools = true)))
    }

    @Test fun `selected wrapper calls exact server and preserves result then rejects live revocation`() = runBlocking {
        var latest = settings
        var calls = 0
        val result = listOf(UIMessagePart.Text("""{"data":{"travel":{"phase":"transit","transit":{"id":"t1","arrives_at":"2027-01-01T10:00:00+08:00"}}}}"""))
        val tools = buildProactiveMcpTools(settings, assistant.id, listOf(serverId to tool, otherId to tool),
            currentSettings = { latest },
            call = { id, name, args ->
                assertEquals(serverId, id)
                assertEquals("travel_status", name)
                assertEquals(JsonObject(emptyMap()), args)
                calls++
                result
            }, now = { day }, zone = zone,
        )
        assertEquals(listOf(ToolNaming.buildMcpToolName(serverId, tool.name)), tools.map { it.name })
        assertEquals(result, tools.single().execute(JsonObject(emptyMap())))
        val revocations = listOf(
            settings.copy(proactiveMessageSetting = settings.proactiveMessageSetting.copy(backgroundMcpServerId = null)),
            settings.copy(mcpServers = listOf(server.copy(commonOptions = server.commonOptions.copy(tools = listOf(tool.copy(enable = false)))))),
            settings.copy(assistants = listOf(assistant.copy(mcpServers = emptySet()))),
            settings.copy(forceConfirmToolCalls = true),
        )
        for (revoked in revocations) {
            latest = revoked
            try {
                tools.single().execute(JsonObject(emptyMap()))
                fail("Revoked tool must not execute")
            } catch (_: IllegalStateException) { }
        }
        assertEquals(1, calls)
    }

    @Test fun `cancellation prevents call`() = runBlocking {
        var called = false
        val built = buildProactiveMcpTools(settings, assistant.id, listOf(serverId to tool), { settings },
            { _, _, _ -> called = true; emptyList() }, { day }, zone)
        try {
            withContext(Job().apply { cancel() }) { built.single().execute(JsonObject(emptyMap())) }
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
        assertFalse(called)
    }

    @Test fun `full tier cannot leak other MCP or plugin tools and uses guarded selected wrapper`() {
        fun fake(name: String) = Tool(name = name, description = "", execute = { emptyList() })
        val name = ToolNaming.buildMcpToolName(serverId, tool.name)
        val guarded = fake(name)
        val selected = selectProactiveTools(listOf(fake(name), fake("mcp_other_walk"), fake("plg_anything"),
            fake("generate_image"), fake("text_to_speech"), fake("schedule_proactive_wakeup")), listOf(guarded))
        assertEquals(listOf("schedule_proactive_wakeup", name), selected.map { it.name })
        assertSame(guarded, selected.last())
        assertEquals(listOf(guarded), selectProactiveTools(emptyList(), listOf(guarded)))
    }

    @Test fun `action budget limits batched calls not only rounds`() {
        val budget = ProactiveToolActionBudget()
        val executed = (1..20).filter { budget.tryAcquire() }
        assertEquals((1..8).toList(), executed)
        assertTrue(budget.exhausted)
        assertFalse(budget.tryAcquire())
    }

    @Test fun `existing silent and contact decisions remain distinct`() {
        val silent = parseProactiveDecision("[NOTE:查看了抵达状态，仍在途中]\n[PASS]", false)
        assertFalse(silent.shouldSend)
        assertEquals("查看了抵达状态，仍在途中", silent.activityNote)
        assertTrue(parseProactiveDecision("我到海边了，寄张明信片给你。", false).shouldSend)
    }
}
