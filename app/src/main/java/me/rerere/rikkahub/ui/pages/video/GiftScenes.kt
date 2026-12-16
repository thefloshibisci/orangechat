package me.rerere.rikkahub.ui.pages.video

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import me.rerere.rikkahub.data.video.VIDEO_GIFT_GALAXY_METEOR_COUNT
import me.rerere.rikkahub.data.video.VIDEO_GIFT_METEOR_COUNT
import me.rerere.rikkahub.data.video.VIDEO_GIFT_METEOR_LIFETIME
import me.rerere.rikkahub.data.video.VIDEO_GIFT_METEOR_START_SPAN
import me.rerere.rikkahub.data.video.VideoGiftEffect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val ink = Color(0xFF0A102D)
private val brass = Color(0xFFFFCA73)
private val light = Color(0xFFFFF0B6)
private val ice = Color(0xFF90F3FF)
private val mint = Color(0xFF54FFD3)

private fun noise(seed: Int): Float {
    var x = seed * 1103515245 + 12345
    x = (x xor (x shr 16)) * 2246822519.toInt()
    return ((x xor (x shr 13)) and Int.MAX_VALUE).toFloat() / Int.MAX_VALUE
}

// The camera owns every background pixel. Keep the middle half of the frame clear
// without reading camera frames or tracking a face.
internal fun DrawScope.giftOverlay(effect: VideoGiftEffect, t: Float) {
    if (size.minDimension <= 0f || effect == VideoGiftEffect.Bubble) return
    val unit = minOf(size.width / 400f, size.height / 380f)
    val w = size.width / unit
    val h = size.height / unit
    scale(unit, Offset.Zero) {
        when (effect) {
            VideoGiftEffect.Fireworks -> fireworks(t, w / 2f, h, live = true)
            VideoGiftEffect.MeteorShower -> meteors(t, w, h, train = false, live = true)
            VideoGiftEffect.GalaxyTrain -> {
                meteors(t, w, h, train = true, live = true)
                railway(w, h, t, live = true)
            }
            VideoGiftEffect.Bubble -> Unit
        }
    }
}

