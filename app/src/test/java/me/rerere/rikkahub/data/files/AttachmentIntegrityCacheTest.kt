package me.rerere.rikkahub.data.files

import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AttachmentIntegrityCacheTest {
    @Test
    fun `hasAttachmentParts skips text and detects direct and tool attachments`() {
        val textOnly = listOf(UIMessage.user("hello"), UIMessage.assistant("world"))
        assertFalse(hasAttachmentParts(textOnly))

        val directImage = listOf(
            UIMessage.user("pic").copy(parts = listOf(UIMessagePart.Image("file:///a.png")))
        )
        assertTrue(hasAttachmentParts(directImage))

        val toolWithAttachment = listOf(
            UIMessage.assistant("ok").copy(
                parts = listOf(
                    UIMessagePart.Tool(
                        toolCallId = "t1",
                        toolName = "tool",
                        input = "{}",
                        output = listOf(UIMessagePart.Document("file:///b.txt", "b.txt")),
                    )
                )
            )
        )
        assertTrue(hasAttachmentParts(toolWithAttachment))
    }

    @Test
    fun `isDecodableImage caches valid image and invalidates when modified or deleted`() {
        val tempDir = Files.createTempDirectory("attachment-cache-test").toFile()
        val imageFile = tempDir.resolve("sample-${System.nanoTime()}.png")
        try {
            imageFile.writeBytes(byteArrayOf(1, 2, 3, 4))
            val originalModified = imageFile.lastModified()
            var decodeCalls = 0
            var nextDecodeResult = true
            val countingDecode: (java.io.File) -> Boolean = {
                decodeCalls++
                nextDecodeResult
            }

            assertTrue(isDecodableImage(imageFile, decode = countingDecode))
            assertEquals(1, decodeCalls)

            // Same file length + timestamp hits the cache without calling decode again.
            assertTrue(isDecodableImage(imageFile, decode = countingDecode))
            assertEquals(1, decodeCalls)

            // Modifying file content + timestamp invalidates the cache entry.
            imageFile.writeBytes("corrupted-bytes".toByteArray())
            imageFile.setLastModified(originalModified + 5_000L)
            nextDecodeResult = false
            assertFalse(isDecodableImage(imageFile, decode = countingDecode))
            assertEquals(2, decodeCalls)

            // Re-validate with updated bytes, then delete file -> deleted file must return false immediately.
            imageFile.writeBytes("valid-again-payload".toByteArray())
            imageFile.setLastModified(originalModified + 10_000L)
            nextDecodeResult = true
            assertTrue(isDecodableImage(imageFile, decode = countingDecode))
            assertEquals(3, decodeCalls)

            assertTrue(imageFile.delete())
            assertFalse(isDecodableImage(imageFile, decode = countingDecode))
            assertEquals(3, decodeCalls)
        } finally {
            imageFile.delete()
            tempDir.delete()
        }
    }
}
