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
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

// Curated translucent crystal / opalescent champagne-light palette.
// Pair luminous pastel cores with sheer jewel-prism refraction tones so translucent
// glass & light remain crisp over both dark twilight and bright daylight camera feeds.
private val pearlWhite = Color(0xFFFFFFFF)
private val champagne = Color(0xFFFFF4DE)
private val paleGold = Color(0xFFF0D9B0)
private val amberPrism = Color(0xFFD9A660)
private val iceGlass = Color(0xFFC8EEFF)
private val aquaPrism = Color(0xFF8CD5F2)
private val glacierPrism = Color(0xFF5D9EE0)
private val mistLavender = Color(0xFFDCD3FF)
private val irisFrost = Color(0xFF8B99E8)
private val roseQuartz = Color(0xFFFFD8E7)
private val rosePrism = Color(0xFFD97FA4)
private val sapphireRefract = Color(0xFF3E5A96)
private val deepTwilight = Color(0xFF10172C)

private data class BloomSpec(
    val start: Float,
    val duration: Float,
    val xFrac: Float,
    val yFrac: Float,
    val primary: Color,
    val secondary: Color,
    val scaleFactor: Float = 1f,
    val rays: Int = 34,
)

// Full-canvas natural celestial choreography for weeping-willow glass-silk fireworks.
private val liveBlooms = listOf(
    BloomSpec(0.00f, 0.48f, 0.28f, 0.25f, iceGlass, champagne, 0.96f, 32),
    BloomSpec(0.11f, 0.50f, 0.72f, 0.22f, roseQuartz, champagne, 1.06f, 36),
    BloomSpec(0.22f, 0.52f, 0.48f, 0.31f, champagne, mistLavender, 1.18f, 40),
    BloomSpec(0.34f, 0.48f, 0.20f, 0.46f, roseQuartz, iceGlass, 0.84f, 28),
    BloomSpec(0.41f, 0.50f, 0.78f, 0.43f, iceGlass, mistLavender, 0.92f, 32),
    BloomSpec(0.52f, 0.48f, 0.36f, 0.23f, mistLavender, champagne, 1.02f, 34),
    BloomSpec(0.60f, 0.40f, 0.62f, 0.36f, champagne, roseQuartz, 1.12f, 38),
)

private val posterBlooms = listOf(
    BloomSpec(0.00f, 0.64f, 0.68f, 0.30f, champagne, roseQuartz, 1.05f, 34),
    BloomSpec(0.14f, 0.64f, 0.42f, 0.39f, iceGlass, mistLavender, 0.84f, 28),
    BloomSpec(0.26f, 0.64f, 0.85f, 0.43f, roseQuartz, champagne, 0.72f, 26),
)

// Layered concentric feathered light cones for a silky, edge-free volumetric headlamp glow.
private val trainBeamFans by lazy {
    listOf(
        Triple(38f, 275f, 0.09f),
        Triple(28f, 252f, 0.13f),
        Triple(20f, 228f, 0.18f),
        Triple(12f, 198f, 0.24f),
        Triple(6f, 160f, 0.34f),
    ).map { (halfSpread, reach, peakAlpha) ->
        val path = Path().apply {
            moveTo(105f, -30.5f)
            lineTo(105f + reach, -30.5f - halfSpread)
            lineTo(105f + reach, -30.5f + halfSpread)
            close()
        }
        val brush = Brush.horizontalGradient(
            0f to champagne.copy(alpha = peakAlpha),
            0.35f to iceGlass.copy(alpha = peakAlpha * 0.50f),
            0.65f to glacierPrism.copy(alpha = peakAlpha * 0.24f),
            1f to Color.Transparent,
            startX = 105f,
            endX = 105f + reach,
        )
        path to brush
    }
}

// Dual-polarity frosted crystal glass: sheer sapphire-glacier refraction stays clearly
// legible over bright white/daylight backgrounds while melting softly into dark scenes,
// topped with luminous pearlescent specular highlights.
private val crystalHullBrush = Brush.verticalGradient(
    0f to Color(0x627EA4DC),
    0.48f to Color(0x523E5B94),
    1f to Color(0x684B5996),
    startY = -52f,
    endY = -10f,
)
private val crystalRoofBrush = Brush.verticalGradient(
    0f to Color(0x88EBF6FF),
    0.55f to Color(0x685877B5),
    1f to Color(0x523D578F),
    startY = -57f,
    endY = -43f,
)
private val crystalBoilerBrush = Brush.verticalGradient(
    0f to Color(0x78C8E4FF),
    0.42f to Color(0x5C4A6DA8),
    1f to Color(0x6E354E85),
    startY = -41f,
    endY = -16f,
)
private val crystalOuterRefractRim = Brush.linearGradient(
    listOf(Color(0x8A3B5896), Color(0x78506EA8), Color(0x8A635A94)),
    Offset(0f, -55f),
    Offset(105f, -8f),
)
private val crystalGlassRim = Brush.linearGradient(
    listOf(Color(0xD8FFFFFF), Color(0xA4D4F1FF), Color(0xD4F6E2BE)),
    Offset(0f, -55f),
    Offset(105f, -8f),
)
private val crystalSheenBrush = Brush.linearGradient(
    listOf(Color.Transparent, Color(0x4CFFFFFF), Color.Transparent),
    Offset(14f, -46f),
    Offset(68f, -10f),
)
private val coachWindowGlow = Brush.verticalGradient(
    listOf(Color(0xF0FFF9EA), Color(0xDCF4CC82)),
    -38f,
    -24f,
)
private val cabWindowGlow = Brush.verticalGradient(
    listOf(Color(0xF2FFF9EA), Color(0xE0F4CC82)),
    -47f,
    -33f,
)
private val glassStrokeOuter = Stroke(1.75f, cap = StrokeCap.Round)
private val glassStrokeThin = Stroke(0.95f, cap = StrokeCap.Round)
private val glassStrokeFine = Stroke(0.72f, cap = StrokeCap.Round)
private val glassStrokeTrim = Stroke(1.2f, cap = StrokeCap.Round)

private fun noise(seed: Int): Float {
    var x = seed * 1103515245 + 12345
    x = (x xor (x shr 16)) * 2246822519.toInt()
    return ((x xor (x shr 13)) and Int.MAX_VALUE).toFloat() / Int.MAX_VALUE
}