// Only the static gallery covers have scenery. Never paint these behind live effects.
internal fun DrawScope.giftPoster(effect: VideoGiftEffect, t: Float) {
    if (effect == VideoGiftEffect.Bubble || size.minDimension <= 0f) return
    val unit = minOf(size.width / 400f, size.height / 280f)
    val w = size.width / unit
    val h = size.height / unit
    val summer = effect == VideoGiftEffect.Fireworks
    val train = effect == VideoGiftEffect.GalaxyTrain
    val horizon = h * .72f
    val sky = when (effect) {
        VideoGiftEffect.Fireworks -> listOf(ink, Color(0xFF372451), Color(0xFFCB617D))
        VideoGiftEffect.GalaxyTrain -> listOf(Color(0xFF080C29), Color(0xFF3D388A), Color(0xFFF398A3))
        else -> listOf(Color(0xFF050B26), Color(0xFF173877), Color(0xFF69D9DF))
    }
    scale(unit, Offset.Zero) {
        drawRect(Brush.verticalGradient(sky, 0f, horizon), size = Size(w, h))
        val focus = w * if (w > h * 1.6f) .7f else .5f
        val moon = Offset(focus + if (train) 55f else -35f, h * .275f)
        val r = minOf(47f, h * .115f)
        if (!summer) {
            // Diagonal, softly layered light over the ridge.
            repeat(3) { i ->
                val band = Path()
                val base = h * (.36f + i * .10f)
                band.moveTo(-5f, -10f)
                for (step in 0..60) {
                    val x = step / 60f
                    val y = base + (0.5f - x) * h * .38f + 22f * sin(x * 7f + t * 4f + i)
                    band.lineTo(w * x, y)
                }
                band.lineTo(w + 5f, -10f)
                band.close()
                val tint = if (train) Color(0xFFCA94FF) else if (i == 1) mint else ice
                drawPath(band, Brush.linearGradient(
                    listOf(Color.Transparent, tint.copy(alpha = .24f)),
                    Offset(w * .5f, base - h * .21f), Offset(w * .54f, base),
                ))
            }
            halo(moon, r * 3.8f, if (train) Color(0x88FFC4A2) else Color(0x7774DFFF))
            drawCircle(Brush.verticalGradient(listOf(Color.White, if (train) brass else ice),
                moon.y - r, moon.y + r), r, moon)
            for (i in 0..2) {
                drawCircle(Color.White.copy(alpha = .18f - i * .05f), r + 5f + 10f * i, moon, style = Stroke(.8f))
            }
        }
        repeat(if (summer) 75 else 230) { i ->
            val pos = Offset(w * noise(i * 29 + 5), horizon * noise(i * 17))
            if (!summer && (pos - moon).getDistanceSquared() < r * r) return@repeat
            val brightness = .55f + .4f * sin(t * 14f + i * 7f)
            if (i % 15 == 3) spark(pos, 3f + brightness * 4f, light.copy(alpha = brightness))
            else drawCircle(Color.White.copy(alpha = brightness), .36f + noise(i) * .94f, pos)
        }
        if (!summer) meteors(t, w, h, train)
        if (summer) fireworks(t, focus, h)
        repeat(3) { layer ->
            val ridge = Path().apply {
                moveTo(0f, horizon)
                for (i in 0..100) {
                    val x = i * .01f
                    val v = x * 14f + layer * 3.1f + t * (layer + 1) * .27f
                    val peak = .5f + .24f * cos(v) + .16f * sin(2.5f * v) + .1f * noise(i + layer)
                    val height = if (summer) .065f else .22f
                    lineTo(w * x, horizon - h * height * peak * (1f - layer * .32f))
                }
                lineTo(w, horizon)
                close()
            }
            drawPath(ridge, ink.copy(alpha = .35f + layer * .26f))
        }
        val shore = if (summer) Color(0xFF723656) else if (train) Color(0xFF6A497D) else Color(0xFF216086)
        drawRect(Brush.verticalGradient(listOf(shore, ink), horizon, h), Offset(0f, horizon), Size(w, h - horizon))
        val reflectedX = if (summer) focus else moon.x
        repeat(160) { i ->
            val d = noise(i * 9)
            val x = reflectedX + (noise(i * 97) - .5f) * (90f + d * 250f) + 7f * sin(i + t * 15f)
            val y = horizon + (h - horizon) * d
            drawLine((if (summer || train) brass else ice).copy(alpha = .45f * (1f - d)),
                Offset(x, y), Offset(x + 3f + noise(i) * 24f, y), 1f + d)
        }
        if (summer) {
            skyline(w, horizon, t)
        } else {
            // Tiny lakeside lights give the viewer a sense of scale.
            repeat(64) { i ->
                val point = Offset(w * noise(i * 31), horizon - noise(i + 34) * 5f)
                drawCircle(light, .6f + noise(i), point)
                drawLine(brass.copy(alpha = .43f), Offset(point.x, horizon),
                    Offset(point.x, horizon + noise(i) * 15f), .85f)
            }
        }
        if (train) railway(w, h, t)
    }
}

private fun DrawScope.meteors(t: Float, w: Float, h: Float, train: Boolean, live: Boolean = false) {
    val count = if (train) VIDEO_GIFT_GALAXY_METEOR_COUNT else VIDEO_GIFT_METEOR_COUNT
    repeat(count) { i ->
        val start = (i + noise(i * 19) * .65f) / count * VIDEO_GIFT_METEOR_START_SPAN
        val age = (t - start) / VIDEO_GIFT_METEOR_LIFETIME
        if (age <= 0f || age >= 1f) return@repeat
        val depth = .3f + noise(i * 13) * .7f
        val startX = noise(i * 31)
        val travel: Offset
        val from: Offset
        if (!live) {
            from = Offset(w * (1.51f * startX + .16f), -h * .08f)
            travel = Offset(-w * .87f, h * .74f)
        } else if (i % 4 == 0) {
            // A shallow arc of shooting stars above the portrait.
            from = Offset(w * (.38f + startX * .8f), 0f)
            travel = Offset(-w * .4f, h * .19f)
        } else {
            val left = i % 2 == 1
            from = Offset(w * (if (left) .15f else .99f) + w * .048f * startX, h * noise(i * 7) * .32f)
            travel = Offset(-w * .18f, h * .44f)
        }
        val head = from + travel * age
        val tail = head - travel * (.24f * depth)
        if (head.x > w || tail.x < 0f) return@repeat
        val fade = sin(PI.toFloat() * age)
        val tint = if (i % 4 == 0) light else ice
        val trail = Brush.linearGradient(listOf(tint.copy(alpha = 0f), tint), tail, head)
        if (live) {
            val rim = if (i % 4 == 0) Color(0xFFD77936) else Color(0xFF427DD3)
            drawLine(Brush.linearGradient(listOf(rim.copy(alpha = 0f), rim), tail, head),
                tail, head, 4f * depth, alpha = fade * .68f)
        }
        drawLine(trail, tail, head, 7f * depth, alpha = fade * .17f)
        drawLine(trail, tail, head, 2.1f * depth, alpha = fade)
        halo(head, 16f * depth, tint.copy(alpha = fade * .78f))
        spark(head, depth * 6f, Color.White.copy(alpha = fade))
        repeat(6) { j ->
            val dust = head + (tail - head) * (j * .1f) + Offset(0f, j * (noise(i + j) - .5f) * 2f)
            drawCircle(Color.White.copy(alpha = fade * (1f - j * .15f)), depth, dust)
        }
    }
}

