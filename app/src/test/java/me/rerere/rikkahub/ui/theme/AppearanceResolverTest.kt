package me.rerere.rikkahub.ui.theme

import android.os.Build
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.theme.orange.OrangeThemeDefaults
import me.rerere.rikkahub.theme.packageio.ThemeShapeTokens
import me.rerere.rikkahub.theme.packageio.ThemeTokenSchema
import me.rerere.rikkahub.theme.packageio.ThemeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceResolverTest {

    private fun sampleV1PackageTokens(): ThemeTokens {
        val fill = ThemeTokenSchema.requiredNames.associateWith { "#FFECF8FF" }.toMutableMap().apply {
            this["cardBackground"] = "#FFD5ECFE"
            this["cardBorder"] = "#FF6282A6"
            this["mutedText"] = "#FF3B597C"
            this["selected"] = "#FFA3C4E2"
            this["shadow"] = "#33000000"
        }
        return ThemeTokens(
            schemaVersion = 1,
            id = "v1-demo",
            name = "V1 Demo",
            light = fill,
            dark = fill,
            shape = ThemeShapeTokens(cornerSmallDp = 6f, cornerMediumDp = 10f, cornerLargeDp = 18f),
        )
    }

    @Test
    fun dynamicColorOverridesV2ThemeWithoutLeakingExtendedTokens() {
        val v2Spec = OrangeThemeDefaults.defaultTheme().copy(id = "v2.pkg", name = "V2 Theme")
        val dynamicScheme = lightColorScheme(primary = Color(0xFF123456))
        val settings = Settings(dynamicColor = true, themeId = "liquid_glass")

        val resolved = resolveAppearance(
            settings = settings,
            colorMode = ColorMode.LIGHT,
            isSystemDark = false,
            amoledDarkMode = false,
            activeOrangeTheme = v2Spec,
            dynamicColorScheme = dynamicScheme,
            sdkInt = Build.VERSION_CODES.S,
            scrollCaptureInProgress = false,
        )

        assertEquals(ThemeSource.DYNAMIC_COLOR, resolved.themeSource)
        assertEquals(Color(0xFF123456), resolved.colorScheme.primary)
        assertNull("Dynamic color must not leak v2 spec", resolved.activeOrangeSpec)
        assertNull("Dynamic color must not leak v2 mode tokens", resolved.activeOrangeMode)
        assertNull("Dynamic color must not leak v2 package surface tokens", resolved.packageSurfaceTokens)
        assertNull("Dynamic color must not override system status bar color", resolved.statusBarColorArgb)
        assertEquals(DisplayMaterialMode.FLAT, resolved.materialMode)
    }

    @Test
    fun v2ThemeBeatsV1PackageAndPreset() {
        val v2Spec = OrangeThemeDefaults.defaultTheme().copy(id = "v2.pkg", name = "V2 Theme")
        val v1Custom = CustomTheme(id = "package:v1:demo", name = "V1", packageTokens = sampleV1PackageTokens())
        val settings = Settings(
            dynamicColor = false,
            themeId = v1Custom.id,
            customThemes = listOf(v1Custom),
        )

        val resolved = resolveAppearance(
            settings = settings,
            colorMode = ColorMode.DARK,
            isSystemDark = false,
            amoledDarkMode = false,
            activeOrangeTheme = v2Spec,
            dynamicColorScheme = null,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            scrollCaptureInProgress = false,
        )

        assertEquals(ThemeSource.ORANGE_V2, resolved.themeSource)
        assertTrue(resolved.darkTheme)
        assertEquals(v2Spec, resolved.activeOrangeSpec)
        assertNotNull(resolved.activeOrangeMode)
        assertNotNull(resolved.packageSurfaceTokens)
        assertNotNull(resolved.statusBarColorArgb)
        assertEquals(DisplayMaterialMode.FLAT, resolved.materialMode)
    }

    @Test
    fun legacyGlobalPrimaryAndTextColorOverridesAreIgnored() {
        val settings = Settings(
            dynamicColor = false,
            themeId = "sakura",
            displaySetting = DisplaySetting(
                primaryColor = 0xFF00FF00,
                globalTextColor = 0xFFFF0000,
            ),
        )
        val sakuraPrimary = findPresetTheme("sakura").getColorScheme(dark = false).primary

        val resolved = resolveAppearance(
            settings = settings,
            colorMode = ColorMode.LIGHT,
            isSystemDark = false,
            amoledDarkMode = false,
            activeOrangeTheme = null,
            dynamicColorScheme = null,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            scrollCaptureInProgress = false,
        )

        assertEquals(ThemeSource.PRESET, resolved.themeSource)
        assertEquals(sakuraPrimary, resolved.colorScheme.primary)
        assertTrue(resolved.colorScheme.onSurface != Color(0xFFFF0000))
    }

    @Test
    fun followThemeResolvesLiquidGlassPresetToGlassAndOthersToFlat() {
        val glassResolved = resolveMaterialMode(
            displaySetting = DisplaySetting(materialMode = DisplayMaterialMode.FOLLOW_THEME),
            themeId = "liquid_glass",
            themeSource = ThemeSource.PRESET,
        )
        val sakuraResolved = resolveMaterialMode(
            displaySetting = DisplaySetting(materialMode = DisplayMaterialMode.FOLLOW_THEME),
            themeId = "sakura",
            themeSource = ThemeSource.PRESET,
        )
        val v2Resolved = resolveMaterialMode(
            displaySetting = DisplaySetting(materialMode = DisplayMaterialMode.FOLLOW_THEME),
            themeId = "liquid_glass",
            themeSource = ThemeSource.ORANGE_V2,
        )

        assertEquals(DisplayMaterialMode.GLASS, glassResolved)
        assertEquals(DisplayMaterialMode.FLAT, sakuraResolved)
        assertEquals(DisplayMaterialMode.FLAT, v2Resolved)
    }

    @Test
    fun glassPolicyUnifiesLegacyBlurSwitchesAndVetoesScrollCaptureAndPreApi31() {
        val legacyEnableBlurOnly = DisplaySetting(
            enableBlurEffect = true,
            interfaceRealtimeRendering = false,
            chatBubbleRealtimeBlur = true,
        )
        val active = resolveGlassRenderPolicy(
            displaySetting = legacyEnableBlurOnly,
            materialMode = DisplayMaterialMode.GLASS,
            sdkInt = Build.VERSION_CODES.S,
            scrollCaptureInProgress = false,
        )
        assertTrue(active.unifiedLiveGlassEnabled)
        assertTrue(active.inputAndBarHazeEnabled)
        assertTrue(active.drawerLiveBlurEnabled)
        assertTrue(active.bubbleLiveBlurEnabled)
        assertTrue(active.sessionCapsuleHazeEnabled)
        assertTrue(active.shelfMenuHazeEnabled)

        val duringCapture = resolveGlassRenderPolicy(
            displaySetting = legacyEnableBlurOnly,
            materialMode = DisplayMaterialMode.GLASS,
            sdkInt = Build.VERSION_CODES.S,
            scrollCaptureInProgress = true,
        )
        assertFalse(duringCapture.liveBlurAvailable)
        assertFalse(duringCapture.inputAndBarHazeEnabled)
        assertFalse(duringCapture.drawerLiveBlurEnabled)
        assertFalse(duringCapture.bubbleLiveBlurEnabled)
        assertFalse(duringCapture.sessionCapsuleHazeEnabled)
        assertFalse(duringCapture.shelfMenuHazeEnabled)

        val preApi31 = resolveGlassRenderPolicy(
            displaySetting = legacyEnableBlurOnly,
            materialMode = DisplayMaterialMode.GLASS,
            sdkInt = Build.VERSION_CODES.R,
            scrollCaptureInProgress = false,
        )
        assertFalse(preApi31.liveBlurAvailable)
        assertFalse(preApi31.drawerLiveBlurEnabled)
        assertFalse(preApi31.sessionCapsuleHazeEnabled)
    }

    @Test
    fun opacityTokensLinkPopupsDrawerAndThinkingToCoreSlidersSafely() {
        val zeroInterface = resolveOpacityTokens(
            DisplaySetting(interfaceSurfaceOpacity = 0f, chatBubbleTransparency = 25f),
        )
        assertEquals(0f, zeroInterface.interfaceSurfaceAlpha, 0.001f)
        assertEquals(0.76f, zeroInterface.popupSurfaceAlpha, 0.001f)
        assertEquals(0.72f, zeroInterface.drawerSurfaceAlpha, 0.001f)
        assertEquals(0.65f, zeroInterface.drawerItemAlpha, 0.001f)
        assertEquals(0.75f, zeroInterface.chatBubbleAlpha, 0.001f)
        assertEquals(0.75f, zeroInterface.thinkingChainAlpha, 0.001f)

        val maxInterface = resolveOpacityTokens(
            DisplaySetting(interfaceSurfaceOpacity = 95f, chatBubbleTransparency = 0f),
        )
        assertEquals(0.95f, maxInterface.interfaceSurfaceAlpha, 0.001f)
        assertEquals(0.98f, maxInterface.popupSurfaceAlpha, 0.001f)
        assertEquals(1f, maxInterface.drawerSurfaceAlpha, 0.001f)
        assertEquals(1f, maxInterface.drawerItemAlpha, 0.001f)
        assertEquals(1f, maxInterface.chatBubbleAlpha, 0.001f)
        assertEquals(1f, maxInterface.thinkingChainAlpha, 0.001f)
    }

    @Test
    fun amoledDarkModeOnlyAppliesInDarkTheme() {
        val darkResolved = resolveAppearance(
            settings = Settings(dynamicColor = false, themeId = "sakura"),
            colorMode = ColorMode.DARK,
            isSystemDark = false,
            amoledDarkMode = true,
            activeOrangeTheme = null,
            dynamicColorScheme = null,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            scrollCaptureInProgress = false,
        )
        assertEquals(Color.Black, darkResolved.colorScheme.background)
        assertEquals(0f, darkResolved.colorScheme.surface.red, 0.001f)

        val lightResolved = resolveAppearance(
            settings = Settings(dynamicColor = false, themeId = "sakura"),
            colorMode = ColorMode.LIGHT,
            isSystemDark = true,
            amoledDarkMode = true,
            activeOrangeTheme = null,
            dynamicColorScheme = null,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            scrollCaptureInProgress = false,
        )
        assertFalse(lightResolved.darkTheme)
        assertTrue(lightResolved.colorScheme.background != Color.Black)
    }

    @Test
    fun legacySerializedDisplaySettingsDeserializeCleanlyAndMapThroughResolver() {
        val legacyJson = """
            {
              "enableBlurEffect": true,
              "interfaceRealtimeRendering": false,
              "interfaceSurfaceOpacity": 70.0,
              "popupSurfaceOpacity": 65.0,
              "drawerSurfaceOpacity": 80.0,
              "drawerItemAlpha": 0.5,
              "chatBubbleTransparency": 20.0,
              "thinkingChainTransparency": 40.0,
              "primaryColor": 4278255360,
              "globalTextColor": 4294901760,
              "userBubbleImagePath": "/old/user.png",
              "assistantBubbleImagePath": "/old/ai.png",
              "bubbleImageOverlayEnabled": true
            }
        """.trimIndent()
        val decoded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString<DisplaySetting>(legacyJson)
        val resolved = resolveAppearance(
            settings = Settings(themeId = "liquid_glass", displaySetting = decoded),
            colorMode = ColorMode.LIGHT,
            isSystemDark = false,
            amoledDarkMode = false,
            activeOrangeTheme = null,
            dynamicColorScheme = null,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            scrollCaptureInProgress = false,
        )

        assertEquals(DisplayMaterialMode.GLASS, resolved.materialMode)
        assertTrue(resolved.glassPolicy.inputAndBarHazeEnabled)
        assertTrue(resolved.glassPolicy.drawerLiveBlurEnabled)
        assertEquals(0.80f, resolved.opacity.chatBubbleAlpha, 0.001f)
        assertEquals(0.80f, resolved.opacity.thinkingChainAlpha, 0.001f)
        assertTrue("Popup opacity stays readable even with legacy low values", resolved.opacity.popupSurfaceAlpha >= 0.76f)
    }

    @Test
    fun wallpaperSeedExtractionPicksBlueFromBlueSkyAndCloudsWallpaper() {
        // 70% light sky blue + 30% white clouds -> seed must stay in blue hue family, never pink.
        val pixels = IntArray(100) { idx ->
            if (idx < 30) 0xFFF5F8FC.toInt() else 0xFF7CB7EA.toInt()
        }
        val seed = extractDynamicSeedColorFromPixels(pixels)
        assertNotNull(seed)
        val hct = hct.Hct.fromInt(seed!!)
        assertTrue("Expected blue hue (190..265), got ${hct.hue}", hct.hue in 190.0..265.0)
    }
}
