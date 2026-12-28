/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.ai.ui

import kotlinx.serialization.Serializable

@Serializable
data class ImageGenerationResult(
    val items: List<ImageGenerationItem>, // 一个item代表一个图片
)

@Serializable
data class ImageGenerationItem(
    val data: String,
    val mimeType: String,
)

@Serializable
enum class ImageAspectRatio(
    val ratio: String,
    val widthToHeight: Float,
) {
    SQUARE("1:1", 1f),
    PORTRAIT_3_4("3:4", 3f / 4f),
    LANDSCAPE_4_3("4:3", 4f / 3f),
    PORTRAIT_2_3("2:3", 2f / 3f),
    LANDSCAPE_3_2("3:2", 3f / 2f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    LANDSCAPE_5_4("5:4", 5f / 4f),
    LANDSCAPE("16:9", 16f / 9f),
    PORTRAIT("9:16", 9f / 16f),
    ULTRAWIDE_21_9("21:9", 21f / 9f);

    companion object {
        fun fromRatioOrNull(raw: String?): ImageAspectRatio? {
            val normalized = raw?.trim()?.lowercase()?.replace('x', ':') ?: return null
            return entries.firstOrNull {
                it.ratio == normalized || it.name.lowercase() == normalized
            }
        }
    }
}

@Serializable
enum class ImageGenerationQuality {
    AUTO,
    LOW,
    MEDIUM,
    HIGH;

    companion object {
        fun fromArgOrNull(raw: String?): ImageGenerationQuality? {
            return when (raw?.trim()?.lowercase()) {
                "auto" -> AUTO
                "low", "fast", "standard" -> LOW
                "medium", "normal", "balanced" -> MEDIUM
                "high", "hd", "ultra" -> HIGH
                else -> null
            }
        }
    }
}