private fun DrawScope.fireworks(t: Float, focus: Float, h: Float, live: Boolean = false) {
    val colors = listOf(brass, Color(0xFFFF83B8), ice, Color(0xFFFF9471), light)
    colors.forEachIndexed { i, tint ->
        val phase = (t - i * .148f) / .405f
        if (phase !in 0f..1f) return@forEachIndexed
        val spread = if (live) minOf(.65f, focus / 650f) else 1f
        val origin = if (live) {
            Offset(focus * (if (i % 2 == 0) .23f else 1.77f), h * (.2f + .24f * noise(i * 11)))
        } else Offset(focus + sin(i * 4f) * 88f, h * (.32f + .13f * noise(i * 11)))
        if (phase < .2f) {
            val head = origin + Offset(0f, (h * .72f - origin.y) * (1f - phase * 5f))
            val tail = head + Offset(0f, 65f)
            drawLine(Brush.linearGradient(listOf(light, Color.Transparent), head, tail), head, tail, 2f)
            spark(head, 9f, Color.White)
            return@forEachIndexed
        }
        val a = (phase - .2f) / .8f
        val glow = 1f - a * a * a
        halo(origin, 138f * spread, tint.copy(alpha = .39f * glow))
        // A smaller companion flower opens a beat later, across the bay.
        if (a > .19f) {
            val u = (a - .19f) / .81f
            val other = if (live) Offset(2f * focus - origin.x, h * .56f) else Offset(2f * focus - origin.x + 18f, h * .51f)
            val radius = 76f * spread * (2f - u) * u * minOf(1f, h / 408f)
            halo(other, 80f * spread, brass.copy(alpha = (1f - u) * .44f))
            repeat(36) { k ->
                val ray = Offset(cos(k * .174533f), sin(k * .174533f))
                val pos = other + ray * (radius * (.75f + noise(k) * .25f)) + Offset(0f, u * u * 24f)
                drawLine(light.copy(alpha = 1f - u), pos - ray * (8f * u), pos, 1.5f, StrokeCap.Round)
                if (k % 4 == 0) spark(pos, (1f - u) * 6f, Color.White)
            }
        }
        halo(origin, 40f * spread, light.copy(alpha = .9f * (1f - a)))
        repeat(76) { j ->
            val angle = j * 2.4f
            val speed = (if (j % 3 == 0) 70f else 146f) * (.76f + .24f * noise(j))
            val velocity = Offset(cos(angle), sin(angle)) * (speed * spread * minOf(1f, h / 424f))
            val color = if (j % 3 == 0) light else tint
            fun point(time: Float) = origin + velocity * (time * (2f - time)) + Offset(0f, 75f * spread * time * time)
            val head = point(a)
            if (live) {
                val edge = if (i == 2) Color(0xFF16729B) else Color(0xFFD65046)
                drawCircle(edge.copy(alpha = glow * .64f), 2.25f, head)
            }
            repeat(if (live) 5 else 8) { k ->
                val v = (a - k * .023f).coerceAtLeast(0f)
                val point = point(v)
                val tintAtTime = color.copy(alpha = glow * (1f - k * .12f))
                drawCircle(tintAtTime, 1.7f - k * .145f, point)
                if (k == 0) drawCircle(color.copy(alpha = glow * .2f), 3.6f, point)
            }
            drawCircle(Color.White.copy(alpha = glow), 1.35f, head)
            if (j % 7 == 0) spark(head, 5f * glow, light)
        }
    }
}

