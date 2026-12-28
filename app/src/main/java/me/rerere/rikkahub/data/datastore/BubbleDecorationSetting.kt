package me.rerere.rikkahub.data.datastore

import kotlinx.serialization.Serializable

@Serializable
enum class BubbleImageRenderMode { NINE_SLICE, STRETCH, CROP }

@Serializable
data class BubbleDecorationSetting(
    val enabled: Boolean = false,
    val imagePath: String = "",
    val imageMode: BubbleImageRenderMode = BubbleImageRenderMode.NINE_SLICE,
    val sliceLeft: Float = 0.30f,
    val sliceTop: Float = 0.30f,
    val sliceRight: Float = 0.30f,
    val sliceBottom: Float = 0.30f,
    val imageOpacity: Float = 1f,
    val contentPaddingStartDp: Float = 14f,
    val contentPaddingTopDp: Float = 10f,
    val contentPaddingEndDp: Float = 14f,
    val contentPaddingBottomDp: Float = 10f,
    val frameOutsetHorizontalDp: Float = 0f,
    val frameOutsetVerticalDp: Float = 0f,
    val customCode: String = "",
) {
    fun normalized(): BubbleDecorationSetting = copy(
        sliceLeft = sliceLeft.bounded(0.05f, 0.48f, 0.30f),
        sliceTop = sliceTop.bounded(0.05f, 0.48f, 0.30f),
        sliceRight = sliceRight.bounded(0.05f, 0.48f, 0.30f),
        sliceBottom = sliceBottom.bounded(0.05f, 0.48f, 0.30f),
        imageOpacity = imageOpacity.bounded(0f, 1f, 1f),
        contentPaddingStartDp = contentPaddingStartDp.bounded(4f, 48f, 14f),
        contentPaddingTopDp = contentPaddingTopDp.bounded(4f, 36f, 10f),
        contentPaddingEndDp = contentPaddingEndDp.bounded(4f, 48f, 14f),
        contentPaddingBottomDp = contentPaddingBottomDp.bounded(4f, 36f, 10f),
        frameOutsetHorizontalDp = frameOutsetHorizontalDp.bounded(0f, 16f, 0f),
        frameOutsetVerticalDp = frameOutsetVerticalDp.bounded(0f, 16f, 0f),
    )

    fun isActive(): Boolean = enabled && (imagePath.isNotBlank() || customCode.isNotBlank())
}

private fun Float.bounded(minimum: Float, maximum: Float, fallback: Float): Float =
    if (isFinite()) coerceIn(minimum, maximum) else fallback
