package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import me.rerere.rikkahub.data.datastore.BubbleDecorationSetting
import me.rerere.rikkahub.data.datastore.BubbleImageRenderMode
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Matching source/destination rectangles in row-major order. Empty tiles are skipped when drawn. */
internal data class NineSliceRects(val source: List<IntRect>, val destination: List<IntRect>)

internal fun computeNineSliceGeometry(
    srcW: Int,
    srcH: Int,
    dstW: Int,
    dstH: Int,
    sliceL: Float,
    sliceT: Float,
    sliceR: Float,
    sliceB: Float,
    maxCornerScale: Double = 1.0,
): NineSliceRects {
    val sw = srcW.coerceAtLeast(0)
    val sh = srcH.coerceAtLeast(0)
    val dw = dstW.coerceAtLeast(0)
    val dh = dstH.coerceAtLeast(0)

    // Always leave a stretchable source pixel, even for tiny images or rounded 48% insets.
    fun cut(size: Int, fraction: Float): Int {
        val safe = if (fraction.isFinite()) fraction.coerceIn(0f, 0.48f) else 0.3f
        return (size * safe.toDouble()).roundToInt().coerceAtMost(((size - 1) / 2).coerceAtLeast(0))
    }
    val left = cut(sw, sliceL)
    val right = cut(sw, sliceR)
    val top = cut(sh, sliceT)
    val bottom = cut(sh, sliceB)
    val safeMaxScale = if (maxCornerScale.isFinite() && maxCornerScale > 0.0) {
        maxCornerScale.coerceAtMost(1.0)
    } else {
        1.0
    }
    // One scale for both axes preserves corner aspect ratio; capping by maxCornerScale ensures
    // 1-line, 2-line, and tall chat bubbles render identical corner proportions.
    val scale = minOf(
        safeMaxScale,
        if (left + right == 0) safeMaxScale else dw.toDouble() / (left + right),
        if (top + bottom == 0) safeMaxScale else dh.toDouble() / (top + bottom),
    )
    fun grid(width: Int, height: Int, ratio: Double): List<IntRect> {
        val l = (left * ratio).roundToInt().coerceAtMost(width)
        val t = (top * ratio).roundToInt().coerceAtMost(height)
        val r = (width - (right * ratio).roundToInt()).coerceAtLeast(l)
        val b = (height - (bottom * ratio).roundToInt()).coerceAtLeast(t)
        val x = intArrayOf(0, l, r, width)
        val y = intArrayOf(0, t, b, height)
        return List(9) { index ->
            val col = index % 3
            val row = index / 3
            IntRect(x[col], y[row], x[col + 1], y[row + 1])
        }
    }
    return NineSliceRects(grid(sw, sh, 1.0), grid(dw, dh, scale))
}

@Composable
private fun rememberBubbleImage(path: String): ImageBitmap? {
    if (path.isBlank()) return null
    val context = LocalContext.current
    val request = remember(path, context) {
        ImageRequest.Builder(context).data(File(path)).size(1024).allowHardware(false).build()
    }
    val painter = rememberAsyncImagePainter(request)
    val state by painter.state.collectAsState()
    return remember(state) {
        val result = (state as? AsyncImagePainter.State.Success)?.result
        (result?.image as? BitmapImage)?.bitmap?.asImageBitmap()
    }
}

internal fun mirrorBubbleStyleHorizontally(style: ParsedBubbleCodeStyle): ParsedBubbleCodeStyle =
    style.copy(
        gradient = style.gradient?.let {
            if (it.radial) it else it.copy(angleDegrees = ((360f - it.angleDegrees) % 360f + 360f) % 360f)
        },
        borderGradient = style.borderGradient?.let {
            if (it.radial) it else it.copy(angleDegrees = ((360f - it.angleDegrees) % 360f + 360f) % 360f)
        },
        topStartRadiusDp = style.topEndRadiusDp,
        topEndRadiusDp = style.topStartRadiusDp,
        bottomStartRadiusDp = style.bottomEndRadiusDp,
        bottomEndRadiusDp = style.bottomStartRadiusDp,
        shadows = style.shadows.map { it.copy(offsetXDp = -it.offsetXDp) },
        paddingStartDp = style.paddingEndDp,
        paddingEndDp = style.paddingStartDp,
    )

