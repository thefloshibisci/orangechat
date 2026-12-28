package me.rerere.rikkahub.data.ai.tools

import android.app.Application
import android.graphics.Bitmap
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.ImagePersonaReference
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.db.dao.ManagedFileDAO
import me.rerere.rikkahub.data.db.entity.ManagedFileEntity
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.data.sync.BackupRestoreTransaction
import me.rerere.rikkahub.data.sync.stageBackupArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ImageFaceLockTest {
    private val assistant1Id = Uuid.parse("11111111-1111-1111-1111-111111111111")
    private val assistant2Id = Uuid.parse("22222222-2222-2222-2222-222222222222")

    private fun testPngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun createFilesManager(): FilesManager {
        val app = RuntimeEnvironment.getApplication()
        val fakeDao = object : ManagedFileDAO {
            override fun listByFolder(folder: String): Flow<List<ManagedFileEntity>> = flowOf(emptyList())
            override suspend fun getById(id: Long): ManagedFileEntity? = null
            override suspend fun getByPath(relativePath: String): ManagedFileEntity? = null
            override suspend fun insert(entity: ManagedFileEntity): Long = 1L
            override suspend fun update(entity: ManagedFileEntity) = Unit
            override suspend fun deleteById(id: Long): Int = 0
            override suspend fun deleteByPath(relativePath: String): Int = 0
            override suspend fun deleteByFolder(folder: String): Int = 0
        }
        return FilesManager(
            context = app,
            repository = FilesRepository(fakeDao),
            appScope = AppScope(),
        )
    }

    @Test
    fun `persona slots resolve aliases names and build multi-character face lock prompt`() {
        val settings = Settings(
            displaySetting = DisplaySetting(userNickname = "严谨"),
            assistants = listOf(
                Assistant(id = assistant1Id, name = "南枳"),
                Assistant(id = assistant2Id, name = "小橘"),
            ),
            imageGenerationPersonaRefs = listOf(
                ImagePersonaReference(
                    roleKey = ImagePersonaReference.USER_ROLE_KEY,
                    imagePaths = listOf("persona_refs/user1.png"),
                    appearanceNote = "紫发魔女帽",
                ),
                ImagePersonaReference(
                    roleKey = ImagePersonaReference.assistantRoleKey(assistant1Id),
                    imagePaths = listOf("persona_refs/a1_1.png", "persona_refs/a1_2.png"),
                    appearanceNote = "黑发红瞳、白衬衫红领结",
                ),
            ),
        )
        val slots = ImageFaceLockPrompt.listPersonaSlots(settings, currentAssistantId = assistant1Id)
        assertEquals(3, slots.size)
        assertEquals("用户 · 严谨", slots[0].displayName)
        assertEquals("助手1 · 南枳", slots[1].displayName)
        assertEquals("助手2 · 小橘", slots[2].displayName)

        assertEquals(slots[0], ImageFaceLockPrompt.resolveRoleSlot("user", slots))
        assertEquals(slots[0], ImageFaceLockPrompt.resolveRoleSlot("严谨", slots))
        assertEquals(slots[1], ImageFaceLockPrompt.resolveRoleSlot("self", slots))
        assertEquals(slots[1], ImageFaceLockPrompt.resolveRoleSlot("助手1", slots))
        assertEquals(slots[1], ImageFaceLockPrompt.resolveRoleSlot("南枳", slots))
        assertEquals(slots[2], ImageFaceLockPrompt.resolveRoleSlot("assistant2", slots))

        val fakeFiles = mapOf(
            "persona_refs/user1.png" to File("/tmp/user1.png"),
            "persona_refs/a1_1.png" to File("/tmp/a1_1.png"),
            "persona_refs/a1_2.png" to File("/tmp/a1_2.png"),
        )
        val selection = ImageFaceLockPrompt.resolveSelection(
            requestedRoles = listOf("self", "user", "小橘"),
            slots = slots,
            resolveFile = { fakeFiles[it] },
        )
        assertEquals(listOf("南枳", "严谨"), selection.usedRoleLabels)
        assertEquals(3, selection.allImageFiles.size)
        assertEquals(listOf("助手2 · 小橘"), selection.unresolvedRoles)

        val prompt = ImageFaceLockPrompt.buildFaceLockPrompt(
            userPrompt = "两人在雪地里喝热可可",
            resolvedSlots = selection.resolvedSlots,
            extraReferenceCount = 1,
        )
        assertTrue(prompt.contains("Character \"南枳\" (assistant): match Reference images #1, #2."))
        assertTrue(prompt.contains("黑发红瞳、白衬衫红领结"))
        assertTrue(prompt.contains("Character \"严谨\" (user): match Reference image #3."))
        assertTrue(prompt.contains("Reference image #4"))
        assertTrue(prompt.contains("两人在雪地里喝热可可"))
    }

    @Test
    fun `persona reference storage isolates files inside persona_refs and resists traversal and chat cleanup`() = runBlocking {
        val filesManager = createFilesManager()
        val storedPath = filesManager.savePersonaReferenceFromBytes(testPngBytes(), "image/png")
        assertTrue(storedPath.startsWith("${FileFolders.PERSONA_REFS}/"))

        val resolved = filesManager.resolvePersonaReferenceFile(storedPath)
        assertNotNull(resolved)
        assertTrue(resolved!!.isFile)
        assertEquals(filesManager.personaRefsDirectory().canonicalFile, resolved.parentFile?.canonicalFile)

        // Path traversal and outside files must be rejected
        assertNull(filesManager.resolvePersonaReferenceFile("../upload/secret.png"))
        assertNull(filesManager.resolvePersonaReferenceFile("persona_refs/../secret.png"))
        assertNull(filesManager.resolvePersonaReferenceFile("persona_refs/sub/nested.png"))

        // deleteChatFiles must NEVER delete persona reference portraits
        filesManager.deleteChatFiles(listOf(resolved.toUri()))
        assertTrue(resolved.exists())

        // Explicit deletion removes the portrait cleanly
        assertTrue(filesManager.deletePersonaReferenceFile(storedPath))
        assertFalse(resolved.exists())
        assertNull(filesManager.resolvePersonaReferenceFile(storedPath))
    }

    @Test
    fun `backup archive stager restores persona_refs files and skips nested or temp files`() = runBlocking {
        val root = File(RuntimeEnvironment.getApplication().cacheDir, "persona_backup_test_${System.nanoTime()}")
        root.mkdirs()
        try {
            val archive = File(root, "backup.zip")
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("${FileFolders.PERSONA_REFS}/portrait.png"))
                zip.write(testPngBytes())
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("${FileFolders.PERSONA_REFS}/nested/bad.png"))
                zip.write(byteArrayOf(1, 2, 3))
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("${FileFolders.PERSONA_REFS}/temp.tmp"))
                zip.write(byteArrayOf(4, 5, 6))
                zip.closeEntry()
            }
            val tx = BackupRestoreTransaction(File(root, "live"))
            val staged = stageBackupArchive(
                archive = archive,
                transaction = tx,
                restoreFiles = true,
                restoreDatabase = false,
                includePlugins = false,
            )
            assertEquals(listOf("files/${FileFolders.PERSONA_REFS}/portrait.png"), staged.files)
            assertTrue(tx.stagePath("files/${FileFolders.PERSONA_REFS}/portrait.png").isFile)
        } finally {
            root.deleteRecursively()
        }
    }
}
