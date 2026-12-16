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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.theme.orange.OrangeThemeDefaults
import me.rerere.rikkahub.theme.orange.OrangeThemeManager
import me.rerere.rikkahub.theme.orange.OrangeThemeUiState
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.hooks.rememberColorMode
import me.rerere.rikkahub.ui.hooks.rememberUserSettingsState
import org.koin.core.context.GlobalContext

private val ExtendLightColors = lightExtendColors()
private val ExtendDarkColors = darkExtendColors()
val LocalExtendColors = compositionLocalOf { ExtendLightColors }

val LocalDarkMode = compositionLocalOf { false }
val LocalMaterialMode = compositionLocalOf { DisplayMaterialMode.FLAT }
val LocalPopupSurfaceOpacity = compositionLocalOf { 90f }

@Composable
@ReadOnlyComposable
fun popupContainerColor(baseContainerColor: Color): Color {
    val popupAlpha =
        (LocalPopupSurfaceOpacity.current / 100f).coerceIn(0.6f, 1f)
    return baseContainerColor.copy(alpha = popupAlpha)
}

private val AMOLED_DARK_BACKGROUND = Color(0xFF000000)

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
    val darkTheme = when (colorMode) {
        ColorMode.SYSTEM -> isSystemInDarkTheme()
        ColorMode.LIGHT -> false
        ColorMode.DARK -> true
    }
    val amoledDarkMode by rememberAmoledDarkMode()

    // WatermelonChat 原生主题系统 v2：activeOrangeTheme 非空时，由主题包解析结果接管整套视觉；
    // 为空时保持原有 预设 / 自定义取色 / v1 声明式主题包 的全部行为不变。
    // 注意：聊天长图导出等独立渲染/预览路径可能没有启动 Koin —— 拿不到管理器时按"未启用 v2 主题"处理，
    // 不能因为主题管理器不可用而让这些既有功能崩溃。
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
    val orangeMode = remember(activeOrangeTheme, darkTheme) {
        (activeOrangeTheme ?: OrangeThemeDefaults.defaultTheme()).mode(darkTheme)
    }

    val selectedTheme = findThemeById(settings.themeId, settings.customThemes)
        ?: findPresetTheme(settings.themeId)
    val packageTokens = settings.customThemes.firstOrNull { it.id == settings.themeId }
        ?.packageTokens.takeUnless { settings.dynamicColor || activeOrangeTheme != null }

    val colorScheme = when {
        activeOrangeTheme != null -> orangeMode.scheme
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> {
            selectedTheme.getColorScheme(dark = darkTheme)
        }
    }
    val colorSchemeConverted = remember(darkTheme, amoledDarkMode, colorScheme) {
        if (darkTheme && amoledDarkMode) {
            colorScheme.copy(
                background = AMOLED_DARK_BACKGROUND,
                surface = AMOLED_DARK_BACKGROUND,
            )
        } else {
            colorScheme
        }
    }
    val extendColors = if (darkTheme) ExtendDarkColors else ExtendLightColors

    // 显式颜色覆盖只解析一次，主题包扩展 surface 也要遵守同样的优先级。
    val explicitPrimaryColor = settings.displaySetting.primaryColor?.toComposeColor()
    val explicitGlobalTextColor = settings.displaySetting.globalTextColor?.toComposeColor()

    // 颜色自定义覆盖
    val finalColorScheme = remember(
        colorSchemeConverted,
        explicitPrimaryColor,
        explicitGlobalTextColor,
        settings.displaySetting.interfaceSurfaceOpacity,
        settings.themeId,
    ) {
        var scheme = colorSchemeConverted
        explicitPrimaryColor?.let { primaryColor ->
            val luminance = 0.299f * primaryColor.red + 0.587f * primaryColor.green + 0.114f * primaryColor.blue
            val onPrimary = if (luminance > 0.5f) Color.Black else Color.White
            scheme = scheme.copy(
                primary = primaryColor,
                onPrimary = onPrimary,
            )
        }
        explicitGlobalTextColor?.let { textColor ->
            scheme = scheme.copy(
                onBackground = textColor,
                onSurface = textColor,
                onSurfaceVariant = textColor,
            )
        }
        val interfaceSurfaceAlpha =
            (settings.displaySetting.interfaceSurfaceOpacity / 100f).coerceIn(0f, 0.95f)
        // 直接覆盖容器 token 的 alpha，保留 RGB，避免与主题或组件已有 alpha 相乘。
        // background 保持不透明，使聊天页外层 Surface 能完整隔离导航根部的设置背景。
        scheme = scheme.copy(
            surface = scheme.surface.copy(alpha = interfaceSurfaceAlpha),
            surfaceBright = scheme.surfaceBright.copy(alpha = interfaceSurfaceAlpha),
            surfaceDim = scheme.surfaceDim.copy(alpha = interfaceSurfaceAlpha),
            surfaceContainerLowest = scheme.surfaceContainerLowest.copy(alpha = interfaceSurfaceAlpha),
            surfaceContainerLow = scheme.surfaceContainerLow.copy(alpha = interfaceSurfaceAlpha),
            surfaceContainer = scheme.surfaceContainer.copy(alpha = interfaceSurfaceAlpha),
            surfaceContainerHigh = scheme.surfaceContainerHigh.copy(alpha = interfaceSurfaceAlpha),
            surfaceContainerHighest = scheme.surfaceContainerHighest.copy(alpha = interfaceSurfaceAlpha),
            surfaceVariant = scheme.surfaceVariant.copy(alpha = interfaceSurfaceAlpha),
        )
        scheme
    }

    // 包主题额外 surface 角色：仅在实际由包配色驱动时存在，动态色/预设主题保持 null。
    // 全局文字色优先于 mutedText，避免用户显式文字覆盖被包覆盖。
    // v2 原生主题包生效时，这些共享 surface 角色直接来自 v2 extended token。
    val packageSurfaceTokens = remember(packageTokens, activeOrangeTheme, darkTheme, explicitGlobalTextColor) {
        if (activeOrangeTheme != null) {
            val extended = orangeMode.extended
            PackageSurfaceTokens(
                cardBackground = extended.cardBackground,
                cardBorder = extended.cardBorder,
                mutedText = explicitGlobalTextColor ?: extended.textSecondary,
                selected = extended.selected,
                shadow = extended.shadow,
            )
        } else {
            runCatching {
                packageTokens?.toPackageSurfaceTokens(
                    darkMode = darkTheme,
                    mutedTextOverride = explicitGlobalTextColor,
                )
            }.getOrNull()
        }
    }

    // v2 主题字体：主/次字体加载成功后驱动 Material Typography；未启用或加载失败保持静态 Typography。
    val orangeTypography = remember(activeOrangeTheme?.id, activeOrangeTheme?.typography) {
        if (activeOrangeTheme == null) Typography else buildOrangeTypography(activeOrangeTheme.typography)
    }
    val orangeShapes = remember(activeOrangeTheme, packageTokens) {
        when {
            activeOrangeTheme != null -> activeOrangeTheme.shapes.toShapes()
            packageTokens != null -> packageTokens.toShapes()
            else -> androidx.compose.material3.Shapes()
        }
    }

    val resolvedMaterialMode = when (settings.displaySetting.materialMode) {
        DisplayMaterialMode.FOLLOW_THEME -> {
            if (settings.themeId == "liquid_glass") DisplayMaterialMode.GLASS else DisplayMaterialMode.FLAT
        }
        else -> settings.displaySetting.materialMode
    }

    // 更新状态栏图标颜色（并应用 v2 主题的状态栏/导航栏颜色 token）。
    //
    // 说明：targetSdk 37 在 Android 15+ 上系统强制 edge-to-edge，状态栏/导航栏区域透明、
    // 由页面内容透出（window.statusBarColor 被系统忽略）；< Android 15 时下面的颜色真正生效。
    // 两种情况下图标明暗都按主题的浅/深色模式正确设置，保证可读性。
    val view = LocalView.current
    val statusBarColorArgb = orangeMode.extended.statusBar.toArgb()
    val navigationBarColorArgb = orangeMode.extended.navigationBar.toArgb()
    val hasOrangeTheme = activeOrangeTheme != null
    // v2 主题按 token 亮度决定图标明暗（允许浅色主题配深色状态栏等）；非 v2 保持上游的 !darkTheme。
    fun barLuminance(argb: Int): Float {
        val c = Color(argb)
        return 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    }
    val statusBarLightIcons = if (hasOrangeTheme) barLuminance(statusBarColorArgb) > 0.5f else !darkTheme
    val navigationBarLightIcons = if (hasOrangeTheme) barLuminance(navigationBarColorArgb) > 0.5f else !darkTheme
    // 上游在非 v2 路径不写 window.statusBarColor/navigationBarColor（由 enableEdgeToEdge/系统决定）；
    // 这里仅在 v2 生效时写入 token 颜色，并在退出 v2（切换回默认/旧主题）时把之前改过的窗口颜色恢复为透明。
    val orangeBarsApplied = remember { mutableStateOf(false) }
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = statusBarLightIcons
                isAppearanceLightNavigationBars = navigationBarLightIcons
            }
            @Suppress("DEPRECATION")
            run {
                if (hasOrangeTheme) {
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
        LocalDarkMode provides darkTheme,
        LocalMaterialMode provides resolvedMaterialMode,
        LocalPopupSurfaceOpacity provides settings.displaySetting.popupSurfaceOpacity,
        LocalPackageSurfaceTokens provides packageSurfaceTokens,
        LocalExtendColors provides extendColors,
        LocalOrangeThemeSpec provides activeOrangeTheme,
        LocalOrangeModeTokens provides if (activeOrangeTheme != null) orangeMode else null,
        LocalOverscrollFactory provides null
    ) {
        MaterialExpressiveTheme(
            colorScheme = finalColorScheme,
            typography = orangeTypography,
            shapes = orangeShapes,
            content = content,
            motionScheme = MotionScheme.expressive()
        )
    }
}

val MaterialTheme.extendColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendColors.current
