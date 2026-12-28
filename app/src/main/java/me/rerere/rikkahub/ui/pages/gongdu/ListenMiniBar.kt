package me.rerere.rikkahub.ui.pages.gongdu

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Next
import me.rerere.hugeicons.stroke.Pause
import me.rerere.hugeicons.stroke.Play
import me.rerere.rikkahub.data.listen.ListenQueueItem
import me.rerere.rikkahub.data.listen.ListenRepository
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Shows the listening capsule in the conversation or any chat of the bound assistant. */
@Composable
fun ListenMiniBar(
    conversationId: String,
    glass: HazeState? = null,
    backdropColor: Color = MaterialTheme.colorScheme.background,
    inDeck: Boolean = false,
    assistantId: String? = null,
    onOpen: () -> Unit,
) {
    val repo = koinInject<ListenRepository>()
    val state by repo.state.collectAsStateWithLifecycle()
    val item = state.current ?: return
    val matchesSession = state.conversationId == conversationId ||
        (!assistantId.isNullOrBlank() && state.ownerAssistantId == assistantId)
    if (!matchesSession) return
    // Putting a paused bar away keeps the queue; persisted in ListenRepository so switching chats won't resurrect it.
    val active = state.playing || state.loading
    if (state.dismissedMiniBarItemId == item.id && !active) return
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    fun transport(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                toaster.show(error.message ?: "\u64AD\u653E\u672A\u5B8C\u6210\uFF0C\u8BF7\u91CD\u8BD5")
            }
        }
    }
    // Share the exact MusicPalette extraction and crystal ListenRecord styling with ListenPlayer.
    val dark = LocalDarkMode.current
    val recordDisplay = remember(conversationId) { RecordDisplayState() }
    val art = rememberRecordTransition(recordDisplay, item.song.cover, hasTrack = true)
    val nightBase = Color(0xFF191D26)
    val capsuleStart = art.blend {
        if (dark) lerp(nightBase, it.recordTint, .22f) else lerp(it.background, it.wash, .48f)
    }
    val capsuleEnd = art.blend {
        if (dark) lerp(Color(0xFF171B23), it.wash, .10f) else lerp(Color(0xFFF0F3F7), it.background, .45f)
    }
    val accent = art.blend { if (dark) lerp(it.accent, Color.White, .68f) else it.accent }
    val ink = if (dark) Color(0xFFF1EFF4) else art.blend { it.ink }
    val muted = if (dark) Color(0xFFBCBEC8) else art.blend { it.muted }
    val detail = state.error ?: when {
        state.loading -> "\u6B63\u5728\u51C6\u5907\u64AD\u653E"
        item.origin == "assistant" -> item.message.ifBlank { "\u52A9\u624B\u653E\u7ED9\u4F60\u7684" }
        else -> item.song.artist
    }
    Box(
        Modifier
            .sessionCapsuleCard(inDeck)
            .testTag("listen-mini-bar")
            .sessionCapsule(
                glass = glass,
                backdropColor = backdropColor,
                tint = capsuleStart.copy(alpha = if (dark) .94f else .92f),
                borderBrush = Brush.linearGradient(
                    listOf(
                        if (dark) accent.copy(alpha = .42f) else Color.White.copy(alpha = .88f),
                        accent.copy(alpha = if (dark) .28f else .34f),
                    ),
                ),
            )
            .background(
                Brush.horizontalGradient(listOf(capsuleStart.copy(alpha = .36f), capsuleEnd.copy(alpha = .24f))),
                SessionCapsuleShape,
            ),
    ) {
        ListenTheme {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .clickable(onClickLabel = "\u6253\u5F00\u4E00\u8D77\u542C", onClick = onOpen)
                        .fillMaxHeight()
                        .padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .testTag(if (item.song.cover.isBlank()) "listen-mini-fallback-art" else "listen-vinyl-art"),
                        contentAlignment = Alignment.Center,
                    ) {
                        ListenRecord(
                            art = art,
                            display = recordDisplay,
                            modifier = Modifier.fillMaxSize(),
                            spinning = state.playing,
                            turntable = false,
                        )
                    }
                    Text(
                        item.song.title,
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodySmall,
                        color = ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (detail.isNotBlank()) {
                        Text(
                            "\u00B7 $detail",
                            Modifier.weight(.65f, fill = false),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.error != null) MaterialTheme.colorScheme.error else muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ListenMiniControl(if (active) HugeIcons.Pause else HugeIcons.Play, if (active) "\u6682\u505C\u97F3\u4E50" else "\u64AD\u653E\u97F3\u4E50", accent) { transport { repo.toggle() } }
                if (active) {
                    ListenMiniControl(HugeIcons.Next, "\u4E0B\u4E00\u9996\u97F3\u4E50", accent) { transport { repo.next() } }
                } else {
                    ListenMiniControl(HugeIcons.Cancel01, "\u6536\u8D77\u64AD\u653E\u6761", muted) {
                        repo.dismissMiniBar(conversationId, item.id, assistantId)
                    }
                }
            }
            if (state.durationMs > 0) {
                val progress = (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = .18f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
internal fun VinylRecordDisc(
    item: ListenQueueItem,
    playing: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val angle = remember(item.id) { Animatable(0f) }
    LaunchedEffect(item.id, playing) {
        if (playing) {
            var previous = 0L
            while (true) {
                val now = withFrameNanos { it }
                if (previous != 0L) {
                    val deltaSeconds = (now - previous) / 1_000_000_000f
                    angle.snapTo((angle.value + deltaSeconds * 36f) % 360f)
                }
                previous = now
            }
        } else {
            angle.animateTo(
                angle.value + 5f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
        }
    }
    val vinylDeep = lerp(tint, Color(0xFF14111D), .54f)
    val vinylMid = lerp(tint, Color(0xFF201A2C), .26f)
    val vinylGlow = lerp(tint, Color.White, .22f)
    Box(
        modifier
            .clip(CircleShape)
            .testTag(if (item.song.cover.isBlank()) "listen-mini-fallback-art" else "listen-vinyl-art"),
        contentAlignment = Alignment.Center,
    ) {
        // Rotating colored translucent vinyl body + center cover label.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = angle.value },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to vinylGlow.copy(alpha = .92f),
                            .56f to vinylMid.copy(alpha = .90f),
                            .88f to vinylDeep.copy(alpha = .96f),
                            1f to Color(0xFF100E16),
                        ),
                    ),
                )
                // Subtle rotating sheen band on the grooves so motion reads clearly even on solid covers.
                drawCircle(
                    brush = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            .16f to vinylGlow.copy(alpha = .32f),
                            .32f to Color.Transparent,
                            .66f to vinylGlow.copy(alpha = .24f),
                            .82f to Color.Transparent,
                            1f to Color.Transparent,
                        ),
                    ),
                )
                val grooveFractions = floatArrayOf(.33f, .375f, .42f, .462f)
                grooveFractions.forEachIndexed { index, fraction ->
                    drawCircle(
                        color = if (index % 2 == 0) Color.White.copy(alpha = .13f) else Color.Black.copy(alpha = .20f),
                        radius = size.minDimension * fraction,
                        style = Stroke(width = .45.dp.toPx()),
                    )
                }
            }
            val labelModifier = Modifier
                .fillMaxSize()
                .padding(7.5.dp)
                .clip(CircleShape)
                .border(.75.dp, Color.White.copy(alpha = .82f), CircleShape)
            if (item.song.cover.isBlank()) {
                Canvas(labelModifier) {
                    drawCircle(
                        Brush.linearGradient(
                            listOf(
                                lerp(tint, Color.White, .34f),
                                tint,
                                lerp(tint, Color(0xFF231936), .26f),
                            ),
                        ),
                    )
                }
            } else {
                val context = LocalContext.current
                val request = remember(item.id, item.song.cover, context) {
                    ImageRequest.Builder(context)
                        .data(item.song.cover)
                        .size(96)
                        .allowHardware(false)
                        .build()
                }
                val painter = rememberAsyncImagePainter(request)
                val imageState by painter.state.collectAsState()
                if (imageState is AsyncImagePainter.State.Success) {
                    Image(
                        painter = painter,
                        contentDescription = null,
                        modifier = labelModifier,
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Canvas(labelModifier) {
                        drawCircle(Brush.linearGradient(listOf(lerp(tint, Color.White, .34f), tint)))
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color(0xFF1A1722), radius = size.minDimension * .072f)
                drawCircle(
                    Color.White.copy(alpha = .78f),
                    radius = size.minDimension * .072f,
                    style = Stroke(width = .65.dp.toPx()),
                )
                drawCircle(Color(0xFFF6F4F9).copy(alpha = .92f), radius = size.minDimension * .028f)
            }
        }
        // Stationary glossy LP light reflection so the colored vinyl catches light smoothly as it spins.
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        .08f to Color.White.copy(alpha = .26f),
                        .17f to Color.Transparent,
                        .50f to Color.Transparent,
                        .58f to Color.White.copy(alpha = .18f),
                        .67f to Color.Transparent,
                        1f to Color.Transparent,
                    ),
                ),
            )
            drawCircle(
                color = Color.White.copy(alpha = .34f),
                radius = size.minDimension * .5f - .35.dp.toPx(),
                style = Stroke(width = .7.dp.toPx()),
            )
        }
    }
}

