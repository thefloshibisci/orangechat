/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.files

import androidx.room.Room
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.repository.FilesRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, manifest = Config.NONE, sdk = [35])
class FilesManagerZipLimitTest {
    private var database: AppDatabase? = null
    private var scope: AppScope? = null

    @After
    fun tearDown() {
        runBlocking {
            scope?.coroutineContext?.get(Job)?.cancelAndJoin()
            database?.close()
        }
    }

    @Test
    fun oversizedEntryIsReportedAndPartialFileIsRemoved() {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        database = db
        val appScope = AppScope()
        scope = appScope
        val manager = FilesManager(context, FilesRepository(db.managedFileDao()), appScope)
        val uploadDirectory = context.filesDir.resolve("upload")
        val originalUploadFiles = uploadDirectory.listFiles().orEmpty().map { it.name }.toSet()

        val zipFile = context.cacheDir.resolve("zip-limit-test.zip")
        zipFile.writeBytes(createZipWithOversizedPdf())

        try {
            val result = manager.extractZipToChatFiles(zipFile.toUri(), zipFile.name)
            val addedFiles = uploadDirectory.listFiles().orEmpty().filter { it.name !in originalUploadFiles }

            assertEquals(2, result.documents.size)
            assertTrue(result.documents.any { it.fileName == "before.txt" })
            assertTrue(result.documents.any { it.fileName == "${zipFile.name}_skipped_files.txt" })
            assertTrue(addedFiles.any {
                it.name.endsWith(".txt") && it.readText().contains("large.pdf") &&
                    it.readText().contains("remaining ZIP entries were skipped")
            })
            assertEquals(0, addedFiles.count { it.name.endsWith(".pdf") })
            assertFalse(result.documents.any { it.fileName == "after.txt" })
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun oversizedUnknownEntryIsSkippedWithoutAbortingFollowingEntries() {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        database = db
        val appScope = AppScope()
        scope = appScope
        val manager = FilesManager(context, FilesRepository(db.managedFileDao()), appScope)
        val uploadDirectory = context.filesDir.resolve("upload")
        val originalUploadFiles = uploadDirectory.listFiles().orEmpty().map { it.name }.toSet()

        val zipFile = context.cacheDir.resolve("zip-unknown-limit-test.zip")
        zipFile.writeBytes(createZipWithOversizedUnknownFile())

        try {
            val result = manager.extractZipToChatFiles(zipFile.toUri(), zipFile.name)
            val addedFiles = uploadDirectory.listFiles().orEmpty().filter { it.name !in originalUploadFiles }

            assertEquals(3, result.documents.size)
            assertTrue(result.hasSkippedEntries)
            assertTrue(result.documents.any { it.fileName == "before.txt" })
            assertTrue(result.documents.any { it.fileName == "after.txt" })
            assertTrue(result.documents.any { it.fileName == "${zipFile.name}_skipped_files.txt" })
            assertTrue(addedFiles.any {
                it.name.endsWith(".txt") && it.readText().contains("- unknown.bin")
            })
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun discardZipEntryBoundedAllowsZeroByteEntryAtExactBudgetBoundary() {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        database = db
        val appScope = AppScope()
        scope = appScope
        val manager = FilesManager(context, FilesRepository(db.managedFileDao()), appScope)

        val drained = manager.discardZipEntryBounded(java.io.ByteArrayInputStream(ByteArray(0)), 0L)
        assertEquals(0L, drained)
    }

    @Test
    fun archiveCanExceedPreviousTotalExtractionLimit() {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        database = db
        val appScope = AppScope()
        scope = appScope
        val manager = FilesManager(context, FilesRepository(db.managedFileDao()), appScope)
        val uploadDirectory = context.filesDir.resolve("upload")
        val originalUploadFiles = uploadDirectory.listFiles().orEmpty().map { it.name }.toSet()

        val zipFile = context.cacheDir.resolve("zip-expanded-over-previous-limit-test.zip")
        zipFile.writeBytes(createZipOverPreviousTotalLimit())

        try {
            val result = manager.extractZipToChatFiles(zipFile.toUri(), zipFile.name)
            val extractedPdfs = uploadDirectory.listFiles().orEmpty()
                .filter { it.name !in originalUploadFiles && it.name.endsWith(".pdf") }

            assertEquals(4, result.documents.size)
            assertFalse(result.hasSkippedEntries)
            assertEquals(4, extractedPdfs.size)
            assertEquals(80L * 1024 * 1024, extractedPdfs.sumOf { it.length() })
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun manySkippedEntriesAreBoundedAndReported() {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        database = db
        val appScope = AppScope()
        scope = appScope
        val manager = FilesManager(context, FilesRepository(db.managedFileDao()), appScope)
        val uploadDirectory = context.filesDir.resolve("upload")
        val originalUploadFiles = uploadDirectory.listFiles().orEmpty().map { it.name }.toSet()

        val zipFile = context.cacheDir.resolve("zip-entry-count-limit-test.zip")
        zipFile.writeBytes(createZipWithManySkippedEntries())

        try {
            val result = manager.extractZipToChatFiles(zipFile.toUri(), zipFile.name)
            val addedFiles = uploadDirectory.listFiles().orEmpty().filter { it.name !in originalUploadFiles }
            val summary = addedFiles.single { it.name.endsWith(".txt") }.readText()

            assertEquals(1, result.documents.size)
            assertTrue(result.hasSkippedEntries)
            assertTrue(summary, summary.contains("additional skipped entries omitted"))
            assertTrue(summary.length < 60_000)
        } finally {
            zipFile.delete()
        }
    }

    private fun createZipWithOversizedPdf(): ByteArray {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry("before.txt"))
            zip.write("before".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("large.pdf"))
            val chunk = ByteArray(64 * 1024)
            repeat((21 * 1024 * 1024) / chunk.size) {
                zip.write(chunk)
            }
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("after.txt"))
            zip.write("after".toByteArray())
            zip.closeEntry()
        }
        return buffer.toByteArray()
    }

    private fun createZipWithOversizedUnknownFile(): ByteArray {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry("before.txt"))
            zip.write("before".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("unknown.bin"))
            zip.write(ByteArray(100_001))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("after.txt"))
            zip.write("after".toByteArray())
            zip.closeEntry()
        }
        return buffer.toByteArray()
    }

    private fun createZipWithManySkippedEntries(): ByteArray {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            repeat(1_001) { index ->
                zip.putNextEntry(ZipEntry("unknown-$index.bin"))
                zip.write(byteArrayOf(0))
                zip.closeEntry()
            }
        }
        return buffer.toByteArray()
    }

    private fun createZipOverPreviousTotalLimit(): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        ZipOutputStream(buffer).use { zip ->
            repeat(4) { index ->
                zip.putNextEntry(ZipEntry("large-$index.pdf"))
                repeat((20 * 1024 * 1024) / chunk.size) {
                    zip.write(chunk)
                }
                zip.closeEntry()
            }
        }
        return buffer.toByteArray()
    }
}
