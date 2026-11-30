package me.rerere.rikkahub.workflow

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.ToolNaming
import me.rerere.rikkahub.workflow.execution.WorkflowActionRunner
import me.rerere.rikkahub.workflow.model.WorkflowAction
import me.rerere.rikkahub.workflow.model.WorkflowStepRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class WorkflowActionRunnerTest {
    private val args = JsonObject(emptyMap())

    @Test
    fun successfulStepsExposeOrderedProgress() = runBlocking {
        val progress = mutableListOf<List<WorkflowStepRun>>()
        val result = WorkflowActionRunner().run(
            listOf(WorkflowAction("first", args), WorkflowAction("second", args)),
            listOf(tool("first", "one"), tool("second", "two")),
        ) { progress += it }

        assertTrue(result.success)
        assertEquals(listOf("SUCCESS", "SUCCESS"), result.steps.map { it.status })
        assertEquals(listOf("RUNNING", "PENDING"), progress[1].map { it.status })
        assertEquals("one", result.steps[0].outputSummary)
    }

    @Test
    fun structuredFailureStopsLaterSideEffects() = runBlocking {
        var laterCalled = false
        val result = WorkflowActionRunner().run(
            listOf(WorkflowAction("first", args), WorkflowAction("second", args)),
            listOf(
                tool("first", "{\"ok\":false,\"error\":\"permission denied\"}"),
                Tool(name = "second", description = "") {
                    laterCalled = true
                    emptyList()
                },
            ),
        )

        assertFalse(result.success)
        assertFalse(laterCalled)
        assertEquals(listOf("FAILED", "SKIPPED"), result.steps.map { it.status })
        assertEquals("permission denied", result.steps[0].errorMessage)
    }

    @Test
    fun workspaceCommandFailureKeepsMachineInHistoryAndRunSummary() = runBlocking {
        val machine = "腾讯云 · ubuntu@example.invalid:22"
        val metadata = buildJsonObject { put("machine", machine); put("workspace_id", "remote-id") }
        for (error in listOf("Command exited with code 2", "Command timed out")) {
            var laterCalled = false
            val result = WorkflowActionRunner().run(
                listOf(WorkflowAction("workspace_shell", args), WorkflowAction("second", args)),
                listOf(
                    Tool(name = "workspace_shell", description = "") {
                        listOf(
                            UIMessagePart.Text(machine).apply { this.metadata = metadata },
                            UIMessagePart.Text(buildJsonObject { put("ok", false); put("error", error) }.toString())
                                .apply { this.metadata = metadata },
                        )
                    },
                    Tool(name = "second", description = "") {
                        laterCalled = true
                        emptyList()
                    },
                ),
            )

            assertFalse(result.success)
            assertFalse(laterCalled)
            assertEquals(listOf("FAILED", "SKIPPED"), result.steps.map { it.status })
            assertEquals("$machine\n$error", result.steps.first().errorMessage)
            assertTrue(result.error.orEmpty().contains(machine))
            assertTrue(result.summary.contains(machine))
        }
    }

    @Test
    fun cancellationIsRethrown() = runBlocking {
        var cancelled = false
        try {
            WorkflowActionRunner().run(
                listOf(WorkflowAction("cancel", args)),
                listOf(Tool(name = "cancel", description = "") { throw CancellationException("cancel") }),
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun bothSavedToolNamesResolveWhenUnique() = runBlocking {
        val pluginId = "com.example.plugin"
        val currentName = ToolNaming.buildPluginToolName(pluginId, "old.tool")
        var calls = 0

        val result = WorkflowActionRunner().run(
            listOf(WorkflowAction("plg_17b2bc44_old.tool", args), WorkflowAction("plg_17b2bc44_old_tool", args)),
            listOf(
                Tool(
                    name = currentName,
                    description = "",
                    legacyNames = ToolNaming.legacyPluginToolNames(pluginId, "old.tool"),
                ) {
                    calls++
                    emptyList()
                },
            ),
        )

        assertTrue(result.success)
        assertEquals(2, calls)
    }

    @Test
    fun longToolNamesKeepBothHistoricalEncodings() {
        val rawName = "a".repeat(48) + ".ending"
        val normalized = "a".repeat(48) + "_en"
        val serverId = Uuid.parse("00000000-0000-0000-0000-000000000001")
        assertEquals(
            setOf("mcp_552c5041_$rawName", "mcp_552c5041_$normalized"),
            ToolNaming.legacyMcpToolNames(serverId, rawName),
        )
        assertEquals(
            setOf("plg_17b2bc44_$rawName", "plg_17b2bc44_$normalized"),
            ToolNaming.legacyPluginToolNames("com.example.plugin", rawName),
        )
    }

    @Test
    fun ambiguousLegacyToolAliasDoesNotPickAnArbitraryTool() = runBlocking {
        val pluginId = "com.example.plugin"
        var invoked = false
        val tools = listOf("a.b", "a/b").map { originalName ->
            Tool(
                name = ToolNaming.buildPluginToolName(pluginId, originalName),
                description = "",
                legacyNames = ToolNaming.legacyPluginToolNames(pluginId, originalName),
            ) {
                invoked = true
                emptyList()
            }
        }

        val result = WorkflowActionRunner().run(
            listOf(WorkflowAction("plg_17b2bc44_a_b", args)),
            tools,
        )

        assertFalse(result.success)
        assertFalse(invoked)
        assertEquals("找不到工具", result.steps.single().errorMessage)
    }

    private fun tool(name: String, text: String) = Tool(name = name, description = "") {
        listOf(UIMessagePart.Text(text))
    }
}