private fun DrawScope.skyline(w: Float, horizon: Float, t: Float) {
    repeat(60) { i ->
        val x = w * i / 60f
        val height = 5f + noise(i * 8) * 29f
        drawRect(ink, Offset(x, horizon - height), Size(w / 60f + 1f, height + 1f))
        val tint = if (i % 3 == 0) Color(0xFFFF9089) else brass
        repeat((height / 6f).toInt()) { row ->
            drawRect(tint, Offset(x + 2f, horizon - 5f - row * 5f), Size(2f, 2f))
        }
        repeat(6) { j ->
            val p = Offset(x + 3f * sin(j + t * 24f + i), horizon + 2f + j * 3f)
            drawLine(tint.copy(alpha = .64f - .1f * j), p, p + Offset(4f, 0f), 1.5f)
        }
    }
}

private fun DrawScope.railway(w: Float, h: Float, t: Float, live: Boolean = false) {
    val scale = if (live) minOf(h / 990f, .86f) else minOf(h / 485f, 1.12f)
    val rail = Offset(w * .5f, h * (if (live) .79f else .59f))
    // Move the engine through the middle of portrait frames before accelerating off screen.
    val distance = (w + 540f * scale) * (.73f * t + .27f * t * t * t)
    val front = distance - 142f * scale
    rotate(if (live) -minOf(5f, 3f * h / w) else -9f, rail) {
        translate(0f, rail.y) {
            if (live) {
                // A short ribbon of light follows the wheels instead of a full-width bridge.
                val end = Offset(front + 110f * scale, 0f)
                val start = end - Offset(530f * scale, 0f)
                val glow = Brush.linearGradient(listOf(brass.copy(alpha = 0f), brass, light), start, end)
                drawLine(glow, start, end, 8f * scale, alpha = .29f)
                drawLine(glow, start, end, 2f * scale)
            } else {
                viaduct(w, h, t)
            }
            translate(front, 0f) {
                scale(scale, Offset.Zero) {
                    repeat(16) { i ->
                        val age = (t * 4f + i / 16f) % 1f
                        val rise = if (live) 24f else 64f
                        val p = Offset(88f - 224f * age, -57f - rise * age + sin(i * 3f) * 7f)
                        halo(p, 14f + (if (live) 5f else 32f) * age, Color(0xFFFFE7EA).copy(alpha = (1f - age) * .56f))
                        if (i % 2 == 0) spark(p + Offset(-8f, 8f), 4f * (1f - age), light)
                    }
                    val beam = Path().apply {
                        moveTo(106f, -34f)
                        lineTo(276f, -65f)
                        lineTo(276f, -2f)
                        lineTo(106f, -26f)
                        close()
                    }
                    drawPath(beam, Brush.horizontalGradient(listOf(Color(0xAAFFF4B3), Color.Transparent), 106f, 276f))
                    repeat(3) { i ->
                        translate(-103f * (i + 1), 0f) {
                            plate(0f, -44f, 99f, 33f, Color(0xFF843147))
                            plate(-2f, -47f, 103f, 6f, Color(0xFF20204B))
                            plate(0f, -42f, 99f, 1.7f, brass)
                            repeat(6) { j -> window(5f + j * 15.4f, -37f) }
                            plate(1f, -19f, 97f, 2f, brass)
                            plate(0f, -13f, 105f, 6f, ink)
                            repeat(4) { j -> wheel(10f + j * 26f, 6f, (distance + t * 95f) / scale) }
                        }
                    }
                    locomotive((distance + t * 95f) / scale)
                    repeat(40) { i ->
                        val age = (t * 3f + noise(i * 29)) % 1f
                        val pos = Offset(76f - 415f * age, 4f + age * (16f + 44f * noise(i)))
                        spark(pos, 1f + 3f * noise(i * 11), brass.copy(alpha = 1f - age))
                    }
                }
            }
        }
    }
}

