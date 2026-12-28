/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import android.content.Context
import android.graphics.BlendMode
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.files.localAttachmentFile
import me.rerere.rikkahub.ui.components.message.LiveBubbleBlurContext
import me.rerere.rikkahub.ui.components.message.LiveBubbleBlurGeometry
import me.rerere.rikkahub.ui.components.message.LocalLiveBubbleBlur
import me.rerere.rikkahub.ui.theme.GlassRenderPolicy

private data class ChatBackgroundBitmapCacheKey(
    val model: String,
    val width: Int,
    val height: Int,
)

private data class CachedChatBackgroundBitmap(
    val fileStamp: Pair<Long, Long>?,
    val bitmap: ImageBitmap,
)

private const val MAX_CHAT_BG_BITMAP_CACHE_ENTRIES = 2

private object ChatBackgroundBitmapCache {
    private val entries = object : LinkedHashMap<ChatBackgroundBitmapCacheKey, CachedChatBackgroundBitmap>(
        4,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<ChatBackgroundBitmapCacheKey, CachedChatBackgroundBitmap>?
        ): Boolean = size > MAX_CHAT_BG_BITMAP_CACHE_ENTRIES
    }

    @Synchronized
    fun get(key: ChatBackgroundBitmapCacheKey): CachedChatBackgroundBitmap? = entries[key]

    @Synchronized
    fun put(key: ChatBackgroundBitmapCacheKey, value: CachedChatBackgroundBitmap) {
        entries[key] = value
    }
}

private fun localBackgroundFileStamp(model: String): Pair<Long, Long>? {
    val file = localAttachmentFile(model) ?: return null
    return if (file.isFile) file.length() to file.lastModified() else null
}

private fun peekCachedChatBackgroundBitmap(
    model: String,
    width: Int,
    height: Int,
): ImageBitmap? = ChatBackgroundBitmapCache.get(
    ChatBackgroundBitmapCacheKey(model, width.coerceAtLeast(1), height.coerceAtLeast(1))
)?.bitmap

/** Decode one screen-sized software bitmap, only while live bubble blur actually needs it. */
private suspend fun decodeChatBackgroundBitmap(
    context: Context,
    model: String,
    width: Int,
    height: Int,
): ImageBitmap? = withContext(Dispatchers.IO) {
    val safeWidth = width.coerceAtLeast(1)
    val safeHeight = height.coerceAtLeast(1)
    val cacheKey = ChatBackgroundBitmapCacheKey(model, safeWidth, safeHeight)
    val currentStamp = localBackgroundFileStamp(model)
    ChatBackgroundBitmapCache.get(cacheKey)?.let { cached ->
        if (currentStamp == null || cached.fileStamp == currentStamp) {
            return@withContext cached.bitmap
        }
    }
    val request = ImageRequest.Builder(context)
        .data(model)
        .size(safeWidth, safeHeight)
        .scale(coil3.size.Scale.FILL)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    val decoded = (result.image as? BitmapImage)?.bitmap?.asImageBitmap()
    if (decoded != null) {
        ChatBackgroundBitmapCache.put(cacheKey, CachedChatBackgroundBitmap(currentStamp, decoded))
    }
    decoded
}

/**
 * Hosts the chat page's native RenderEffect drawer blur + shared live bubble blur context,
 * fully driven by [GlassRenderPolicy] (including API 31+ and scroll-capture veto).
 */
