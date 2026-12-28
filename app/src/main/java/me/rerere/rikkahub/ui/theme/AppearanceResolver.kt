/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.theme.orange.OrangeModeTokens
import me.rerere.rikkahub.theme.orange.OrangeThemeDefaults
import me.rerere.rikkahub.theme.orange.OrangeThemeSpec

enum class ThemeSource {
    DYNAMIC_COLOR,
    ORANGE_V2,
    PACKAGE_V1,
    CUSTOM_HCT,
    PRESET,
}

@Immutable
data class GlassRenderPolicy(
    val liveBlurAvailable: Boolean,
    val unifiedLiveGlassEnabled: Boolean,
    val inputAndBarHazeEnabled: Boolean,
    val drawerLiveBlurEnabled: Boolean,
    val bubbleLiveBlurEnabled: Boolean,
    val sessionCapsuleHazeEnabled: Boolean,
    val shelfMenuHazeEnabled: Boolean,
    val blurRadiusDp: Float,
)

@Immutable
data class ResolvedOpacityTokens(
    val interfaceSurfaceAlpha: Float,
    val popupSurfaceAlpha: Float,
    val drawerSurfaceAlpha: Float,
    val drawerItemAlpha: Float,
    val chatBubbleAlpha: Float,
    val thinkingChainAlpha: Float,
)

@Immutable
data class ResolvedAppearance(
    val themeSource: ThemeSource,
    val darkTheme: Boolean,
    val colorScheme: ColorScheme,
    val packageSurfaceTokens: PackageSurfaceTokens?,
    val activeOrangeSpec: OrangeThemeSpec?,
    val activeOrangeMode: OrangeModeTokens?,
    val typography: Typography,
    val shapes: Shapes,
    val materialMode: DisplayMaterialMode,
    val opacity: ResolvedOpacityTokens,
    val glassPolicy: GlassRenderPolicy,
    val statusBarColorArgb: Int?,
    val navigationBarColorArgb: Int?,
    val statusBarLightIcons: Boolean,
    val navigationBarLightIcons: Boolean,
)

val LocalResolvedAppearance = compositionLocalOf<ResolvedAppearance?> { null }

private val AMOLED_DARK_BACKGROUND_COLOR = Color(0xFF000000)

/**
 * Pure opacity derivation (2A simplified model):
 * - Core slider 1: [DisplaySetting.interfaceSurfaceOpacity] (0..95%) drives interface surfaces and
 *   proportionally scales popup, drawer panel, and drawer item opacity within safe readable bounds.
 * - Core slider 2: [DisplaySetting.chatBubbleTransparency] (stored as 0..100% transparency for
 *   backup compatibility; UI presents as 0..100% opacity) drives both chat bubbles and thinking chains.
 */
fun resolveOpacityTokens(displaySetting: DisplaySetting): ResolvedOpacityTokens {
    val interfaceAlpha = (displaySetting.interfaceSurfaceOpacity / 100f).coerceIn(0f, 0.95f)
    val ratio = (interfaceAlpha / 0.95f).coerceIn(0f, 1f)
    val popupAlpha = (0.76f + 0.22f * ratio).coerceIn(0.76f, 0.98f)
    val drawerSurfaceAlpha = (0.72f + 0.28f * ratio).coerceIn(0.72f, 1f)
    val drawerItemAlpha = (0.65f + 0.35f * ratio).coerceIn(0.65f, 1f)
    val bubbleAlpha = (1f - displaySetting.chatBubbleTransparency / 100f).coerceIn(0f, 1f)
    return ResolvedOpacityTokens(
        interfaceSurfaceAlpha = interfaceAlpha,
        popupSurfaceAlpha = popupAlpha,
        drawerSurfaceAlpha = drawerSurfaceAlpha,
        drawerItemAlpha = drawerItemAlpha,
        chatBubbleAlpha = bubbleAlpha,
        thinkingChainAlpha = bubbleAlpha,
    )
}

/**
 * Pure material-mode resolution. Never returns [DisplayMaterialMode.FOLLOW_THEME].
 */
fun resolveMaterialMode(
    displaySetting: DisplaySetting,
    themeId: String,
    themeSource: ThemeSource,
): DisplayMaterialMode = when (displaySetting.materialMode) {
    DisplayMaterialMode.FOLLOW_THEME -> {
        if (themeSource == ThemeSource.PRESET && themeId == "liquid_glass") {
            DisplayMaterialMode.GLASS
        } else {
            DisplayMaterialMode.FLAT
        }
    }
    DisplayMaterialMode.FLAT -> DisplayMaterialMode.FLAT
    DisplayMaterialMode.TRANSLUCENT -> DisplayMaterialMode.TRANSLUCENT
    DisplayMaterialMode.GLASS -> DisplayMaterialMode.GLASS
}