internal suspend fun loadDominantVinylColor(context: Context, cover: String): Color? = withContext(Dispatchers.IO) {
    if (cover.isBlank()) return@withContext null
    runCatching {
        val request = ImageRequest.Builder(context)
            .data(cover)
            .size(64)
            .allowHardware(false)
            .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
        extractDominantVinylColor((result?.image as? BitmapImage)?.bitmap)
    }.getOrNull()
}

/** Pure Kotlin HSV scoring keeps the accent extraction dependency-free and deterministic. */
internal fun extractDominantVinylColor(bitmap: Bitmap?): Color? {
    if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
    val step = max(1, min(bitmap.width, bitmap.height) / 32)
    var red = 0.0
    var green = 0.0
    var blue = 0.0
    var weightTotal = 0.0
    val hsv = FloatArray(3)
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha >= 80) {
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                rgbToHsv(r, g, b, hsv)
                val saturation = hsv[1]
                val value = hsv[2]
                val distanceFromExtreme = 1f - abs(value - .62f) * .9f
                val score = (saturation * .72f + distanceFromExtreme.coerceIn(.18f, 1f) * .28f)
                if (saturation >= .22f && value in .12f.. .94f) {
                    val weight = score.toDouble() * alpha / 255.0
                    red += r * weight
                    green += g * weight
                    blue += b * weight
                    weightTotal += weight
                }
            }
            x += step
        }
        y += step
    }
    if (weightTotal <= 0.0) return null
    return Color(
        (red / weightTotal / 255.0).toFloat().coerceIn(.08f, .92f),
        (green / weightTotal / 255.0).toFloat().coerceIn(.08f, .92f),
        (blue / weightTotal / 255.0).toFloat().coerceIn(.08f, .92f),
        1f,
    )
}

