package me.rerere.rikkahub.plugin.imagehub

import android.app.Application
import android.util.Base64
import androidx.core.net.toUri
import androidx.room.Room
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.files.saveUploadFromBytes
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.plugin.data.PluginDataStore
import me.rerere.rikkahub.plugin.manager.PluginHostGrantStore
import me.rerere.rikkahub.service.ChatAttachmentMaintenance
import me.rerere.rikkahub.testing.HostFileUriShadow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, shadows = [HostFileUriShadow::class])
class ImageHubServiceTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = AppScope()
    private lateinit var db: AppDatabase
    private lateinit var files: FilesManager
    private lateinit var grants: ImageHubGrantStore
    private lateinit var hub: ImageHubService
    private val encoded = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    private val png get() = Base64.decode(encoded, Base64.DEFAULT)
    private val plugin = "test.image"

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        files = FilesManager(context, FilesRepository(db.managedFileDao()), scope)
        grants = ImageHubGrantStore(context)
        hub = ImageHubService(context, files, db.imageHubDao(), grants)
    }

    @After
    fun teardown() {
        grants.revokeAll(plugin)
        scope.cancel()
        db.close()
    }

    private suspend fun expect(code: ImageHubErrorCode, action: suspend () -> Unit) {
        try {
            action()
            fail("Expected ${code.code}")
        } catch (error: ImageHubException) {
            assertEquals(code, error.errorCode)
        }
    }

    @Test
    fun managedCopiesSurviveAttachmentMaintenanceAndRefRemoval() = runBlocking {
        val upload = files.saveUploadFromBytes(png, "a.png", "image/png")
        val ref = hub.publishFromManagedFile(upload.id)
        assertEquals(upload.id, db.imageHubDao().getItemById(ref.id)?.managedFileId)
        assertEquals(1, hub.countSharedRefsForManagedFiles(setOf(upload.id)))
        assertTrue(files.list(FileFolders.IMAGE_HUB).isEmpty())
        val copy = hub.publishFromManagedFile(upload.id, "copy", "retry")
        assertEquals(copy, hub.publishFromManagedFile(upload.id, "copy", "retry"))
        val managed = files.list(FileFolders.IMAGE_HUB).single()
        val repo = ConversationRepository(
            db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db, files, MessageFtsManager(db),
        )
        val maintenance = ChatAttachmentMaintenance(context, files, repo, { emptyList() }, { _, _ -> })
        assertEquals(0, maintenance.deleteManagedAttachments(setOf(managed.id)))
        files.deleteChatFiles(listOf(files.getFile(managed).toUri()))
        assertTrue(files.getFile(managed).isFile)
        assertFalse(files.deleteImageHubCopy(upload.id))
        assertFalse(hub.unshare(copy.id))
        assertFalse(hub.removeCopy(ref.id))
        assertTrue(hub.unshare(ref.id))
        assertArrayEquals(png, hub.resolveOriginal(copy.id).bytes)
        assertTrue(hub.removeCopy(copy.id))
        assertNull(files.get(managed.id))
        assertFalse(files.getFile(managed).exists())
        assertTrue(files.getFile(upload).isFile)
    }

    @Test
    fun cleanupLeavesIndexedCopiesUploadsGeneratedImagesAndFreshTempFiles() = runBlocking {
        val source = File(files.getImagesDir(), "source.png").apply { writeBytes(png) }
        val upload = files.saveUploadFromBytes(png, "a.png")
        val copy = hub.publishFromManagedFile(upload.id, "copy")
        val orphan = files.saveImageHubCopyFromBytes(png, "orphan.png", "image/png")
        val dir = files.imageHubDirectory()
        val stale = File(dir, "old.tmp").apply {
            writeBytes(png)
            assertTrue(setLastModified(1000L))
        }
        val fresh = File(dir, "new.tmp").apply { writeBytes(png) }
        assertEquals(2, hub.cleanupOrphansAndTempFiles())
        assertNull(files.get(orphan.id))
        assertFalse(files.getFile(orphan).exists())
        assertFalse(stale.exists())
        assertTrue(fresh.exists() && source.exists() && files.getFile(upload).exists())
        assertArrayEquals(png, hub.resolveOriginal(copy.id).bytes)
    }

    @Test
    fun readGrantAndSingleUseTicketHaveSeparateScopes() = runBlocking {
        val upload = files.saveUploadFromBytes(png, "a.png")
        val ref = hub.publishFromManagedFile(upload.id)
        val copy = hub.publishFromManagedFile(upload.id, "copy")
        val denied = ImageHubErrorCode.NOT_FOUND_OR_DENIED
        expect(denied) { hub.listShared(plugin) }
        val ticket = hub.createTransferTicket(ref.id, plugin, "input")
        expect(denied) { hub.resolveOriginal(ref.id, "other", ticket.ticketId) }
        expect(denied) { hub.resolveOriginal(copy.id, plugin, ticket.ticketId) }
        assertNull(hub.consumeTransferTicket(ticket.ticketId, "other"))
        assertEquals(ticket, hub.peekPendingTransfer(plugin))
        assertArrayEquals(png, hub.resolveOriginal(ref.id, plugin, ticket.ticketId).bytes)
        expect(denied) { hub.resolveOriginal(ref.id, plugin, ticket.ticketId) }
        expect(denied) { hub.resolveOriginal(ref.id, plugin) }
        grants.setGrant(plugin, ImageHubGrant.READ, true)
        val first = hub.listShared(plugin, limit = 1)
        val second = hub.listShared(plugin, requireNotNull(first.nextCursor), limit = 1)
        assertEquals(setOf(ref.id, copy.id), setOf(first.items.single().id, second.items.single().id))
        assertNull(second.nextCursor)
        assertEquals(copy, hub.listShared(plugin, storageMode = "copy").items.single())
    }

    @Test
    fun generatedRefsNeverFallBackAndProvenanceRequiresMatchingBytes() = runBlocking {
        val dir = files.getImagesDir()
        val source = File(dir, "first.png").apply { writeBytes(png) }
        val other = File(dir, "other.png").apply { writeBytes(png) }
        assertTrue(hub.listGeneratedImages().all { it.producerPluginId == null })
        expect(ImageHubErrorCode.NOT_FOUND_OR_DENIED) { hub.publishFromGeneratedFile("../images/first.png") }
        grants.setAutoShareEnabled(plugin, true)
        hub.registerGeneratedProvenance(
            source.name, plugin, "paint", "asset", "image/png", 1, 1, png.size.toLong(), png.hubSha256(),
        )
        grants.setAutoShareEnabled(plugin, false)
        val ref = hub.listShared().items.single()
        assertEquals(plugin, ref.producerId)
        val copy = hub.publishFromGeneratedFile(source.name, "copy")
        source.writeBytes(png + byteArrayOf(1))
        assertNull(hub.listGeneratedImages().single { it.fileName == source.name }.producerPluginId)
        expect(ImageHubErrorCode.SOURCE_CHANGED) { hub.resolveOriginal(ref.id) }
        assertEquals("source_changed", db.imageHubDao().getItemById(ref.id)?.state)
        val missing = hub.publishFromGeneratedFile(other.name)
        assertTrue(other.delete())
        expect(ImageHubErrorCode.NOT_FOUND_OR_DENIED) { hub.resolveOriginal(missing.id) }
        assertEquals("source_missing", db.imageHubDao().getItemById(missing.id)?.state)
        assertArrayEquals(png, hub.resolveOriginal(copy.id).bytes)
    }

    @Test
    fun corruptedPrivateAssetsFailAndUninstallOnlyInvalidatesPrivateRefs() = runBlocking {
        val store = PluginDataStore(context, plugin)
        store.setData("asset", """{"chunks":2}""")
        store.setData("asset.0", encoded.take(7))
        store.setData("asset.1", "?!")
        expect(ImageHubErrorCode.INVALID_IMAGE) { hub.readPluginPrivateAssetBytes(plugin, "asset") }
        store.setData("asset.0", "YWJj")
        store.setData("asset.1", "ZA==")
        expect(ImageHubErrorCode.INVALID_IMAGE) { hub.readPluginPrivateAssetBytes(plugin, "asset") }
        store.setData("asset.0", encoded.take(7))
        store.setData("asset.1", encoded.drop(7))
        expect(ImageHubErrorCode.NOT_FOUND_OR_DENIED) { hub.readPluginPrivateAssetBytes("other", "asset") }
        expect(ImageHubErrorCode.NOT_FOUND_OR_DENIED) { hub.publishFromPluginAsset(plugin, "asset") }
        grants.setGrant(plugin, ImageHubGrant.PUBLISH, true)
        val ref = hub.publishFromPluginAsset(plugin, "asset", "ref")
        val copy = hub.publishFromPluginAsset(plugin, "asset")
        assertArrayEquals(png, hub.resolveOriginal(ref.id).bytes)
        hub.createTransferTicket(copy.id, plugin, "input")
        assertTrue(PluginHostGrantStore(context).revokeAll(plugin).imageHubGrantRemoved)
        assertNull(hub.peekPendingTransfer(plugin))
        grants.setGrant(plugin, ImageHubGrant.READ, true)
        hub.onPluginUninstalled(plugin)
        assertFalse(grants.hasGrant(plugin, ImageHubGrant.READ))
        assertFalse(grants.hasGrant(plugin, ImageHubGrant.PUBLISH))
        assertEquals("source_missing", db.imageHubDao().getItemById(ref.id)?.state)
        expect(ImageHubErrorCode.NOT_FOUND_OR_DENIED) { hub.resolveOriginal(ref.id) }
        assertArrayEquals(png, hub.resolveOriginal(copy.id).bytes)
    }

    @Test
    fun repeatedRefShareDeduplicatesAndDuplicateMergeRemapsUploadRefs() = runBlocking {
        val uploadA = files.saveUploadFromBytes(png, "dup_a.png", "image/png")
        val uploadB = files.saveUploadFromBytes(png, "dup_b.png", "image/png")
        // Ensure uploadA is deterministically selected as the older survivor while uploadB is merged away.
        assertTrue(files.getFile(uploadA).setLastModified(1000L))
        assertTrue(files.getFile(uploadB).setLastModified(2000L))

        // P2-01: Repeated REF publish of the same upload reuses the existing active hub item.
        val sharedB1 = hub.publishFromManagedFile(uploadB.id, ImageHubStorageMode.REF)
        val sharedB2 = hub.publishFromManagedFile(uploadB.id, ImageHubStorageMode.REF)
        assertEquals(sharedB1.id, sharedB2.id)
        assertEquals(1, hub.countSharedRefsForManagedFiles(setOf(uploadB.id)))

        // P2-02: Merging duplicate uploads remaps shared REF to surviving file so it stays resolvable.
        val settingsStore = SettingsStore(context, scope).also { it.settingsFlow.value = Settings(init = false) }
        val repo = ConversationRepository(
            db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db, files, MessageFtsManager(db), settingsStore,
        )
        val maintenance = ChatAttachmentMaintenance(
            context, files, repo, { emptyList() }, { _, _ -> }, imageHubDao = db.imageHubDao(),
        )
        val mergeResult = maintenance.mergeDuplicateAttachments()
        assertEquals(1, mergeResult.removed)
        assertFalse(files.getFile(uploadB).exists())
        assertTrue(files.getFile(uploadA).isFile)
        assertEquals(uploadA.id, db.imageHubDao().getItemById(sharedB1.id)?.managedFileId)
        assertArrayEquals(png, hub.resolveOriginal(sharedB1.id).bytes)
    }
}