// Translucent crystal-light overlay drawn directly over the live camera without an opaque backdrop.
internal fun DrawScope.giftOverlay(effect: VideoGiftEffect, t: Float) {
    if (size.minDimension <= 0f || effect == VideoGiftEffect.Bubble) return
    val unit = minOf(size.width / 400f, size.height / 380f)
    val w = size.width / unit
    val h = size.height / unit
    val scratch = Path()
    scale(unit, Offset.Zero) {
        when (effect) {
            VideoGiftEffect.Fireworks -> {
                atmosphericGlow(t, w, h, warm = true)
                ambientBokeh(t, w, h, warm = true)
                fireworks(t, w, h, live = true, scratch = scratch)
            }
            VideoGiftEffect.MeteorShower -> {
                atmosphericGlow(t, w, h, warm = false)
                ambientBokeh(t, w, h, warm = false)
                meteors(t, w, h, train = false, live = true, scratch = scratch)
            }
            VideoGiftEffect.GalaxyTrain -> {
                atmosphericGlow(t, w, h, warm = false, lavenderBias = true)
                ambientBokeh(t, w, h, warm = false)
                meteors(t, w, h, train = true, live = true, scratch = scratch)
                railway(w, h, t, live = true, scratch = scratch)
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
    val scratch = Path()
    val summer = effect == VideoGiftEffect.Fireworks
    val train = effect == VideoGiftEffect.GalaxyTrain
    val horizon = h * 0.72f
    val sky = when (effect) {
        VideoGiftEffect.Fireworks -> listOf(Color(0xFF141B34), Color(0xFF283359), Color(0xFF5D537B))
        VideoGiftEffect.GalaxyTrain -> listOf(Color(0xFF121836), Color(0xFF283264), Color(0xFF635A88))
        else -> listOf(Color(0xFF0E1930), Color(0xFF1E3961), Color(0xFF4F82A6))
    }
    scale(unit, Offset.Zero) {
        drawRect(Brush.verticalGradient(sky, 0f, horizon), size = Size(w, h))
        val focus = w * if (w > h * 1.6f) 0.70f else 0.52f
        val moon = Offset(focus + if (train) 46f else -28f, h * 0.27f)
        val r = minOf(38f, h * 0.105f)
        posterAurora(t, w, h, train = train)
        if (!summer) {
            halo(moon, r * 3.6f, if (train) Color(0x4CEBD4FF) else Color(0x52B8ECFF))
            drawCircle(
                Brush.radialGradient(
                    listOf(pearlWhite, if (train) champagne else iceGlass),
                    moon - Offset(r * 0.25f, r * 0.25f),
                    r * 1.4f,
                ),
                r,
                moon,
            )
            repeat(3) { i ->
                drawCircle(
                    pearlWhite.copy(alpha = 0.22f - i * 0.06f),
                    r + 5f + i * 9f,
                    moon,
                    style = Stroke(0.75f),
                )
            }
        }
        repeat(if (summer) 64 else 140) { i ->
            val pos = Offset(w * noise(i * 29 + 5), horizon * noise(i * 17))
            if (!summer && (pos - moon).getDistanceSquared() < (r + 4f) * (r + 4f)) return@repeat
            val brightness = 0.42f + 0.45f * sin(t * 10f + i * 6.3f)
            if (i % 14 == 3) {
                spark(pos, 2.8f + brightness * 3.8f, champagne.copy(alpha = brightness))
            } else {
                drawCircle(pearlWhite.copy(alpha = brightness * 0.8f), 0.35f + noise(i) * 0.75f, pos)
            }
        }
        if (!summer) meteors(t, w, h, train = train, live = false, scratch = scratch)
        if (summer) fireworks(t, w, h, live = false, scratch = scratch)
        // Translucent frosted glass mountain silhouettes.
        repeat(3) { layer ->
            scratch.reset()
            scratch.moveTo(0f, horizon)
            for (i in 0..80) {
                val x = i / 80f
                val v = x * 11f + layer * 2.8f + t * (layer + 1) * 0.2f
                val peak = 0.48f + 0.24f * cos(v) + 0.16f * sin(2.2f * v) + 0.06f * noise(i + layer)
                val height = if (summer) 0.085f else 0.18f
                scratch.lineTo(w * x, horizon - h * height * peak * (1f - layer * 0.28f))
            }
            scratch.lineTo(w, horizon)
            scratch.close()
            drawPath(
                scratch,
                Brush.verticalGradient(
                    listOf(
                        (if (summer) mistLavender else irisFrost).copy(alpha = 0.16f + layer * 0.08f),
                        deepTwilight.copy(alpha = 0.38f + layer * 0.16f),
                    ),
                    horizon - h * 0.22f,
                    horizon,
                ),
            )
        }
        val waterTop = if (summer) Color(0xFF423C66) else if (train) Color(0xFF3E3A69) else Color(0xFF28557C)
        drawRect(
            Brush.verticalGradient(listOf(waterTop, deepTwilight), horizon, h),
            Offset(0f, horizon),
            Size(w, h - horizon),
        )
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, pearlWhite.copy(alpha = 0.45f), Color.Transparent), 0f, w),
            Offset(0f, horizon),
            Offset(w, horizon),
            0.9f,
        )
        // Soft glassy water shimmer reflections.
        val reflectedX = if (summer) focus else moon.x
        repeat(90) { i ->
            val d = noise(i * 9)
            val x = reflectedX + (noise(i * 97) - 0.5f) * (80f + d * 240f) + 6f * sin(i + t * 12f)
            val y = horizon + 2f + (h - horizon - 2f) * d
            val glintColor = if (summer || train) champagne else iceGlass
            drawLine(
                glintColor.copy(alpha = 0.34f * (1f - d)),
                Offset(x, y),
                Offset(x + 4f + noise(i) * 20f, y),
                0.9f + d * 0.8f,
                cap = StrokeCap.Round,
            )
        }
        if (train) railway(w, h, t, live = false, scratch = scratch)
    }
}

