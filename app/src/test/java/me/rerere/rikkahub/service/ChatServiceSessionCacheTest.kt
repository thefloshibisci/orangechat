package me.rerere.rikkahub.service

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.di.appModule
import me.rerere.rikkahub.di.dataSourceModule
import me.rerere.rikkahub.di.repositoryModule
import me.rerere.rikkahub.plugin.di.pluginModule
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import kotlin.uuid.Uuid

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ChatServiceSessionCacheTest {
    private lateinit var app: Application
    private lateinit var database: AppDatabase
    private lateinit var repository: ConversationRepository
    private lateinit var chat: ChatService
    private lateinit var scope: AppScope

    @Before
    fun setUp() {
        stopKoin()
        app = ApplicationProvider.getApplicationContext()
        if (runCatching { androidx.work.WorkManager.getInstance(app) }.isFailure) {
            androidx.work.WorkManager.initialize(app, androidx.work.Configuration.Builder().build())
        }
        database = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        database.openHelper.writableDatabase.execSQL(
            "CREATE TABLE message_fts(text TEXT, node_id TEXT, message_id TEXT, conversation_id TEXT, title TEXT, update_at TEXT)",
        )
        startKoin {
            androidContext(app)
            allowOverride(true)
            modules(appModule, dataSourceModule, repositoryModule, pluginModule, module {
                single<AppDatabase> { database }
                single<me.rerere.workspace.WorkspaceManager> {
                    me.rerere.workspace.WorkspaceManager(File(app.filesDir, "workspaces-cache-test"))
                }
                single<ProviderManager> { ProviderManager(OkHttpClient(), app) }
            })
        }
        val koin = GlobalContext.get()
        scope = koin.get()
        repository = koin.get()
        chat = koin.get()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        if (::chat.isInitialized) chat.cleanup()
        if (::scope.isInitialized) {
            val scopeJob = scope.coroutineContext[Job]
            scope.cancel()
            val deadline = System.nanoTime() + 10_000_000_000L
            while (scopeJob?.isCompleted == false && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            check(scopeJob?.isCompleted != false) { "AppScope did not finish after the main looper was drained" }
        }
        stopKoin()
        if (::database.isInitialized) database.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `conversationSession honors custom idle timeout and tracks lastAccessed`() = runTest {
        var idleCalls = 0
        val initial = Conversation(
            assistantId = Uuid.random(),
            messageNodes = listOf(UIMessage.user("hi").toMessageNode()),
        )
        val session = ConversationSession(
            id = initial.id,
            initial = initial,
            scope = backgroundScope,
            idleTimeoutMs = 30_000L,
            debugLog = {},
            onIdle = { idleCalls++ },
        )
        try {
            session.touch(42L)
            assertEquals(42L, session.lastAccessed)
            session.acquire()
            session.release()
            advanceTimeBy(10_000L)
            runCurrent()
            assertEquals(0, idleCalls)
            advanceTimeBy(20_000L)
            runCurrent()
            assertEquals(1, idleCalls)
        } finally {
            session.cleanup()
            runCurrent()
        }
    }

    @Test
    fun `chatService keeps recent idle sessions warm and evicts oldest beyond cap`() = runBlocking {
        withTimeout(15_000L) {
            val assistantId = Uuid.random()
            val ids = (0 until 8).map { index ->
                val conv = Conversation(
                    assistantId = assistantId,
                    title = "chat-$index",
                    messageNodes = listOf(UIMessage.user("msg-$index").toMessageNode()),
                )
                repository.insertConversation(conv)
                conv.id
            }

            // Open and close 8 chats sequentially; chat 0..1 become oldest idle sessions.
            for (id in ids) {
                chat.addConversationReference(id)
                chat.initializeConversation(id, updateSelectedAssistant = false)
                chat.removeConversationReference(id)
            }

            // Oldest 2 idle sessions (ids[0], ids[1]) were evicted beyond MAX_IDLE_CACHED_SESSIONS = 6.
            assertFalse(chat.getConversationFlow(ids[0]).value.messageNodesLoaded)
            assertFalse(chat.getConversationFlow(ids[1]).value.messageNodesLoaded)

            val pinned = ids[2]
            val sessionPinned = chat.getOrCreateSession(pinned)
            sessionPinned.acquire()
            val activeJob = CompletableDeferred<Unit>()
            try {
                // Re-open 7 more chats after pinned; pinned is in-use and must NEVER be evicted.
                chat.initializeConversation(pinned, updateSelectedAssistant = false)
                for (idx in listOf(3, 4, 5, 6, 7, 0, 1)) {
                    chat.addConversationReference(ids[idx])
                    chat.initializeConversation(ids[idx], updateSelectedAssistant = false)
                    chat.removeConversationReference(ids[idx])
                }
                assertTrue(sessionPinned.isInUse)
                assertTrue(chat.getConversationFlow(pinned).value.messageNodesLoaded)
                // Most recent idle session (ids[1]) remains warm without DB reload.
                assertTrue(chat.getConversationFlow(ids[1]).value.messageNodesLoaded)
                // Older unvisited idle session (ids[3]) was evicted by LRU.
                assertFalse(chat.getConversationFlow(ids[3]).value.messageNodesLoaded)
            } finally {
                activeJob.complete(Unit)
                sessionPinned.release()
            }
        }
    }
}