/**
 * Pure glass & live-blur gate.
 * - Unifies the legacy dual switches ([DisplaySetting.interfaceRealtimeRendering] and
 *   [DisplaySetting.enableBlurEffect]) so either being enabled activates live glass.
 * - Enforces Android 12+ (API 31) and scroll-capture veto uniformly across all surfaces.
 */
fun resolveGlassRenderPolicy(
    displaySetting: DisplaySetting,
    materialMode: DisplayMaterialMode,
    sdkInt: Int,
    scrollCaptureInProgress: Boolean,
): GlassRenderPolicy {
    val liveBlurAvailable = sdkInt >= Build.VERSION_CODES.S && !scrollCaptureInProgress
    val unifiedLiveGlassEnabled =
        displaySetting.interfaceRealtimeRendering || displaySetting.enableBlurEffect
    val liveGlassActive =
        liveBlurAvailable && materialMode == DisplayMaterialMode.GLASS && unifiedLiveGlassEnabled
    return GlassRenderPolicy(
        liveBlurAvailable = liveBlurAvailable,
        unifiedLiveGlassEnabled = unifiedLiveGlassEnabled,
        inputAndBarHazeEnabled = liveGlassActive,
        drawerLiveBlurEnabled = liveGlassActive,
        bubbleLiveBlurEnabled = liveGlassActive && displaySetting.chatBubbleRealtimeBlur,
        sessionCapsuleHazeEnabled = liveBlurAvailable,
        shelfMenuHazeEnabled = liveBlurAvailable,
        blurRadiusDp = displaySetting.interfaceBlurRadius.coerceIn(3f, 20f),
    )
}

/**
 * Single source of truth for resolving WatermelonChat's visual appearance.
 *
 * Strict theme-source precedence (mutually exclusive — lower sources never leak extended tokens):
 *   1. [ThemeSource.DYNAMIC_COLOR] (settings.dynamicColor && sdkInt >= 31 && dynamicColorScheme != null)
 *   2. [ThemeSource.ORANGE_V2]     (activeOrangeTheme != null)
 *   3. [ThemeSource.PACKAGE_V1]    (selected CustomTheme with packageTokens != null)
 *   4. [ThemeSource.CUSTOM_HCT]    (selected CustomTheme without packageTokens)
 *   5. [ThemeSource.PRESET]        (built-in PresetTheme, fallback Sakura)
 *
 * Legacy global single-point overrides (`primaryColor`, `globalTextColor`) are intentionally not
 * applied so the active theme palette remains coherent.
 */