// Seamless, edge-free radial light washes that breathe softly without hard polygonal borders.
private fun DrawScope.atmosphericGlow(
    t: Float,
    w: Float,
    h: Float,
    warm: Boolean,
    lavenderBias: Boolean = false,
) {
    val breath = 0.78f + 0.22f * sin(t * 2f * PI.toFloat())
    val primaryTint = when {
        warm -> roseQuartz
        lavenderBias -> mistLavender
        else -> aquaPrism
    }
    val secondaryTint = when {
        warm -> champagne
        lavenderBias -> iceGlass
        else -> mistLavender
    }
    val drift = sin(t * 2.4f) * (w * 0.04f)
    halo(
        Offset(w * 0.84f + drift, h * 0.08f),
        minOf(w, h) * 0.64f,
        primaryTint.copy(alpha = 0.15f * breath),
    )
    halo(
        Offset(w * 0.16f - drift * 0.6f, h * 0.14f),
        minOf(w, h) * 0.48f,
        secondaryTint.copy(alpha = 0.11f * breath),
    )
    halo(
        Offset(w * 0.24f + drift * 0.5f, h * 0.90f),
        minOf(w, h) * 0.44f,
        secondaryTint.copy(alpha = 0.08f * breath),
    )
}

private fun DrawScope.posterAurora(t: Float, w: Float, h: Float, train: Boolean) {
    val drift = sin(t * 3f) * 18f
    halo(
        Offset(w * 0.72f + drift, h * 0.22f),
        w * 0.52f,
        (if (train) mistLavender else iceGlass).copy(alpha = 0.22f),
    )
    halo(
        Offset(w * 0.34f - drift, h * 0.34f),
        w * 0.44f,
        (if (train) roseQuartz else aquaPrism).copy(alpha = 0.16f),
    )
}

private fun DrawScope.ambientBokeh(
    t: Float,
    w: Float,
    h: Float,
    warm: Boolean,
) {
    val palette = if (warm) {
        listOf(champagne, roseQuartz, iceGlass, mistLavender)
    } else {
        listOf(iceGlass, mistLavender, champagne, aquaPrism)
    }
    repeat(24) { i ->
        val x = w * (0.05f + 0.90f * noise(i * 41 + 3)) + sin(t * 2.6f + i) * 4f
        val baseY = h * (0.04f + 0.88f * noise(i * 23 + 7))
        val y = baseY - t * 14f * (0.3f + noise(i * 5))
        if (y < -16f || y > h + 16f) return@repeat
        val pos = Offset(x, y)
        val pulse = 0.30f + 0.70f * ((sin(t * 6.5f + i * 2.3f) + 1f) * 0.5f)
        val tint = palette[i % palette.size]
        if (i % 4 == 0) {
            // Soft out-of-focus translucent glass bokeh pearl.
            val radius = 5.5f + noise(i * 17) * 11f
            drawCircle(
                Brush.radialGradient(
                    0f to tint.copy(alpha = 0.03f * pulse),
                    0.76f to tint.copy(alpha = 0.11f * pulse),
                    1f to Color.Transparent,
                    center = pos,
                    radius = radius,
                ),
                radius,
                pos,
            )
            drawCircle(
                pearlWhite.copy(alpha = 0.20f * pulse),
                radius * 0.84f,
                pos,
                style = glassStrokeFine,
            )
        } else {
            // Delicate pinpoint optical starlight twinkle.
            val sr = 2.0f + noise(i * 13) * 3.6f
            spark(pos, sr, tint.copy(alpha = 0.68f * pulse))
        }
    }
}

