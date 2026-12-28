package me.rerere.ai.provider.providers

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelType
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.ImageGenerationQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageGenerationProviderTest {
    private fun model(id: String) = Model(
        modelId = id,
        displayName = id,
        type = ModelType.IMAGE,
    )

    @Test
    fun `aspect ratio catalog preserves legacy enum names and parses all 10 ratios`() {
        assertEquals(10, ImageAspectRatio.entries.size)
        assertEquals(ImageAspectRatio.SQUARE, ImageAspectRatio.valueOf("SQUARE"))
        assertEquals(ImageAspectRatio.LANDSCAPE, ImageAspectRatio.valueOf("LANDSCAPE"))
        assertEquals(ImageAspectRatio.PORTRAIT, ImageAspectRatio.valueOf("PORTRAIT"))

        assertEquals(ImageAspectRatio.PORTRAIT_3_4, ImageAspectRatio.fromRatioOrNull("3:4"))
        assertEquals(ImageAspectRatio.LANDSCAPE_4_3, ImageAspectRatio.fromRatioOrNull("4x3"))
        assertEquals(ImageAspectRatio.ULTRAWIDE_21_9, ImageAspectRatio.fromRatioOrNull("21:9"))
        assertNull(ImageAspectRatio.fromRatioOrNull("7:3"))
    }

    @Test
    fun `openai payload keeps strict sizes for gpt-image and dall-e and emits aspect_ratio only for compatible relays`() {
        val gptBody = OpenAIProvider.buildImageGenerationBody(
            ImageGenerationParams(
                model = model("gpt-image-2.6-sunburst"),
                prompt = "a cat",
                aspectRatio = ImageAspectRatio.PORTRAIT_3_4,
                quality = ImageGenerationQuality.AUTO,
            )
        )
        assertEquals("1024x1536", gptBody["size"]!!.jsonPrimitive.content)
        assertFalse("aspect_ratio" in gptBody)
        assertFalse("quality" in gptBody)

        val dalle3Body = OpenAIProvider.buildImageGenerationBody(
            ImageGenerationParams(
                model = model("dall-e-3"),
                prompt = "a sunset",
                aspectRatio = ImageAspectRatio.LANDSCAPE_4_3,
                quality = ImageGenerationQuality.HIGH,
            )
        )
        assertEquals("1792x1024", dalle3Body["size"]!!.jsonPrimitive.content)
        assertEquals("hd", dalle3Body["quality"]!!.jsonPrimitive.content)
        assertFalse("aspect_ratio" in dalle3Body)

        val relayBody = OpenAIProvider.buildImageGenerationBody(
            ImageGenerationParams(
                model = model("flux-pro-1.1"),
                prompt = "wide mountain",
                aspectRatio = ImageAspectRatio.ULTRAWIDE_21_9,
                quality = ImageGenerationQuality.MEDIUM,
            )
        )
        assertEquals("1536x1024", relayBody["size"]!!.jsonPrimitive.content)
        assertEquals("21:9", relayBody["aspect_ratio"]!!.jsonPrimitive.content)
        assertEquals("medium", relayBody["quality"]!!.jsonPrimitive.content)
    }

    @Test
    fun `google provider routes gemini and banana models to generateContent with inlineData and aspect ratio`() {
        assertTrue(GoogleProvider.isGeminiImageGenerationModel("gemini-2.5-flash-image"))
        assertTrue(GoogleProvider.isGeminiImageGenerationModel("gemini-3-pro-image-preview"))
        assertTrue(GoogleProvider.isGeminiImageGenerationModel("nano-banana-pro"))
        assertFalse(GoogleProvider.isGeminiImageGenerationModel("imagen-3.0-generate-002"))

        val body = GoogleProvider.buildGeminiImageContentBody(
            modelId = "gemini-3-pro-image-preview",
            prompt = "keep face consistent",
            inlineImages = listOf("image/png" to "ZmFrZQ=="),
            aspectRatio = ImageAspectRatio.PORTRAIT_3_4,
            quality = ImageGenerationQuality.HIGH,
        )
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals(2, parts.size)
        assertEquals("image/png", parts[0].jsonObject["inlineData"]!!.jsonObject["mimeType"]!!.jsonPrimitive.content)
        assertEquals("ZmFrZQ==", parts[0].jsonObject["inlineData"]!!.jsonObject["data"]!!.jsonPrimitive.content)
        assertEquals("keep face consistent", parts[1].jsonObject["text"]!!.jsonPrimitive.content)

        val imageConfig = body["generationConfig"]!!.jsonObject["imageConfig"]!!.jsonObject
        assertEquals("3:4", imageConfig["aspectRatio"]!!.jsonPrimitive.content)
        assertEquals("4K", imageConfig["imageSize"]!!.jsonPrimitive.content)

        // Gemini 2.5 Flash omits imageSize to avoid 400 on unsupported models
        val flashBody = GoogleProvider.buildGeminiImageContentBody(
            modelId = "gemini-2.5-flash-image",
            prompt = "test",
            inlineImages = emptyList(),
            aspectRatio = ImageAspectRatio.PORTRAIT_4_5,
            quality = ImageGenerationQuality.HIGH,
        )
        val flashImageConfig = flashBody["generationConfig"]!!.jsonObject["imageConfig"]!!.jsonObject
        assertEquals("4:5", flashImageConfig["aspectRatio"]!!.jsonPrimitive.content)
        assertFalse("imageSize" in flashImageConfig)
    }

    @Test
    fun `google gemini response parser handles camelCase and snake_case inline images`() {
        val responseJson = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "Here is your image." },
                      { "inlineData": { "mimeType": "image/png", "data": "QUJD" } },
                      { "inline_data": { "mime_type": "image/webp", "data": "REVG" } }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val items = GoogleProvider.parseGeminiImageResponse(responseJson)
        assertEquals(2, items.size)
        assertEquals("QUJD", items[0].data)
        assertEquals("image/png", items[0].mimeType)
        assertEquals("REVG", items[1].data)
        assertEquals("image/webp", items[1].mimeType)
    }

    @Test
    fun `imagen aspect ratio mapping stays within google imagen supported ratios`() {
        val supported = setOf("1:1", "3:4", "4:3", "9:16", "16:9")
        ImageAspectRatio.entries.forEach { ratio ->
            assertTrue(
                "Unsupported Imagen ratio for $ratio",
                GoogleProvider.resolveImagenAspectRatio(ratio) in supported
            )
        }
    }
}
