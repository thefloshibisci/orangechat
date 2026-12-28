package me.rerere.rikkahub.ui.components.message

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.ChatDisplayMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.context.LocalSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ToolSingleImageRenderingUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun imageTool(
        callId: String = "gen-1",
        toolName: String = "generate_image",
        urls: List<String>,
        state: ToolApprovalState = ToolApprovalState.Auto,
    ) = UIMessagePart.Tool(
        toolCallId = callId,
        toolName = toolName,
        input = """{"prompt":"vampire portrait"}""",
        output = listOf(UIMessagePart.Text("Generated ${urls.size} image(s).")) +
            urls.map { UIMessagePart.Image(it) },
        approvalState = state,
    )

    @Test
    fun `grouping splits single-image executed tool into tool bar followed by ToolImageBlock`() {
        val tool = imageTool(urls = listOf("file:///tmp/single.png"))
        val parts = listOf(tool, UIMessagePart.Text("按你给我的外壳构想画出来的。"))
        val blocks = parts.groupMessageParts()

        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is MessagePartBlock.ThinkingBlock)
        val imageBlock = blocks[1] as MessagePartBlock.ToolImageBlock
        assertEquals(0, imageBlock.index)
        assertEquals("file:///tmp/single.png", imageBlock.image.url)
        assertTrue(blocks[2] is MessagePartBlock.ContentBlock)
    }

    @Test
    fun `multi-image, excluded preview tools, and pending or denied calls stay compact`() {
        val multi = imageTool(urls = listOf("file:///tmp/1.png", "file:///tmp/2.png"))
        assertNull(multi.singleDisplayedToolImage())
        assertEquals(1, listOf(multi).groupMessageParts().size)

        val chatImages = imageTool(toolName = "chat_images", urls = listOf("file:///tmp/1.png"))
        assertNull(chatImages.singleDisplayedToolImage())

        val imageHub = imageTool(toolName = "image_hub", urls = listOf("file:///tmp/1.png"))
        assertNull(imageHub.singleDisplayedToolImage())

        val pending = imageTool(urls = listOf("file:///tmp/1.png"), state = ToolApprovalState.Pending)
        assertNull(pending.singleDisplayedToolImage())

        val denied = imageTool(urls = listOf("file:///tmp/1.png"), state = ToolApprovalState.Denied("no"))
        assertNull(denied.singleDisplayedToolImage())

        val approved = imageTool(urls = listOf("file:///tmp/1.png"), state = ToolApprovalState.Approved)
        assertNotNull(approved.singleDisplayedToolImage())
    }

    @Test
    fun `single-image tool renders tool header above and standalone large image below without inline thumbnail`() {
        val tool = imageTool(callId = "single-call", urls = listOf("https://example.com/portrait.png"))
        renderParts(
            parts = listOf(tool, UIMessagePart.Text("画好啦")),
            mode = ChatDisplayMode.STANDARD,
        )

        compose.onNodeWithText("generate_image", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("single_tool_image_0").assertIsDisplayed()
        compose.onNodeWithTag("tool_inline_images_single-call").assertDoesNotExist()
        compose.onNodeWithText("画好啦").assertIsDisplayed()
    }

    @Test
    fun `multi-image tool keeps compact inline row and does not expand to standalone large image`() {
        val tool = imageTool(
            callId = "multi-call",
            urls = listOf("https://example.com/a.png", "https://example.com/b.png"),
        )
        renderParts(
            parts = listOf(tool),
            mode = ChatDisplayMode.STANDARD,
        )

        compose.onNodeWithTag("tool_inline_images_multi-call").assertIsDisplayed()
        compose.onNodeWithTag("single_tool_image_0").assertDoesNotExist()
    }

    @Test
    fun `everyday mode still shows standalone single-image output from tool`() {
        val tool = imageTool(callId = "everyday-call", urls = listOf("https://example.com/everyday.png"))
        renderParts(
            parts = listOf(tool),
            mode = ChatDisplayMode.EVERYDAY,
        )

        compose.onNodeWithTag("single_tool_image_0").assertIsDisplayed()
        compose.onNodeWithTag("tool_inline_images_everyday-call").assertDoesNotExist()
    }

    private fun renderParts(
        parts: List<UIMessagePart>,
        mode: ChatDisplayMode,
    ) {
        val displaySetting = DisplaySetting(chatDisplayMode = mode)
        val settings = Settings(displaySetting = displaySetting)
        compose.setContent {
            KoinApplication(application = { modules(module { single { AppEventBus() } }) }) {
                CompositionLocalProvider(
                    LocalSettings provides settings,
                    LocalDisplaySettings provides displaySetting,
                ) {
                    MaterialTheme {
                        Column {
                            MessagePartsBlock(
                                assistant = null,
                                role = MessageRole.ASSISTANT,
                                model = null,
                                parts = parts,
                                annotations = emptyList(),
                                loading = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