@Composable
internal fun ChatLiveBlurHost(
    setting: Settings,
    glassPolicy: GlassRenderPolicy,
    chatBackgroundVisuals: ChatBackgroundVisuals,
    drawerState: DrawerState,
    bigScreen: Boolean,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val useLiveDrawerBlur = glassPolicy.drawerLiveBlurEnabled
    val enableLiveBubbleBlur = glassPolicy.bubbleLiveBlurEnabled && !bigScreen

    val bubbleBlurBackgroundModel = setting.getCurrentAssistant().background
    val bubbleBlurContext = LocalContext.current.applicationContext
    val backgroundConfiguration = LocalConfiguration.current
    val backgroundWidth = with(density) { backgroundConfiguration.screenWidthDp.dp.roundToPx() }
    val backgroundHeight = with(density) { backgroundConfiguration.screenHeightDp.dp.roundToPx() }
    var bubbleBlurBackgroundBitmap by remember(
        enableLiveBubbleBlur,
        bubbleBlurBackgroundModel,
        backgroundWidth,
        backgroundHeight,
    ) {
        mutableStateOf(
            if (enableLiveBubbleBlur && bubbleBlurBackgroundModel != null) {
                peekCachedChatBackgroundBitmap(
                    bubbleBlurBackgroundModel,
                    backgroundWidth,
                    backgroundHeight,
                )
            } else {
                null
            }
        )
    }
    LaunchedEffect(enableLiveBubbleBlur, bubbleBlurBackgroundModel, backgroundWidth, backgroundHeight) {
        if (enableLiveBubbleBlur && bubbleBlurBackgroundModel != null) {
            val decoded = try {
                decodeChatBackgroundBitmap(
                    bubbleBlurContext, bubbleBlurBackgroundModel, backgroundWidth, backgroundHeight,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (decoded !== bubbleBlurBackgroundBitmap) {
                bubbleBlurBackgroundBitmap = decoded
            }
        } else if (bubbleBlurBackgroundBitmap != null) {
            bubbleBlurBackgroundBitmap = null
        }
    }

    val bubbleBlurGeometry = remember { LiveBubbleBlurGeometry() }
    val blurRadiusPx = with(density) { glassPolicy.blurRadiusDp.dp.toPx() }
    val bubbleBlurRadiusPx = with(density) { 5.dp.toPx() }
    val drawerWidthPx = with(density) { 300.dp.toPx() }
    val isLiveDrawerBlurActive by remember(drawerState, drawerWidthPx, useLiveDrawerBlur, bigScreen) {
        derivedStateOf {
            if (!useLiveDrawerBlur || bigScreen || drawerWidthPx <= 0f) {
                false
            } else {
                val rawOffset = drawerState.currentOffset
                val offsetPx = if (rawOffset.isNaN()) -drawerWidthPx else rawOffset.coerceIn(-drawerWidthPx, 0f)
                val visibleWidth = (drawerWidthPx + offsetPx).coerceIn(0f, drawerWidthPx)
                visibleWidth / drawerWidthPx > 0.01f
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                val origin = coordinates.positionInWindow()
                if (origin.isFinite && coordinates.size.width > 0 && coordinates.size.height > 0) {
                    val size = coordinates.size.toSize()
                    if (origin != bubbleBlurGeometry.originInWindow) {
                        bubbleBlurGeometry.originInWindow = origin
                    }
                    if (size != bubbleBlurGeometry.sizePx) {
                        bubbleBlurGeometry.sizePx = size
                    }
                }
            }
            .then(
                if (isLiveDrawerBlurActive) {
                    Modifier.graphicsLayer {
                        val rawDrawerOffset = drawerState.currentOffset
                        val drawerOffsetPx = if (rawDrawerOffset.isNaN()) {
                            -drawerWidthPx
                        } else {
                            rawDrawerOffset.coerceIn(-drawerWidthPx, 0f)
                        }
                        val drawerVisibleWidthPx = (drawerWidthPx + drawerOffsetPx).coerceIn(0f, drawerWidthPx)
                        val drawerOpenFraction = if (drawerWidthPx > 0f) drawerVisibleWidthPx / drawerWidthPx else 0f
                        if (drawerOpenFraction > 0.01f && drawerVisibleWidthPx >= 1f && blurRadiusPx > 0f) {
                            val r = blurRadiusPx * drawerOpenFraction
                            val blur = AndroidRenderEffect.createBlurEffect(
                                r, r, Shader.TileMode.CLAMP,
                            )
                            val maskShader = LinearGradient(
                                drawerVisibleWidthPx - 1f, 0f,
                                drawerVisibleWidthPx, 0f,
                                intArrayOf(Color.White.toArgb(), Color.Transparent.toArgb()),
                                floatArrayOf(0f, 1f),
                                Shader.TileMode.CLAMP,
                            )
                            val mask = AndroidRenderEffect.createShaderEffect(maskShader)
                            val maskedBlur = AndroidRenderEffect.createBlendModeEffect(
                                mask, blur, BlendMode.SRC_IN,
                            )
                            val identityColorFilter = ColorMatrixColorFilter(ColorMatrix())
                            val originalContent = AndroidRenderEffect.createColorFilterEffect(identityColorFilter)
                            val final = AndroidRenderEffect.createBlendModeEffect(
                                originalContent, maskedBlur, BlendMode.SRC_OVER,
                            )
                            renderEffect = final.asComposeRenderEffect()
                        }
                    }
                } else {
                    Modifier
                }
            ),
    ) {
        CompositionLocalProvider(
            LocalLiveBubbleBlur provides LiveBubbleBlurContext(
                imageBitmap = if (enableLiveBubbleBlur) bubbleBlurBackgroundBitmap else null,
                geometry = bubbleBlurGeometry,
                baseColor = chatBackgroundVisuals.baseColor,
                imageAlpha = chatBackgroundVisuals.imageAlpha,
                gradientTopAlpha = chatBackgroundVisuals.gradientTopAlpha,
                gradientBottomAlpha = chatBackgroundVisuals.gradientBottomAlpha,
                enabled = enableLiveBubbleBlur,
                radiusPx = bubbleBlurRadiusPx,
            )
        ) {
            content()
        }
    }
}
