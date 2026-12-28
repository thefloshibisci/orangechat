package me.rerere.rikkahub.plugin.provider

import kotlinx.serialization.json.*
import me.rerere.rikkahub.plugin.model.PluginToolDefinition

internal val IMAGE_VALUE_SOURCES = setOf("chat_image_base64", "chat_image_mime")
internal val CHAT_IMAGE_SOURCES = setOf("chat_image_base64", "chat_image_mime", "chat_images_list")
internal val HUB_IMAGE_VALUE_SOURCES = setOf("hub_image_base64", "hub_image_mime")
internal val HUB_IMAGE_SOURCES = setOf("hub_image_base64", "hub_image_mime", "hub_images_list")
internal val ALL_HOST_IMAGE_SOURCES = CHAT_IMAGE_SOURCES + HUB_IMAGE_SOURCES

private val VALID_JSON_SCHEMA_TYPES = setOf("string", "number", "integer", "boolean", "array", "object")

private fun normalizeJsonSchemaType(rawType: String): String = when (val t = rawType.trim().lowercase()) {
    "int" -> "integer"
    "float", "double" -> "number"
    "bool" -> "boolean"
    in VALID_JSON_SCHEMA_TYPES -> t
    else -> "string"
}

/** The selector belongs to the host even when an older plugin omitted it in its manifest. */
internal fun pluginToolParameters(tool: PluginToolDefinition): JsonObject = buildJsonObject {
    tool.parameters.filter { it.source == null }.forEach { param ->
        val normalizedType = normalizeJsonSchemaType(param.type)
        put(param.name, buildJsonObject {
            put("type", normalizedType)
            param.description?.let { put("description", it) }
            if (normalizedType == "array") putJsonObject("items") { put("type", "string") }
            if (normalizedType == "object") putJsonObject("properties") {}
        })
    }
    if (tool.parameters.any { it.source in IMAGE_VALUE_SOURCES }) {
        putJsonObject("attachment_id") {
            put("type", "string")
            put("description", "从 chat_images 返回的当前分支图片编号；多张图片时必传。先预览再选图，不可用名称、顺序或路径代替编号。")
        }
    }
    if (tool.parameters.any { it.source in HUB_IMAGE_VALUE_SOURCES }) {
        putJsonObject("hub_image_id") {
            put("type", "string")
            put("description", "从 image_hub 返回的共享工作台图片编号（必传）。与聊天 attachment_id 及插件私有 image_id 隔离，不可用名称、顺序或路径代替，也不会自动回退到最近一张。")
        }
    }
}