internal fun fallbackVinylColor(title: String, artist: String): Color {
    val key = "$title|$artist"
    var hash = 0x811C9DC5.toInt()
    key.forEach { character ->
        hash = (hash xor character.code) * 16777619
    }
    val hue = ((hash.toLong() and 0x7FFFFFFF) % 360L).toFloat()
    val saturation = .54f + (((hash ushr 8) and 0x3F) / 63f) * .22f
    val value = .62f + (((hash ushr 16) and 0x3F) / 63f) * .20f
    return hsvColor(hue, saturation, value)
}

private fun hsvColor(hue: Float, saturation: Float, value: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f / 60f
    val i = h.toInt()
    val f = h - i
    val p = value * (1f - saturation)
    val q = value * (1f - saturation * f)
    val t = value * (1f - saturation * (1f - f))
    val rgb = when (i) {
        0 -> floatArrayOf(value, t, p)
        1 -> floatArrayOf(q, value, p)
        2 -> floatArrayOf(p, value, t)
        3 -> floatArrayOf(p, q, value)
        4 -> floatArrayOf(t, p, value)
        else -> floatArrayOf(value, p, q)
    }
    return Color(rgb[0], rgb[1], rgb[2], 1f)
}

private fun rgbToHsv(red: Int, green: Int, blue: Int, out: FloatArray) {
    val r = red / 255f
    val g = green / 255f
    val b = blue / 255f
    val max = max(r, max(g, b))
    val min = min(r, min(g, b))
    val delta = max - min
    out[2] = max
    out[1] = if (max == 0f) 0f else delta / max
    out[0] = when {
        delta == 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
}

@Composable
private fun ListenMiniControl(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(width = 48.dp, height = SessionCapsuleHeight)) {
        Icon(icon, label, Modifier.size(19.dp), tint = tint)
    }
}