@Composable
internal fun BubbleDecorationSurface(
    decoration: BubbleDecorationSetting,
    fallbackColor: Color,
    fallbackCornerRadius: Dp,
    fallbackAlpha: Float,
    fallbackTextColor: Color? = null,
    mirrorHorizontally: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val setting = remember(decoration) { decoration.normalized() }
    val result = remember(decoration.customCode) { BubbleStyleCodeParser.parse(decoration.customCode) }
    val rawStyle = if (setting.enabled) result.style else ParsedBubbleCodeStyle()
    val style = remember(rawStyle, mirrorHorizontally) {
        if (mirrorHorizontally) mirrorBubbleStyleHorizontally(rawStyle) else rawStyle
    }
    val bitmap = rememberBubbleImage(if (setting.enabled) setting.imagePath else "")
    val radius = fallbackCornerRadius.value.takeIf { it.isFinite() && it >= 0f } ?: 0f
    val shape = RoundedCornerShape(
        topStart = (style.topStartRadiusDp ?: radius).dp,
        topEnd = (style.topEndRadiusDp ?: radius).dp,
        bottomEnd = (style.bottomEndRadiusDp ?: radius).dp,
        bottomStart = (style.bottomStartRadiusDp ?: radius).dp,
    )
    val hasFrame = setting.enabled && bitmap != null
    val hasDefaultPadding =
        setting.contentPaddingStartDp == 14f &&
            setting.contentPaddingTopDp == 10f &&
            setting.contentPaddingEndDp == 14f &&
            setting.contentPaddingBottomDp == 10f
    // CSS-only bubbles stay compact like native bubbles; nine-slice image frames reserve enough
    // room so short text doesn't collide with decorative corners (default 15dp vertical, 18dp horizontal).
    val rawSettingStart = if (mirrorHorizontally) setting.contentPaddingEndDp else setting.contentPaddingStartDp
    val rawSettingEnd = if (mirrorHorizontally) setting.contentPaddingStartDp else setting.contentPaddingEndDp
    val defaultStart = when {
        hasFrame && hasDefaultPadding -> 18f
        !hasFrame && hasDefaultPadding -> 10f
        else -> rawSettingStart
    }
    val defaultEnd = when {
        hasFrame && hasDefaultPadding -> 18f
        !hasFrame && hasDefaultPadding -> 10f
        else -> rawSettingEnd
    }
    val defaultV = when {
        hasFrame && hasDefaultPadding -> 15f
        !hasFrame && hasDefaultPadding -> 7f
        else -> setting.contentPaddingTopDp
    }
    val padding = PaddingValues(
        start = (style.paddingStartDp ?: defaultStart).dp,
        top = (style.paddingTopDp ?: defaultV).dp,
        end = (style.paddingEndDp ?: defaultEnd).dp,
        bottom = (style.paddingBottomDp ?: if (hasDefaultPadding) defaultV else setting.contentPaddingBottomDp).dp,
    )
    val baseAlpha = fallbackAlpha.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
    val alpha = style.opacity ?: baseAlpha
    val imageAlpha = (style.imageOpacity ?: setting.imageOpacity).coerceIn(0f, 1f) *
        if (alpha > 0.05f) alpha else 1f
    val outsetX = if (hasFrame) (style.frameOutsetHorizontalDp ?: setting.frameOutsetHorizontalDp).dp else 0.dp
    val outsetY = if (hasFrame) (style.frameOutsetVerticalDp ?: setting.frameOutsetVerticalDp).dp else 0.dp
    val mode = style.imageMode ?: setting.imageMode
    val surfaceBackdrop = MaterialTheme.colorScheme.background
    val sampledBitmapBg = remember(bitmap, surfaceBackdrop) {
        bitmap?.let { sampleBubbleInteriorColor(it, surfaceBackdrop) }
    }
    val defaultTextColor = fallbackTextColor?.takeIf { it.alpha >= 0.5f } ?: contentColorFor(fallbackColor)
    val textColor = resolveReadableBubbleTextColor(
        explicitCssColor = style.textColor,
        fallbackTextColor = defaultTextColor,
        fallbackColor = fallbackColor,
        cssBackgroundColor = style.backgroundColor,
        cssGradient = style.gradient,
        sampledBitmapBg = sampledBitmapBg,
        surfaceBackdrop = surfaceBackdrop,
        fillAlpha = alpha,
    )
    val gestures = when {
        onLongClick != null || onDoubleClick != null -> Modifier.combinedClickable(
            onClick = onClick ?: {}, onLongClick = onLongClick, onDoubleClick = onDoubleClick,
        )
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }
    val sizeModifier = if (hasFrame) modifier.defaultMinSize(minWidth = 104.dp) else modifier
    Box(sizeModifier.drawWithCache {
        if (size.width <= 0f || size.height <= 0f) return@drawWithCache onDrawBehind { }
        val outsetXPx = outsetX.roundToPx().toFloat()
        val outsetYPx = outsetY.roundToPx().toFloat()
        val bubbleSize = Size(
            (size.width - outsetXPx * 2f).coerceAtLeast(0f),
            (size.height - outsetYPx * 2f).coerceAtLeast(0f),
        )
        if (bubbleSize.width <= 0f || bubbleSize.height <= 0f) return@drawWithCache onDrawBehind { }
        val path = shape.createOutline(bubbleSize, layoutDirection, this).asBubblePath()
        val fill = style.gradient?.brush(bubbleSize) ?: SolidColor(
            style.backgroundColor ?: if (bitmap == null) fallbackColor else Color.Transparent,
        )
        val border = style.borderGradient?.brush(bubbleSize) ?: SolidColor(style.borderColor ?: textColor)
        val hasBorder = style.borderStyle != null || style.borderColor != null || style.borderGradient != null
        val width = (style.borderWidthDp ?: if (hasBorder) 1f else 0f).dp.toPx()
        val double = style.borderStyle == BubbleBorderStyle.DOUBLE
        val lineWidth = if (double) width / 3f else width
        val stroke = if (lineWidth > 0f) borderStroke(lineWidth, style.borderStyle) else null
        val gap = lineWidth * 2f
        val innerLine = if (double && gap > 0f && bubbleSize.minDimension > 2f * gap) {
            val innerSize = Size(bubbleSize.width - 2f * gap, bubbleSize.height - 2f * gap)
            shape.createOutline(innerSize, layoutDirection, this).asBubblePath()
        } else null
        val shadows = style.shadows.map { shadow ->
            val blur = shadow.blurRadiusDp.dp.toPx()
            val count = if (blur > 0f) 6 else 1
            Glow(
                shadow.inset, shadow.color.copy(alpha = shadow.color.alpha * alpha),
                shadow.offsetXDp.dp.toPx(), shadow.offsetYDp.dp.toPx(),
                List(count) { Stroke(width = 2f * blur * (it + 1) / count) },
            )
        }
        val frameSize = size
        val referenceFrameHeightPx = 56.dp.toPx().toDouble()
        val tiles = bitmap?.let { image ->
            if (mode == BubbleImageRenderMode.NINE_SLICE) {
                val maxCornerScale = if (image.height > 0) {
                    (referenceFrameHeightPx / image.height.toDouble()).coerceAtMost(1.0)
                } else {
                    1.0
                }
                computeNineSliceGeometry(
                    image.width, image.height, frameSize.width.roundToInt(), frameSize.height.roundToInt(),
                    style.sliceLeft ?: setting.sliceLeft, style.sliceTop ?: setting.sliceTop,
                    style.sliceRight ?: setting.sliceRight, style.sliceBottom ?: setting.sliceBottom,
                    maxCornerScale = maxCornerScale,
                )
            } else {
                val scale = if (mode == BubbleImageRenderMode.CROP) ContentScale.Crop else ContentScale.FillBounds
                val factors = scale.computeScaleFactor(Size(image.width.toFloat(), image.height.toFloat()), frameSize)
                val w = (image.width * factors.scaleX).roundToInt()
                val h = (image.height * factors.scaleY).roundToInt()
                val x = ((frameSize.width - w) / 2f).roundToInt()
                val y = ((frameSize.height - h) / 2f).roundToInt()
                NineSliceRects(listOf(IntRect(0, 0, image.width, image.height)), listOf(IntRect(x, y, x + w, y + h)))
            }
        }
        val crop = if (bitmap != null && mode == BubbleImageRenderMode.CROP) {
            shape.createOutline(frameSize, layoutDirection, this).asBubblePath()
        } else null
        onDrawBehind {
            translate(outsetXPx, outsetYPx) {
                for (glow in shadows) if (!glow.inset) drawGlow(path, glow)
                drawPath(path, fill, alpha = alpha)
            }
            if (bitmap != null && tiles != null && imageAlpha > 0f) {
                val drawFrameImage: DrawScope.() -> Unit = {
                    if (mirrorHorizontally) {
                        scale(
                            scaleX = -1f,
                            scaleY = 1f,
                            pivot = Offset(frameSize.width / 2f, frameSize.height / 2f),
                        ) {
                            drawTiles(bitmap, tiles, imageAlpha)
                        }
                    } else {
                        drawTiles(bitmap, tiles, imageAlpha)
                    }
                }
                if (crop != null) clipPath(crop) { drawFrameImage() }
                else drawFrameImage()
            }
            translate(outsetXPx, outsetYPx) {
                for (glow in shadows) if (glow.inset) drawGlow(path, glow)
                if (stroke != null) {
                    drawPath(path, border, alpha = alpha, style = stroke)
                    if (innerLine != null) translate(gap, gap) {
                        drawPath(innerLine, border, alpha = alpha, style = stroke)
                    }
                }
            }
        }
    }, contentAlignment = if (hasFrame) Alignment.Center else Alignment.TopStart) {
        // Never multiply text alpha by bubble transparency: transparent/translucent themes must keep text legible.
        CompositionLocalProvider(LocalContentColor provides textColor) {
            Column(
                Modifier.padding(horizontal = outsetX, vertical = outsetY).clip(shape).then(gestures).padding(padding),
            ) { content() }
        }
    }
}