private fun DrawScope.meteors(
    t: Float,
    w: Float,
    h: Float,
    train: Boolean,
    live: Boolean = false,
    scratch: Path = Path(),
) {
    val count = if (train) VIDEO_GIFT_GALAXY_METEOR_COUNT else VIDEO_GIFT_METEOR_COUNT
    val meteorTints = listOf(iceGlass, champagne, mistLavender, aquaPrism, roseQuartz)
    val baseSpan = hypot(w, h)

    // Unified celestial radiant direction: graceful upper-right -> lower-left (~36 deg) with tiny natural parallax.
    val baseAngle = (180.0 - 36.5) * PI / 180.0

    repeat(count) { i ->
        val start = (i + noise(i * 19) * 0.62f) / count * VIDEO_GIFT_METEOR_START_SPAN
        val age = (t - start) / VIDEO_GIFT_METEOR_LIFETIME
        if (age <= 0f || age >= 1f) return@repeat

        // 3 depth strata: distant hairlines, midground crystal streaks, and foreground hero spears.
        val depthSeed = noise(i * 13)
        val isHero = depthSeed > 0.78f
        val depth = when {
            isHero -> 0.88f + (depthSeed - 0.78f) * 1.1f
            depthSeed > 0.35f -> 0.48f + (depthSeed - 0.35f) * 0.78f
            else -> 0.24f + depthSeed * 0.55f
        }

        val angleJitter = (noise(i * 43) - 0.5f) * (3.2 * PI / 180.0)
        val angle = baseAngle + angleJitter
        val dir = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        val perp = Offset(-dir.y, dir.x)

        // Distribute launch points naturally across top & right celestial edges so the whole canvas flows cohesively.
        val from: Offset
        val travelLen: Float
        if (!live) {
            from = Offset(w * (0.20f + 1.25f * noise(i * 31)), -h * (0.04f + 0.14f * noise(i * 7)))
            travelLen = baseSpan * (0.58f + 0.30f * depth)
        } else if (train) {
            // Keep galaxy-train meteors sweeping gracefully across the upper 62% of the sky above the starlight rail.
            val alongTop = noise(i * 31)
            from = Offset(w * (0.26f + 1.12f * alongTop), -h * 0.03f + h * 0.28f * noise(i * 7))
            travelLen = baseSpan * (0.42f + 0.30f * depth)
        } else {
            val fromRightEdge = i % 3 == 0
            from = if (fromRightEdge) {
                Offset(w * (1.02f + 0.10f * noise(i * 31)), h * (0.02f + 0.58f * noise(i * 7)))
            } else {
                Offset(w * (0.24f + 0.96f * noise(i * 31)), -h * (0.04f + 0.08f * noise(i * 7)) + h * 0.26f * noise(i * 23))
            }
            travelLen = baseSpan * (0.48f + 0.40f * depth)
        }

        val travel = dir * travelLen
        // Smooth ease-out glide along the unified trajectory.
        val glideAge = 1f - (1f - age).pow(1.22f)
        val tailFraction = if (isHero) 0.36f else 0.26f + 0.10f * depth
        val head = from + travel * glideAge
        val tail = from + travel * (glideAge - tailFraction).coerceAtLeast(0f)
        val delta = head - tail
        val len = hypot(delta.x, delta.y)
        if (len < 2f) return@repeat
        if ((head.x < -30f && tail.x < -30f) || (head.x > w + 30f && tail.x > w + 30f)) return@repeat
        if ((head.y < -30f && tail.y < -30f) || (head.y > h + 30f && tail.y > h + 30f)) return@repeat

        val fade = sin(PI.toFloat() * age).pow(0.85f)
        val tint = meteorTints[i % meteorTints.size]
        val prismWakeTint = when (tint) {
            champagne -> amberPrism
            roseQuartz -> rosePrism
            mistLavender -> irisFrost
            else -> glacierPrism
        }

        // 1. Ultra-sheer atmospheric prism wake (subtle jewel-tint keeps streaks legible on light scenes too).
        drawLine(
            Brush.linearGradient(
                0f to Color.Transparent,
                0.58f to prismWakeTint.copy(alpha = fade * 0.22f),
                1f to tint.copy(alpha = fade * 0.36f),
                start = tail,
                end = head,
            ),
            tail,
            head,
            strokeWidth = (if (isHero) 7.5f else 5.2f) * depth,
            cap = StrokeCap.Round,
        )

        // 2. Tapered crystal-spear body (needle-sharp tail widening delicately to the luminous star head).
        val halfW = (if (isHero) 2.15f else 1.55f) * depth
        scratch.reset()
        scratch.moveTo(tail.x, tail.y)
        scratch.lineTo(head.x + perp.x * halfW, head.y + perp.y * halfW)
        scratch.lineTo(head.x + dir.x * (halfW * 2.0f), head.y + dir.y * (halfW * 2.0f))
        scratch.lineTo(head.x - perp.x * halfW, head.y - perp.y * halfW)
        scratch.close()
        drawPath(
            scratch,
            Brush.linearGradient(
                0f to Color.Transparent,
                0.52f to tint.copy(alpha = fade * 0.58f),
                0.88f to pearlWhite.copy(alpha = fade * 0.88f),
                1f to pearlWhite.copy(alpha = fade * 0.96f),
                start = tail,
                end = head,
            ),
        )

        // 3. Pure luminous optical filament spine.
        drawLine(
            Brush.linearGradient(
                listOf(Color.Transparent, pearlWhite.copy(alpha = fade * 0.94f)),
                tail + delta * 0.25f,
                head,
            ),
            tail + delta * 0.25f,
            head,
            strokeWidth = (if (isHero) 1.15f else 0.85f) * depth,
            cap = StrokeCap.Round,
        )

        // 4. Pearlescent star head + slender optical diamond flare.
        halo(head, (if (isHero) 18f else 12f) * depth, tint.copy(alpha = fade * 0.50f))
        val flareR = (if (isHero) 9.5f else 5.6f) * depth
        spark(head, flareR, pearlWhite.copy(alpha = fade * 0.96f))
        if (isHero) {
            rotate(45f, head) {
                spark(head, flareR * 0.52f, tint.copy(alpha = fade * 0.72f))
            }
        }

        // 5. Delicate dissolving diamond-dust sparkles trailing gently behind the head.
        val dustCount = if (isHero) 7 else 4
        repeat(dustCount) { j ->
            val frac = 0.10f + j * 0.12f
            val scatter = (noise(i * 11 + j * 7) - 0.5f) * (4.2f * depth)
            val dust = head - delta * frac + perp * scatter
            val dustAlpha = fade * (0.76f - j * (0.65f / dustCount))
            if (isHero && j % 2 == 0) {
                spark(dust, 2.2f * depth, pearlWhite.copy(alpha = dustAlpha))
            } else {
                drawCircle(pearlWhite.copy(alpha = dustAlpha), 0.85f * depth, dust)
            }
        }
    }
}

