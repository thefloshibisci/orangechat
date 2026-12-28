package me.rerere.rikkahub.ui.pages.chat

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.dokar.sonner.rememberToasterState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.ConversationSummary
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.CustomTtsState
import me.rerere.tts.model.PlaybackState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.uuid.Uuid

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w360dp-h640dp-xxhdpi")
class ChatJumpTargetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun node(role: MessageRole, text: String): MessageNode =
        MessageNode.of(UIMessage(role = role, parts = listOf(UIMessagePart.Text(text))))

    @Test
    fun resolveJumpDisplayIndexAccountsForHiddenSkipAndProactiveNodes() {
        val n0 = node(MessageRole.USER, "你好")
        val skip = node(MessageRole.ASSISTANT, "[SKIP]")
        val proactive = node(MessageRole.USER, "[主动消息上下文] 定时触发")
        val target = node(MessageRole.ASSISTANT, "要找的关键消息")
        val n4 = node(MessageRole.USER, "后续回复")
        val conversation = Conversation(
            assistantId = Uuid.random(),
            messageNodes = listOf(n0, skip, proactive, target, n4),
        )

        val displayNodes = computeChatDisplayListData(conversation, showCompressedHistory = false).displayNodes
        assertEquals(listOf(n0.id, target.id, n4.id), displayNodes.map { it.id })
        assertEquals(1, resolveJumpDisplayIndex(conversation, displayNodes, target.id))
    }

    @Test
    fun resolveJumpDisplayIndexMapsCompressedNodeWhenRevealed() {
        val nodes = (0 until 12).map { idx ->
            node(if (idx % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT, "消息 #$idx")
        }
        val compressedIds = nodes.take(6).map { it.id }.toSet()
        val conversation = Conversation(
            assistantId = Uuid.random(),
            messageNodes = nodes,
            compressionSummaries = listOf(ConversationSummary(text = "早期对话摘要")),
            compressedMessageNodeIds = compressedIds,
        )

        val hiddenDisplay = computeChatDisplayListData(conversation, showCompressedHistory = false).displayNodes
        assertEquals(6, hiddenDisplay.size)
        assertTrue(hiddenDisplay.none { it.id == nodes[2].id })

        val revealedDisplay = computeChatDisplayListData(conversation, showCompressedHistory = true).displayNodes
        assertEquals(12, revealedDisplay.size)
        assertEquals(2, resolveJumpDisplayIndex(conversation, revealedDisplay, nodes[2].id))
    }

    @Test
    fun previewClickAndSearchJumpScrollToExactRenderedMessageIndex() {
        val nodes = buildList {
            for (i in 0 until 24) {
                add(node(MessageRole.USER, "第 $i 条用户消息 " + "内容填充 ".repeat(12)))
                if (i % 3 == 0) {
                    add(node(MessageRole.ASSISTANT, "[SKIP]"))
                }
                add(node(MessageRole.ASSISTANT, "第 $i 条助手回复 " + "详细说明 ".repeat(12)))
            }
        }
        val targetNode = nodes.first { it.currentMessage.toText().startsWith("第 18 条助手回复") }
        val conversation = Conversation(
            assistantId = Uuid.random(),
            messageNodes = nodes,
            compressionSummaries = listOf(ConversationSummary(text = "早期对话摘要")),
            compressedMessageNodeIds = nodes.take(10).map { it.id }.toSet(),
        )
        val expectedVisibleDisplay = computeChatDisplayListData(conversation, showCompressedHistory = false).displayNodes
        val expectedVisibleIndex = resolveJumpDisplayIndex(conversation, expectedVisibleDisplay, targetNode.id)
        assertTrue(expectedVisibleIndex > 10)

        var previewMode by mutableStateOf(true)
        var showCompressed by mutableStateOf(false)
        var pendingJump by mutableStateOf<Uuid?>(null)
        lateinit var listState: LazyListState
        val settings = Settings(displaySetting = DisplaySetting())
        val context = RuntimeEnvironment.getApplication()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val appScope = AppScope()
        val files = FilesManager(context, FilesRepository(database.managedFileDao()), appScope)
        val eventBus = AppEventBus()
        val isolatedKoin = koinApplication {
            modules(module {
                single { files }
                single { eventBus }
            })
        }

        try {
        compose.setContent {
            KoinIsolatedContext(isolatedKoin) {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalDisplaySettings provides settings.displaySetting,
                    LocalSettings provides settings,
                    LocalNavController provides Navigator(mutableListOf()),
                    LocalTTSState provides remember { NoopTtsState() },
                    LocalToaster provides rememberToasterState(),
                ) {
                    val state = rememberLazyListState()
                    listState = state
                    ChatList(
                        modifier = Modifier.fillMaxSize(),
                        showCompressedHistory = showCompressed,
                        innerPadding = PaddingValues(0.dp),
                        conversation = conversation,
                        state = state,
                        loading = false,
                        previewMode = previewMode,
                        settings = settings,
                        hazeState = rememberHazeState(),
                        onJumpToNode = { id ->
                            pendingJump = id
                            previewMode = false
                        },
                        pendingJumpNodeId = pendingJump,
                        onJumpConsumed = { pendingJump = null },
                        onRevealCompressedHistory = { showCompressed = true },
                    )
                }
            }
            }
        }

        // 1) Simulate preview mode jump: scroll to an item in ChatListPreview, click it, and verify ChatListNormal lands on it.
        compose.onNode(hasScrollToIndexAction())
            .performScrollToNode(hasText("第 18 条助手回复", substring = true))
        compose.onNodeWithText("第 18 条助手回复", substring = true).performClick()
        compose.waitForIdle()
        try {
            compose.waitUntil(5_000) { !previewMode && pendingJump == null }
        } catch (e: Throwable) {
            val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString() }.getOrElse { it.toString() }
            throw AssertionError(
                "Preview jump timed out: previewMode=$previewMode pendingJump=$pendingJump " +
                    "expectedVisibleIndex=$expectedVisibleIndex totalItems=${listState.layoutInfo.totalItemsCount} " +
                    "firstVisible=${listState.firstVisibleItemIndex}\nTREE:\n$tree",
                e,
            )
        }
        compose.waitForIdle()
        val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
        assertTrue(
            "Expected target index $expectedVisibleIndex to be visible after preview jump, visible=$visibleIndices",
            expectedVisibleIndex in visibleIndices,
        )

        // 2) Simulate global search jump into compressed history: reveals originals & lands without anchor overwrite.
        val compressedTarget = nodes[3]
        val expectedRevealedDisplay = computeChatDisplayListData(conversation, showCompressedHistory = true).displayNodes
        val expectedRevealedIndex = resolveJumpDisplayIndex(conversation, expectedRevealedDisplay, compressedTarget.id)
        compose.runOnIdle { pendingJump = compressedTarget.id }
        try {
            compose.waitUntil(10_000) { showCompressed && pendingJump == null }
        } catch (e: Throwable) {
            throw AssertionError(
                "Search jump timed out: showCompressed=$showCompressed pendingJump=$pendingJump " +
                    "expectedRevealedIndex=$expectedRevealedIndex totalItems=${listState.layoutInfo.totalItemsCount} " +
                    "firstVisible=${listState.firstVisibleItemIndex}",
                e,
            )
        }
        compose.waitForIdle()
        val revealedVisibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
        assertTrue(
            "Expected compressed search target $expectedRevealedIndex to be visible, visible=$revealedVisibleIndices",
            expectedRevealedIndex in revealedVisibleIndices,
        )
        } finally {
            appScope.coroutineContext[Job]?.cancel()
            compose.waitForIdle()
            compose.activityRule.scenario.close()
            isolatedKoin.close()
            database.close()
        }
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
