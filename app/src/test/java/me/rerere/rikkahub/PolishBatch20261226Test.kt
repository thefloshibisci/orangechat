package me.rerere.rikkahub

import android.app.Application
import android.util.Base64
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.room.Room
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.testing.HostFileUriShadow
import me.rerere.rikkahub.plugin.imagehub.ImageHubProducers
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.provider.PluginHubImages
import me.rerere.rikkahub.ui.components.ai.detectStickerImageFormat
import me.rerere.rikkahub.ui.components.ai.importStickerImageAsLocalFile
import me.rerere.rikkahub.ui.pages.chat.sessionDeckHeightDp
import me.rerere.rikkahub.ui.pages.gongdu.moveInlineReadSelectionHandle
import me.rerere.rikkahub.ui.pages.gongdu.pickClosestSliceIndex
import me.rerere.rikkahub.ui.pages.imggen.formatAspectRatioDropdownLabel
import me.rerere.rikkahub.ui.pages.imggen.swapAspectRatioOrientation
import me.rerere.rikkahub.utils.detectGalleryImageFormat
import me.rerere.rikkahub.utils.normalizeGalleryFileName
import okhttp3.OkHttpClient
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], shadows = [HostFileUriShadow::class])
class PolishBatch20261226Test {
    private val samplePngBytes = Base64.decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        Base64.DEFAULT,
    )
    private val sampleGifBytes = "GIF89a\u0001\u0000\u0001\u0000\u0000\u0000\u0000;".toByteArray(Charsets.ISO_8859_1)

    @Test
    fun aspectRatioSwapAndDropdownLabelFormattingWorkWithoutPixelNumbers() {
        assertEquals(ImageAspectRatio.LANDSCAPE_4_3, swapAspectRatioOrientation(ImageAspectRatio.PORTRAIT_3_4))
        assertEquals(ImageAspectRatio.PORTRAIT_3_4, swapAspectRatioOrientation(ImageAspectRatio.LANDSCAPE_4_3))
        assertEquals(ImageAspectRatio.LANDSCAPE_3_2, swapAspectRatioOrientation(ImageAspectRatio.PORTRAIT_2_3))
        assertEquals(ImageAspectRatio.PORTRAIT_2_3, swapAspectRatioOrientation(ImageAspectRatio.LANDSCAPE_3_2))
        assertEquals(ImageAspectRatio.LANDSCAPE_5_4, swapAspectRatioOrientation(ImageAspectRatio.PORTRAIT_4_5))
        assertEquals(ImageAspectRatio.PORTRAIT_4_5, swapAspectRatioOrientation(ImageAspectRatio.LANDSCAPE_5_4))
        assertEquals(ImageAspectRatio.LANDSCAPE, swapAspectRatioOrientation(ImageAspectRatio.PORTRAIT))
        assertEquals(ImageAspectRatio.PORTRAIT, swapAspectRatioOrientation(ImageAspectRatio.LANDSCAPE))
        assertNull(swapAspectRatioOrientation(ImageAspectRatio.SQUARE))
        assertNull(swapAspectRatioOrientation(ImageAspectRatio.ULTRAWIDE_21_9))

        assertEquals("2:3  ·  海报", formatAspectRatioDropdownLabel("2:3 海报"))
        assertEquals("16:9  ·  宽屏", formatAspectRatioDropdownLabel("16:9 宽屏"))
        assertFalse(formatAspectRatioDropdownLabel("3:4 竖版").contains("×"))
    }

    @Test
    fun sessionDeckHeightsStayTightAndPreserveCapsuleHeight() {
        assertEquals(0.dp, sessionDeckHeightDp(0))
        assertEquals(60.dp, sessionDeckHeightDp(1))
        assertEquals(67.dp, sessionDeckHeightDp(2))
        assertEquals(73.dp, sessionDeckHeightDp(3))
    }

    @Test
    fun inlineSelectionHandleMovesAndCrossesCleanlyAcrossParagraphs() {
        val text = "第一段文字\n第二段文字"
        val (expandedEnd, stillEnd) = moveInlineReadSelectionHandle(text, 2, 5, movingStart = false, rawOffset = 9)
        assertEquals(TextRange(2, 9), expandedEnd)
        assertFalse(stillEnd)

        val (crossed, flippedToStart) = moveInlineReadSelectionHandle(text, 5, 8, movingStart = false, rawOffset = 2)
        assertEquals(TextRange(2, 5), crossed)
        assertTrue(flippedToStart)

        val rects = listOf(
            Rect(20f, 10f, 300f, 90f),
            Rect(20f, 110f, 300f, 190f),
        )
        assertEquals(0, pickClosestSliceIndex(Offset(120f, 50f), rects))
        assertEquals(1, pickClosestSliceIndex(Offset(120f, 150f), rects))
        assertEquals(1, pickClosestSliceIndex(Offset(120f, 105f), rects))
    }

    @Test
    fun stickerImageImportDetectsFormatAndSavesLocalManagedFileInsteadOfUrl(): Unit = runBlocking {
        assertEquals("image/png" to "png", detectStickerImageFormat(samplePngBytes))
        assertEquals("image/gif" to "gif", detectStickerImageFormat(sampleGifBytes))
        assertNull(detectStickerImageFormat("not an image".toByteArray()))

        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val scope = AppScope()
        val files = FilesManager(context, FilesRepository(db.managedFileDao()), scope)
        try {
            val dataUri = "data:image/png;base64," + Base64.encodeToString(samplePngBytes, Base64.NO_WRAP)
            val importedUri = importStickerImageAsLocalFile(
                stickerName = "开心猫猫",
                stickerUrl = dataUri,
                context = context,
                filesManager = files,
                okHttpClient = OkHttpClient(),
            )
            assertTrue("Imported sticker must be a local file:// URI", importedUri.startsWith("file://"))
            assertFalse("Must never emit markdown image URL", importedUri.contains("!["))
            val managed = files.list(FileFolders.UPLOAD).single()
            assertEquals("image/png", managed.mimeType)
            val savedFile = files.getFile(managed)
            assertTrue(savedFile.isFile && savedFile.length() == samplePngBytes.size.toLong())
        } finally {
            scope.cancel()
            db.close()
        }
    }

    @Test
    fun galleryImageFormatDetectionAndFileNameNormalizationPreserveRealFormat() {
        val context = RuntimeEnvironment.getApplication()
        val pngFile = File(context.cacheDir, "gallery_test_${System.nanoTime()}.tmp").apply {
            writeBytes(samplePngBytes)
        }
        val gifFile = File(context.cacheDir, "gallery_gif_${System.nanoTime()}.tmp").apply {
            writeBytes(sampleGifBytes)
        }
        try {
            assertEquals("image/png" to "png", detectGalleryImageFormat(pngFile, "export.jpg"))
            assertEquals("image/gif" to "gif", detectGalleryImageFormat(gifFile, "export.png"))
            assertEquals("WatermelonChat_001.png", normalizeGalleryFileName("foo/bar/WatermelonChat_001.tmp", "png"))
            assertEquals("sticker.gif", normalizeGalleryFileName("sticker.webp", "gif"))
        } finally {
            pngFile.delete()
            gifFile.delete()
        }
    }

    @Test
    fun nativeGeneratedImageRegistersProvenanceAutoSharesAndIsBrowsableByHostImageHub(): Unit = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val scope = AppScope()
        val files = FilesManager(context, FilesRepository(db.managedFileDao()), scope)
        val hub = ImageHubService(context, files, db.imageHubDao())
        try {
            val file = File(files.getImagesDir(), "native_test_${System.nanoTime()}.png").apply {
                writeBytes(samplePngBytes)
            }
            hub.setAutoShareEnabled(ImageHubProducers.NATIVE_IMGGEN, true)
            val sharedId = hub.registerGeneratedFile(
                fileName = file.name,
                producerPluginId = ImageHubProducers.NATIVE_IMGGEN,
                toolName = "generate_image",
            )
            assertNotNull("Auto-shared native image must immediately receive a hub_image_id", sharedId)

            val generated = hub.listGeneratedImages().firstOrNull { it.fileName == file.name }
            assertNotNull(generated)
            assertEquals(ImageHubProducers.NATIVE_IMGGEN, generated!!.producerPluginId)
            assertEquals("generate_image", generated.toolName)

            val hostBrowser = PluginHubImages(hub).hostBrowserTool()
            val listResult = hostBrowser.execute(buildJsonObject { put("action", "list") })
            val listJson = Json.parseToJsonElement((listResult.first() as UIMessagePart.Text).text).jsonObject
            assertTrue(listJson["success"]!!.jsonPrimitive.content.toBoolean())
            val ids = listJson["items"]!!.jsonArray.map { it.jsonObject["hub_image_id"]!!.jsonPrimitive.content }
            assertTrue("Host image_hub browser must list auto-shared native image", sharedId in ids)

            val previewResult = hostBrowser.execute(buildJsonObject {
                put("action", "preview")
                put("hub_image_id", sharedId)
            })
            assertTrue(previewResult.any { it is UIMessagePart.Image })
            file.delete()
        } finally {
            hub.setAutoShareEnabled(ImageHubProducers.NATIVE_IMGGEN, false)
            scope.cancel()
            db.close()
        }
    }
}
