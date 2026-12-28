package me.rerere.rikkahub.ui.components.message

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import kotlinx.coroutines.flow.MutableStateFlow
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.ChatDisplayMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.service.buildConversationAfterDeleteToolCalls
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.CustomTtsState
import me.rerere.tts.model.PlaybackState
import me.rerere.rikkahub.utils.chatBubbleSegments
import me.rerere.rikkahub.utils.splitIntoQuickMenuSentences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.uuid.Uuid

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AvatarFrameCalibrationAndToolDeleteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `avatar frame offset scales proportionally from 80dp preview to real chat avatar sizes`() {
        assertEquals(-16f, computeScaledAvatarFrameOffsetDp(-16f, 80f), 0.001f)
        assertEquals(-7.2f, computeScaledAvatarFrameOffsetDp(-16f, 36f), 0.001f)
        assertEquals(-6.4f, computeScaledAvatarFrameOffsetDp(-16f, 32f), 0.001f)
        assertEquals(0f, computeScaledAvatarFrameOffsetDp(Float.NaN, 36f), 0.001f)
    }

    @Test
    fun `delete tool calls strips tool parts, preserves text, removes tool-only nodes, and skips compressed nodes`() {
        val compressedNode = MessageNode(
            messages = listOf(
                UIMessage(
                    role = MessageRole.ASSISTANT,
                    parts = listOf(
                        UIMessagePart.Tool("t0", "search_web", "{}", listOf(UIMessagePart.Text("r"))),
                        UIMessagePart.Text("历史"),
                    ),
                )
            )
        )
        val mixedNode = MessageNode(
            messages = listOf(
                UIMessage(
                    role = MessageRole.ASSISTANT,
                    parts = listOf(
                        UIMessagePart.Tool("t1", "generate_image", "{}", listOf(UIMessagePart.Text("ok"))),
                        UIMessagePart.Tool("t2", "get_time_info", "{}", listOf(UIMessagePart.Text("12:00"))),
                        UIMessagePart.Text("保留正文"),
                    ),
                )
            )
        )
        val toolOnlyNode = MessageNode(
            messages = listOf(
                UIMessage(
                    role = MessageRole.ASSISTANT,
                    parts = listOf(
                        UIMessagePart.Tool("t3", "reading_tool", "{}", listOf(UIMessagePart.Text("read"))),
                    ),
                )
            )
        )
        val plainNode = MessageNode(
            messages = listOf(UIMessage.user("普通消息"))
        )
        val conversation = Conversation(
            id = Uuid.random(),
            assistantId = Uuid.random(),
            title = "测试",
            messageNodes = listOf(compressedNode, mixedNode, toolOnlyNode, plainNode),
            compressedMessageNodeIds = setOf(compressedNode.id),
        )

        val (updated, result) = buildConversationAfterDeleteToolCalls(
            conversation = conversation,
            nodeIds = setOf(compressedNode.id, mixedNode.id, toolOnlyNode.id, plainNode.id),
        )
        assertEquals(2, result.affectedMessageCount)
        assertEquals(3, result.removedToolCallCount)
        // Compressed node stays untouched; tool-only node is removed cleanly
        assertEquals(3, updated.messageNodes.size)
        assertEquals(1, updated.messageNodes[0].currentMessage.parts.count { it is UIMessagePart.Tool })
        assertEquals(listOf(UIMessagePart.Text("保留正文")), updated.messageNodes[1].currentMessage.parts)
        assertEquals(plainNode.id, updated.messageNodes[2].id)
    }

    @Test
    fun `sentence splitter and quote segmentation work across standard and everyday modes`() {
        val quoteMsg = "> **南枳**\n> 你好呀\n\n我回来啦"
        assertEquals(listOf(quoteMsg), quoteMsg.chatBubbleSegments(ChatDisplayMode.STANDARD, splitByLine = true))
        assertEquals(listOf(quoteMsg), quoteMsg.chatBubbleSegments(ChatDisplayMode.EVERYDAY, splitByLine = false))

        val sentences = "第一句。第二句！第三句？".splitIntoQuickMenuSentences()
        assertEquals(listOf("第一句。", "第二句！", "第三句？"), sentences)
    }

    @Test
    fun `standard mode renders everyday quote card and long press opens quick sentence menu`() {
        var quoted = ""
        val display = DisplaySetting(chatDisplayMode = ChatDisplayMode.STANDARD, showAssistantBubble = true)
        val node = MessageNode(
            messages = listOf(
                UIMessage(
                    role = MessageRole.ASSISTANT,
                    parts = listOf(UIMessagePart.Text("> **严谨**\n> 记得吃晚饭\n\n好呀，马上吃！")),
                )
            )
        )
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalDisplaySettings provides display,
                    LocalSettings provides Settings(displaySetting = display),
                    LocalNavController provides Navigator(mutableListOf()),
                    LocalTTSState provides remember { NoopTtsState() },
                ) {
                    ChatMessage(
                        node = node,
                        onFork = {},
                        onRegenerate = {},
                        onEdit = {},
                        onShare = {},
                        onDelete = {},
                        onUpdate = {},
                        onQuote = { quoted = it },
                        onReact = { _, _ -> },
                    )
                }
            }
        }

        // Standard mode renders the Everyday-style BubbleQuoteCard
        compose.onNodeWithText("严谨").assertIsDisplayed()
        compose.onNodeWithText("记得吃晚饭").assertIsDisplayed()
        compose.onNodeWithText("好呀，马上吃！").assertIsDisplayed()

        // Long press opens the quick sentence menu with Copy, Quote, Edit, React
        compose.onNodeWithText("好呀，马上吃！").performTouchInput { longClick() }
        compose.onNodeWithTag("segment_long_press_sheet").assertIsDisplayed()
        compose.onNodeWithText("复制").assertIsDisplayed()
        compose.onNodeWithText("引用").assertIsDisplayed()
        compose.onNodeWithText("编辑").assertIsDisplayed()
        compose.onNodeWithText("贴表情").assertIsDisplayed()

        compose.onNodeWithText("引用").performClick()
        compose.runOnIdle {
            assertTrue(quoted.contains("好呀，马上吃！"))
        }
    }

    @Test
    fun `message actions sheet replaces reaction item with delete tool calls`() {
        var triggered = false
        compose.setContent {
            MaterialTheme {
                ChatMessageActionsSheet(
                    message = UIMessage.assistant("hello"),
                    model = null,
                    onDelete = {},
                    onEdit = {},
                    onShare = {},
                    onDeleteToolCalls = { triggered = true },
                    onFork = {},
                    onSelectAndCopy = {},
                    onWebViewPreview = {},
                    onDismissRequest = {},
                )
            }
        }
        compose.onNodeWithText("贴表情").assertDoesNotExist()
        compose.onNodeWithText("删除工具调用记录").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(triggered) }
    }

    private class NoopTtsState : CustomTtsState {
        override val isAvailable = MutableStateFlow(false)
        override val isSpeaking = MutableStateFlow(false)
        override val error = MutableStateFlow<String?>(null)
        override val currentChunk = MutableStateFlow(0)
        override val totalChunks = MutableStateFlow(0)
        override val playbackState = MutableStateFlow(PlaybackState())
        override fun speak(text: String, flushCalled: Boolean) = Unit
        override fun stop() = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun skipNext() = Unit
        override fun fastForward(ms: Long) = Unit
        override fun setSpeed(speed: Float) = Unit
        override fun cleanup() = Unit
        override fun enqueueText(text: String) = Unit
        override suspend fun awaitCompletion() = Unit
    }
}
