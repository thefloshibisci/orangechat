package me.rerere.rikkahub.ui.pages.video

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.video.VideoGift

// The illustrations share a 100-unit artboard. Parse their outlines once, outside animation frames.
private fun outline(data: String) = PathParser().parsePathString(data).toPath()
private val gem = outline("M50 86 L12 45 L17 26 L30 18 L42 20 L50 28 L58 20 L70 18 L83 26 L88 45 Z")
private val facets = listOf(
    "M12 45 L30 18 L33 42 Z", "M30 18 L50 28 L33 42 Z", "M33 42 L50 28 L67 42 Z",
    "M50 28 L70 18 L67 42 Z", "M70 18 L88 45 L67 42 Z", "M33 42 L67 42 L50 86 Z",
    "M12 45 L33 42 L50 86 Z", "M67 42 L88 45 L50 86 Z",
).map(::outline)
private val petal = outline("M0 2 C-14 -2 -9 -17 0 -11 C9 -17 14 -2 0 2 Z")
private val leaf = outline("M0 0 Q-12 -18 -2 -31 Q9 -14 0 0 Z")
private val wrap = outline("M16 42 L60 24 L82 46 L58 90 L41 94 Z")
private val fold = outline("M16 42 Q43 52 58 90 L41 94 Z")
private val bow = outline("M50 69 C20 49 25 80 50 69 C78 53 76 83 50 69 M50 69 L37 86 L35 78 Z M50 69 L68 83 L66 75 Z")

// Slender optical diamond glint for crisp crystalline sparkle.
private val glint = outline("M0 -1 Q0.055 -0.075 0.72 0 Q0.055 0.075 0 1 Q-0.055 0.075 -0.72 0 Q-0.055 -0.075 0 -1 Z")

internal fun DrawScope.spark(at: Offset, radius: Float, color: Color) {
    if (radius <= 0.1f || color.alpha <= 0.004f) return
    translate(at.x, at.y) { scale(radius, Offset.Zero) { drawPath(glint, color) } }
}

internal fun DrawScope.halo(at: Offset, radius: Float, tint: Color) {
    if (radius <= 0.1f || tint.alpha <= 0.004f) return
    drawCircle(
        Brush.radialGradient(
            0f to tint,
            0.48f to tint.copy(alpha = tint.alpha * 0.36f),
            1f to tint.copy(alpha = 0f),
            center = at,
            radius = radius,
        ),
        radius,
        at,
    )
}

