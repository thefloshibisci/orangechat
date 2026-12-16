package me.rerere.rikkahub.ui.pages.video

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
private val gem = outline("M50 86 L10 45 L15 26 L29 17 L42 19 L50 27 L58 19 L71 17 L85 26 L90 45 Z")
private val facets = listOf(
    "M10 45 L29 17 L32 42 Z", "M29 17 L50 27 L32 42 Z", "M32 42 L50 27 L68 42 Z",
    "M50 27 L71 17 L68 42 Z", "M71 17 L90 45 L68 42 Z", "M32 42 L68 42 L50 86 Z",
    "M10 45 L32 42 L50 86 Z", "M68 42 L90 45 L50 86 Z",
).map(::outline)
private val petal = outline("M0 2 C-15 -2 -10 -17 0 -11 C10 -17 15 -2 0 2 Z")
private val leaf = outline("M0 0 Q-13 -19 -2 -32 Q10 -14 0 0 Z")
private val wrap = outline("M14 41 L61 22 L84 45 L58 91 L40 95 Z")
private val fold = outline("M14 41 Q42 51 58 91 L40 95 Z")
private val bow = outline("M50 69 C17 47 23 81 50 69 C81 52 79 84 50 69 M50 69 L36 87 L34 78 Z M50 69 L70 84 L67 75 Z")
private val glint = outline("M0 -1 Q0.09 -0.12 0.78 0 Q0.09 0.12 0 1 Q-0.09 0.12 -0.78 0 Q-0.09 -0.12 0 -1 Z")

internal fun DrawScope.spark(at: Offset, radius: Float, color: Color) {
    translate(at.x, at.y) { scale(radius, Offset.Zero) { drawPath(glint, color) } }
}

internal fun DrawScope.halo(at: Offset, radius: Float, tint: Color) {
    drawCircle(Brush.radialGradient(listOf(tint, tint.copy(alpha = 0f)), at, radius), radius, at)
}

@Composable
internal fun GiftIcon(gift: VideoGift, side: Dp = 40.dp) {
    val accent = MaterialTheme.colorScheme.primary
    val silk = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.size(side)) {
        scale(size.minDimension / 100f, Offset.Zero) {
            when (gift) {
                VideoGift.HEART -> {
                    val rose = lerp(Color(0xFFF13470), accent, .26f)
                    halo(Offset(50f, 55f), 46f, rose.copy(alpha = .44f))
                    drawPath(gem, Brush.verticalGradient(listOf(Color(0xFFFFDDD4), rose), 17f, 78f))
                    val ruby = lerp(rose, Color(0xFF690943), .58f)
                    val tints = listOf(rose, Color.White, rose, ruby, rose, Color.White, ruby, ruby)
                    facets.forEachIndexed { i, path ->
                        drawPath(path, tints[i].copy(alpha = if (i == 7) .76f else .38f))
                        drawPath(path, Color.White.copy(alpha = .28f), style = Stroke(.8f))
                    }
                    drawPath(gem, Color(0xFFFFE4AB), style = Stroke(2f))
                    spark(Offset(30f, 29f), 11f, Color.White)
                    spark(Offset(85f, 17f), 10f, Color(0xFFFFB948))
                    spark(Offset(13f, 67f), 6f, silk)
                }
                VideoGift.BOUQUET -> {
                    drawPath(wrap, Brush.horizontalGradient(listOf(Color(0xFFFFEBCC), Color(0xFFE5A878)), 24f, 82f))
                    for (angle in listOf(-59f, -28f, 8f, 39f, 63f)) {
                        translate(49f, 57f) {
                            rotate(angle, Offset.Zero) {
                                scale(1.15f, 1.44f, Offset.Zero) {
                                    drawPath(leaf, if (angle < 0) Color(0xFF328579) else Color(0xFF6BAA75))
                                    drawLine(Color(0xFFB5E4A1), Offset.Zero, Offset(-1f, -23f), .9f)
                                }
                            }
                        }
                    }
                    fun bloom(x: Float, y: Float, tint: Color) {
                        translate(x, y) {
                            repeat(5) { i ->
                                rotate(72f * i, Offset.Zero) {
                                    drawPath(petal, Brush.verticalGradient(listOf(lerp(tint, Color.White, .35f), tint), -12f, 1f))
                                }
                            }
                            drawCircle(Color(0xFFFFD979), 4f, Offset.Zero)
                            drawCircle(Color.White, 1.6f, Offset(-1f, -1f))
                        }
                    }
                    bloom(45f, 19f, Color(0xFFFFA432))
                    bloom(68f, 33f, lerp(Color(0xFFBB83EE), accent, .36f))
                    bloom(27f, 36f, Color(0xFFEF4879))
                    bloom(49f, 42f, Color(0xFFFF8593))
                    drawPath(fold, Color(0xFFFFEFDE))
                    drawPath(bow, lerp(Color(0xFFC22756), silk, .48f))
                    drawCircle(Color(0xFFFFD591), 4f, Offset(50f, 69f))
                    spark(Offset(83f, 16f), 8f, Color(0xFFFFBF45))
                }
                else -> {
                    drawCircle(Brush.verticalGradient(listOf(Color(0xFF201A48), accent), 0f, 100f), 47f, Offset(50f, 50f))
                    drawCircle(Color(0xFFFFD897), 44f, Offset(50f, 50f), style = Stroke(1.6f))
                    when (gift) {
                        VideoGift.FIREWORKS -> {
                            burstIcon(Offset(41f, 42f), 26f, Color(0xFFFFA997))
                            burstIcon(Offset(66f, 61f), 18f, Color(0xFFFFDA83))
                        }
                        VideoGift.METEOR_SHOWER -> {
                            repeat(3) { i ->
                                val at = Offset(27f + 16 * i, if (i == 1) 67f else 54f)
                                val end = at + Offset(24f, -30f)
                                drawLine(Brush.linearGradient(listOf(Color.White, Color.Transparent), at, end),
                                    at, end, if (i == 1) 5f else 2f)
                                spark(at, if (i == 1) 14f else 7f, Color(0xFFFFEEAA))
                            }
                        }
                        else -> {
                            spark(Offset(45f, 22f), 9f, Color(0xFFFFD48A))
                            rotate(-14f, Offset(50f, 50f)) {
                                drawLine(Color(0xFFFFD48A), Offset(20f, 69f), Offset(80f, 69f), 2f)
                                translate(19f, 68f) { scale(.54f, Offset.Zero) { locomotive(0f) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.burstIcon(at: Offset, radius: Float, tint: Color) {
    repeat(16) { i ->
        rotate(i * 22.5f, at) {
            val length = radius * if (i % 2 == 0) 1f else .7f
            drawLine(tint, at + Offset(0f, 5f), at + Offset(0f, length * .8f), 2f)
            drawCircle(Color.White, 1.7f, at + Offset(0f, length))
        }
    }
}