private fun sampleBubbleInteriorColor(bitmap: ImageBitmap, backdrop: Color): Color? = runCatching {
    val androidBitmap = bitmap.asAndroidBitmap()
    val width = androidBitmap.width
    val height = androidBitmap.height
    if (width <= 0 || height <= 0) return@runCatching null
    var rSum = 0f
    var gSum = 0f
    var bSum = 0f
    var samples = 0
    for (gy in 0..4) {
        val y = ((0.28f + 0.11f * gy) * (height - 1)).roundToInt().coerceIn(0, height - 1)
        for (gx in 0..4) {
            val x = ((0.28f + 0.11f * gx) * (width - 1)).roundToInt().coerceIn(0, width - 1)
            val pixel = Color(androidBitmap.getPixel(x, y)).compositeOver(backdrop)
            rSum += pixel.red
            gSum += pixel.green
            bSum += pixel.blue
            samples++
        }
    }
    if (samples == 0) null else Color(rSum / samples, gSum / samples, bSum / samples, 1f)
}.getOrNull()

internal fun resolveReadableBubbleTextColor(
    explicitCssColor: Color?,
    fallbackTextColor: Color?,
    fallbackColor: Color,
    cssBackgroundColor: Color?,
    cssGradient: BubbleGradientSpec?,
    sampledBitmapBg: Color?,
    surfaceBackdrop: Color,
    fillAlpha: Float,
): Color {
    if (explicitCssColor != null) return explicitCssColor
    val effectiveBackdrop = surfaceBackdrop.copy(alpha = 1f)
    val interiorBg = when {
        sampledBitmapBg != null -> sampledBitmapBg
        cssGradient != null && cssGradient.colors.isNotEmpty() -> {
            val colors = cssGradient.colors
            val avg = Color(
                red = colors.map { it.red }.average().toFloat(),
                green = colors.map { it.green }.average().toFloat(),
                blue = colors.map { it.blue }.average().toFloat(),
                alpha = (colors.map { it.alpha }.average().toFloat() * fillAlpha).coerceIn(0f, 1f),
            )
            avg.compositeOver(effectiveBackdrop)
        }
        cssBackgroundColor != null ->
            cssBackgroundColor.copy(alpha = (cssBackgroundColor.alpha * fillAlpha).coerceIn(0f, 1f))
                .compositeOver(effectiveBackdrop)
        else ->
            fallbackColor.copy(alpha = (fallbackColor.alpha * fillAlpha).coerceIn(0f, 1f))
                .compositeOver(effectiveBackdrop)
    }
    val candidate = (fallbackTextColor?.takeIf { it.alpha >= 0.5f }
        ?: if (fallbackColor.luminance() > 0.5f) Color(0xFF1F2329) else Color(0xFFF5F7FA))
        .let { if (it.alpha < 0.85f) it.copy(alpha = 1f) else it }
    if (contrastRatio(candidate, interiorBg) >= 3.2f) return candidate
    val darkInk = Color(0xFF1F2329)
    val lightInk = Color(0xFFF5F7FA)
    return if (contrastRatio(darkInk, interiorBg) >= contrastRatio(lightInk, interiorBg)) darkInk else lightInk
}

