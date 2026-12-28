package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.ui.ImageAspectRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageGenerationSchemaTest {
    @Test
    fun `prompt is a JSON schema object rather than a string`() {
        val schema = imageGenerationInputSchema()
        assertEquals(listOf("prompt"), schema.required)
        assertEquals("string", schema.properties["prompt"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `aspect ratio offers all ten supported ratios and quality offers four tiers`() {
        val schema = imageGenerationInputSchema()
        val ratio = schema.properties["aspect_ratio"]!!.jsonObject
        assertEquals(
            listOf("1:1", "3:4", "4:3", "2:3", "3:2", "4:5", "5:4", "16:9", "9:16", "21:9"),
            ratio["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
        val quality = schema.properties["quality"]!!.jsonObject
        assertEquals(
            listOf("auto", "low", "medium", "high"),
            quality["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals("array", schema.properties["face_lock_roles"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("array", schema.properties["reference_attachment_ids"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `model ratio wins and missing or unknown values use the saved default`() {
        val default = ImageAspectRatio.PORTRAIT
        assertEquals(ImageAspectRatio.LANDSCAPE, resolveImageAspectRatio("16:9", default))
        assertEquals(ImageAspectRatio.LANDSCAPE_4_3, resolveImageAspectRatio("4:3", default))
        assertEquals(ImageAspectRatio.PORTRAIT_3_4, resolveImageAspectRatio("3x4", default))
        assertEquals(ImageAspectRatio.ULTRAWIDE_21_9, resolveImageAspectRatio("21:9", default))
        assertEquals(ImageAspectRatio.SQUARE, resolveImageAspectRatio(" Square ", default))
        assertEquals(default, resolveImageAspectRatio(null, default))
        assertEquals(default, resolveImageAspectRatio("", default))
        assertEquals(default, resolveImageAspectRatio("7:3", default))
    }

    @Test
    fun `face lock schema description lists only roles with uploaded portraits`() {
        val slots = listOf(
            ImagePersonaSlot(
                roleKey = "user",
                displayName = "用户 · 严谨",
                shortLabel = "严谨",
                isUser = true,
                isCurrentAssistant = false,
                assistantIndex = null,
                storedImagePaths = listOf("persona_refs/u1.png"),
                appearanceNote = "黑长发",
            ),
            ImagePersonaSlot(
                roleKey = "assistant:11111111-1111-1111-1111-111111111111",
                displayName = "助手1 · 南枳",
                shortLabel = "南枳",
                isUser = false,
                isCurrentAssistant = true,
                assistantIndex = 1,
                storedImagePaths = listOf("persona_refs/a1.png", "persona_refs/a2.png"),
                appearanceNote = "黑发红瞳",
            ),
            ImagePersonaSlot(
                roleKey = "assistant:22222222-2222-2222-2222-222222222222",
                displayName = "助手2 · 未上传",
                shortLabel = "未上传",
                isUser = false,
                isCurrentAssistant = false,
                assistantIndex = 2,
                storedImagePaths = emptyList(),
                appearanceNote = "",
            ),
        )
        val desc = imageGenerationInputSchema(slots)
            .properties["face_lock_roles"]!!.jsonObject["description"]!!.jsonPrimitive.content
        assertTrue(desc.contains("user"))
        assertTrue(desc.contains("self"))
        assertTrue(desc.contains("南枳"))
        assertTrue(desc.contains("2 photos"))
        assertTrue(!desc.contains("未上传"))
    }

    @Test
    fun `parseToolStringListArg accepts json array and comma-separated scalar string`() {
        assertEquals(
            listOf("user", "self"),
            parseToolStringListArg(JsonArray(listOf(JsonPrimitive("user"), JsonPrimitive(" self "))))
        )
        assertEquals(
            listOf("user", "南枳"),
            parseToolStringListArg(JsonPrimitive("user， 南枳"))
        )
        assertEquals(emptyList<String>(), parseToolStringListArg(null))
    }
}
