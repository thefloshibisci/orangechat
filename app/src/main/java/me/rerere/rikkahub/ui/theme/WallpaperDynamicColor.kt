/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import hct.Hct
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.files.localAttachmentFile
import me.rerere.rikkahub.ui.pages.chat.isAssistantBackgroundUsable
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.atan2

private data class WallpaperSeedCacheKey(
    val source: String,
    val stamp: Pair<Long, Long>?,
)

private object WallpaperSeedCache {
    private val entries = object : LinkedHashMap<WallpaperSeedCacheKey, Int>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<WallpaperSeedCacheKey, Int>?): Boolean =
            size > 8
    }

    @Synchronized
    fun get(key: WallpaperSeedCacheKey): Int? = entries[key]

    @Synchronized
    fun put(key: WallpaperSeedCacheKey, seedArgb: Int) {
        entries[key] = seedArgb
    }
}

private fun wallpaperFileStamp(source: String): Pair<Long, Long>? {
    val file = localAttachmentFile(source) ?: File(source).takeIf { source.startsWith("/") }
    return file?.takeIf { it.isFile }?.let { it.length() to it.lastModified() }
}

/**
 * Extracts a vivid Material 3 HCT seed color from ARGB pixels.
 * Prefers the dominant chromatic hue family (ignoring clouds/white/black/grey neutrals)
 * so blue/green/purple wallpapers reliably produce matching palettes instead of dull grey.
 */
internal fun extractDynamicSeedColorFromPixels(pixels: IntArray): Int? {
    if (pixels.isEmpty()) return null
    val bucketCount = 36
    val bucketWeights = DoubleArray(bucketCount)
    val bucketChromaSum = DoubleArray(bucketCount)
    val bucketSinSum = DoubleArray(bucketCount)
    val bucketCosSum = DoubleArray(bucketCount)
    var chromaticCount = 0
    var fallbackR = 0L
    var fallbackG = 0L
    var fallbackB = 0L
    var opaqueCount = 0

    for (argb in pixels) {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < 128) continue
        opaqueCount++
        fallbackR += (argb ushr 16) and 0xFF
        fallbackG += (argb ushr 8) and 0xFF
        fallbackB += argb and 0xFF

        val hct = Hct.fromInt(argb)
        if (hct.chroma < 10.0 || hct.tone < 10.0 || hct.tone > 95.0) continue
        chromaticCount++
        val hue = ((hct.hue % 360.0) + 360.0) % 360.0
        val bucket = (hue / 10.0).toInt().coerceIn(0, bucketCount - 1)
        val weight = 1.0 + (hct.chroma / 28.0)
        val rad = Math.toRadians(hue)
        bucketWeights[bucket] += weight
        bucketChromaSum[bucket] += hct.chroma * weight
        bucketSinSum[bucket] += sin(rad) * weight
        bucketCosSum[bucket] += cos(rad) * weight
    }

    if (opaqueCount == 0) return null
    if (chromaticCount == 0) {
        val r = (fallbackR / opaqueCount).toInt().coerceIn(0, 255)
        val g = (fallbackG / opaqueCount).toInt().coerceIn(0, 255)
        val b = (fallbackB / opaqueCount).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // Smooth across neighboring ±10° buckets to find the dominant hue cluster.
    var bestBucket = 0
    var bestClusterWeight = -1.0
    for (i in 0 until bucketCount) {
        val prev = (i - 1 + bucketCount) % bucketCount
        val next = (i + 1) % bucketCount
        val cluster = bucketWeights[prev] * 0.5 + bucketWeights[i] + bucketWeights[next] * 0.5
        if (cluster > bestClusterWeight) {
            bestClusterWeight = cluster
            bestBucket = i
        }
    }

    val prev = (bestBucket - 1 + bucketCount) % bucketCount
    val next = (bestBucket + 1) % bucketCount
    var totalWeight = 0.0
    var totalSin = 0.0
    var totalCos = 0.0
    var totalChroma = 0.0
    for (idx in intArrayOf(prev, bestBucket, next)) {
        totalWeight += bucketWeights[idx]
        totalSin += bucketSinSum[idx]
        totalCos += bucketCosSum[idx]
        totalChroma += bucketChromaSum[idx]
    }
    if (totalWeight <= 0.0) return null
    val meanHue = ((Math.toDegrees(atan2(totalSin, totalCos)) % 360.0) + 360.0) % 360.0
    val meanChroma = (totalChroma / totalWeight).coerceIn(32.0, 68.0)
    return Hct.from(meanHue, meanChroma, 50.0).toInt()
}