private fun contrastRatio(foreground: Color, background: Color): Float {
    val l1 = foreground.compositeOver(background).luminance()
    val l2 = background.luminance()
    val bright = maxOf(l1, l2)
    val dark = minOf(l1, l2)
    return (bright + 0.05f) / (dark + 0.05f)
}

private fun Outline.asBubblePath(): Path = when (this) {
    is Outline.Generic -> path
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Rectangle -> Path().apply { addRect(rect) }
}

private fun BubbleGradientSpec.brush(size: Size): Brush {
    val center = Offset(size.width / 2f, size.height / 2f)
    if (radial) return Brush.radialGradient(colors, center, center.getDistance())
    // CSS zero points up and angles increase clockwise. Project the box onto that direction.
    val radians = Math.toRadians(angleDegrees.toDouble())
    val direction = Offset(sin(radians).toFloat(), -cos(radians).toFloat())
    val delta = direction * (abs(direction.x) * center.x + abs(direction.y) * center.y)
    return Brush.linearGradient(colors, center - delta, center + delta)
}

private fun borderStroke(width: Float, style: BubbleBorderStyle?): Stroke = when (style) {
    BubbleBorderStyle.DASHED -> Stroke(
        width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5 * width, 3 * width)),
    )
    BubbleBorderStyle.DOTTED -> Stroke(
        width, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.01f, 2.5f * width)),
    )
    else -> Stroke(width)
}

private fun DrawScope.drawTiles(bitmap: ImageBitmap, tiles: NineSliceRects, alpha: Float) {
    for (index in tiles.source.indices) {
        val src = tiles.source[index]
        val dst = tiles.destination[index]
        if (src.width <= 0 || src.height <= 0 || dst.width <= 0 || dst.height <= 0) continue
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(src.left, src.top), srcSize = IntSize(src.width, src.height),
            dstOffset = IntOffset(dst.left, dst.top), dstSize = IntSize(dst.width, dst.height),
            alpha = alpha,
        )
    }
}

private data class Glow(val inset: Boolean, val color: Color, val x: Float, val y: Float, val strokes: List<Stroke>)

private fun DrawScope.drawGlow(path: Path, glow: Glow) {
    // Clip the unshifted shape first so translucent centers stay clear. Nested strokes soften the edge.
    clipPath(path, if (glow.inset) ClipOp.Intersect else ClipOp.Difference) {
        translate(glow.x, glow.y) {
            if (!glow.inset) drawPath(path, glow.color)
            for (stroke in glow.strokes) {
                if (stroke.width > 0f) drawPath(path, glow.color, alpha = 1f / glow.strokes.size, style = stroke)
            }
        }
    }
}
