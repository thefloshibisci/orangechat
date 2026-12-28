/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import me.rerere.rikkahub.ui.theme.LocalDarkMode
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.theme.orange.OrangeBackgroundAlignment
import me.rerere.rikkahub.theme.orange.OrangeBackgroundScale
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.theme.LocalOrangeModeTokens
import me.rerere.rikkahub.ui.theme.LocalOrangeThemeSpec
import java.io.File
import android.util.Log

/**
 * 聊天图片背景的共享视觉参数。
 *
 * AssistantBackground 与气泡实时背景片段共用同一套数值，确保两者逐像素一致：
 * - baseColor：页面基础底色（chatBackgroundColor 优先，否则取当前主题 background）；
 * - imageAlpha：背景纸不透明度（assistant.backgroundOpacity，coerceIn 0..1）；
 * - gradientTopAlpha / gradientBottomAlpha：图片上方垂直渐变遮罩的两个端点 alpha。
 */
data class ChatBackgroundVisuals(
    val baseColor: Color,
    val imageAlpha: Float,
    val gradientTopAlpha: Float = 0.2f,
    val gradientBottomAlpha: Float = 0.5f,
) {
    companion object {
        val Unspecified = ChatBackgroundVisuals(
            baseColor = Color.Unspecified,
            imageAlpha = 1f,
        )
    }
}

/**
 * 计算与 AssistantBackground 完全一致的背景视觉参数（主题实时值）。
 */
@Composable
fun rememberChatBackgroundVisuals(setting: Settings): ChatBackgroundVisuals {
    val assistant = setting.getCurrentAssistant()
    val orangeMode = LocalOrangeModeTokens.current
    // 优先级：用户显式 chatBackgroundColor > v2 主题的 chatBackground.color > 当前主题 background。
    val baseColor = setting.displaySetting.chatBackgroundColor?.let { it.toComposeColor() }
        ?: orangeMode?.chatBackground?.color
        ?: MaterialTheme.colorScheme.background
    return ChatBackgroundVisuals(
        baseColor = baseColor,
        imageAlpha = assistant.backgroundOpacity.coerceIn(0f, 1f),
        gradientTopAlpha = if (LocalDarkMode.current) 0.2f else 0f,
        gradientBottomAlpha = if (LocalDarkMode.current) 0.5f else 0f,
    )
}

