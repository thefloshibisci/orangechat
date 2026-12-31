package me.rerere.rikkahub.data.ai.tools

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.withExecutionCheckpoint
import me.rerere.rikkahub.data.service.ProactiveRunArchive
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ProactiveHistoryToolsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun reset() { File(context.filesDir, "proactive_run_archive_v1").deleteRecursively() }

    @Test fun `history tool reads silent complete process without executing actions`() = runBlocking {
        val archive = ProactiveRunArchive(context, "bear", "home")
        archive.recordTool("trip", UIMessagePart.Tool("look", "look_around", "{}",
            output = listOf(UIMessagePart.Text("海面出现了海豚。"))).withExecutionCheckpoint("completed"))
        archive.finish("trip", "silent", "没有发消息")
        val tool = buildProactiveHistoryTools(context, "bear", "home").single()
        assertEquals("activity_history", tool.name)
        assertFalse(tool.needsApproval)
        val before = File(context.filesDir, "proactive_run_archive_v1").listFiles()!!.single().readBytes()
        val listed = Json.parseToJsonElement(tool.execute(buildJsonObject { put("action", "list") })
            .filterIsInstance<UIMessagePart.Text>().single().text).jsonObject
        assertEquals("trip", listed.getValue("runs").jsonArray.single().jsonObject.getValue("run_id").jsonPrimitive.content)
        val detail = tool.execute(buildJsonObject { put("action", "detail"); put("run_id", "trip") })
            .filterIsInstance<UIMessagePart.Text>().single().text
        assertTrue(detail.contains("海豚"))
        assertArrayEquals(before, File(context.filesDir, "proactive_run_archive_v1").listFiles()!!.single().readBytes())
    }

    @Test fun `tool cannot select another conversation or unbounded response`() = runBlocking {
        val tool = buildProactiveHistoryTools(context, "bear", "home").single()
        val invalid = listOf(
            buildJsonObject { put("action", "list"); put("conversation_id", "other") },
            buildJsonObject { put("action", "list"); put("limit", 100) },
            buildJsonObject { put("action", "list"); put("limit", "10") },
            buildJsonObject { put("action", "detail"); put("run_id", "trip"); put("limit", 16001) },
            buildJsonObject { put("action", "detail"); put("run_id", "trip"); put("offset", -1) },
            buildJsonObject { put("action", "delete"); put("run_id", "trip") },
        )
        for (args in invalid) assertTrue(args.toString(), runCatching { tool.execute(args) }.isFailure)
        val other = ProactiveRunArchive(context, "bear", "other")
        other.finish("trip", "silent", "另一会话的内容")
        val output = tool.execute(buildJsonObject { put("action", "detail"); put("run_id", "trip") })
            .filterIsInstance<UIMessagePart.Text>().single().text
        assertTrue(output.contains("run_not_found_in_this_conversation"))
        assertFalse(output.contains("另一会话"))
    }
}