private suspend fun extractSeedFromImageSource(context: Context, source: String): Int? = withContext(Dispatchers.IO) {
    val stamp = wallpaperFileStamp(source)
    val key = WallpaperSeedCacheKey(source, stamp)
    WallpaperSeedCache.get(key)?.let { return@withContext it }

    val model: Any = if (source.startsWith("/")) File(source) else source
    val request = ImageRequest.Builder(context)
        .data(model)
        .size(64, 64)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    val bitmap = (result.image as? BitmapImage)?.bitmap ?: return@withContext null
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return@withContext null
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val seed = extractDynamicSeedColorFromPixels(pixels) ?: return@withContext null
    WallpaperSeedCache.put(key, seed)
    seed
}

private fun readSystemWallpaperSeed(context: Context): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    return runCatching {
        val colors = WallpaperManager.getInstance(context)
            ?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            ?: return@runCatching null
        // Pick the most chromatic color among primary/secondary/tertiary so pastel/grey primary doesn't drown accent.
        val candidates = listOfNotNull(colors.primaryColor, colors.secondaryColor, colors.tertiaryColor)
            .map { it.toArgb() }
        candidates.maxByOrNull { Hct.fromInt(it).chroma } ?: candidates.firstOrNull()
    }.getOrNull()
}

private fun activeAppWallpaperSource(settings: Settings): String? {
    val assistantBg = settings.getCurrentAssistant().background
    if (!assistantBg.isNullOrBlank() && isAssistantBackgroundUsable(assistantBg)) {
        return assistantBg
    }
    val drawerBg = settings.displaySetting.drawerBackgroundPath
    if (drawerBg.isNotBlank() && File(drawerBg).isFile) {
        return drawerBg
    }
    return null
}

/**
 * Resolves dynamic color from:
 * 1) Active chat / drawer wallpaper (if set),
 * 2) System live wallpaper via WallpaperManager.getWallpaperColors (works even on HyperOS/MIUI
 *    where system_accent1_* stays stuck on a default pink/rose palette),
 * 3) Android 12+ Material You dynamicDarkColorScheme / dynamicLightColorScheme fallback.
 */
@Composable
internal fun rememberDynamicWallpaperColorScheme(
    enabled: Boolean,
    darkTheme: Boolean,
    settings: Settings,
): ColorScheme? {
    if (!enabled) return null
    val context = LocalContext.current
    val appWallpaper = activeAppWallpaperSource(settings)
    val appStamp = remember(appWallpaper) { appWallpaper?.let(::wallpaperFileStamp) }
    var extractedSeed by remember(appWallpaper, appStamp) {
        mutableStateOf(
            appWallpaper?.let { WallpaperSeedCache.get(WallpaperSeedCacheKey(it, appStamp)) }
        )
    }

    LaunchedEffect(enabled, appWallpaper, appStamp) {
        if (!enabled || appWallpaper == null) {
            extractedSeed = null
            return@LaunchedEffect
        }
        extractedSeed = try {
            extractSeedFromImageSource(context.applicationContext, appWallpaper)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    val systemSeed = remember(context, enabled, appWallpaper) {
        if (enabled) readSystemWallpaperSeed(context) else null
    }
    val effectiveSeed = extractedSeed ?: systemSeed
    if (effectiveSeed != null) {
        return remember(effectiveSeed, darkTheme) {
            CustomTheme(primaryColorArgb = effectiveSeed.toLong() and 0xFFFFFFFFL)
                .generateColorScheme(dark = darkTheme)
        }
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }
}