private fun DrawScope.viaduct(w: Float, h: Float, t: Float) {
    val pier = Path().apply {
        moveTo(0f, 0f)
        lineTo(100f, 0f)
        lineTo(100f, h)
        lineTo(94f, h)
        lineTo(94f, 63f)
        cubicTo(94f, 5f, 6f, 5f, 6f, 63f)
        lineTo(6f, h)
        lineTo(0f, h)
        close()
    }
    repeat((w / 100f).toInt() + 5) { i ->
        translate((i - 2) * 100f - t * 95f, 0f) {
            drawPath(pier, ink)
            drawPath(pier, Color(0xFF714E79), style = Stroke(1.5f))
            plate(-10f, 57f, 20f, 4f, Color(0xFF674266))
            plate(-8f, 61f, 16f, 4f, ink)
            plate(6f, 7f, 88f, 1f, Color(0xFF8D5877))
            repeat(7) { j ->
                drawCircle(brass, .95f, Offset(14f + j * 12f, 12f))
            }
            drawLine(brass, Offset(0f, 4f), Offset(0f, 11f), 2f)
            drawCircle(light, 2.6f, Offset(0f, 12f))
            halo(Offset(0f, 12f), 20f, Color(0x99FFC471))
        }
    }
    drawLine(brass, Offset(-100f, 0f), Offset(w + 100f, 0f), 2.4f)
}

private fun DrawScope.plate(x: Float, y: Float, w: Float, h: Float, tint: Color) {
    drawRoundRect(tint, Offset(x, y), Size(w, h), CornerRadius(2f))
}

private fun DrawScope.window(x: Float, y: Float) {
    plate(x - 1f, y - 1f, 13f, 16f, ink)
    drawRoundRect(Brush.verticalGradient(listOf(light, Color(0xFFFF933C)), y, y + 13f),
        Offset(x, y), Size(11f, 14f), CornerRadius(2f))
    plate(x, y + 4f, 11f, 1f, Color(0xFFB55B35))
    halo(Offset(x + 6f, y + 7f), 16f, Color(0x45FFAC45))
}

private fun DrawScope.wheel(x: Float, r: Float, distance: Float) {
    val center = Offset(x, -r)
    drawCircle(ink, r, center)
    drawCircle(brass, r - 1f, center, style = Stroke(1.4f))
    repeat(4) { i ->
        rotate(distance / r * 57.296f + i * 45f, center) {
            drawLine(Color(0xFFC47657), Offset(x, -2f * r + 1f), Offset(x, -1f), 1.3f)
        }
    }
    drawCircle(light, 2.2f, center)
}

internal fun DrawScope.locomotive(distance: Float) {
    plate(0f, -53f, 39f, 42f, Color(0xFFA53840))
    plate(-4f, -57f, 47f, 7f, ink)
    plate(-3f, -52f, 45f, 2f, brass)
    window(5f, -47f)
    window(21f, -47f)
    plate(48f, -46f, 14f, 10f, brass)
    plate(82f, -54f, 12f, 19f, ink)
    plate(78f, -57f, 20f, 7f, Color(0xFFB74041))
    plate(78f, -52f, 20f, 2f, brass)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF568499), ink), -41f, -17f),
        Offset(35f, -41f), Size(68f, 26f), CornerRadius(7f))
    repeat(4) { i -> plate(42f + i * 18f, -41f, 2.7f, 25f, brass) }
    plate(-1f, -20f, 111f, 7f, Color(0xFFC3423B))
    plate(0f, -20f, 110f, 2f, brass)
    repeat(3) { i -> wheel(15f + i * 24f, 11.5f, distance) }
    wheel(86f, 7f, distance)
    wheel(102f, 7f, distance)
    val rod = Offset(15f + cos(distance / 11.5f) * 5f, -11.5f + sin(distance / 11.5f) * 5f)
    drawLine(light, rod, rod + Offset(48f, 0f), 2.5f, StrokeCap.Round)
    drawCircle(light, 5f, Offset(105f, -30f))
    halo(Offset(105f, -30f), 23f, Color(0xCCFFDF73))
}