@Composable
fun AssistantBackground(
    setting: Settings,
    modifier: Modifier = Modifier,
) {
    val assistant = setting.getCurrentAssistant()
    val visuals = rememberChatBackgroundVisuals(setting)
    val chatBackgroundColor = setting.displaySetting.chatBackgroundColor?.let { it.toComposeColor() }
    val isScrollCaptureInProgress = LocalScrollCaptureInProgress.current
    val orangeSpec = LocalOrangeThemeSpec.current
    val orangeMode = LocalOrangeModeTokens.current
    val themeBackground = orangeMode?.chatBackground
    val assistantBackground = assistant.background
    val assistantBackgroundUsable = remember(assistantBackground) {
        isAssistantBackgroundUsable(assistantBackground)
    }
    val themeImageFile = remember(orangeSpec?.directory, themeBackground?.imagePath) {
        val dir = orangeSpec?.directory ?: return@remember null
        val rel = themeBackground?.imagePath ?: return@remember null
        File(dir, rel).takeIf { it.isFile }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // MIUI's scroll capture composites the page by repeated screenshots. Keep image layers
        // out of that capture window for one diagnostic pass; solid colors remain unchanged.
        // pearltide 是旧预设主题自带背景：v2 主题包生效时不再画它（由主题包背景接管）。
        if (!isScrollCaptureInProgress && orangeSpec == null && setting.themeId == "pearltide") {
            Image(
                painter = painterResource(id = R.drawable.pearltide_chat_bg),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        when {
            !isScrollCaptureInProgress && assistantBackground != null && assistantBackgroundUsable -> {
                // 用户手动为助手设置的背景图，优先级最高（但若本地文件已失效/不存在，则让位给主题背景）
                AsyncImage(
                    model = assistantBackground,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(visuals.imageAlpha)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    visuals.baseColor.copy(alpha = visuals.gradientTopAlpha),
                                    visuals.baseColor.copy(alpha = visuals.gradientBottomAlpha)
                                )
                            )
                        )
                )
            }

            chatBackgroundColor != null -> {
                // 用户设置了自定义纯色背景
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(chatBackgroundColor)
                )
            }

            !isScrollCaptureInProgress && themeImageFile != null && themeBackground != null -> {
                // v2 主题包聊天背景图：底色 → 图片（可设透明度/模糊）→ 叠加遮罩。
                // 滚动长图合成窗口（MIUI）内不绘制图片，只保留纯色回退（与上面两条图片分支一致）。
                themeBackground.color?.let { color ->
                    Box(Modifier.fillMaxSize().background(color))
                }
                var imageModifier: Modifier = Modifier
                    .fillMaxSize()
                    .alpha(themeBackground.opacity.coerceIn(0f, 1f))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && themeBackground.blurRadiusDp > 0f) {
                    imageModifier = imageModifier.blur(themeBackground.blurRadiusDp.dp)
                }
                AsyncImage(
                    model = themeImageFile,
                    contentDescription = null,
                    contentScale = themeBackground.scale.toContentScale(),
                    alignment = themeBackground.alignment.toAlignment(),
                    modifier = imageModifier,
                    onError = { error ->
                        Log.w("OrangeChatBg", "theme background image failed to load", error.result.throwable)
                    },
                )
                themeBackground.overlayColor?.let { overlay ->
                    Box(Modifier.fillMaxSize().background(overlay))
                }
            }

            themeBackground?.color != null -> {
                // v2 主题包聊天纯色背景
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(themeBackground.color)
                )
            }
        }
    }
}

/**
 * 助手单独背景图是否可用：本地路径/ file:// 指向的文件不存在（例如换包名恢复备份后路径失效）时视为不可用，
 * 让 v2 主题或用户纯色背景接管，避免"设置过旧背景图 → 主题背景永远看不到"。
 * 网络/content URI 与未知格式保持原有加载逻辑（返回 true）。
 */
internal fun isAssistantBackgroundUsable(path: String?): Boolean {
    if (path.isNullOrBlank()) return false
    val trimmed = path.trim()
    return when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("content://", ignoreCase = true) -> true
        trimmed.startsWith("file://", ignoreCase = true) -> runCatching {
            val parsed = android.net.Uri.parse(trimmed).path ?: return@runCatching false
            File(parsed).isFile
        }.getOrDefault(true)
        trimmed.startsWith("/") -> runCatching { File(trimmed).isFile }.getOrDefault(true)
        else -> true
    }
}

private fun OrangeBackgroundScale.toContentScale(): ContentScale = when (this) {
    OrangeBackgroundScale.CROP -> ContentScale.Crop
    OrangeBackgroundScale.FIT -> ContentScale.Fit
    OrangeBackgroundScale.FILL -> ContentScale.FillBounds
    OrangeBackgroundScale.INSIDE -> ContentScale.Inside
    OrangeBackgroundScale.NONE -> ContentScale.None
}

private fun OrangeBackgroundAlignment.toAlignment(): Alignment = when (this) {
    OrangeBackgroundAlignment.CENTER -> Alignment.Center
    OrangeBackgroundAlignment.TOP -> Alignment.TopCenter
    OrangeBackgroundAlignment.BOTTOM -> Alignment.BottomCenter
    OrangeBackgroundAlignment.START -> Alignment.CenterStart
    OrangeBackgroundAlignment.END -> Alignment.CenterEnd
    OrangeBackgroundAlignment.TOP_START -> Alignment.TopStart
    OrangeBackgroundAlignment.TOP_END -> Alignment.TopEnd
    OrangeBackgroundAlignment.BOTTOM_START -> Alignment.BottomStart
    OrangeBackgroundAlignment.BOTTOM_END -> Alignment.BottomEnd
}
