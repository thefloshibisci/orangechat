/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.app.Application
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import com.dokar.sonner.rememberToasterState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.files.saveUploadFromBytes
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrant
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrantStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.imagehub.ImageHubStorageMode
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.plugin.model.PluginManifest
import me.rerere.rikkahub.plugin.model.PluginWebViewPageConfig
import me.rerere.rikkahub.testing.HostFileUriShadow
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.context.LocalToaster
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [28],
    shadows = [HostFileUriShadow::class],
    qualifiers = "w480dp-h900dp",
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingFilesPageImageHubTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val scope = AppScope()
    private lateinit var db: AppDatabase
    private lateinit var files: FilesManager
    private lateinit var hub: ImageHubService
    private val shown = mutableStateOf(true)
    private val opened = AtomicReference<Pair<String, String>?>()
    private val png get() = Base64.decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        Base64.DEFAULT,
    )
    private val deleteLabel get() = compose.activity.getString(R.string.setting_files_page_delete_content_description)

    @Before
    fun setup() {
        val context = compose.activity.applicationContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        files = FilesManager(context, FilesRepository(db.managedFileDao()), scope)
        hub = ImageHubService(context, files, db.imageHubDao())
    }

    @After
    fun teardown() {
        compose.runOnIdle { shown.value = false }
        compose.waitForIdle()
        ImageHubGrantStore(compose.activity).revokeAll("test.editor")
        scope.cancel()
        db.close()
    }

    private fun show(plugins: List<PluginInfo> = emptyList()) {
        compose.setContent {
            if (shown.value) {
                CompositionLocalProvider(
                    LocalDisplaySettings provides DisplaySetting(),
                    LocalToaster provides rememberToasterState(),
                ) {
                    MaterialTheme {
                        SettingFilesContent(files, { error("Unexpected cleanup") }, hub, plugins) { id, path ->
                            opened.set(id to path)
                        }
                    }
                }
            }
        }
    }

    private fun upload(name: String = "photo.png") = runBlocking {
        files.saveUploadFromBytes(png, name, "image/png")
    }

    private fun awaitText(label: String, count: Int = 1) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().size == count
        }
    }

    private fun tap(label: String) {
        compose.onNodeWithText(label).performClick()
    }

    private fun sheetTap(label: String) {
        awaitText(label)
        compose.onNodeWithText(label).performScrollTo().performClick()
    }

    private fun assertReadOnly() {
        compose.onNodeWithContentDescription("清理文件").assertDoesNotExist()
        compose.onNodeWithContentDescription(deleteLabel).assertDoesNotExist()
        compose.onNodeWithText("多选").assertDoesNotExist()
        compose.onAllNodesWithText("删除", substring = true).assertCountEquals(0)
    }

    @Test
    fun switchingTabsResetsSelectionAndRestrictsCleanupToUploads() {
        upload()
        show()
        awaitText("photo.png")
        listOf("生成图片", "已共享").forEach { tab ->
            compose.onNodeWithContentDescription("清理文件").assertExists()
            tap("多选")
            tap("全选")
            compose.onNodeWithText("删除（1）").assertExists()
            tap(tab)
            assertReadOnly()
            tap("上传文件")
            compose.onNodeWithText("多选").assertIsNotSelected()
            compose.onNodeWithText("删除（1）").assertDoesNotExist()
            tap("多选")
            compose.onNodeWithText("删除（0）").assertExists()
            tap("多选")
        }
    }

    @Test
    fun confirmationCountsOnlyFollowingReferences() {
        val file = upload()
        val copy = runBlocking {
            hub.publishFromManagedFile(file.id)
            hub.publishFromManagedFile(file.id, ImageHubStorageMode.COPY)
        }
        show()
        awaitText("photo.png")
        compose.onNodeWithContentDescription(deleteLabel).performClick()
        awaitText("其中有 1 条“跟随原图”的已共享引用会失效。已独立保存的工作台副本不受影响。")
        tap(compose.activity.getString(R.string.setting_files_page_cancel_action))
        assertArrayEquals(png, runBlocking { hub.resolveOriginal(copy.id).bytes })
    }

    @Test
    fun legacyGeneratedImageIsReadOnlyAndCanBeSavedWithoutCompatiblePlugins() {
        val source = files.getImagesDir().resolve("legacy.png").apply { writeBytes(png) }
        show(listOf(editor(enabled = false), editor(permission = false), editor(page = false)))
        tap("生成图片")
        awaitText("legacy.png")
        compose.onNodeWithText("生成图片 · 未知来源").assertExists()
        assertReadOnly()
        tap("legacy.png")
        awaitText("保存原图")
        compose.onNodeWithText("用其他插件打开").assertDoesNotExist()
        assertReadOnly()
        sheetTap("关闭")
        assertArrayEquals(png, source.readBytes())
        assertNull(opened.get())
        assertTrue(runBlocking { hub.listShared().items.isEmpty() })
    }

    @Test
    fun filtersDistinguishCopyFromMissingReferenceAndAllowIndependentRemoval() {
        val file = upload()
        val ref = runBlocking { hub.publishFromManagedFile(file.id) }
        val copy = runBlocking { hub.publishFromManagedFile(file.id, ImageHubStorageMode.COPY) }
        assertTrue(files.getFile(file).delete())
        show()
        tap("已共享")
        awaitText("原图已失效")
        awaitText("photo.png", 2)
        compose.onAllNodesWithText("跟随原图").assertCountEquals(2)
        compose.onNodeWithText("独立副本").assertExists()
        tap("独立保存")
        awaitText("photo.png")
        compose.onNodeWithText("原图已失效").assertDoesNotExist()
        tap("photo.png")
        sheetTap("删除工作台副本")
        compose.onNodeWithText("删除工作台独立副本，不影响来源原图。").assertExists()
        tap("取消")
        sheetTap("关闭")
        tap("全部")
        awaitText("photo.png", 2)
        compose.onNodeWithTag("mode-ref").performClick()
        awaitText("原图已失效")
        compose.onNodeWithText("独立副本").assertDoesNotExist()
        tap("photo.png")
        compose.onNodeWithText("保存原图").assertDoesNotExist()
        sheetTap("移出共享")
        compose.onNodeWithText("仅移出工作台共享列表，不会删除原文件。").assertExists()
        tap("确认")
        awaitText("暂无符合条件的共享图片")
        assertNull(runBlocking { hub.getSharedItem(ref.id) })
        assertArrayEquals(png, runBlocking { hub.resolveOriginal(copy.id).bytes })
        tap("全部")
        tap("photo.png")
        sheetTap("删除工作台副本")
        tap("确认")
        awaitText("暂无符合条件的共享图片")
        assertNull(runBlocking { hub.getSharedItem(copy.id) })
    }

    private fun editor(enabled: Boolean = true, permission: Boolean = true, page: Boolean = true): PluginInfo {
        val compatible = enabled && permission && page
        val manifest = PluginManifest(
            id = if (compatible) "test.editor" else "test.excluded.$enabled.$permission.$page",
            name = if (compatible) "视频编辑" else "不兼容",
            description = "", author = "", icon = "", version = "1", entry = "main.js",
            permissions = if (permission) listOf("imagehub.import") else emptyList(),
            customPageWebView = if (page) PluginWebViewPageConfig("ui/index.html") else null,
        )
        return PluginInfo(manifest, compose.activity.filesDir, enabled)
    }

    @Test
    fun transferOnlySelectedUploadToFirstFrameOnceWithoutReadGrant() {
        val file = upload()
        upload("other.png")
        show(listOf(editor(), editor(enabled = false), editor(permission = false), editor(page = false)))
        awaitText("photo.png")
        tap("photo.png")
        sheetTap("用其他插件打开")
        compose.onNodeWithText("不兼容").assertDoesNotExist()
        sheetTap("视频编辑")
        assertNull(opened.get())
        sheetTap("首帧")
        compose.waitUntil(10_000) { opened.get() != null }
        assertEquals("test.editor" to "ui/index.html", opened.get())
        runBlocking {
            val ticket = requireNotNull(hub.peekPendingTransfer("test.editor"))
            assertEquals("first_frame", ticket.targetSlot)
            val item = hub.listShared().items.single()
            assertEquals(item.id, ticket.hubImageId)
            assertTrue(item.isRef)
            assertEquals(file.id, db.imageHubDao().getItemById(item.id)?.managedFileId)
            assertFalse(hub.hasGrant("test.editor", ImageHubGrant.READ))
            assertArrayEquals(png, hub.resolveOriginal(item.id, "test.editor", ticket.ticketId).bytes)
            assertNull(hub.consumeTransferTicket(ticket.ticketId, "test.editor"))
        }
    }
}