private fun DrawScope.fireworks(
    t: Float,
    w: Float,
    h: Float,
    live: Boolean = false,
    scratch: Path = Path(),
) {
    val specs = if (live) liveBlooms else posterBlooms
    val baseRadius = if (live) minOf(w, h) * 0.30f else minOf(w, h) * 0.34f

    specs.forEachIndexed { idx, spec ->
        val phase = (t - spec.start) / spec.duration
        if (phase !in 0f..1f) return@forEachIndexed

        val origin = Offset(w * spec.xFrac, h * spec.yFrac)
        val maxRadius = baseRadius * spec.scaleFactor

        // Phase 1: slender curved gossamer launch streak ascending naturally from below.
        if (phase < 0.16f) {
            val p = phase / 0.16f
            val ease = 1f - (1f - p).pow(2.1f)
            val curveOffset = (if (idx % 2 == 0) -18f else 18f)
            val startPt = Offset(origin.x + curveOffset, minOf(h * 0.94f, origin.y + h * 0.34f))
            val ctrlPt = Offset(origin.x + curveOffset * 0.35f, (startPt.y + origin.y) * 0.48f)

            fun launchPoint(u: Float): Offset {
                val inv = 1f - u
                return Offset(
                    inv * inv * startPt.x + 2f * inv * u * ctrlPt.x + u * u * origin.x,
                    inv * inv * startPt.y + 2f * inv * u * ctrlPt.y + u * u * origin.y,
                )
            }

            val head = launchPoint(ease)
            val tail = launchPoint((ease - 0.38f).coerceAtLeast(0f))
            val mid = launchPoint((ease - 0.18f).coerceAtLeast(0f))
            scratch.reset()
            scratch.moveTo(tail.x, tail.y)
            scratch.quadraticTo(mid.x, mid.y, head.x, head.y)
            drawPath(
                scratch,
                Brush.linearGradient(
                    listOf(Color.Transparent, spec.primary.copy(alpha = 0.50f), pearlWhite.copy(alpha = 0.92f)),
                    tail,
                    head,
                ),
                style = Stroke(1.45f, cap = StrokeCap.Round),
            )
            halo(head, 9f, spec.primary.copy(alpha = 0.38f))
            spark(head, 5.5f, pearlWhite)
            return@forEachIndexed
        }

        // Phase 2: airy weeping-willow glass-silk hanabi bloom with organic air-drag & gravity droop.
        val a = (phase - 0.16f) / 0.84f
        val fade = (1f - a.pow(2.2f)).coerceIn(0f, 1f)
        val droopMax = maxRadius * 0.52f

        fun radialTravel(time: Float): Float = (1f - exp(-3.4f * time)) / (1f - exp(-3.4f))

        // Fleeting luminous ignition shimmer right at burst center (dissolves cleanly, never looks like heavy fog).
        if (a < 0.36f) {
            val flash = (1f - a / 0.36f).pow(1.8f)
            halo(origin, maxRadius * (0.28f + 0.45f * (a / 0.36f)), spec.primary.copy(alpha = 0.30f * flash))
            halo(origin, maxRadius * 0.26f, pearlWhite.copy(alpha = 0.55f * flash))
        } else {
            halo(origin, maxRadius * 0.72f, spec.primary.copy(alpha = 0.12f * fade))
        }

        // Subtle fleeting glass-light ripple only at early opening (no rigid sticker border).
        if (a < 0.28f) {
            val rp = a / 0.28f
            val ra = (1f - rp).pow(2f)
            drawCircle(
                pearlWhite.copy(alpha = 0.26f * ra),
                maxRadius * (0.14f + 0.48f * rp),
                origin,
                style = glassStrokeFine,
            )
        }

        // Layer 1: Graceful weeping-willow silk filaments following true parabolic arcs.
        val outerCount = spec.rays
        repeat(outerCount) { j ->
            val baseAngle = j * (2f * PI.toFloat() / outerCount) + (noise(idx * 37 + j) - 0.5f) * 0.17f
            val lengthVar = 0.62f + 0.44f * noise(idx * 53 + j * 13)
            val gravityVar = 0.82f + 0.36f * noise(idx * 71 + j * 7)
            val dir = Offset(cos(baseAngle), sin(baseAngle))
            val rayR = maxRadius * lengthVar

            fun arcPoint(time: Float): Offset {
                val clamped = time.coerceIn(0f, 1f)
                val u = radialTravel(clamped)
                val drop = droopMax * gravityVar * clamped.pow(2.05f)
                return origin + dir * (rayR * u) + Offset(0f, drop)
            }

            val tailSpan = 0.24f + 0.14f * (1f - a * 0.35f)
            val tHead = a
            val tTail = (a - tailSpan).coerceAtLeast(0.01f)
            val tMid = (tHead + tTail) * 0.5f

            val head = arcPoint(tHead)
            val tail = arcPoint(tTail)
            val mid = arcPoint(tMid)
            // Compute quadratic Bezier control point passing cleanly through `mid` at u=0.5.
            val ctrl = Offset(
                2f * mid.x - 0.5f * (tail.x + head.x),
                2f * mid.y - 0.5f * (tail.y + head.y),
            )
            val rayTint = if (j % 3 == 0) spec.secondary else spec.primary
            val outerPrism = when (rayTint) {
                champagne -> amberPrism
                roseQuartz -> rosePrism
                mistLavender -> irisFrost
                else -> glacierPrism
            }

            scratch.reset()
            scratch.moveTo(tail.x, tail.y)
            scratch.quadraticTo(ctrl.x, ctrl.y, head.x, head.y)

            // Whisper-soft translucent prism aura along the drooping arc (visible on both light & dark).
            drawPath(
                scratch,
                Brush.linearGradient(
                    0f to Color.Transparent,
                    0.55f to outerPrism.copy(alpha = 0.22f * fade),
                    1f to rayTint.copy(alpha = 0.32f * fade),
                    start = tail,
                    end = head,
                ),
                style = Stroke(3.3f, cap = StrokeCap.Round),
            )
            // Hairline luminous pearlescent silk strand.
            drawPath(
                scratch,
                Brush.linearGradient(
                    0f to Color.Transparent,
                    0.48f to rayTint.copy(alpha = 0.62f * fade),
                    0.88f to pearlWhite.copy(alpha = 0.88f * fade),
                    1f to pearlWhite.copy(alpha = 0.96f * fade),
                    start = tail,
                    end = head,
                ),
                style = Stroke(0.95f, cap = StrokeCap.Round),
            )

            // Delicate glowing tip + shimmering micro-crystal glints as the willow fades.
            val twinkle = 0.52f + 0.48f * sin(a * 26f + j * 4.1f + idx)
            halo(head, 4.8f, rayTint.copy(alpha = 0.34f * fade * twinkle))
            drawCircle(pearlWhite.copy(alpha = 0.92f * fade * twinkle), 1.15f, head)

            if (j % 3 == 0) {
                spark(head, (4.2f + 2.4f * twinkle) * fade, pearlWhite.copy(alpha = 0.90f * fade * twinkle))
            }
            // Delicate trailing starlight beads dissolving along the weeping tail.
            if (a > 0.22f && j % 2 == 0) {
                val ember = arcPoint((a - tailSpan * 0.55f).coerceAtLeast(0.02f)) +
                    Offset((noise(idx + j * 5) - 0.5f) * 3.5f, 1.5f)
                drawCircle(rayTint.copy(alpha = 0.56f * fade * twinkle), 0.78f, ember)
            }
        }

        // Layer 2: Delicate inner pistil crown in complementary opalescent hue.
        val innerCount = 16
        val innerRadius = maxRadius * 0.44f
        repeat(innerCount) { k ->
            val angle = k * (2f * PI.toFloat() / innerCount) + 0.19f + (noise(idx * 29 + k) - 0.5f) * 0.12f
            val dir = Offset(cos(angle), sin(angle))
            val lenScale = 0.72f + 0.30f * noise(idx * 19 + k)

            fun innerPoint(time: Float): Offset {
                val c = time.coerceIn(0f, 1f)
                return origin + dir * (innerRadius * lenScale * radialTravel(c)) + Offset(0f, droopMax * 0.34f * c.pow(2f))
            }

            val head = innerPoint(a)
            val tail = innerPoint((a - 0.22f).coerceAtLeast(0.01f))
            val mid = innerPoint((a - 0.11f).coerceAtLeast(0.01f))
            val ctrl = Offset(2f * mid.x - 0.5f * (tail.x + head.x), 2f * mid.y - 0.5f * (tail.y + head.y))

            scratch.reset()
            scratch.moveTo(tail.x, tail.y)
            scratch.quadraticTo(ctrl.x, ctrl.y, head.x, head.y)
            drawPath(
                scratch,
                Brush.linearGradient(
                    listOf(Color.Transparent, spec.secondary.copy(alpha = 0.58f * fade), pearlWhite.copy(alpha = 0.85f * fade)),
                    tail,
                    head,
                ),
                style = Stroke(0.85f, cap = StrokeCap.Round),
            )
            drawCircle(champagne.copy(alpha = 0.80f * fade), 0.9f, head)
        }
    }
}

