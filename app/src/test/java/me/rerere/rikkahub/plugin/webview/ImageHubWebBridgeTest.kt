package me.rerere.rikkahub.plugin.webview

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.plugin.data.PluginDataStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrant
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrantStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.imagehub.ImageHubStorageMode
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.plugin.model.PluginManifest
import me.rerere.rikkahub.testing.HostFileUriShadow
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class ImageHubWebBridgeTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val appScope = AppScope()
    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private lateinit var db: AppDatabase
    private lateinit var files: FilesManager
    private lateinit var grants: ImageHubGrantStore
    private lateinit var hub: ImageHubService

    private val drawingPluginId = "com.test.drawing.workshop"
    private val hailuoPluginId = "com.test.hailuo.video"

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        files = FilesManager(context, FilesRepository(db.managedFileDao()), appScope)
        grants = ImageHubGrantStore(context)
        hub = ImageHubService(context, files, db.imageHubDao(), grants)
    }

    @After
    fun teardown() {
        grants.revokeAll(drawingPluginId)
        grants.revokeAll(hailuoPluginId)
        bridgeScope.cancel()
        appScope.cancel()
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

    private fun storeChunkedAsset(pluginId: String, key: String, bytes: ByteArray, chunkCount: Int) {
        val store = PluginDataStore(context, pluginId)
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val step = (encoded.length + chunkCount - 1) / chunkCount
        val chunks = encoded.chunked(step.coerceAtLeast(1))
        chunks.forEachIndexed { idx, chunk -> store.setData("$key.$idx", chunk) }
        store.setData(key, """{"chunks":${chunks.size},"mime":"image/png"}""")
    }

    private fun pluginInfo(id: String, permissions: List<String>): PluginInfo = PluginInfo(
        manifest = PluginManifest(
            id = id,
            name = id,
            description = id,
            version = "1.0.0",
            author = "test",
            icon = "icon",
            entry = "index.js",
            permissions = permissions,
        ),
        directory = File(context.filesDir, "plugins/$id").apply { mkdirs() },
        isEnabled = true,
    )

    @Test
    fun ninetySixChunkPrivatePreviewStreamsNativelyAndRejectsCrossPluginOrBadToken() = runBlocking {
        // Produce a PNG large enough to split across 96 chunks cleanly.
        val png = solidPng(128, 128, 0xFF336699.toInt())
        val padKey = "draw_asset_96"
        storeChunkedAsset(drawingPluginId, padKey, png, chunkCount = 96)
        val store = PluginDataStore(context, drawingPluginId)
        val chunkMeta = store.getData(padKey)
        assertNotNull(chunkMeta)

        var token = "media-token-drawing-1"
        var active = true
        val drawingBridge = ImageHubWebBridge(
            pluginInfo = pluginInfo(drawingPluginId, listOf("imagehub.publish")),
            dataStore = store,
            imageHubService = hub,
            scope = bridgeScope,
            mediaPageTokenProvider = { token },
            isPageActive = { active },
            onRequestConsent = { _, cb -> cb(false) },
            onOpenWithPlugin = {},
            post = {},
        )

        // Native streaming thumbnail succeeds with no-store and nosniff headers.
        val thumbUri = Uri.parse(ImageHubWebBridge.privatePreviewUrl(token, padKey, 64))
        val okResp = drawingBridge.interceptMediaRequest(thumbUri, "GET", trustedPage = true, trustedReferer = true)
        assertEquals(200, okResp.statusCode)
        assertEquals("image/png", okResp.mimeType)
        assertEquals("no-store", okResp.responseHeaders["Cache-Control"])
        assertEquals("nosniff", okResp.responseHeaders["X-Content-Type-Options"])
        val decodedThumb = okResp.data.use { BitmapFactory.decodeStream(it) }
        assertNotNull(decodedThumb)
        assertTrue(maxOf(decodedThumb!!.width, decodedThumb.height) <= 64)
        decodedThumb.recycle()

        // Untrusted page, bad referer, POST method, wrong token, or destroyed page all get 403.
        assertEquals(403, drawingBridge.interceptMediaRequest(thumbUri, "GET", trustedPage = false, trustedReferer = true).statusCode)
        assertEquals(403, drawingBridge.interceptMediaRequest(thumbUri, "GET", trustedPage = true, trustedReferer = false).statusCode)
        assertEquals(403, drawingBridge.interceptMediaRequest(thumbUri, "POST", trustedPage = true, trustedReferer = true).statusCode)
        val wrongTokenUri = Uri.parse(ImageHubWebBridge.privatePreviewUrl("stale-token", padKey, 64))
        assertEquals(403, drawingBridge.interceptMediaRequest(wrongTokenUri, "GET", trustedPage = true, trustedReferer = true).statusCode)

        // Another plugin cannot read drawingPluginId's private asset key.
        val hailuoBridge = ImageHubWebBridge(
            pluginInfo = pluginInfo(hailuoPluginId, listOf("imagehub.import")),
            dataStore = PluginDataStore(context, hailuoPluginId),
            imageHubService = hub,
            scope = bridgeScope,
            mediaPageTokenProvider = { "media-token-hailuo-1" },
            isPageActive = { true },
            onRequestConsent = { _, cb -> cb(false) },
            onOpenWithPlugin = {},
            post = {},
        )
        val crossUri = Uri.parse(ImageHubWebBridge.privatePreviewUrl("media-token-hailuo-1", padKey, 64))
        assertEquals(404, hailuoBridge.interceptMediaRequest(crossUri, "GET", trustedPage = true, trustedReferer = true).statusCode)

        // Page navigation/destruction immediately invalidates old token.
        token = "media-token-drawing-2"
        assertEquals(403, drawingBridge.interceptMediaRequest(thumbUri, "GET", trustedPage = true, trustedReferer = true).statusCode)
        active = false
        val newUri = Uri.parse(ImageHubWebBridge.privatePreviewUrl(token, padKey, 64))
        assertEquals(403, drawingBridge.interceptMediaRequest(newUri, "GET", trustedPage = true, trustedReferer = true).statusCode)
    }

    @Test
    fun drawingToHailuoFirstFrameHandoffRespectsTicketScopeAndSlotOccupied() = runBlocking {
        val firstPng = solidPng(64, 48, 0xFFE53935.toInt())
        val secondPng = solidPng(64, 48, 0xFF1E88E5.toInt())
        storeChunkedAsset(drawingPluginId, "gen_1", firstPng, chunkCount = 4)
        storeChunkedAsset(drawingPluginId, "gen_2", secondPng, chunkCount = 4)

        // User-confirmed native host handoff publishes single asset without permanent global read grant for Hailuo.
        val item1 = hub.publishFromPluginAssetByHost(drawingPluginId, "gen_1", ImageHubStorageMode.COPY)
        val item2 = hub.publishFromPluginAssetByHost(drawingPluginId, "gen_2", ImageHubStorageMode.COPY)
        val ticket1 = hub.createTransferTicket(item1.id, hailuoPluginId, "first_frame")

        assertFalse(grants.hasGrant(hailuoPluginId, ImageHubGrant.READ))

        val hailuoStore = PluginDataStore(context, hailuoPluginId)
        val hailuoToken = "hailuo-page-token-1"
        val hailuoBridge = ImageHubWebBridge(
            pluginInfo = pluginInfo(hailuoPluginId, listOf("imagehub.import")),
            dataStore = hailuoStore,
            imageHubService = hub,
            scope = bridgeScope,
            mediaPageTokenProvider = { hailuoToken },
            isPageActive = { true },
            onRequestConsent = { _, cb -> cb(false) },
            onOpenWithPlugin = {},
            post = {},
        )

        // Preview via ticket works for item1 and DOES NOT consume ticket1; item2 without ticket is 403.
        val item1PreviewUri = Uri.parse(ImageHubWebBridge.sharedPreviewUrl(hailuoToken, item1.id, 128, ticket1.ticketId))
        val previewResp = hailuoBridge.interceptMediaRequest(item1PreviewUri, "GET", trustedPage = true, trustedReferer = true)
        assertEquals(200, previewResp.statusCode)
        previewResp.data.close()

        val item2UnauthorizedUri = Uri.parse(ImageHubWebBridge.sharedPreviewUrl(hailuoToken, item2.id, 128, null))
        assertEquals(403, hailuoBridge.interceptMediaRequest(item2UnauthorizedUri, "GET", trustedPage = true, trustedReferer = true).statusCode)

        // Import item1 into Hailuo first_frame: zero chat, zero generation, zero billing, exact SHA-256 preserved.
        val imported1 = hailuoBridge.importIntoPluginDataStore(
            hubImageId = item1.id,
            targetSlot = "first_frame",
            ticketId = ticket1.ticketId,
            requestId = "req_first_1",
            overwrite = false,
        )
        assertTrue(imported1.getBoolean("ok"))
        assertEquals("first_frame", imported1.getString("targetSlot"))
        assertEquals(sha256(firstPng), imported1.getString("sha256"))
        assertFalse(imported1.getBoolean("overwritten"))
        assertFalse(imported1.getBoolean("generated"))
        assertFalse(imported1.getBoolean("billed"))

        // Verify Hailuo owns an independent copy in its own PluginDataStore.
        val (importedBytes, importedMime) = hub.readPluginPrivateAssetBytes(hailuoPluginId, imported1.getString("assetKey"))
        assertEquals("image/png", importedMime)
        assertArrayEquals(firstPng, importedBytes)

        // Idempotent retry with same requestId returns cached receipt even though ticket1 was consumed.
        val replay1 = hailuoBridge.importIntoPluginDataStore(
            hubImageId = item1.id,
            targetSlot = "first_frame",
            ticketId = ticket1.ticketId,
            requestId = "req_first_1",
            overwrite = false,
        )
        assertTrue(replay1.getBoolean("ok"))
        assertEquals(imported1.getString("assetKey"), replay1.getString("assetKey"))
        assertNull(hub.peekPendingTransfer(hailuoPluginId))

        // Second handoff to the same occupied first_frame slot defaults to overwrite=false -> slot_occupied,
        // and keeps ticket2 alive so explicit user confirmation with overwrite=true succeeds.
        val ticket2 = hub.createTransferTicket(item2.id, hailuoPluginId, "first_frame")
        val collision = hailuoBridge.importIntoPluginDataStore(
            hubImageId = item2.id,
            targetSlot = "first_frame",
            ticketId = ticket2.ticketId,
            requestId = "req_first_2",
            overwrite = false,
        )
        assertFalse(collision.getBoolean("ok"))
        assertEquals("slot_occupied", collision.getString("code"))
        assertNotNull("Ticket must remain valid until user confirms overwrite", hub.validateTransferTicket(ticket2.ticketId, hailuoPluginId, item2.id))

        val overwritten = hailuoBridge.importIntoPluginDataStore(
            hubImageId = item2.id,
            targetSlot = "first_frame",
            ticketId = ticket2.ticketId,
            requestId = "req_first_2",
            overwrite = true,
        )
        assertTrue(overwritten.getBoolean("ok"))
        assertTrue(overwritten.getBoolean("overwritten"))
        assertEquals(sha256(secondPng), overwritten.getString("sha256"))
    }

    @Test
    fun concurrentImportsIntoSameSlotSerializeAndEnforceSlotOccupied() = runBlocking {
        val png1 = solidPng(48, 48, 0xFF43A047.toInt())
        val png2 = solidPng(48, 48, 0xFF8E24AA.toInt())
        storeChunkedAsset(drawingPluginId, "race_1", png1, chunkCount = 2)
        storeChunkedAsset(drawingPluginId, "race_2", png2, chunkCount = 2)
        val item1 = hub.publishFromPluginAssetByHost(drawingPluginId, "race_1", ImageHubStorageMode.COPY)
        val item2 = hub.publishFromPluginAssetByHost(drawingPluginId, "race_2", ImageHubStorageMode.COPY)
        grants.setGrant(hailuoPluginId, ImageHubGrant.READ, true)

        val hailuoBridge = ImageHubWebBridge(
            pluginInfo = pluginInfo(hailuoPluginId, listOf("imagehub.read", "imagehub.import")),
            dataStore = PluginDataStore(context, hailuoPluginId),
            imageHubService = hub,
            scope = bridgeScope,
            mediaPageTokenProvider = { "race-token" },
            isPageActive = { true },
            onRequestConsent = { _, cb -> cb(true) },
            onOpenWithPlugin = {},
            post = {},
        )

        val results = listOf(
            async(Dispatchers.Default) {
                hailuoBridge.importIntoPluginDataStore(item1.id, "reference", null, "race_req_1", overwrite = false)
            },
            async(Dispatchers.Default) {
                hailuoBridge.importIntoPluginDataStore(item2.id, "reference", null, "race_req_2", overwrite = false)
            },
        ).awaitAll()

        val winners = results.filter { it.optBoolean("ok") }
        val collisions = results.filter { !it.optBoolean("ok") && it.optString("code") == "slot_occupied" }
        assertEquals("Exactly one concurrent import may claim the empty slot", 1, winners.size)
        assertEquals("The competing import must receive slot_occupied", 1, collisions.size)
    }

    @Test
    fun stalePageEpochDropsLateConsentAndBridgeCallback() = runBlocking {
        var epoch = 1L
        val postedScripts = mutableListOf<String>()
        var pendingConsentCallback: ((Boolean) -> Unit)? = null
        val bridge = ImageHubWebBridge(
            pluginInfo = pluginInfo(hailuoPluginId, listOf("imagehub.read")),
            dataStore = PluginDataStore(context, hailuoPluginId),
            imageHubService = hub,
            scope = bridgeScope,
            mediaPageTokenProvider = { "epoch-token-$epoch" },
            pageEpochProvider = { epoch },
            isPageActive = { true },
            onRequestConsent = { _, cb -> pendingConsentCallback = cb },
            onOpenWithPlugin = {},
            post = { postedScripts += it },
        )

        bridge.handle("imageHubList", mapOf("callbackId" to "cb_1"))
        assertNotNull(pendingConsentCallback)
        // Simulate page reload before user responds to consent dialog.
        epoch = 2L
        pendingConsentCallback!!.invoke(true)
        assertTrue("Reloaded page must not receive stale cb_1 callback", postedScripts.isEmpty())
        assertFalse("Stale consent must not grant permission after reload", grants.hasGrant(hailuoPluginId, ImageHubGrant.READ))
    }
}
