package me.rerere.rikkahub.data.serein

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.transformers.extraInfoMessagePart
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.service.generationMessageMutation
import kotlin.uuid.Uuid
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class SereinHookTest {
    private val config = SereinHookConfig(true, "a", "https://memory.example", "synthetic-key", generation = "one")
    private val recall = HookRecall("虚构记忆", listOf("scene:test"), "ready")
    private fun database(): AppDatabase = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries().build().also { db ->
            db.openHelper.writableDatabase.execSQL("INSERT INTO ConversationEntity(id,assistant_id,title,nodes,create_at,update_at) VALUES ('chat','a','synthetic','[]',1,2)")
            db.openHelper.writableDatabase.execSQL("INSERT INTO ConversationEntity(id,assistant_id,title,nodes,create_at,update_at) VALUES ('other','b','synthetic','[]',1,2)")
        }
    private fun reply() = UIMessage.assistant("synthetic reply").copy(finishedAt = LocalDateTime(2026, 10, 24, 0, 0))

    @Test fun `real recall snapshots are visible to settings for the matching configuration only`() = runBlocking {
        val db = database()
        try {
            val repo = SereinHookRepository(db, SereinHookClient())
            val dao = db.sereinHookDao()
            for (result in listOf(recall, HookRecall(), HookRecall(status = "http_401"), HookRecall(status = "timeout"))) {
                assertEquals(result, repo.prepareWith(config, "a", "chat", UIMessage.user("synthetic query"), true, { true }) { _, _ -> result })
                val status = dao.latestStatus("a", config.fingerprint()).first()
                assertNotNull("A real prepare result must appear in settings: ${result.status}", status)
                assertEquals(result.status, status!!.status)
                assertEquals(encodeIds(result.ids), status.memoryIds)
                assertFalse(status.toString().contains("虚构记忆"))
                assertNull(dao.latestStatus("b", config.fingerprint()).first())
                assertNull(dao.latestStatus("a", config.copy(generation = "changed").fingerprint()).first())
            }
        } finally { db.close() }
    }

    @Test fun `settings diagnostics filter assistant config and project no recalled body`() = runBlocking {
        val db = database()
        try {
            val dao = db.sereinHookDao()
            assertNull(dao.latestStatus("a", config.fingerprint()).first())
            dao.put(SereinHookSnapshot("chat", "first", "${config.fingerprint()}:query-one", "private memory body",
                encodeIds(recall.ids), "ready", 10))
            dao.put(SereinHookSnapshot("other", "second", "${config.fingerprint()}:query-two", "other assistant secret",
                "[]", "http_401", 20))
            dao.put(SereinHookSnapshot("chat", "third", "old-config", "old secret", "[]", "timeout", 30))
            val status = dao.latestStatus("a", config.fingerprint()).first()!!
            assertEquals(SereinRecallStatus("ready", encodeIds(recall.ids), 10), status)
            assertFalse(status.toString().contains("private memory body"))
            dao.put(SereinHookSnapshot("chat", "fourth", "${config.fingerprint()}:query-four", "", "[]", "http_401", 40))
            assertEquals("http_401", dao.latestStatus("a", config.fingerprint()).first()!!.status)
            dao.clearSnapshots()
            assertNull(dao.latestStatus("a", config.fingerprint()).first())
        } finally { db.close() }
    }

    @Test fun `legacy cache upgrades only for the original query and configuration without another request`() = runBlocking {
        val db = database()
        try {
            val dao = db.sereinHookDao()
            val repo = SereinHookRepository(db, SereinHookClient())
            val user = UIMessage.user("legacy synthetic query")
            dao.put(SereinHookSnapshot("chat", user.id.toString(),
                hookHash("${config.fingerprint()}\u0000legacy synthetic query"), recall.context,
                encodeIds(recall.ids), "ready", 123))
            assertNull(dao.latestStatus("a", config.fingerprint()).first())
            assertNull(repo.prepareWith(config.copy(generation = "different"), "a", "chat", user, false, { true }) { _, _ -> error("no network") })
            assertNull(repo.prepareWith(config, "a", "chat", user.copy(parts = listOf(UIMessagePart.Text("edited"))), false, { true }) { _, _ -> error("no network") })
            assertEquals(recall, repo.prepareWith(config, "a", "chat", user, false, { true }) { _, _ -> error("cached result must not refetch") })
            assertEquals(SereinRecallStatus("ready", encodeIds(recall.ids), 123), dao.latestStatus("a", config.fingerprint()).first())
            assertEquals(recall, repo.prepareWith(config, "a", "chat", user, false, { true }) { _, _ -> error("upgraded result must remain cached") })
        } finally { db.close() }
    }

    @Test fun `configuration defaults and strict root endpoint`() {
        assertEquals(3000L, SereinHookConfig().waitMs)
        assertFalse(SereinHookConfig().enabled)
        assertEquals(2000L, config.copy(timeoutMs = 1).waitMs)
        assertEquals(5000L, config.copy(timeoutMs = 9000).waitMs)
        assertTrue(config.usableBy("a")); assertFalse(config.usableBy("b"))
        for (root in listOf("http://memory.example", "https://memory.example", "http://127.0.0.1:8080")) {
            val candidate = config.copy(baseUrl = " $root/ ", uploadEnabled = true, uploadStartedAt = "2026-11-11")
            assertEquals(root, candidate.rootUrl())
            assertTrue(candidate.usableBy("a"))
            assertTrue(candidate.uploadsFor("a"))
        }
        listOf("ftp://memory.example", "memory.example", "https://u:p@memory.example",
            "http://u:p@memory.example", "https://memory.example/v1", "http://memory.example/v1",
            "https://memory.example/?key=x", "http://memory.example/?key=x", "http://memory.example/#fragment").forEach {
            assertNull(config.copy(baseUrl = it).rootUrl())
        }
        assertFalse(config.toString().contains("synthetic-key"))
        assertNotEquals(config.fingerprint(), config.copy(gatewayKey = "rotated").fingerprint())
    }

    @Test fun `HTTP boundary sends only query and cooldown with bearer and rejects errors`() = runBlocking {
        val seen = mutableListOf<okhttp3.Request>()
        var code = 200
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            seen += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("synthetic")
                .body("""{"ok":true,"injected":false,"additional_context":"虚构记忆","recalled_ids":["scene:test"]}""".toResponseBody())
                .build()
        }.build()
        val client = SereinHookClient(http)
        assertEquals(recall, client.recall(config, "original query", "chat", emptyList()))
        val request = seen.single()
        assertEquals("https://memory.example/api/hook/recall", request.url.toString())
        assertEquals("Bearer synthetic-key", request.header("Authorization"))
        assertEquals(recall, client.recall(config.copy(baseUrl = "http://memory.example:8080"),
            "original query", "chat", emptyList()))
        assertEquals("http://memory.example:8080/api/hook/recall", seen.last().url.toString())
        val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
        val json = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
        assertEquals("original query", json.getValue("query").jsonPrimitive.content)
        assertTrue(json.getValue("delivered_ids").jsonArray.isEmpty())
        code = 401
        assertEquals("http_401", client.recall(config, "q", "chat", emptyList()).status)
        code = 302
        assertEquals("http_302", client.recall(config, "q", "chat", emptyList()).status)
        assertEquals(4, seen.size)
    }

    @Test fun `connection check authenticates without requesting memory or changing real recall`() = runBlocking {
        val seen = mutableListOf<okhttp3.Request>()
        var code = 200
        var body = """{"ok":true,"injected":false,"additional_context":"","recalled_ids":[]}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            seen += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("synthetic")
                .body(body.toResponseBody()).build()
        }.build()
        val client = SereinHookClient(http)
        assertEquals("empty", client.testConnection(config).status)
        val request = seen.single()
        assertEquals("https://memory.example/api/hook/recall", request.url.toString())
        assertEquals("Bearer synthetic-key", request.header("Authorization"))
        fun payload(request: okhttp3.Request): JsonObject {
            val buffer = okio.Buffer()
            request.body!!.writeTo(buffer)
            return Json.parseToJsonElement(buffer.readUtf8()).jsonObject
        }
        assertEquals(0, payload(request).getValue("max_notes").jsonPrimitive.int)
        assertTrue(payload(request).getValue("delivered_ids").jsonArray.isEmpty())
        client.recall(config, "actual question", "chat", listOf("scene:delivered"))
        assertEquals(2, payload(seen.last()).getValue("max_notes").jsonPrimitive.int)
        assertEquals("actual question", payload(seen.last()).getValue("query").jsonPrimitive.content)
        assertEquals("scene:delivered", payload(seen.last()).getValue("delivered_ids").jsonArray.single().jsonPrimitive.content)
        code = 401
        assertEquals("http_401", client.testConnection(config).status)
        code = 302
        assertEquals("http_302", client.testConnection(config).status)
        code = 200
        body = "{}"
        assertEquals("invalid_response", client.testConnection(config).status)
        assertEquals(5, seen.size)
    }

    @Test fun `strict response handling never promotes malformed or oversized material`() {
        assertEquals(recall, parseHookRecall("""{"ok":true,"injected":false,"additional_context":"虚构记忆","recalled_ids":["scene:test"]}"""))
        assertEquals("invalid_response", parseHookRecall("""{"ok":true,"injected":true}""").status)
        assertEquals("invalid_response", parseHookRecall("{" ).status)
        val huge = buildJsonObject {
            put("ok", true); put("injected", false); put("additional_context", "a".repeat(12001))
            put("recalled_ids", buildJsonArray { add("scene:test") })
        }
        assertEquals("invalid_response", parseHookRecall(huge.toString()).status)
        assertEquals("empty", parseHookRecall("""{"ok":true,"injected":false,"additional_context":"","recalled_ids":[]}""").status)
    }

    @Test fun `retry resume edit config changes and owner boundaries`() = runBlocking {
        val db = database()
        try {
            val repo = SereinHookRepository(db, SereinHookClient())
            val user = UIMessage.user("hello")
            var calls = 0
            suspend fun fetch(q: String, ids: List<String>): HookRecall { calls++; assertTrue(q.isNotBlank()); return recall }
            assertEquals(recall, repo.prepareWith(config, "a", "chat", user, true, { true }, fetch = ::fetch))
            assertEquals(recall, SereinHookRepository(db, SereinHookClient()).prepareWith(config, "a", "chat", user, false, { true }, fetch = ::fetch))
            assertEquals(1, calls)
            assertNull(repo.prepareWith(config, "b", "other", user, true, { true }, fetch = ::fetch))
            assertNull(repo.prepareWith(config, "a", "other", user, true, { true }, fetch = ::fetch))
            assertNull(repo.prepareWith(config, "a", "chat", user, true, { false }, fetch = ::fetch))
            val edited = user.copy(parts = listOf(UIMessagePart.Text("edited")))
            assertNull(repo.prepareWith(config, "a", "chat", edited, false, { true }, fetch = ::fetch))
            repo.prepareWith(config, "a", "chat", edited, true, { true }, fetch = ::fetch)
            repo.prepareWith(config.copy(generation = "new"), "a", "chat", edited, true, { true }, fetch = ::fetch)
            assertEquals(3, calls)
        } finally { db.close() }
    }

    @Test fun `concurrent calls share a snapshot and timeout is bounded and cached`() = runBlocking {
        val db = database()
        try {
            val repo = SereinHookRepository(db, SereinHookClient())
            val user = UIMessage.user("hello")
            var calls = 0
            coroutineScope { (1..3).map { async {
                repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> calls++; delay(20); recall }
            } }.awaitAll() }
            assertEquals(1, calls)
            val timeoutUser = UIMessage.user("timeout")
            val start = System.nanoTime()
            val result = repo.prepareWith(config.copy(timeoutMs = 2000), "a", "chat", timeoutUser, true, { true }) { _, _ ->
                delay(10000); error("must be cancelled")
            }
            assertEquals("timeout", result?.status)
            assertTrue((System.nanoTime() - start) / 1_000_000 < 3000)
            assertEquals("timeout", repo.prepareWith(config.copy(timeoutMs = 2000), "a", "chat", timeoutUser, true, { true }) { _, _ -> error("must reuse") }?.status)
        } finally { db.close() }
    }

    @Test fun `cancel revocation failure and successful empty cooldown`() = runBlocking {
        val db = database()
        try {
            val repo = SereinHookRepository(db, SereinHookClient())
            val user = UIMessage.user("cancel")
            val started = CompletableDeferred<Unit>()
            val job = launch { repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> started.complete(Unit); awaitCancellation() } }
            started.await(); job.cancelAndJoin()
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
            var live = true
            assertNull(repo.prepareWith(config, "a", "chat", user, true, { live }) { _, _ -> live = false; recall })
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
            val failed = repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> throw java.io.IOException("secret must not log") }
            assertEquals("network_error", failed?.status)
            assertEquals(failed, repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> error("no retry") })
            val first = reply()
            repo.acknowledge(config, "chat", first, recall.ids)
            repo.acknowledge(config, "chat", first, recall.ids)
            assertEquals(1, db.sereinHookDao().recent("chat", config.fingerprint()).size)
            repo.acknowledge(config, "chat", UIMessage.assistant("unfinished"), recall.ids)
            assertEquals(1, db.sereinHookDao().recent("chat", config.fingerprint()).size)
            repeat(5) { repo.acknowledge(config, "chat", reply(), emptyList()) }
            assertEquals(5, db.sereinHookDao().recent("chat", config.fingerprint()).size)
            assertTrue(db.sereinHookDao().recent("chat", config.fingerprint()).all { decodeIds(it.memoryIds).isEmpty() })
            db.openHelper.writableDatabase.execSQL("DELETE FROM ConversationEntity WHERE id='chat'")
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
            assertTrue(db.sereinHookDao().recent("chat", config.fingerprint()).isEmpty())
        } finally { db.close() }
    }

    @Test fun `failed recall expires but tool continuation never starts a new network request`() = runBlocking {
        val db = database()
        try {
            var now = 1_000L
            val repo = SereinHookRepository(db, SereinHookClient()) { now }
            val user = UIMessage.user("retry after a transient failure")
            var calls = 0
            val failed = HookRecall(status = "network_error")
            assertEquals(failed, repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> calls++; failed })
            now += 29_999
            assertEquals(failed, repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> error("failure is fresh") })
            now++
            assertEquals(failed, repo.prepareWith(config, "a", "chat", user, false, { true }) { _, _ -> error("tool continuation must not retry") })
            assertEquals(recall, repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> calls++; recall })
            now += 600_000
            assertEquals(recall, repo.prepareWith(config, "a", "chat", user, true, { true }, retryFailed = true) { _, _ -> error("successful snapshots remain stable") })
            assertEquals(2, calls)
        } finally { db.close() }
    }

    @Test fun `explicit regeneration retries a fresh failure once and keeps empty results stable`() = runBlocking {
        val db = database()
        try {
            var now = 1_000L
            val repo = SereinHookRepository(db, SereinHookClient()) { now }
            val user = UIMessage.user("explicit retry")
            var calls = 0
            val failed = HookRecall(status = "timeout")
            assertEquals(failed, repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> calls++; failed })
            assertEquals(failed, repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> error("no automatic retry") })
            now++
            assertEquals(HookRecall(), repo.prepareWith(config, "a", "chat", user, true, { true }, retryFailed = true) { _, _ -> calls++; HookRecall() })
            now += 60_000
            assertEquals(HookRecall(), repo.prepareWith(config, "a", "chat", user, true, { true }, retryFailed = true) { _, _ -> error("empty is a successful result") })
            assertEquals(2, calls)
        } finally { db.close() }
    }

    @Test fun `concurrent explicit retries share the replacement failure and clock rollback expires old failures`() = runBlocking {
        val db = database()
        try {
            var now = 1_000L
            val repo = SereinHookRepository(db, SereinHookClient()) { now }
            val user = UIMessage.user("concurrent retry")
            val failed = HookRecall(status = "timeout")
            repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> failed }
            var calls = 0
            coroutineScope {
                (1..3).map { async {
                    repo.prepareWith(config, "a", "chat", user, true, { true }, retryFailed = true) { _, _ ->
                        calls++; delay(20); now++; failed
                    }
                } }.awaitAll()
            }
            assertEquals(1, calls)
            now = 500
            assertEquals(recall, repo.prepareWith(config, "a", "chat", user, true, { true }) { _, _ -> calls++; recall })
            assertEquals(2, calls)
        } finally { db.close() }
    }

    @Test fun `injection is request only excludes originals and tracks actual presence`() {
        val original = UIMessage.user("real text")
        val history = listOf(original)
        var enabled = true
        val transformer = SereinRecallTransformer(original.id, recall) { enabled }
        assertEquals(emptyList<String>(), transformer.deliveredIds)
        transformer.attach(emptyList())
        assertTrue(transformer.deliveredIds.isEmpty())
        val request = transformer.attach(history)
        assertEquals(recall.ids, transformer.deliveredIds)
        assertEquals("real text", request.single().rawArchiveText())
        assertEquals(1, history.single().parts.size)
        assertEquals(request, transformer.attach(request))
        assertTrue(request.single().toText().contains("serein_live_context"))
        enabled = false
        assertEquals(history, transformer.attach(history))
        val withExtra = original.copy(parts = original.parts + extraInfoMessagePart("private device context"))
        assertEquals("real text", withExtra.rawArchiveText())
    }
    private val companionWire = """{"ok":true,"injected":false,"memory_context":"","recalled_ids":[],
        "additional_context":"Companion block","companion_context":"Companion block","ambient_context":"Clock",
        "companion_ids":["memo:test"],"companion_receipt_id":"companion:synthetic","evaluation_required":true}"""

    @Test fun `tool continuation expires at claim deadline and interruption releases the next receipt`() = runBlocking {
        val db = database()
        try {
            var now = 1_000L
            val repo = SereinHookRepository(db, SereinHookClient()) { now }
            val cfg = config.copy(companionEnabled = true)
            val user = UIMessage.user("\u0085 hello \u0085")
            val original = parseHookRecall(companionWire, true)
            val prepared = repo.prepareWith(cfg, "a", "chat", user, true, { true }) { query, _ ->
                assertEquals("hello", query)
                now += 1_500
                original
            }
            assertEquals(original.copy(companionPreparedAt = 1_000L), prepared)
            now = 900_999
            assertEquals(prepared, repo.prepareWith(cfg, "a", "chat", user, false, { true }) { _, _ ->
                error("tool approval never fetches")
            })
            now++
            assertNull(repo.prepareWith(cfg, "a", "chat", user, false, { true }) { _, _ -> error("expired") })
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
            val fresh = original.copy(companionReceiptId = "companion:fresh")
            assertEquals(fresh.copy(companionPreparedAt = now),
                repo.prepareWith(cfg, "a", "chat", user, true, { true }) { _, _ -> fresh })
            repo.report(cfg, "chat", "interrupted", user, fresh, emptyList(), "interrupted", 1, now)
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
            val body = Json.parseToJsonElement(db.sereinObservationDao().next(cfg.uploadDestination())!!.payload)
            val ack = body.jsonObject.getValue("companion_ack").jsonObject
            assertFalse(ack.getValue("success").jsonPrimitive.boolean)
            assertTrue(ack.getValue("delivered_ids").jsonArray.isEmpty())
            assertFalse(body.toString().contains("hello"))
        } finally { db.close() }
    }

    @Test fun `regeneration acknowledges the selected replacement instead of the later reply`() = runBlocking {
        val db = database()
        try {
            val repo = SereinHookRepository(db, SereinHookClient())
            val cfg = config.copy(companionEnabled = true, companionEvaluation = true)
            val user = UIMessage.user("first")
            val later = UIMessage.assistant("private later reply").copy(finishedAt = reply().finishedAt)
            val original = Conversation(assistantId = Uuid.random(),
                messageNodes = listOf(user, reply(), UIMessage.user("later"), later).map { MessageNode.of(it) })
            val replacement = reply()
            val selected = original.generationMessageMutation(listOf(replacement),
                mapOf(replacement.id to original.messageNodes[1].id)).conversation
            assertEquals(later, selected.currentMessages.last())
            assertNull(original.sereinCompletedReply(replacement.id))
            assertNull(selected.sereinCompletedReply(original.currentMessages[1].id))
            assertNull(selected.sereinCompletedReply(null))
            val completed = selected.sereinCompletedReply(replacement.id)
            assertEquals(replacement, completed)
            val status = sereinSuccessfulRequestStatus(replacement.id, completed)
            val prepared = requireNotNull(repo.prepareWith(cfg, "a", "chat", user, true, { true }) { _, _ ->
                parseHookRecall(companionWire, true, true)
            })
            val transformer = SereinRecallTransformer(user.id, prepared) { true }
            transformer.attach(selected.messagesForGeneration(0..0))
            repo.report(cfg, "chat", "regenerate", user, prepared, emptyList(), status, 1, 1, completed,
                companionDelivered = transformer.deliveredCompanionIds)
            val body = Json.parseToJsonElement(db.sereinObservationDao().next(cfg.uploadDestination())!!.payload)
            val ack = body.jsonObject.getValue("companion_ack").jsonObject
            assertTrue(ack.getValue("success").jsonPrimitive.boolean)
            assertEquals("synthetic reply", ack.getValue("reply").jsonPrimitive.content)
            assertFalse(body.toString().contains("private later reply"))
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
        } finally { db.close() }
    }

    @Test fun `short prompt expiry keeps a UTF16 memo prefix and other context across tool approval`() = runBlocking {
        val db = database()
        try {
            var now = 1000L
            val cfg = config.copy(companionEnabled = true)
            val user = UIMessage.user("question")
            val memo = "🦊\n\nmemo"
            val wire = buildJsonObject {
                put("ok", true); put("injected", false); put("memory_context", "memory")
                put("recalled_ids", buildJsonArray { add("scene:test") })
                put("ambient_context", "clock")
                put("companion_context", "$memo\n\nexpired prompt")
                put("companion_ids", buildJsonArray { add("memo:test"); add("anti_retreat:signal") })
                put("companion_receipt_id", "companion:ttl")
                put("companion_ttl_seconds", 7); put("anti_retreat_start_utf16", memo.length)
            }
            val repo = SereinHookRepository(db, SereinHookClient()) { now }
            val initial = requireNotNull(repo.prepareWith(cfg, "a", "chat", user, true, { true }) { _, _ ->
                parseHookRecall(wire.toString(), true)
            })
            val live = SereinRecallTransformer(user.id, initial) { true }
            val early = live.attach(listOf(user), 7999L)
            assertTrue(early.single().toText().contains("expired prompt"))
            assertEquals(initial.companionIds, live.deliveredCompanionIds)
            now = 8000L
            val next = live.attach(early, now)
            assertFalse(next.single().toText().contains("expired prompt"))
            assertEquals(listOf("memo:test"), live.deliveredCompanionIds)
            repo.report(cfg, "chat", "pause", user, initial, emptyList(), "incomplete", 1, 1)
            val resumed = SereinHookRepository(db, SereinHookClient()) { now }
            val cached = requireNotNull(resumed.prepareWith(cfg, "a", "chat", user, false, { true }) { _, _ ->
                error("approval must reuse the cache")
            })
            assertEquals(memo, cached.companionContext)
            assertEquals(listOf("memo:test"), cached.companionIds)
            val transform = SereinRecallTransformer(user.id, cached) { true }
            val messages = transform.attach(listOf(user), now)
            assertEquals(next, messages)
            val text = messages.single().toText()
            assertTrue(text.contains("memory") && text.contains("clock") && text.contains(memo))
            assertEquals("question", messages.single().rawArchiveText())
            repo.report(cfg, "chat", "done", user, cached, transform.deliveredIds, "completed", 1, 2, reply(),
                companionDelivered = transform.deliveredCompanionIds)
            val rows = db.sereinObservationDao().batch(cfg.uploadDestination())
            assertFalse(rows.first().payload.contains("companion_ack"))
            val ack = Json.parseToJsonElement(rows.last().payload).jsonObject.getValue("companion_ack").jsonObject
            assertTrue(ack.getValue("success").jsonPrimitive.boolean)
            assertEquals("companion:ttl", ack.getValue("receipt_id").jsonPrimitive.content)
            assertEquals(listOf("memo:test"), decodeIds(ack.getValue("delivered_ids").toString()))
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
        } finally { db.close() }
    }

    @Test fun `expired prompt alone is removed and never becomes evaluation-only success`() = runBlocking {
        val db = database()
        try {
            val cfg = config.copy(companionEnabled = true, companionEvaluation = true)
            val wire = companionWire.replace("memo:test", "anti_retreat:solo").replace("Clock", "")
                .dropLast(1) + ""","companion_ttl_seconds":2,"anti_retreat_start_utf16":0}"""
            var now = 1_000L
            val repo = SereinHookRepository(db, SereinHookClient()) { now }
            val user = UIMessage.user("q")
            val initial = requireNotNull(repo.prepareWith(cfg, "a", "chat", user, true, { true }) { _, _ ->
                parseHookRecall(wire, true, true)
            })
            val live = SereinRecallTransformer(user.id, initial) { true }
            val before = live.attach(listOf(user), now)
            assertTrue(before.single().toText().contains("Companion block"))
            now += 2_000
            assertEquals(listOf(user), live.attach(before, now))
            val cached = requireNotNull(repo.prepareWith(cfg, "a", "chat", user, false, { true }) { _, _ ->
                error("unexpected refetch")
            })
            assertTrue(cached.companionContext.isEmpty() && cached.companionIds.isEmpty())
            val payload = observationPayload("receipt", cfg, "chat", "q", cached, emptyList(), "completed", 1, now, reply())
            val ack = Json.parseToJsonElement(payload).jsonObject.getValue("companion_ack").jsonObject
            assertFalse(ack.getValue("success").jsonPrimitive.boolean)
            assertFalse("reply" in ack)
        } finally { db.close() }
    }

    @Test fun `evaluation and diagnostic limits cannot split a UTF16 pair`() {
        val emoji = "🦊"
        val text = "r".repeat(19999) + emoji
        val history = "h".repeat(4095) + emoji
        val title = "t".repeat(239) + emoji
        val result = parseHookRecall(companionWire, true, true)
        val cfg = config.copy(companionEnabled = true, companionEvaluation = true)
        val answer = reply().copy(parts = listOf(UIMessagePart.Text(text)))
        val payload = observationPayload("id", cfg, "chat", "q", result, emptyList(), "completed", 1, 1,
            answer, listOf(UIMessage.user(history)), result.companionIds)
        val ack = Json.parseToJsonElement(payload).jsonObject.getValue("companion_ack").jsonObject
        assertEquals("r".repeat(19999), ack.getValue("reply").jsonPrimitive.content)
        val first = ack.getValue("history").jsonArray.single().jsonObject
        assertEquals("h".repeat(4095), first.getValue("content").jsonPrimitive.content)
        val data = parseHookRecall("""{"ok":true,"injected":false,"additional_context":"x",
            "recalled_ids":["scene:test"],"cards":[{"id":"scene:test","title":"$title"}]}""")
        val card = data.diagnostics.getValue("candidates").jsonArray.single().jsonObject
        assertEquals("t".repeat(239), card.getValue("title").jsonPrimitive.content)
        assertEquals(emoji, (emoji + "x").takeHookText(2))
    }

    @Test fun `companion only response stays separate and cannot enable itself`() {
        val parsed = parseHookRecall(companionWire, companion = true)
        assertEquals("", parsed.context)
        assertEquals("empty", parsed.status)
        assertEquals("Companion block", parsed.companionContext)
        assertEquals(listOf("memo:test"), parsed.companionIds)
        assertEquals("companion:synthetic", parsed.companionReceiptId)
        assertFalse(parsed.evaluationRequired)
        assertEquals(HookRecall(), parseHookRecall(companionWire))
        assertEquals("invalid_response", parseHookRecall(companionWire.replace("Companion block", ""), true).status)
        assertEquals("invalid_response", parseHookRecall(companionWire.replace("memo:test", "memo:"), true).status)
        assertNotEquals(config.fingerprint(), config.copy(companionEnabled = true).fingerprint())
    }

    @Test fun `companion replay and ack use the same window and never export history by default`() = runBlocking {
        val db = database()
        try {
            val seen = mutableListOf<okhttp3.Request>()
            val client = SereinHookClient(OkHttpClient.Builder().addInterceptor { chain ->
                seen += chain.request()
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                    .message("synthetic").body(companionWire.toResponseBody()).build()
            }.build())
            val cfg = config.copy(companionEnabled = true)
            val repo = SereinHookRepository(db, client)
            val user = UIMessage.user("  original question  ")
            val result = requireNotNull(repo.prepare(cfg, "a", "chat", user, true, { true }))
            val buffer = okio.Buffer()
            seen.single().body!!.writeTo(buffer)
            val request = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            assertEquals("orangechat:a:chat", request.getValue("session_id").jsonPrimitive.content)
            assertEquals(false, request.getValue("companion_evaluation").jsonPrimitive.boolean)
            val transformer = SereinRecallTransformer(user.id, result) { true }
            val attached = transformer.attach(listOf(user)).single()
            assertTrue(attached.toText().contains("Companion block"))
            assertTrue(attached.toText().contains("Clock"))
            assertFalse(attached.toText().contains("serein_live_context"))
            assertEquals(user.rawArchiveText(), attached.rawArchiveText())
            repo.report(cfg, "chat", "pending", user, result, emptyList(), "incomplete", 10, 10)
            val dao = db.sereinObservationDao()
            assertFalse(dao.next(cfg.uploadDestination())!!.payload.contains("companion_ack"))
            dao.remove("pending")
            assertEquals(result, repo.prepare(cfg, "a", "chat", user, false, { true }))
            assertEquals(1, seen.size)
            repo.report(cfg, "chat", "end", user, result, emptyList(), "completed", 11, 11,
                reply(), listOf(UIMessage.user("private history")), transformer.deliveredCompanionIds)
            val row = dao.next(cfg.uploadDestination())!!
            val body = Json.parseToJsonElement(row.payload).jsonObject
            assertEquals(request["session_id"], body["window_id"])
            val ack = body.getValue("companion_ack").jsonObject
            assertTrue(ack.getValue("success").jsonPrimitive.boolean)
            assertEquals(hookHash("original question"), ack.getValue("query_hash").jsonPrimitive.content)
            assertEquals(listOf("memo:test"), decodeIds(ack["delivered_ids"].toString()))
            assertFalse("reply" in ack || "history" in ack || "query" in ack)
            assertFalse(row.payload.contains("private history") || row.payload.contains("Companion block"))
            assertNull(db.sereinHookDao().snapshot("chat", user.id.toString()))
        } finally { db.close() }
    }

    @Test fun `evaluation needs consent valid completion and actual delivery`() {
        val result = parseHookRecall(companionWire, true, true)
        val cfg = config.copy(companionEnabled = true, companionEvaluation = true)
        fun ack(status: String, delivered: List<String>) = Json.parseToJsonElement(observationPayload(
            "id", cfg, "chat", "q", result, emptyList(), status, 0, 0, reply(),
            List(20) { UIMessage.user("entry-$it") }, delivered,
        )).jsonObject.getValue("companion_ack").jsonObject
        val success = ack("completed", result.companionIds)
        assertEquals(16, success.getValue("history").jsonArray.size)
        assertEquals("synthetic reply", success.getValue("reply").jsonPrimitive.content)
        for (failed in listOf(ack("failed", result.companionIds), ack("completed", emptyList()))) {
            assertFalse(failed.getValue("success").jsonPrimitive.boolean)
            assertFalse("history" in failed || "reply" in failed)
        }
    }
}