private fun DrawScope.railway(
    w: Float,
    h: Float,
    t: Float,
    live: Boolean = false,
    scratch: Path = Path(),
) {
    val railY = h * if (live) 0.775f else 0.61f
    val tiltDeg = if (live) -minOf(6.2f, 4.2f * h / w) else -7.5f
    val scale = if (live) minOf(h / 780f, 0.90f).coerceAtLeast(0.54f) else minOf(h / 490f, 1.04f)
    val rail = Offset(w * 0.5f, railY)
    val distance = (w + 480f * scale) * (0.72f * t + 0.28f * t * t * t)
    val front = distance - 135f * scale

    rotate(tiltDeg, rail) {
        translate(0f, rail.y) {
            if (live) {
                // Luminous gossamer ribbon of starlight rails gliding smoothly across the lower sky.
                val end = Offset(front + 150f * scale, 0f)
                val start = end - Offset(600f * scale, 0f)
                val ambientTrack = Brush.linearGradient(
                    0f to Color.Transparent,
                    0.42f to sapphireRefract.copy(alpha = 0.30f),
                    0.82f to glacierPrism.copy(alpha = 0.34f),
                    1f to Color.Transparent,
                    start = start,
                    end = end,
                )
                val railLine = Brush.linearGradient(
                    0f to Color.Transparent,
                    0.32f to mistLavender.copy(alpha = 0.62f),
                    0.78f to pearlWhite.copy(alpha = 0.90f),
                    1f to Color.Transparent,
                    start = start,
                    end = end,
                )
                drawLine(ambientTrack, start, end, 15f * scale, cap = StrokeCap.Round)
                drawLine(
                    Brush.linearGradient(
                        0f to Color.Transparent,
                        0.45f to sapphireRefract.copy(alpha = 0.56f),
                        1f to Color.Transparent,
                        start = start,
                        end = end,
                    ),
                    start,
                    end,
                    3.0f * scale,
                    cap = StrokeCap.Round,
                )
                drawLine(railLine, start, end, 1.5f * scale, cap = StrokeCap.Round)
                drawLine(
                    railLine,
                    start + Offset(0f, 3.8f * scale),
                    end + Offset(0f, 3.8f * scale),
                    0.8f * scale,
                    alpha = 0.52f,
                    cap = StrokeCap.Round,
                )
                repeat(26) { k ->
                    val frac = k / 26f
                    val tx = start.x + (end.x - start.x) * frac
                    val alpha = sin(PI.toFloat() * frac) * 0.44f
                    drawLine(
                        sapphireRefract.copy(alpha = alpha * 0.85f),
                        Offset(tx, -0.5f * scale),
                        Offset(tx - 3f * scale, 4.2f * scale),
                        1.2f * scale,
                    )
                    drawLine(
                        champagne.copy(alpha = alpha),
                        Offset(tx, -0.5f * scale),
                        Offset(tx - 3f * scale, 4.2f * scale),
                        0.75f * scale,
                    )
                }
            } else {
                crystalViaduct(w, h, t, scratch)
            }

            translate(front, 0f) {
                scale(scale, Offset.Zero) {
                    // Graceful continuous sinuous aurora-starlight vapor ribbons curling behind the funnel.
                    drawStarlightVapor(t, live, scratch)

                    // Multi-layered feathered volumetric glass headlight beam (no hard triangle seam).
                    trainBeamFans.forEach { (beamPath, beamBrush) ->
                        drawPath(beamPath, beamBrush)
                    }
                    // Tiny illuminated crystal dust motes floating inside the volumetric headlight glow.
                    repeat(10) { m ->
                        val frac = (t * 1.4f + noise(m * 37)) % 1f
                        val mx = 118f + frac * 120f
                        val my = -30.5f + (noise(m * 19) - 0.5f) * (12f + frac * 26f)
                        val ma = sin(PI.toFloat() * frac) * 0.65f
                        drawCircle(champagne.copy(alpha = ma), 0.9f + noise(m) * 0.8f, Offset(mx, my))
                    }

                    // Three frosted-crystal starlight carriages.
                    repeat(3) { i ->
                        translate(-104f * (i + 1), 0f) {
                            crystalCarriage((distance + t * 90f) / scale)
                        }
                    }

                    // Translucent Crystal Starlight Locomotive.
                    locomotive((distance + t * 90f) / scale)

                    // Trailing diamond-dust starlight wake gliding below the wheels.
                    repeat(34) { i ->
                        val age = (t * 2.8f + noise(i * 29)) % 1f
                        val pos = Offset(72f - 440f * age, 3.5f + age * (12f + 28f * noise(i)))
                        val dustColor = if (i % 3 == 0) iceGlass else champagne
                        spark(pos, 1.3f + 2.7f * noise(i * 11), dustColor.copy(alpha = (1f - age) * 0.85f))
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawStarlightVapor(t: Float, live: Boolean, scratch: Path) {
    val rise = if (live) 34f else 54f
    val length = 265f
    repeat(2) { strand ->
        val phaseShift = strand * 1.9f
        val yBias = strand * -5f
        scratch.reset()
        scratch.moveTo(86f, -56f)
        for (step in 1..24) {
            val u = step / 24f
            val x = 86f - length * u
            val wave = sin(u * 9.5f - t * 14f + phaseShift) * (3f + 9f * u)
            val y = -56f - rise * u.pow(0.85f) + wave + yBias * u
            scratch.lineTo(x, y)
        }
        val tint = if (strand == 0) glacierPrism else irisFrost
        val brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.32f to tint.copy(alpha = 0.22f),
            0.78f to tint.copy(alpha = 0.30f),
            1f to iceGlass.copy(alpha = 0.38f),
            startX = 86f - length,
            endX = 86f,
        )
        drawPath(scratch, brush, style = Stroke(if (strand == 0) 10.5f else 6.5f, cap = StrokeCap.Round))
        drawPath(
            scratch,
            Brush.horizontalGradient(
                0f to Color.Transparent,
                0.55f to pearlWhite.copy(alpha = 0.30f),
                1f to pearlWhite.copy(alpha = 0.62f),
                startX = 86f - length,
                endX = 86f,
            ),
            style = Stroke(1.2f, cap = StrokeCap.Round),
        )
    }
    // Scattered shimmering diamond glints drifting along the starlight silk stream.
    repeat(12) { i ->
        val age = (t * 2.6f + noise(i * 31)) % 1f
        val x = 82f - length * age
        val wave = sin(age * 9.5f - t * 14f) * (3f + 9f * age)
        val y = -56f - rise * age.pow(0.85f) + wave + (noise(i * 17) - 0.5f) * 14f
        val a = sin(PI.toFloat() * age) * 0.85f
        val tint = if (i % 2 == 0) pearlWhite else champagne
        spark(Offset(x, y), 2.2f + 2.6f * noise(i * 7), tint.copy(alpha = a))
    }
}

private fun DrawScope.crystalViaduct(w: Float, h: Float, t: Float, scratch: Path) {
    scratch.reset()
    scratch.moveTo(0f, 0f)
    scratch.lineTo(100f, 0f)
    scratch.lineTo(100f, h)
    scratch.lineTo(95f, h)
    scratch.lineTo(95f, 62f)
    scratch.cubicTo(95f, 8f, 5f, 8f, 5f, 62f)
    scratch.lineTo(5f, h)
    scratch.lineTo(0f, h)
    scratch.close()
    repeat((w / 100f).toInt() + 5) { i ->
        translate((i - 2) * 100f - t * 82f, 0f) {
            drawPath(
                scratch,
                Brush.verticalGradient(
                    listOf(Color(0x45B9D6FA), Color(0x28434A7C), Color(0x42141B34)),
                    0f,
                    h * 0.55f,
                ),
            )
            drawPath(scratch, Color(0x66D6ECFF), style = Stroke(0.95f))
            drawLine(champagne.copy(alpha = 0.55f), Offset(0f, 3f), Offset(0f, 10f), 1.3f)
            halo(Offset(0f, 12f), 15f, champagne.copy(alpha = 0.42f))
            drawCircle(pearlWhite.copy(alpha = 0.9f), 1.9f, Offset(0f, 12f))
        }
    }
    drawLine(
        Brush.horizontalGradient(listOf(iceGlass.copy(alpha = 0.55f), pearlWhite.copy(alpha = 0.9f), champagne.copy(alpha = 0.65f)), -80f, w + 80f),
        Offset(-80f, 0f),
        Offset(w + 80f, 0f),
        1.8f,
    )
}

private fun DrawScope.crystalCarriage(distance: Float) {
    // Soft frosted-crystal drop depth + translucent sapphire glass shell.
    drawRoundRect(crystalHullBrush, Offset(0f, -43f), Size(98f, 31f), CornerRadius(6f))
    drawRoundRect(crystalSheenBrush, Offset(2f, -42f), Size(94f, 29f), CornerRadius(5f))
    drawRoundRect(crystalOuterRefractRim, Offset(0f, -43f), Size(98f, 31f), CornerRadius(6f), style = glassStrokeOuter)
    drawRoundRect(crystalGlassRim, Offset(0f, -43f), Size(98f, 31f), CornerRadius(6f), style = glassStrokeThin)
    // Frosted arched roof cap + fine champagne-silver filigree eaves.
    drawRoundRect(crystalRoofBrush, Offset(-2f, -47f), Size(102f, 5.5f), CornerRadius(4f))
    drawRoundRect(crystalOuterRefractRim, Offset(-2f, -47f), Size(102f, 5.5f), CornerRadius(4f), style = glassStrokeFine)
    drawLine(pearlWhite.copy(alpha = 0.80f), Offset(0f, -46.5f), Offset(98f, -46.5f), 0.85f, cap = StrokeCap.Round)
    drawLine(amberPrism.copy(alpha = 0.65f), Offset(2f, -41.5f), Offset(96f, -41.5f), 1.35f)
    drawLine(paleGold.copy(alpha = 0.82f), Offset(2f, -41.5f), Offset(96f, -41.5f), 0.85f)
    // Glowing champagne-pearl panoramic windows.
    repeat(5) { j -> crystalWindow(7.5f + j * 17.5f, -37.5f) }
    // Lower filigree chassis line + luminous coupler.
    drawLine(sapphireRefract.copy(alpha = 0.68f), Offset(2f, -15f), Offset(96f, -15f), 1.5f)
    drawLine(paleGold.copy(alpha = 0.78f), Offset(2f, -15f), Offset(96f, -15f), 0.85f)
    drawLine(sapphireRefract.copy(alpha = 0.60f), Offset(98f, -15f), Offset(104f, -15f), 1.4f)
    // Delicate silver-light wheels.
    repeat(4) { j -> crystalWheel(12f + j * 24.5f, 5.5f, distance) }
}

private fun DrawScope.crystalWindow(x: Float, y: Float) {
    val glowBrush = when (y) {
        -37.5f -> coachWindowGlow
        -46.5f -> cabWindowGlow
        else -> Brush.verticalGradient(listOf(Color(0xF0FFF9EA), Color(0xDCF4CC82)), y, y + 14f)
    }
    halo(Offset(x + 6f, y + 7f), 16f, champagne.copy(alpha = 0.28f))
    drawRoundRect(glowBrush, Offset(x, y), Size(12f, 14f), CornerRadius(3.5f))
    // Diagonal crystal specular highlight across window glass.
    drawLine(
        pearlWhite.copy(alpha = 0.80f),
        Offset(x + 2f, y + 3.5f),
        Offset(x + 5.5f, y + 1.5f),
        1.0f,
        cap = StrokeCap.Round,
    )
    // Dual bezel: subtle sapphire frame for bright backgrounds + crisp white inner gleam.
    drawRoundRect(sapphireRefract.copy(alpha = 0.54f), Offset(x, y), Size(12f, 14f), CornerRadius(3.5f), style = Stroke(1.1f))
    drawRoundRect(pearlWhite.copy(alpha = 0.60f), Offset(x + 0.6f, y + 0.6f), Size(10.8f, 12.8f), CornerRadius(3f), style = glassStrokeFine)
}

private fun DrawScope.crystalWheel(x: Float, r: Float, distance: Float) {
    val center = Offset(x, -r)
    drawCircle(sapphireRefract.copy(alpha = 0.38f), r, center)
    drawCircle(sapphireRefract.copy(alpha = 0.72f), r, center, style = Stroke(1.65f))
    drawCircle(paleGold.copy(alpha = 0.90f), r - 0.6f, center, style = Stroke(1.05f))
    drawCircle(pearlWhite.copy(alpha = 0.66f), r - 1.6f, center, style = glassStrokeFine)
    repeat(4) { i ->
        rotate(distance / r * 57.296f + i * 45f, center) {
            drawLine(
                pearlWhite.copy(alpha = 0.60f),
                Offset(x, -2f * r + 1.4f),
                Offset(x, -1.4f),
                0.85f,
            )
        }
    }
    drawCircle(amberPrism.copy(alpha = 0.75f), 2.1f, center)
    drawCircle(pearlWhite, 1.4f, center)
}

internal fun DrawScope.locomotive(distance: Float) {
    // Glass-domed locomotive cab.
    drawRoundRect(crystalHullBrush, Offset(0f, -52f), Size(38f, 39f), CornerRadius(6f))
    drawRoundRect(crystalOuterRefractRim, Offset(0f, -52f), Size(38f, 39f), CornerRadius(6f), style = glassStrokeOuter)
    drawRoundRect(crystalGlassRim, Offset(0f, -52f), Size(38f, 39f), CornerRadius(6f), style = glassStrokeThin)
    drawRoundRect(crystalRoofBrush, Offset(-3f, -56f), Size(44f, 5.5f), CornerRadius(4f))
    drawRoundRect(crystalOuterRefractRim, Offset(-3f, -56f), Size(44f, 5.5f), CornerRadius(4f), style = glassStrokeFine)
    drawLine(pearlWhite.copy(alpha = 0.86f), Offset(-1f, -55.5f), Offset(39f, -55.5f), 0.9f, cap = StrokeCap.Round)
    crystalWindow(4.5f, -46.5f)
    crystalWindow(21f, -46.5f)

    // Crystal steam dome & delicate translucent funnel.
    drawRoundRect(crystalRoofBrush, Offset(49f, -46f), Size(13f, 9f), CornerRadius(4.5f))
    drawRoundRect(crystalOuterRefractRim, Offset(49f, -46f), Size(13f, 9f), CornerRadius(4.5f), style = glassStrokeFine)
    drawRoundRect(crystalHullBrush, Offset(82f, -53f), Size(10f, 18f), CornerRadius(3f))
    drawRoundRect(crystalOuterRefractRim, Offset(82f, -53f), Size(10f, 18f), CornerRadius(3f), style = glassStrokeFine)
    drawRoundRect(crystalRoofBrush, Offset(79f, -56f), Size(16f, 5f), CornerRadius(2.5f))
    drawRoundRect(crystalOuterRefractRim, Offset(79f, -56f), Size(16f, 5f), CornerRadius(2.5f), style = glassStrokeFine)
    drawRoundRect(crystalGlassRim, Offset(79f, -56f), Size(16f, 5f), CornerRadius(2.5f), style = glassStrokeFine)

    // Sleek frosted-crystal boiler banded with fine champagne-silver filigree rings.
    drawRoundRect(crystalBoilerBrush, Offset(35f, -41f), Size(69f, 25f), CornerRadius(9f))
    drawRoundRect(crystalSheenBrush, Offset(38f, -40f), Size(63f, 11f), CornerRadius(6f))
    drawRoundRect(crystalOuterRefractRim, Offset(35f, -41f), Size(69f, 25f), CornerRadius(9f), style = glassStrokeOuter)
    drawRoundRect(crystalGlassRim, Offset(35f, -41f), Size(69f, 25f), CornerRadius(9f), style = glassStrokeTrim)
    repeat(3) { i ->
        val bx = 48f + i * 18f
        drawLine(sapphireRefract.copy(alpha = 0.55f), Offset(bx - 0.6f, -40.5f), Offset(bx - 0.6f, -16.5f), 1.8f)
        drawLine(paleGold.copy(alpha = 0.84f), Offset(bx, -40.5f), Offset(bx, -16.5f), 1.2f)
        drawLine(pearlWhite.copy(alpha = 0.65f), Offset(bx + 1.1f, -39.5f), Offset(bx + 1.1f, -17.5f), 0.6f)
    }

    // Luminous silver-champagne running board.
    drawRoundRect(Color(0x644B6BA6), Offset(-1f, -17.5f), Size(109f, 4.5f), CornerRadius(2.2f))
    drawLine(pearlWhite.copy(alpha = 0.86f), Offset(0f, -17.2f), Offset(107f, -17.2f), 1.0f, cap = StrokeCap.Round)

    // Silver-light gyroscope wheels & slender coupling rod.
    repeat(3) { i -> crystalWheel(15f + i * 24f, 10.5f, distance) }
    crystalWheel(85f, 6.5f, distance)
    crystalWheel(101f, 6.5f, distance)
    val rod = Offset(15f + cos(distance / 10.5f) * 4.5f, -10.5f + sin(distance / 10.5f) * 4.5f)
    drawLine(sapphireRefract.copy(alpha = 0.58f), rod, rod + Offset(48f, 0f), 2.2f, StrokeCap.Round)
    drawLine(pearlWhite.copy(alpha = 0.90f), rod, rod + Offset(48f, 0f), 1.4f, StrokeCap.Round)

    // Crystalline headlamp lens + optical diamond starlight flare.
    val lamp = Offset(105f, -29.5f)
    halo(lamp, 24f, champagne.copy(alpha = 0.66f))
    drawCircle(amberPrism.copy(alpha = 0.70f), 4.4f, lamp)
    drawCircle(pearlWhite, 3.6f, lamp)
    spark(lamp, 12.5f, pearlWhite.copy(alpha = 0.96f))
}