@Composable
internal fun GiftIcon(gift: VideoGift, side: Dp = 40.dp) {
    val accent = MaterialTheme.colorScheme.primary
    val silk = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.size(side)) {
        scale(size.minDimension / 100f, Offset.Zero) {
            when (gift) {
                VideoGift.HEART -> {
                    val quartz = lerp(Color(0xFFF39CB8), accent, .18f)
                    val mist = lerp(Color(0xFFC5C9FA), silk, .22f)
                    halo(Offset(50f, 54f), 46f, quartz.copy(alpha = .34f))
                    drawPath(
                        gem,
                        Brush.linearGradient(
                            listOf(Color(0xEBFFF8FB), quartz.copy(alpha = .68f), mist.copy(alpha = .62f)),
                            Offset(18f, 18f),
                            Offset(84f, 84f),
                        ),
                    )
                    val facetColors = listOf(
                        Color.White.copy(alpha = .56f),
                        Color(0xFFFFE7F0).copy(alpha = .52f),
                        Color.White.copy(alpha = .40f),
                        mist.copy(alpha = .36f),
                        quartz.copy(alpha = .32f),
                        Color(0xFFFFF2F7).copy(alpha = .48f),
                        quartz.copy(alpha = .44f),
                        lerp(quartz, Color(0xFF9C7EC6), .42f).copy(alpha = .42f),
                    )
                    facets.forEachIndexed { i, path ->
                        drawPath(path, facetColors[i])
                        drawPath(path, Color.White.copy(alpha = .48f), style = Stroke(.75f))
                    }
                    drawPath(
                        gem,
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = .92f), Color(0xFFF6DFB8).copy(alpha = .85f)),
                            Offset(18f, 18f),
                            Offset(82f, 86f),
                        ),
                        style = Stroke(1.5f),
                    )
                    spark(Offset(31f, 30f), 11f, Color.White)
                    spark(Offset(84f, 19f), 8.5f, Color(0xFFFFF1D0))
                    spark(Offset(15f, 68f), 5.5f, Color(0xFFCDEEFF))
                }
                VideoGift.BOUQUET -> {
                    halo(Offset(50f, 52f), 45f, Color(0x2EF5D7E4))
                    drawPath(
                        wrap,
                        Brush.linearGradient(
                            listOf(Color(0xEAFFFDF9), Color(0xD8EFE4DF), Color(0xCCE2D6E6)),
                            Offset(16f, 24f),
                            Offset(82f, 94f),
                        ),
                    )
                    drawPath(wrap, Color.White.copy(alpha = .75f), style = Stroke(1f))
                    for (angle in listOf(-56f, -26f, 8f, 38f, 60f)) {
                        translate(49f, 56f) {
                            rotate(angle, Offset.Zero) {
                                scale(1.1f, 1.38f, Offset.Zero) {
                                    drawPath(
                                        leaf,
                                        if (angle < 0) Color(0xB87BB2AC) else Color(0xB89CCAC2),
                                    )
                                    drawLine(Color(0xD9E5F7F2), Offset.Zero, Offset(-1f, -22f), .8f)
                                }
                            }
                        }
                    }
                    fun bloom(x: Float, y: Float, tint: Color) {
                        translate(x, y) {
                            halo(Offset.Zero, 15f, tint.copy(alpha = .24f))
                            repeat(5) { i ->
                                rotate(72f * i, Offset.Zero) {
                                    drawPath(
                                        petal,
                                        Brush.verticalGradient(
                                            listOf(Color.White.copy(alpha = .88f), tint.copy(alpha = .74f)),
                                            -12f,
                                            2f,
                                        ),
                                    )
                                    drawPath(petal, Color.White.copy(alpha = .45f), style = Stroke(.55f))
                                }
                            }
                            drawCircle(Color(0xFFFFF0C9), 3.6f, Offset.Zero)
                            drawCircle(Color.White, 1.5f, Offset(-.9f, -.9f))
                        }
                    }
                    bloom(46f, 20f, Color(0xFFF6D5B8))
                    bloom(67f, 34f, lerp(Color(0xFFD5C4FA), accent, .20f))
                    bloom(28f, 36f, Color(0xFFF4B1C8))
                    bloom(49f, 43f, Color(0xFFFFCEDE))
                    drawPath(
                        fold,
                        Brush.verticalGradient(listOf(Color(0xD8FFFFFF), Color(0xC4F1E9F4)), 42f, 94f),
                    )
                    drawPath(fold, Color.White.copy(alpha = .72f), style = Stroke(.9f))
                    drawPath(bow, lerp(Color(0xFFD698B8), silk, .32f).copy(alpha = .86f))
                    drawCircle(Color(0xFFFFF0D1), 3.6f, Offset(50f, 69f))
                    spark(Offset(82f, 17f), 8f, Color(0xFFFFF2D4))
                }
                else -> {
                    // Frosted twilight-crystal medallion with luminous specular rim.
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color(0xFF334770),
                            0.62f to Color(0xFF1D2948),
                            1f to Color(0xFF121A32),
                            center = Offset(38f, 32f),
                            radius = 62f,
                        ),
                        47f,
                        Offset(50f, 50f),
                    )
                    // Translucent top-left glass reflection crescent.
                    drawArc(
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = .48f), Color.Transparent),
                            Offset(14f, 12f),
                            Offset(68f, 56f),
                        ),
                        startAngle = 195f,
                        sweepAngle = 120f,
                        useCenter = false,
                        topLeft = Offset(7f, 7f),
                        size = Size(86f, 86f),
                        style = Stroke(2.2f, cap = StrokeCap.Round),
                    )
                    drawCircle(
                        Brush.linearGradient(
                            listOf(Color(0xD9FFFFFF), Color(0xB8CFEBFF), Color(0xCCF3DFBE)),
                            Offset(12f, 12f),
                            Offset(88f, 88f),
                        ),
                        45.5f,
                        Offset(50f, 50f),
                        style = Stroke(1.35f),
                    )
                    when (gift) {
                        VideoGift.FIREWORKS -> {
                            crystalBurstIcon(Offset(41f, 42f), 25f, Color(0xFFFFDCE8), Color(0xFFFFF3DC))
                            crystalBurstIcon(Offset(66f, 61f), 17f, Color(0xFFC8EEFF), Color(0xFFD9CFFF))
                        }
                        VideoGift.METEOR_SHOWER -> {
                            val tints = listOf(Color(0xFFC8EEFF), Color(0xFFFFF3DC), Color(0xFFD9CFFF))
                            repeat(3) { i ->
                                val at = Offset(26f + 16f * i, if (i == 1) 66f else 53f)
                                val end = at + Offset(26f, -31f)
                                drawLine(
                                    Brush.linearGradient(listOf(tints[i].copy(alpha = .42f), Color.Transparent), at, end),
                                    at,
                                    end,
                                    if (i == 1) 5.5f else 3.2f,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    Brush.linearGradient(listOf(Color.White, Color.Transparent), at, end),
                                    at,
                                    end,
                                    if (i == 1) 2.2f else 1.25f,
                                    cap = StrokeCap.Round,
                                )
                                halo(at, if (i == 1) 11f else 7f, tints[i].copy(alpha = .55f))
                                spark(at, if (i == 1) 12f else 6.5f, Color.White)
                            }
                        }
                        else -> {
                            spark(Offset(38f, 22f), 8f, Color(0xFFFFF3DC))
                            spark(Offset(66f, 26f), 5f, Color(0xFFC8EEFF))
                            rotate(-12f, Offset(50f, 50f)) {
                                drawLine(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, Color(0xFFC8EEFF), Color(0xFFFFF3DC), Color.Transparent),
                                        12f,
                                        88f,
                                    ),
                                    Offset(14f, 69f),
                                    Offset(86f, 69f),
                                    2.2f,
                                    cap = StrokeCap.Round,
                                )
                                translate(20f, 68f) { scale(.52f, Offset.Zero) { locomotive(0f) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.crystalBurstIcon(at: Offset, radius: Float, tint: Color, coreTint: Color) {
    halo(at, radius * 1.15f, tint.copy(alpha = .34f))
    drawCircle(Color.White.copy(alpha = .24f), radius * .72f, at, style = Stroke(.9f))
    repeat(16) { i ->
        rotate(i * 22.5f, at) {
            val length = radius * if (i % 2 == 0) 1f else .68f
            val rayColor = if (i % 2 == 0) coreTint else tint
            drawLine(
                Brush.verticalGradient(
                    listOf(Color.Transparent, rayColor.copy(alpha = .9f)),
                    at.y + 4f,
                    at.y + length,
                ),
                at + Offset(0f, 4f),
                at + Offset(0f, length * .92f),
                if (i % 2 == 0) 1.5f else 1f,
                cap = StrokeCap.Round,
            )
            drawCircle(Color.White, if (i % 2 == 0) 1.4f else 1f, at + Offset(0f, length))
        }
    }
    spark(at, radius * .36f, Color.White)
}
