/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.theme.orange.OrangeThemeManager
import me.rerere.rikkahub.theme.orange.OrangeThemeUiState
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.hooks.rememberColorMode
import me.rerere.rikkahub.ui.hooks.rememberUserSettingsState
import org.koin.core.context.GlobalContext

private val ExtendLightColors = lightExtendColors()
private val ExtendDarkColors = darkExtendColors()
val LocalExtendColors = compositionLocalOf { ExtendLightColors }

val LocalDarkMode = compositionLocalOf { false }
val LocalMaterialMode = compositionLocalOf { DisplayMaterialMode.FLAT }
val LocalPopupSurfaceOpacity = compositionLocalOf { 95f }

@Composable
@ReadOnlyComposable
fun popupContainerColor(baseContainerColor: Color): Color {
    val popupAlpha = LocalResolvedAppearance.current?.opacity?.popupSurfaceAlpha
        ?: (LocalPopupSurfaceOpacity.current / 100f).coerceIn(0.6f, 1f)
    return baseContainerColor.copy(alpha = popupAlpha)
}

@Serializable
enum class ColorMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Composable
fun RikkahubTheme(
    content: @Composable () -> Unit
) {
    val settings by rememberUserSettingsState()
    val colorMode by rememberColorMode()
    val isSystemDark = isSystemInDarkTheme()
    val amoledDarkMode by rememberAmoledDarkMode()
    val isScrollCaptureInProgress = LocalScrollCaptureInProgress.current

    // WatermelonChat 原生主题系统 v2：Koin 未启动时（如长图导出/独立预览）按未启用处理。
    val orangeThemeManager: OrangeThemeManager? = remember {
        val koin = GlobalContext.getOrNull()
        if (koin == null) {
            null
        } else {
            runCatching { koin.getOrNull<OrangeThemeManager>(OrangeThemeManager::class) }.getOrNull()
        }
    }
    val fallbackOrangeState = remember { MutableStateFlow(OrangeThemeUiState()) }
    val orangeThemeState by (orangeThemeManager?.state ?: fallbackOrangeState)
        .collectAsStateWithLifecycle()
    val activeOrangeTheme = orangeThemeState.activeSpec

    val darkTheme = when (colorMode) {
        ColorMode.SYSTEM -> isSystemDark
        ColorMode.LIGHT -> false
        ColorMode.DARK -> true
    }
    val dynamicColorScheme = rememberDynamicWallpaperColorScheme(
        enabled = settings.dynamicColor,
        darkTheme = darkTheme,
        settings = settings,
    )

    val appearance = remember(
        settings,
        colorMode,
        isSystemDark,
        amoledDarkMode,
        activeOrangeTheme,
        dynamicColorScheme,
        isScrollCaptureInProgress,
    ) {
        resolveAppearance(
            settings = settings,
            colorMode = colorMode,
            isSystemDark = isSystemDark,
            amoledDarkMode = amoledDarkMode,
            activeOrangeTheme = activeOrangeTheme,
            dynamicColorScheme = dynamicColorScheme,
            sdkInt = Build.VERSION.SDK_INT,
            scrollCaptureInProgress = isScrollCaptureInProgress,
        )
    }
    val extendColors = if (appearance.darkTheme) ExtendDarkColors else ExtendLightColors

    val view = LocalView.current
    val orangeBarsApplied = remember { mutableStateOf(false) }
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = appearance.statusBarLightIcons
                isAppearanceLightNavigationBars = appearance.navigationBarLightIcons
            }
            @Suppress("DEPRECATION")
            run {
                val statusBarColorArgb = appearance.statusBarColorArgb
                val navigationBarColorArgb = appearance.navigationBarColorArgb
                if (statusBarColorArgb != null && navigationBarColorArgb != null) {
                    window.statusBarColor = statusBarColorArgb
                    window.navigationBarColor = navigationBarColorArgb
                    orangeBarsApplied.value = true
                } else if (orangeBarsApplied.value) {
                    window.statusBarColor = android.graphics.Color.TRANSPARENT
                    window.navigationBarColor = android.graphics.Color.TRANSPARENT
                    orangeBarsApplied.value = false
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalResolvedAppearance provides appearance,
        LocalDarkMode provides appearance.darkTheme,
        LocalMaterialMode provides appearance.materialMode,
        LocalPopupSurfaceOpacity provides appearance.opacity.popupSurfaceAlpha * 100f,
        LocalPackageSurfaceTokens provides appearance.packageSurfaceTokens,
        LocalExtendColors provides extendColors,
        LocalOrangeThemeSpec provides appearance.activeOrangeSpec,
        LocalOrangeModeTokens provides appearance.activeOrangeMode,
        LocalOverscrollFactory provides null
    ) {
        MaterialExpressiveTheme(
            colorScheme = appearance.colorScheme,
            typography = appearance.typography,
            shapes = appearance.shapes,
            content = content,
            motionScheme = MotionScheme.expressive()
        )
    }
}

val MaterialTheme.extendColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendColors.current