fun resolveAppearance(
    settings: Settings,
    colorMode: ColorMode,
    isSystemDark: Boolean,
    amoledDarkMode: Boolean,
    activeOrangeTheme: OrangeThemeSpec?,
    dynamicColorScheme: ColorScheme?,
    sdkInt: Int,
    scrollCaptureInProgress: Boolean,
): ResolvedAppearance {
    val darkTheme = when (colorMode) {
        ColorMode.SYSTEM -> isSystemDark
        ColorMode.LIGHT -> false
        ColorMode.DARK -> true
    }

    val dynamicColorActive =
        settings.dynamicColor && sdkInt >= Build.VERSION_CODES.S && dynamicColorScheme != null
    val selectedCustomTheme = settings.customThemes.firstOrNull { it.id == settings.themeId }
    val selectedPackageTokens = selectedCustomTheme?.packageTokens

    val themeSource = when {
        dynamicColorActive -> ThemeSource.DYNAMIC_COLOR
        activeOrangeTheme != null -> ThemeSource.ORANGE_V2
        selectedPackageTokens != null -> ThemeSource.PACKAGE_V1
        selectedCustomTheme != null -> ThemeSource.CUSTOM_HCT
        else -> ThemeSource.PRESET
    }

    val effectiveOrangeSpec = if (themeSource == ThemeSource.ORANGE_V2) activeOrangeTheme else null
    val effectiveOrangeMode = effectiveOrangeSpec?.mode(darkTheme)

    val baseScheme = when (themeSource) {
        ThemeSource.DYNAMIC_COLOR -> dynamicColorScheme!!
        ThemeSource.ORANGE_V2 -> effectiveOrangeMode!!.scheme
        ThemeSource.PACKAGE_V1 -> selectedCustomTheme!!.generateColorScheme(dark = darkTheme)
        ThemeSource.CUSTOM_HCT -> selectedCustomTheme!!.generateColorScheme(dark = darkTheme)
        ThemeSource.PRESET -> findPresetTheme(settings.themeId).getColorScheme(dark = darkTheme)
    }

    val amoledScheme = if (darkTheme && amoledDarkMode) {
        baseScheme.copy(
            background = AMOLED_DARK_BACKGROUND_COLOR,
            surface = AMOLED_DARK_BACKGROUND_COLOR,
        )
    } else {
        baseScheme
    }

    val opacity = resolveOpacityTokens(settings.displaySetting)
    val surfaceAlpha = opacity.interfaceSurfaceAlpha
    val finalScheme = amoledScheme.copy(
        surface = amoledScheme.surface.copy(alpha = surfaceAlpha),
        surfaceBright = amoledScheme.surfaceBright.copy(alpha = surfaceAlpha),
        surfaceDim = amoledScheme.surfaceDim.copy(alpha = surfaceAlpha),
        surfaceContainerLowest = amoledScheme.surfaceContainerLowest.copy(alpha = surfaceAlpha),
        surfaceContainerLow = amoledScheme.surfaceContainerLow.copy(alpha = surfaceAlpha),
        surfaceContainer = amoledScheme.surfaceContainer.copy(alpha = surfaceAlpha),
        surfaceContainerHigh = amoledScheme.surfaceContainerHigh.copy(alpha = surfaceAlpha),
        surfaceContainerHighest = amoledScheme.surfaceContainerHighest.copy(alpha = surfaceAlpha),
        surfaceVariant = amoledScheme.surfaceVariant.copy(alpha = surfaceAlpha),
    )

    val packageSurfaceTokens = when (themeSource) {
        ThemeSource.ORANGE_V2 -> {
            val extended = effectiveOrangeMode!!.extended
            PackageSurfaceTokens(
                cardBackground = extended.cardBackground,
                cardBorder = extended.cardBorder,
                mutedText = extended.textSecondary,
                selected = extended.selected,
                shadow = extended.shadow,
            )
        }
        ThemeSource.PACKAGE_V1 -> runCatching {
            selectedPackageTokens?.toPackageSurfaceTokens(darkMode = darkTheme)
        }.getOrNull()
        else -> null
    }

    val typography = when (themeSource) {
        ThemeSource.ORANGE_V2 -> buildOrangeTypography(effectiveOrangeSpec!!.typography)
        else -> Typography
    }

    val shapes = when (themeSource) {
        ThemeSource.ORANGE_V2 -> effectiveOrangeSpec!!.shapes.toShapes()
        ThemeSource.PACKAGE_V1 -> selectedPackageTokens!!.toShapes()
        else -> Shapes()
    }

    val materialMode = resolveMaterialMode(
        displaySetting = settings.displaySetting,
        themeId = settings.themeId,
        themeSource = themeSource,
    )

    val glassPolicy = resolveGlassRenderPolicy(
        displaySetting = settings.displaySetting,
        materialMode = materialMode,
        sdkInt = sdkInt,
        scrollCaptureInProgress = scrollCaptureInProgress,
    )

    val statusBarArgb = effectiveOrangeMode?.extended?.statusBar?.toArgb()
    val navigationBarArgb = effectiveOrangeMode?.extended?.navigationBar?.toArgb()
    val statusBarLightIcons = if (statusBarArgb != null) barLuminance(statusBarArgb) > 0.5f else !darkTheme
    val navigationBarLightIcons = if (navigationBarArgb != null) barLuminance(navigationBarArgb) > 0.5f else !darkTheme

    return ResolvedAppearance(
        themeSource = themeSource,
        darkTheme = darkTheme,
        colorScheme = finalScheme,
        packageSurfaceTokens = packageSurfaceTokens,
        activeOrangeSpec = effectiveOrangeSpec,
        activeOrangeMode = effectiveOrangeMode,
        typography = typography,
        shapes = shapes,
        materialMode = materialMode,
        opacity = opacity,
        glassPolicy = glassPolicy,
        statusBarColorArgb = statusBarArgb,
        navigationBarColorArgb = navigationBarArgb,
        statusBarLightIcons = statusBarLightIcons,
        navigationBarLightIcons = navigationBarLightIcons,
    )
}

private fun barLuminance(argb: Int): Float {
    val c = Color(argb)
    return 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
}

@Composable
@ReadOnlyComposable
fun currentGlassRenderPolicy(
    displaySetting: DisplaySetting,
    materialMode: DisplayMaterialMode = LocalMaterialMode.current,
): GlassRenderPolicy {
    val resolved = LocalResolvedAppearance.current
    if (resolved != null) return resolved.glassPolicy
    return resolveGlassRenderPolicy(
        displaySetting = displaySetting,
        materialMode = materialMode,
        sdkInt = Build.VERSION.SDK_INT,
        scrollCaptureInProgress = LocalScrollCaptureInProgress.current,
    )
}

@Composable
@ReadOnlyComposable
fun currentOpacityTokens(displaySetting: DisplaySetting): ResolvedOpacityTokens {
    return LocalResolvedAppearance.current?.opacity ?: resolveOpacityTokens(displaySetting)
}
