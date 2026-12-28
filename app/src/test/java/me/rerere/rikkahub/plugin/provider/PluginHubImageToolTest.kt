package me.rerere.rikkahub.plugin.provider

import android.app.Application
import android.graphics.Bitmap
import android.util.Base64
import androidx.room.Room
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.files.saveUploadFromBytes
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.plugin.imagehub.ImageHubErrorCode
import me.rerere.rikkahub.plugin.imagehub.ImageHubException
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrant
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrantStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.plugin.model.PluginManifest
import me.rerere.rikkahub.plugin.model.PluginToolDefinition
import me.rerere.rikkahub.plugin.model.PluginToolParameter
import me.rerere.rikkahub.testing.HostFileUriShadow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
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
class PluginHubImageToolTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = AppScope()
    private lateinit var db: AppDatabase
    private lateinit var files: FilesManager
    private lateinit var grants: ImageHubGrantStore
    private lateinit var hub: ImageHubService
    private lateinit var hubImages: PluginHubImages

    private val consumerPluginId = "com.test.hub.consumer"
    private val chatOnlyPluginId = "com.test.chat.only"

    private val consumerToolDef = PluginToolDefinition(
        name = "use_hub_image",
        description = "Use an image from ImageHub",
        parameters = listOf(
            PluginToolParameter("image_id", "string", "Plugin own internal id", required = false),
            PluginToolParameter("image_data", "string", source = "hub_image_base64"),
            PluginToolParameter("image_mime", "string", source = "hub_image_mime"),
            PluginToolParameter("available_hub", "array", source = "hub_images_list"),
        ),
    )

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        files = FilesManager(context, FilesRepository(db.managedFileDao()), scope)
        grants = ImageHubGrantStore(context)
        hub = ImageHubService(context, files, db.imageHubDao(), grants)
        hubImages = PluginHubImages(hub)
    }

    @After
    fun teardown() {
        grants.revokeAll(consumerPluginId)
        grants.revokeAll(chatOnlyPluginId)
        scope.cancel()
        db.close()
    }

    private fun solidPng(width: Int, height: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun hubConsumerPlugin(): PluginInfo = PluginInfo(
        manifest = PluginManifest(
            id = consumerPluginId,
            name = "共享图消费插件",
            description = "Consumes ImageHub items",
            version = "1.0.0",
            author = "test",
            icon = "icon",
            entry = "index.js",
            permissions = listOf("imagehub.read"),
            tools = listOf(consumerToolDef),
        ),
        directory = File(context.filesDir, "plugins/$consumerPluginId").apply { mkdirs() },
        isEnabled = true,
    )

    private fun chatOnlyPlugin(): PluginInfo = PluginInfo(
        manifest = PluginManifest(
            id = chatOnlyPluginId,
            name = "旧聊图插件",
            description = "Only has conversation_sync",
            version = "1.0.0",
            author = "test",
            icon = "icon",
            entry = "index.js",
            permissions = listOf("conversation_sync"),
            tools = listOf(
                PluginToolDefinition(
                    name = "save_chat_photo",
                    description = "Save chat photo",
                    parameters = listOf(
                        PluginToolParameter("image_data", "string", source = "chat_image_base64"),
                    ),
                )
            ),
        ),
        directory = File(context.filesDir, "plugins/$chatOnlyPluginId").apply { mkdirs() },
        isEnabled = true,
    )

    @Test
    fun conversationSyncNeverGrantsImageHubAndDefaultGrantIsDenied() = runBlocking {
        val upload = files.saveUploadFromBytes(solidPng(32, 32, 0xFF112233.toInt()), "shared.png", "image/png")
        val sharedItem = hub.publishFromManagedFile(upload.id)

        val chatPlugin = chatOnlyPlugin()
        val consumer = hubConsumerPlugin()
        assertFalse("conversation_sync must not authorize ImageHub", hubImages.isAuthorizedForRead(chatPlugin))
        assertFalse("Declared imagehub.read without host grant must be denied", hubImages.isAuthorizedForRead(consumer))

        // Browser tool denies when no plugin holds host grant.
        val hubTool = hubImages.browserTool { listOf(chatPlugin, consumer) }
        val listParts = hubTool.execute(buildJsonObject { put("action", "list") })
        val listJson = json.parseToJsonElement((listParts.single() as UIMessagePart.Text).text).jsonObject
        assertEquals("false", listJson["success"]?.jsonPrimitive?.content)
        assertEquals("not_found_or_denied", listJson["code"]?.jsonPrimitive?.content)

        // Parameter injection rejects before reading image.
        try {
            hubImages.resolveToolParameters(
                pluginId = consumerPluginId,
                permissions = consumer.manifest.permissions,
                parameters = consumerToolDef.parameters,
                params = buildJsonObject { put("hub_image_id", sharedItem.id) },
            )
            fail("Expected ImageHubException(NOT_FOUND_OR_DENIED)")
        } catch (e: ImageHubException) {
            assertEquals(ImageHubErrorCode.NOT_FOUND_OR_DENIED, e.errorCode)
        }
    }

    @Test
    fun imageHubBrowsePreviewInjectAndRevokeWithoutFallbackOrIdCollision() = runBlocking {
        val bytesA = solidPng(48, 32, 0xFFFF0000.toInt())
        val bytesB = solidPng(32, 48, 0xFF00FF00.toInt())
        val uploadA = files.saveUploadFromBytes(bytesA, "a.png", "image/png")
        val uploadB = files.saveUploadFromBytes(bytesB, "b.png", "image/png")
        val itemA = hub.publishFromManagedFile(uploadA.id, "ref")
        val itemB = hub.publishFromManagedFile(uploadB.id, "copy")

        // Schema preserves plugin's own image_id while exposing hub_image_id and hiding host-injected fields.
        val schema = pluginToolParameters(consumerToolDef)
        assertTrue(schema.containsKey("hub_image_id"))
        assertTrue(schema.containsKey("image_id"))
        assertFalse(schema.containsKey("attachment_id"))
        assertFalse(schema.containsKey("image_data"))
        assertFalse(schema.containsKey("image_mime"))

        grants.setGrant(consumerPluginId, ImageHubGrant.READ, true)
        val consumer = hubConsumerPlugin()
        assertTrue(hubImages.isAuthorizedForRead(consumer))

        val hubTool = hubImages.browserTool { listOf(consumer) }

        // List shared items: opaque IDs only, no raw file paths.
        val listParts = hubTool.execute(buildJsonObject { put("action", "list"); put("limit", 10) })
        val listJson = json.parseToJsonElement((listParts.single() as UIMessagePart.Text).text).jsonObject
        assertEquals("true", listJson["success"]?.jsonPrimitive?.content)
        val listedIds = listJson["items"]!!.jsonArray.map { it.jsonObject["hub_image_id"]!!.jsonPrimitive.content }.toSet()
        assertEquals(setOf(itemA.id, itemB.id), listedIds)
        assertFalse(listJson.toString().contains(context.filesDir.absolutePath))

        // Preview returns original SHA-256 and a cache-dir preview attachment.
        val previewParts = hubTool.execute(buildJsonObject { put("action", "preview"); put("hub_image_id", itemA.id) })
        val previewMeta = json.parseToJsonElement((previewParts.first() as UIMessagePart.Text).text).jsonObject
        assertEquals(sha256(bytesA), previewMeta["original_sha256"]?.jsonPrimitive?.content)
        val previewImage = previewParts.filterIsInstance<UIMessagePart.Image>().single()
        assertTrue(previewImage.url.contains("imagehub-thumbs"))

        // Missing hub_image_id fails with not_found_or_denied — never falls back to latest!
        try {
            hubImages.resolveToolParameters(
                pluginId = consumerPluginId,
                permissions = consumer.manifest.permissions,
                parameters = consumerToolDef.parameters,
                params = buildJsonObject { put("image_id", "plugin-private-1") },
            )
            fail("Missing hub_image_id must fail")
        } catch (e: ImageHubException) {
            assertEquals(ImageHubErrorCode.NOT_FOUND_OR_DENIED, e.errorCode)
        }

        // Exact hub_image_id injects verified bytes and preserves plugin's own image_id untouched.
        var receipt: JsonObject? = null
        val injected = hubImages.resolveToolParameters(
            pluginId = consumerPluginId,
            permissions = consumer.manifest.permissions,
            parameters = consumerToolDef.parameters,
            params = buildJsonObject {
                put("hub_image_id", itemA.id)
                put("image_id", "nai-internal-42")
                put("image_data", "forged-by-model")
            },
            onImageResolved = { receipt = it },
        )
        assertEquals("nai-internal-42", injected["image_id"]?.jsonPrimitive?.content)
        assertEquals("image/png", injected["image_mime"]?.jsonPrimitive?.content)
        val decoded = Base64.decode(injected["image_data"]!!.jsonPrimitive.content, Base64.DEFAULT)
        assertEquals(sha256(bytesA), sha256(decoded))
        assertNotNull(receipt)
        assertEquals(itemA.id, receipt!!["hub_image_id"]?.jsonPrimitive?.content)
        assertEquals(sha256(bytesA), receipt!!["original_sha256"]?.jsonPrimitive?.content)

        // Tampering with ref source produces source_changed and NEVER falls back to itemB.
        files.getFile(uploadA).writeBytes(bytesB)
        try {
            hubImages.resolveToolParameters(
                pluginId = consumerPluginId,
                permissions = consumer.manifest.permissions,
                parameters = consumerToolDef.parameters,
                params = buildJsonObject { put("hub_image_id", itemA.id) },
            )
            fail("Tampered ref source must throw SOURCE_CHANGED")
        } catch (e: ImageHubException) {
            assertEquals(ImageHubErrorCode.SOURCE_CHANGED, e.errorCode)
        }

        // Revoking grant immediately rejects subsequent list and parameter resolution.
        grants.setGrant(consumerPluginId, ImageHubGrant.READ, false)
        val afterRevoke = hubTool.execute(buildJsonObject { put("action", "list") })
        val afterRevokeJson = json.parseToJsonElement((afterRevoke.first() as UIMessagePart.Text).text).jsonObject
        assertEquals("not_found_or_denied", afterRevokeJson["code"]?.jsonPrimitive?.content)
    }
}
