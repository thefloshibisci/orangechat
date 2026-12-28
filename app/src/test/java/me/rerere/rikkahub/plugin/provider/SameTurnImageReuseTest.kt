package me.rerere.rikkahub.plugin.provider

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.executeGenerationToolBatch
import me.rerere.rikkahub.data.ai.prepareGenerationToolApproval
import me.rerere.rikkahub.data.ai.runGenerationToolLoop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.plugin.data.PluginDataStore
import me.rerere.rikkahub.plugin.model.PluginToolParameter
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.testing.HostFileUriShadow
import kotlin.uuid.Uuid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, shadows = [HostFileUriShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SameTurnImageReuseTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }

    private fun makePngBytes(color: Int, width: Int = 96, height: Int = 64): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        val out = ByteArrayOutputStream()
        try {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        } finally {
            bitmap.recycle()
        }
        return out.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun seedChunkedPluginAsset(pluginId: String, assetKey: String, bytes: ByteArray, chunkSize: Int = 128) {
        val store = PluginDataStore(context, pluginId)
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val chunks = encoded.chunked(chunkSize)
        chunks.forEachIndexed { index, part -> store.setData("$assetKey.$index", part) }
        store.setData(
            assetKey,
            buildJsonObject {
                put("chunks", chunks.size)
                put("mime", "image/png")
            }.toString(),
        )
    }

    private fun meta(parts: List<UIMessagePart>): JsonObject =
        json.parseToJsonElement((parts.first() as UIMessagePart.Text).text).jsonObject

    @Test
    fun sameTurnReplyLoopListsPreviewsAndSavesExactOriginalImageToGallery() = runBlocking {
        val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
        val drawPluginId = "com.test.drawstudio"
        val pngBytes = makePngBytes(Color.CYAN, 128, 80)
        val expectedSha = sha256(pngBytes)
        seedChunkedPluginAsset(drawPluginId, "draw.asset.same_turn_1", pngBytes, chunkSize = 96)

        val imageResults = PluginImageResults(context) { imagesDir }
        val chatImages = PluginChatImages(context)
        val userMessage = UIMessage.user("画一张青色海浪并帮我收藏到图库")
        val scope = TurnImageScope.create("conv-same-turn", listOf(userMessage), chatImages.attachmentRootDirs())

        val galleryParams = listOf(
            PluginToolParameter("image_data", "string", source = "chat_image_base64"),
            PluginToolParameter("mime_type", "string", source = "chat_image_mime"),
        )
        var capturedGalleryBytes: ByteArray? = null
        var capturedGalleryMime: String? = null
        var capturedReceipt: JsonObject? = null
        var listedId: String? = null
        var previewOriginalSha: String? = null

        val drawTool = Tool(
            name = "draw_generate",
            description = "Fake drawing plugin",
            parameters = { me.rerere.ai.core.InputSchema.Obj(buildJsonObject {}) },
            execute = {
                val outcome = imageResults.convertDetailed(
                    drawPluginId,
                    buildJsonObject {
                        put("success", true)
                        put(
                            "_orange_image",
                            buildJsonObject {
                                put("version", 1)
                                put("asset_key", "draw.asset.same_turn_1")
                            },
                        )
                    },
                )
                val img = outcome.images.single()
                val registered = scope.registerToolImage(
                    pluginId = drawPluginId,
                    toolName = "draw_generate",
                    callKey = "call-draw-1",
                    imageIndex = 0,
                    file = img.file,
                    width = img.width,
                    height = img.height,
                    mime = img.mime,
                    sha256 = img.sha256,
                )
                assertNotNull(registered)
                outcome.parts
            },
        )
        val chatImagesTool = chatImages.browserTool(scope)
        assertFalse(chatImagesTool.description.contains("下一次消息"))
        assertTrue(chatImagesTool.description.contains("本轮"))

        val saveGalleryTool = Tool(
            name = "save_chat_photo",
            description = "Fake gallery save tool",
            parameters = { me.rerere.ai.core.InputSchema.Obj(buildJsonObject {}) },
            execute = { params ->
                val resolved = chatImages.resolveToolParameters(
                    parameters = galleryParams,
                    params = params,
                    scope = scope,
                    permissions = listOf("conversation_sync"),
                    onImageResolved = { capturedReceipt = it },
                )
                capturedGalleryBytes = Base64.decode(resolved["image_data"]!!.jsonPrimitive.content, Base64.DEFAULT)
                capturedGalleryMime = resolved["mime_type"]!!.jsonPrimitive.content
                listOf(UIMessagePart.Text(buildJsonObject { put("success", true); put("saved", true) }.toString()))
            },
        )

        val definitions = listOf(drawTool, chatImagesTool, saveGalleryTool)
        val finalMessages = runGenerationToolLoop(
            initialMessages = listOf(userMessage),
            maxSteps = 6,
            toolsForStep = { definitions },
            generateTurn = { messages, _, step ->
                when (step) {
                    0 -> messages + UIMessage(
                        role = MessageRole.ASSISTANT,
                        parts = listOf(
                            UIMessagePart.Tool("tc-1", "draw_generate", "{}", emptyList(), ToolApprovalState.Auto),
                        ),
                    )
                    1 -> messages.dropLast(1) + messages.last().copy(
                        parts = messages.last().parts + UIMessagePart.Tool(
                            "tc-2",
                            "chat_images",
                            """{"action":"list"}""",
                            emptyList(),
                            ToolApprovalState.Auto,
                        ),
                    )
                    2 -> {
                        val listTool = messages.last().parts.filterIsInstance<UIMessagePart.Tool>().single { it.toolCallId == "tc-2" }
                        val listJson = meta(listTool.output)
                        listedId = listJson["images"]!!.jsonArray.single().jsonObject["attachment_id"]!!.jsonPrimitive.content
                        messages.dropLast(1) + messages.last().copy(
                            parts = messages.last().parts + UIMessagePart.Tool(
                                "tc-3",
                                "chat_images",
                                """{"action":"preview","attachment_id":"$listedId"}""",
                                emptyList(),
                                ToolApprovalState.Auto,
                            ),
                        )
                    }
                    3 -> {
                        val prevTool = messages.last().parts.filterIsInstance<UIMessagePart.Tool>().single { it.toolCallId == "tc-3" }
                        val prevJson = meta(prevTool.output)
                        previewOriginalSha = prevJson["original_sha256"]!!.jsonPrimitive.content
                        messages.dropLast(1) + messages.last().copy(
                            parts = messages.last().parts + UIMessagePart.Tool(
                                "tc-4",
                                "save_chat_photo",
                                """{"attachment_id":"$listedId"}""",
                                emptyList(),
                                ToolApprovalState.Auto,
                            ),
                        )
                    }
                    else -> messages.dropLast(1) + messages.last().copy(
                        parts = messages.last().parts + UIMessagePart.Text("已画好并收藏进图库！"),
                    )
                }
            },
            prepareTools = { calls, defs ->
                prepareGenerationToolApproval(calls, defs, autoApproveAllTools = true, forceConfirmToolCalls = false)
            },
            executeTool = { call, _, _ ->
                executeGenerationToolBatch(
                    approval = prepareGenerationToolApproval(listOf(call), definitions, autoApproveAllTools = true, forceConfirmToolCalls = false),
                    definitions = definitions,
                    json = json,
                ).singleOrNull()
            },
            onToolsUpdated = { _, _ -> },
        )

        assertNotNull(listedId)
        assertTrue(listedId!!.startsWith("turn_"))
        assertEquals(expectedSha, previewOriginalSha)
        assertNotNull(capturedGalleryBytes)
        assertEquals(expectedSha, sha256(capturedGalleryBytes!!))
        assertArrayEquals(pngBytes, capturedGalleryBytes)
        assertEquals("image/png", capturedGalleryMime)
        assertEquals(listedId, capturedReceipt!!["attachment_id"]!!.jsonPrimitive.content)
        assertEquals(expectedSha, capturedReceipt!!["original_sha256"]!!.jsonPrimitive.content)
        assertTrue(finalMessages.last().toText().contains("已画好并收藏进图库"))

        // Closing the turn revokes temporary IDs without deleting the generated chat image file.
        scope.close()
        val afterClose = meta(chatImagesTool.execute(buildJsonObject { put("action", "preview"); put("attachment_id", listedId!!) }))
        assertFalse(afterClose["success"]!!.jsonPrimitive.boolean)
        val generatedImagePart = finalMessages.last().parts
            .filterIsInstance<UIMessagePart.Tool>()
            .single { it.toolCallId == "tc-1" }
            .output.filterIsInstance<UIMessagePart.Image>().single()
        val diskFile = File(requireNotNull(android.net.Uri.parse(generatedImagePart.url).path))
        assertTrue("Closing turn scope must never delete generated image files", diskFile.isFile)
    }

    @Test
    fun parallelReversedCompletionPreviewNonDuplicationAndHistoryDedupWork() = runBlocking {
        val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
        val fileA = File(imagesDir, "plugin_parallel_a.png").apply { writeBytes(makePngBytes(Color.RED, 64, 64)) }
        val fileB = File(imagesDir, "plugin_parallel_b.png").apply { writeBytes(makePngBytes(Color.BLUE, 64, 64)) }
        val shaA = sha256(fileA.readBytes())
        val shaB = sha256(fileB.readBytes())
        val chatImages = PluginChatImages(context)
        val scope = TurnImageScope.create("conv-par", listOf(UIMessage.user("画两张")), chatImages.attachmentRootDirs())

        val allowA = CompletableDeferred<Unit>()
        val jobA = async {
            allowA.await()
            scope.registerToolImage("com.test.draw", "draw", "call-a", 0, fileA, 64, 64, "image/png", shaA)!!
        }
        val jobB = async {
            scope.registerToolImage("com.test.draw", "draw", "call-b", 0, fileB, 64, 64, "image/png", shaB)!!
        }
        val entryB = jobB.await()
        allowA.complete(Unit)
        val entryA = jobA.await()

        assertNotEquals(entryA.id, entryB.id)
        // Selecting entryA by explicit ID retrieves exact red image regardless of completion order.
        val uploadA = chatImages.prepareGalleryUpload(entryA.id, scope)
        assertEquals(shaA, uploadA.originalSha256)
        val uploadB = chatImages.prepareGalleryUpload(entryB.id, scope)
        assertEquals(shaB, uploadB.originalSha256)

        // Previewing entryA must NOT add a third candidate.
        val browser = chatImages.browserTool(scope)
        val prevParts = browser.execute(buildJsonObject { put("action", "preview"); put("attachment_id", entryA.id) })
        assertTrue(meta(prevParts)["success"]!!.jsonPrimitive.boolean)
        val listAfterPreview = meta(browser.execute(buildJsonObject { put("action", "list") }))["images"]!!.jsonArray
        assertEquals(2, listAfterPreview.size)

        // Once the same file enters message history on the next turn, registering it again never duplicates it.
        val historyMsg = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                UIMessagePart.Tool("tc-hist", "draw", "{}", listOf(UIMessagePart.Image(fileA.toURI().toString()))),
            ),
        )
        val nextScope = TurnImageScope.create("conv-par", listOf(historyMsg), chatImages.attachmentRootDirs())
        val duplicateAttempt = nextScope.registerToolImage("com.test.draw", "draw", "call-a", 0, fileA, 64, 64, "image/png", shaA)
        assertEquals(null, duplicateAttempt)
        assertEquals(1, chatImages.gallerySources(nextScope).size)
    }

    @Test
    fun crossConversationBranchRegenCancelAndMissingPermissionAreIsolated() = runBlocking {
        val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
        val file = File(imagesDir, "plugin_isolated.png").apply { writeBytes(makePngBytes(Color.GREEN, 64, 64)) }
        val sha = sha256(file.readBytes())
        val chatImages = PluginChatImages(context)
        val user1 = UIMessage.user("branch 1")
        val user2 = UIMessage.user("branch 2")

        val scope1 = TurnImageScope.create("conv-1", listOf(user1), chatImages.attachmentRootDirs())
        val entry = scope1.registerToolImage("com.test.draw", "draw", "call-1", 0, file, 64, 64, "image/png", sha)!!

        // Another conversation cannot use scope1's temporary ID.
        val otherConv = TurnImageScope.create("conv-2", listOf(user1), chatImages.attachmentRootDirs())
        assertTrue(runCatching { chatImages.prepareGalleryUpload(entry.id, otherConv) }.isFailure)

        // Another branch / regeneration cannot use scope1's temporary ID.
        val otherBranch = TurnImageScope.create("conv-1", listOf(user2), chatImages.attachmentRootDirs())
        assertTrue(runCatching { chatImages.prepareGalleryUpload(entry.id, otherBranch) }.isFailure)

        // Missing conversation_sync permission fails cleanly and never leaks image.
        val params = listOf(PluginToolParameter("img", "string", source = "chat_image_base64"))
        assertTrue(
            runCatching {
                chatImages.resolveToolParameters(
                    parameters = params,
                    params = buildJsonObject { put("attachment_id", entry.id) },
                    scope = scope1,
                    permissions = emptyList(),
                )
            }.isFailure,
        )

        // Unknown ID never falls back to another image even when only 1 image exists.
        assertTrue(runCatching { chatImages.prepareGalleryUpload("turn_unknown", scope1) }.isFailure)

        // Cancelled/closed turn rejects late registration and blocks reading existing temporary ID.
        scope1.close()
        assertEquals(
            null,
            scope1.registerToolImage("com.test.draw", "draw", "call-late", 0, file, 64, 64, "image/png", sha),
        )
        assertTrue(runCatching { chatImages.prepareGalleryUpload(entry.id, scope1) }.isFailure)

        // Corrupt image file fails cleanly and never falls back to a healthy image.
        val corrupt = File(imagesDir, "plugin_corrupt.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val scopeCorrupt = TurnImageScope.create("conv-corrupt", listOf(user1), chatImages.attachmentRootDirs())
        val healthyEntry = scopeCorrupt.registerToolImage("com.test.draw", "draw", "c-ok", 0, file, 64, 64, "image/png", sha)!!
        val badEntry = scopeCorrupt.registerToolImage("com.test.draw", "draw", "c-bad", 0, corrupt, 64, 64, "image/png", "deadbeef")!!
        assertNotEquals(healthyEntry.id, badEntry.id)
        assertTrue(runCatching { chatImages.prepareGalleryUpload(badEntry.id, scopeCorrupt) }.isFailure)
    }

    @Test
    fun manualApprovalPauseAndResumePreservesSameTurnIdAndIdempotentRetry() = runBlocking {
        val imagesDir = File(context.filesDir, "images").apply { mkdirs() }
        val pngBytes = makePngBytes(Color.YELLOW, 64, 48)
        val expectedSha = sha256(pngBytes)
        val drawFile = File(imagesDir, "plugin_approval_resume.png").apply { writeBytes(pngBytes) }
        val drawFileCopy = File(imagesDir, "plugin_approval_resume_retry.png").apply { writeBytes(pngBytes) }
        val chatImages = PluginChatImages(context)

        val userMessage = UIMessage.user("画一张黄色向日葵并收藏")
        val logicalAnchor = TurnImageScope.computeLogicalTurnAnchor(listOf(userMessage))
        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val convId = Uuid.random()
        val session = ConversationSession(
            id = convId,
            initial = Conversation.ofId(convId),
            scope = sessionScope,
            onIdle = {},
        )
        try {
            // Round 1: draw completes inside scope, then save_chat_photo pauses for manual user approval.
            val scope = TurnImageScope.create(
                conversationId = convId.toString(),
                messages = listOf(userMessage),
                allowedRoots = chatImages.attachmentRootDirs(),
                branchAnchorId = logicalAnchor,
            )
            val entry1 = scope.registerToolImage(
                pluginId = "com.test.draw",
                toolName = "draw_generate",
                callKey = "asset_sunflower_1",
                imageIndex = 0,
                file = drawFile,
                width = 64,
                height = 48,
                mime = "image/png",
                sha256 = expectedSha,
            )
            assertNotNull(entry1)
            // P2-03: Idempotent retry of the exact same assetKey + sha256 returns the exact same turn_* ID.
            val entryRetry = scope.registerToolImage(
                pluginId = "com.test.draw",
                toolName = "draw_generate",
                callKey = "asset_sunflower_1",
                imageIndex = 0,
                file = drawFileCopy,
                width = 64,
                height = 48,
                mime = "image/png",
                sha256 = expectedSha,
            )
            assertEquals(entry1!!.id, entryRetry!!.id)

            // Park scope while waiting for manual approval on save_chat_photo.
            session.parkTurnImageScope(scope)

            // User approves save_chat_photo; persisted history now includes the assistant message with draw output
            // AND the approved save_chat_photo call referencing entry1.id.
            val assistantWithApprovedSave = UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(
                    UIMessagePart.Tool(
                        toolCallId = "call_draw",
                        toolName = "draw_generate",
                        input = "{}",
                        output = listOf(UIMessagePart.Image(drawFile.toURI().toString())),
                        approvalState = ToolApprovalState.Approved,
                    ),
                    UIMessagePart.Tool(
                        toolCallId = "call_save",
                        toolName = "save_chat_photo",
                        input = """{"attachment_id":"${entry1.id}"}""",
                        output = emptyList(),
                        approvalState = ToolApprovalState.Approved,
                    ),
                ),
            )
            val resumedMessages = listOf(userMessage, assistantWithApprovedSave)
            val resumedAnchor = TurnImageScope.computeLogicalTurnAnchor(resumedMessages)
            assertEquals(logicalAnchor, resumedAnchor)

            val resumedScope = session.takePausedTurnImageScope(resumedAnchor)
            assertNotNull("Paused TurnImageScope must survive manual approval pause/resume", resumedScope)
            resumedScope!!.refreshBaseMessages(resumedMessages)

            // No duplicate candidate in chat_images(list), and original turn_* ID stays resolvable!
            val listed = meta(chatImages.browse(buildJsonObject { put("action", "list") }, resumedScope))["images"]!!.jsonArray
            assertEquals(1, listed.size)
            assertEquals(entry1.id, listed.single().jsonObject["attachment_id"]!!.jsonPrimitive.content)

            val upload = chatImages.prepareGalleryUpload(entry1.id, resumedScope)
            assertEquals(expectedSha, upload.originalSha256)
            assertArrayEquals(pngBytes, Base64.decode(upload.base64, Base64.DEFAULT))

            // Closing after final completion invalidates turn_* ID cleanly.
            resumedScope.close()
            assertTrue(runCatching { chatImages.prepareGalleryUpload(entry1.id, resumedScope) }.isFailure)
        } finally {
            session.cleanup()
            sessionScope.cancel()
        }
    }
}
