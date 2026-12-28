package me.rerere.rikkahub.ui.pages.gongdu

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.reading.*
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.ui.components.message.ReadExcerptCard
import me.rerere.rikkahub.ui.components.message.formatReadShareTitle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID
import kotlin.uuid.Uuid

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w375dp-h812dp-xxhdpi")
class GongduPolishBatchUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val temporary = TemporaryFolder()

    private val book = ReadBook(
        id = "d".repeat(64),
        title = "《灾难降临，我有塔防系统》",
        author = "寒--",
        format = "txt",
        chapters = listOf(
            ReadChapter(
                "第1章 醒来",
                listOf(
                    "简鱼醒来后看向四周的眼神略显迷茫。",
                    "她下意识摸了摸手机，发现客厅墙上挂着旧日历。",
                    "窗外的风很安静，像什么都没有发生过。",
                ),
            ),
            ReadChapter("第2章 塔防", listOf("第二章第一段正文。")),
        ),
    )

    @Test
    fun contentsDrawerShowsCoverAndMatchesPinnedAndSelectedChapterDimensions() {
        compose.setContent {
            MaterialTheme {
                ReadTheme(ReadSettings()) {
                    Surface(Modifier.fillMaxSize()) {
                        ReadContents(book, chapter = 0, onSelect = {}, onClose = {})
                    }
                }
            }
        }
        compose.onNodeWithTag("read-contents-cover").assertIsDisplayed()
        compose.onNodeWithText(book.title).assertIsDisplayed()
        val pinned = compose.onNodeWithTag("read-pinned-chapter").fetchSemanticsNode().boundsInRoot
        val selected = compose.onNodeWithTag("read-chapter-0").fetchSemanticsNode().boundsInRoot
        assertEquals("Selected chapter width must match pinned header width", pinned.width, selected.width, 1.5f)
        assertTrue(
            "Selected chapter height (${selected.height}) must not exceed pinned box height (${pinned.height})",
            selected.height <= pinned.height + 1.5f,
        )
    }

    @Test
    fun crossParagraphSelectionSharesMultiParagraphExcerptAndRestoresDragHandlesAndHalfScreenStats() {
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            private val root = temporary.newFolder()
            private val prefix = UUID.randomUUID().toString()
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                super.getSharedPreferences("$prefix-$name", mode)
        }
        val repository = ReadRepository(context)
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val appScope = AppScope()
        val files = FilesManager(context, FilesRepository(database.managedFileDao()), appScope)
        val conversations = ConversationRepository(
            database.conversationDao(),
            database.messageNodeDao(),
            database.favoriteDao(),
            database,
            files,
            MessageFtsManager(database),
        )
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = emptyList())
        val isolatedKoin = koinApplication {
            modules(module {
                single { repository }
                single { conversations }
            })
        }
        var shared: ReadShare? = null
        try {
            runBlocking {
                repository.importParsed(book)
                conversations.insertConversation(conversation)
            }
            compose.setContent {
                KoinIsolatedContext(isolatedKoin) {
                    MaterialTheme {
                        ReadTheme(ReadSettings()) {
                            Surface(Modifier.fillMaxSize()) {
                                GongduReadRoom(
                                    conversationId = conversation.id.toString(),
                                    onNavigateBack = {},
                                    onShare = { card -> shared = parseReadShare(card) },
                                )
                            }
                        }
                    }
                }
            }
            compose.onNodeWithTag("read-book-${book.id}").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("read-paragraph-0").fetchSemanticsNodes().isNotEmpty()
            }

            // 1) Long-press paragraph 0 -> enters on-page inline selection first (does NOT pop sheet immediately).
            compose.onNodeWithTag("read-paragraph-0").performSemanticsAction(SemanticsActions.OnLongClick) { it() }
            compose.onNodeWithTag("read-inline-selection-overlay").assertIsDisplayed()
            compose.onNodeWithTag("read-inline-action-bar").assertIsDisplayed()
            compose.onNodeWithTag("read-annotation-editor").assertDoesNotExist()

            // Expand inline selection across all 3 paragraphs on-page, then tap "批注" to open editor.
            val totalChars = book.chapters[0].paragraphs.joinToString("\n").length
            compose.onNodeWithTag("read-inline-selection-overlay")
                .performSemanticsAction(SemanticsActions.SetSelection) { it(0, totalChars, false) }
            compose.onNodeWithTag("read-inline-action-annotate").performClick()
            compose.onNodeWithTag("read-annotation-editor").assertIsDisplayed()
            compose.onNodeWithTag("read-locked-quote-card").assertIsDisplayed()
            compose.onNodeWithTag("read-sheet-drag-handle", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("和助手聊这句").performScrollTo().performClick()
            compose.waitForIdle()
            assertNotNull("Cross-paragraph share must produce a valid ReadShare card", shared)
            assertTrue(shared!!.quote.contains("简鱼醒来后"))
            assertTrue(shared!!.quote.contains("窗外的风很安静"))
            compose.onNodeWithContentDescription("关闭在书页边，留一句话").performScrollTo().performClick()
            compose.waitForIdle()

            // 2) Open reading settings -> helper copy removed, drag handle stays steady when
            //    expanding/collapsing "更多排版" (smooth in-place accordion without full-screen snap).
            compose.onNodeWithTag("read-paragraph-0").performTouchInput { click(center) }
            compose.onNodeWithText("设置").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("read-sheet-drag-handle", useUnmergedTree = true).assertIsDisplayed()
            compose.onAllNodesWithText("滑动书页翻读", substring = true).assertCountEquals(0)
            compose.onAllNodesWithText("开启后，", substring = true).assertCountEquals(0)
            compose.onNodeWithText("更多排版").performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithText("收起更多排版").assertIsDisplayed()
            compose.onNodeWithTag("read-sheet-drag-handle", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("本书统计").performScrollTo().assertIsDisplayed().performClick()
            compose.waitForIdle()

            // 3) Statistics sheet is half/compact (not full screen) AND has its drag handle restored.
            compose.onNodeWithTag("read-statistics-sheet").assertIsDisplayed()
            compose.onNodeWithTag("read-sheet-drag-handle", useUnmergedTree = true).assertIsDisplayed()
            val statsBounds = compose.onNodeWithTag("read-statistics-sheet").fetchSemanticsNode().boundsInRoot
            val windowHeight = compose.activity.window.decorView.height.toFloat()
            assertTrue(
                "Statistics sheet height (${statsBounds.height}) should be compact (< 85% of $windowHeight)",
                statsBounds.height < windowHeight * 0.85f,
            )
        } finally {
            appScope.coroutineContext[Job]?.cancel()
            compose.waitForIdle()
            compose.activityRule.scenario.close()
            isolatedKoin.close()
            repository.close()
            database.close()
        }
    }

    @Test
    fun redesignedReadExcerptCardNormalizesGuillemetsAndDisplaysAllSections() {
        assertEquals("《人类管理员》", formatReadShareTitle("人类管理员"))
        assertEquals("《人类管理员》", formatReadShareTitle("《人类管理员》"))
        val share = ReadShare(
            bookId = "d".repeat(64),
            title = "《灾难降临，我有塔防系统》",
            author = "寒--",
            chapter = 0,
            chapterTitle = "第1章 醒来",
            paragraph = 0,
            quote = "简鱼醒来后看向四周的眼神略显迷茫。\n窗外的风很安静。",
            note = "这段氛围写得真好",
            contextBefore = "夜色渐沉",
            contextAfter = "随后她走向窗边",
        )
        compose.setContent {
            MaterialTheme {
                Surface {
                    Box { ReadExcerptCard(share) }
                }
            }
        }
        compose.onNodeWithTag("read-excerpt-card").assertIsDisplayed()
        compose.onNodeWithText("书摘").assertIsDisplayed()
        compose.onNodeWithText("第1章 醒来").assertIsDisplayed()
        compose.onNodeWithText(share.quote).assertIsDisplayed()
        compose.onNodeWithText("页边想法").assertIsDisplayed()
        compose.onNodeWithText("这段氛围写得真好").assertIsDisplayed()
        compose.onNodeWithText("《灾难降临，我有塔防系统》").assertIsDisplayed()
        compose.onNodeWithText("寒--").assertIsDisplayed()
    }
}
