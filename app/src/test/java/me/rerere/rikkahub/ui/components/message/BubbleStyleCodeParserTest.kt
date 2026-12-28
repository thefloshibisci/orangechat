package me.rerere.rikkahub.ui.components.message

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntRect
import kotlinx.serialization.json.Json
import me.rerere.rikkahub.data.datastore.BubbleDecorationSetting
import me.rerere.rikkahub.data.datastore.BubbleImageRenderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleStyleCodeParserTest {
    @Test
    fun parsesCssDeclarationsCommentsAndAllCoreProperties() {
        val result = BubbleStyleCodeParser.parse(
            """
            /* bubble surface */
            .bubble {
              background: linear-gradient(135deg, #FFF5FA, #EAD9FF); // soft fill
              border: 2px dashed rgba(255,180,220,0.9);
              border-radius: 18px 18px 4px 18px;
              box-shadow: 0 4px 14px rgba(180, 140, 255, 0.45), 0 0 12px #7CF3FF;
              color: #352B46;
              padding: 12px 16px 12px 16px;
              opacity: 85%;
              image-mode: nine-slice;
              slice: 25% 30%;
            }
            """.trimIndent(),
        )
        val style = result.style
        assertTrue(result.hasOverrides)
        assertEquals(9, result.appliedPropertyCount)
        assertTrue(result.warnings.isEmpty())
        assertEquals(2, style.gradient?.colors?.size)
        assertEquals(135f, requireNotNull(style.gradient).angleDegrees, 0f)
        assertEquals(Color(1f, 180f / 255f, 220f / 255f, 0.9f), style.borderColor)
        assertEquals(BubbleBorderStyle.DASHED, style.borderStyle)
        assertEquals(18f, style.topStartRadiusDp)
        assertEquals(18f, style.topEndRadiusDp)
        assertEquals(4f, style.bottomEndRadiusDp)
        assertEquals(18f, style.bottomStartRadiusDp)
        assertEquals(2, style.shadows.size)
        assertEquals(0f, style.shadows.first().offsetXDp, 0f)
        assertEquals(4f, style.shadows.first().offsetYDp, 0f)
        assertEquals(14f, style.shadows.first().blurRadiusDp, 0f)
        assertEquals(Color(0xFF352B46), style.textColor)
        assertEquals(16f, style.paddingEndDp)
        assertEquals(0.85f, style.opacity)
        assertEquals(BubbleImageRenderMode.NINE_SLICE, style.imageMode)
        assertEquals(0.25f, style.sliceTop)
        assertEquals(0.30f, style.sliceRight)
        assertEquals(0.25f, style.sliceBottom)
        assertEquals(0.30f, style.sliceLeft)
    }

    @Test
    fun parsesJsonObjectsAndRgbColor() {
        val result = BubbleStyleCodeParser.parse(
            """
            {"background":"#FFEFF6","border":"2px dashed #CC99FF","border-radius":"16px","color":"rgb(10, 20, 30)"}
            """.trimIndent(),
        )
        assertTrue(result.warnings.isEmpty())
        assertEquals(Color(0xFFFFEFF6), result.style.backgroundColor)
        assertEquals(Color(0xFFCC99FF), result.style.borderColor)
        assertEquals(2f, result.style.borderWidthDp)
        assertEquals(16f, result.style.bottomStartRadiusDp)
        assertEquals(Color(10 / 255f, 20 / 255f, 30 / 255f), result.style.textColor)
    }

    @Test
    fun malformedPropertiesWarnButKeepValidOverridesAndNeverThrow() {
        val result = BubbleStyleCodeParser.parse(
            """
            .bubble {
              background: #FCE7F3;
              border-radius: nonsense;
              padding: -40px 14px;
              made-up: runThis();
              box-shadow: 0 0 16px rgba(bad);
            }
            """.trimIndent(),
        )
        assertTrue(result.hasOverrides)
        assertEquals(Color(0xFFFCE7F3), result.style.backgroundColor)
        assertEquals(2f, result.style.paddingTopDp)
        assertTrue(result.warnings.any { it.contains("border-radius") })
        assertTrue(result.warnings.any { it.contains("made-up") })
        assertTrue(result.warnings.any { it.contains("box-shadow") })
        assertTrue(BubbleStyleCodeParser.parse("{ definitely not json").warnings.isNotEmpty())
        assertFalse(BubbleStyleCodeParser.parse(" ").hasOverrides)
    }

    @Test
    fun editableCssRoundTripsSettingParameters() {
        val setting = BubbleDecorationSetting(
            imageMode = BubbleImageRenderMode.STRETCH,
            sliceLeft = 0.225f,
            sliceTop = 0.185f,
            sliceRight = 0.315f,
            sliceBottom = 0.275f,
            imageOpacity = 0.72f,
            contentPaddingStartDp = 17f,
            contentPaddingTopDp = 11f,
            contentPaddingEndDp = 21f,
            contentPaddingBottomDp = 9f,
            frameOutsetHorizontalDp = 3f,
            frameOutsetVerticalDp = 5f,
        )
        val result = BubbleStyleCodeParser.parse(toEditableCss(setting)).style
        assertEquals(setting.imageMode, result.imageMode)
        assertEquals(setting.sliceLeft, result.sliceLeft)
        assertEquals(setting.sliceTop, result.sliceTop)
        assertEquals(setting.sliceRight, result.sliceRight)
        assertEquals(setting.sliceBottom, result.sliceBottom)
        assertEquals(setting.imageOpacity, result.imageOpacity)
        assertEquals(setting.contentPaddingStartDp, result.paddingStartDp)
        assertEquals(setting.contentPaddingTopDp, result.paddingTopDp)
        assertEquals(setting.contentPaddingEndDp, result.paddingEndDp)
        assertEquals(setting.contentPaddingBottomDp, result.paddingBottomDp)
        assertEquals(setting.frameOutsetHorizontalDp, result.frameOutsetHorizontalDp)
        assertEquals(setting.frameOutsetVerticalDp, result.frameOutsetVerticalDp)
    }

    @Test
    fun parsesRadialAndDirectionalGradientsAndInsetGlow() {
        val directional = BubbleStyleCodeParser.parse("background: linear-gradient(to right, #FFF, #000);")
        assertEquals(90f, requireNotNull(directional.style.gradient).angleDegrees, 0f)
        val radial = BubbleStyleCodeParser.parse("background: radial-gradient(#FFF5FA, #EAD9FF);")
        assertTrue(radial.style.gradient?.radial == true)
        val glow = BubbleStyleCodeParser.parse("glow: inset 0 0 12px #7CF3FF;")
        assertTrue(glow.style.shadows.single().inset)
        assertEquals(12f, glow.style.shadows.single().blurRadiusDp, 0f)
    }

    @Test
    fun presetsAllParseAndNeonUsesGradientStroke() {
        assertEquals(5, BUBBLE_DECORATION_PRESETS.size)
        BUBBLE_DECORATION_PRESETS.forEach { preset ->
            val result = BubbleStyleCodeParser.parse(preset.code)
            assertTrue("${preset.name}: ${result.warnings}", result.warnings.isEmpty())
            assertTrue(result.hasOverrides)
        }
        val neon = BubbleStyleCodeParser.parse(BUBBLE_DECORATION_PRESETS.first().code)
        assertEquals(2, neon.style.borderGradient?.colors?.size)
    }

    @Test
    fun defaultsAreBackwardCompatibleAndNormalizeInvalidNumbers() {
        val defaults = Json.decodeFromString<BubbleDecorationSetting>("{}")
        assertEquals(BubbleDecorationSetting(), defaults)
        assertFalse(defaults.copy(enabled = true, imagePath = "  ").isActive())
        assertTrue(defaults.copy(enabled = true, customCode = "color: #FFF").isActive())
        assertTrue(defaults.copy(enabled = true, imagePath = "frame.png").isActive())
        assertFalse(defaults.copy(imagePath = "frame.png").isActive())
        val safe = defaults.copy(
            imageOpacity = Float.NaN, sliceBottom = Float.POSITIVE_INFINITY,
            sliceRight = -1f, contentPaddingTopDp = 60f, frameOutsetVerticalDp = 40f,
        ).normalized()
        assertEquals(defaults.copy(sliceRight = 0.05f, contentPaddingTopDp = 36f, frameOutsetVerticalDp = 16f), safe)
    }

    @Test
    fun parsesSeparatePropertiesAndRecoversFromBrokenFunctions() {
        val result = BubbleStyleCodeParser.parse(
            """
            .BUBBLE {
              background-color: #1234;
              BORDER-width: 1.5px; border-color: #888; border-style: dotted;
              border-radius: 15px 6px;
              opacity: NaN; background: linear-gradient(bad;
              color: #BB123456; padding: 12px 15px; border-image-slice: 0 30% 0.42 48%;
            }
            """.trimIndent(),
        )
        assertEquals(2, result.warnings.size)
        val style = result.style
        assertEquals(Color(0x11223344), style.backgroundColor)
        assertEquals(Color(0xFF888888), style.borderColor)
        assertEquals(Color(0xBB123456), style.textColor)
        assertEquals(1.5f, style.borderWidthDp)
        assertEquals(BubbleBorderStyle.DOTTED, style.borderStyle)
        assertEquals(15f, style.bottomEndRadiusDp)
        assertEquals(6f, style.bottomStartRadiusDp)
        assertEquals(0f, style.sliceTop)
        assertEquals(0.48f, style.sliceLeft)
        assertEquals(0.42f, style.sliceBottom)
        assertEquals(15f, style.paddingStartDp)
    }

    @Test
    fun malformedOrUnboundedValuesAreIgnored() {
        for (snippet in listOf(
            "background: linear-gradient(#111)", "color: rgba(1, 2, 3, NaN)", "border-radius: 1px 2px 3px",
            "padding: Infinity", "slice: bad", "{\"a\":" + "[".repeat(1000), "a".repeat(65_537),
            "background: url(https://example.com)", "glow: bad", "image-mode: bad",
        )) {
            val result = BubbleStyleCodeParser.parse(snippet)
            assertFalse(result.hasOverrides)
            assertTrue(result.warnings.isNotEmpty())
        }
    }

    @Test
    fun nineSlicePreservesCornersAndStretchesTheMiddle() {
        val normal = computeNineSliceGeometry(100, 80, 200, 140, 0.2f, 0.25f, 0.3f, 0.125f)
        assertEquals(IntRect(0, 0, 20, 20), normal.source[0])
        assertEquals(normal.source[0], normal.destination[0])
        assertEquals(IntRect(20, 0, 170, 20), normal.destination[1])
        assertEquals(IntRect(20, 20, 70, 70), normal.source[4])
        assertEquals(IntRect(20, 20, 170, 130), normal.destination[4])
        assertEquals(IntRect(170, 130, 200, 140), normal.destination[8])
    }

    @Test
    fun nineSliceScalesBothAxesWhenOnlyOneDimensionIsConstrained() {
        val narrow = computeNineSliceGeometry(100, 80, 20, 100, 0.3f, 0.3f, 0.3f, 0.3f)
        assertEquals(IntRect(0, 0, 10, 8), narrow.destination[0])
        assertEquals(IntRect(10, 8, 10, 92), narrow.destination[4])
        assertEquals(IntRect(10, 92, 20, 100), narrow.destination[8])
        val short = computeNineSliceGeometry(100, 80, 200, 24, 0.3f, 0.3f, 0.3f, 0.3f)
        assertEquals(IntRect(0, 0, 15, 12), short.destination[0])
        assertEquals(IntRect(185, 12, 200, 24), short.destination[8])
    }

    @Test
    fun nineSliceWithReferenceScaleKeepsIdenticalCornersAcrossShortAndTallBubbles() {
        val refScale = 168.0 / 700.0
        val shortBubble = computeNineSliceGeometry(1024, 700, 320, 156, 0.19f, 0.30f, 0.19f, 0.30f, maxCornerScale = refScale)
        val tallBubble = computeNineSliceGeometry(1024, 700, 820, 420, 0.19f, 0.30f, 0.19f, 0.30f, maxCornerScale = refScale)
        assertEquals(shortBubble.destination[0].width, tallBubble.destination[0].width)
        assertEquals(shortBubble.destination[0].height, tallBubble.destination[0].height)
        assertEquals(shortBubble.destination[8].width, tallBubble.destination[8].width)
        assertEquals(shortBubble.destination[8].height, tallBubble.destination[8].height)
        assertTrue("Short 1-line bubble still preserves stretchable center", shortBubble.destination[4].height > 0)
        assertTrue("Tall bubble stretches middle instead of inflating corners", tallBubble.destination[4].height > shortBubble.destination[4].height)
    }

    @Test
    fun nineSliceOddTinyAndZeroSizesDoNotOverlapOrLeaveGaps() {
        for (width in 0..21) for (height in 0..21) {
            val grid = computeNineSliceGeometry(8, 7, width, height, 0.48f, 0.48f, 0.48f, 0.48f)
            assertTrue(grid.source[4].width > 0 && grid.source[4].height > 0)
            val tiles = grid.destination
            assertEquals(9, tiles.size)
            assertEquals(width * height, tiles.sumOf { it.width * it.height })
            tiles.forEachIndexed { index, tile ->
                assertTrue(tile.width >= 0 && tile.height >= 0)
                assertTrue(tile.left >= 0 && tile.top >= 0 && tile.right <= width && tile.bottom <= height)
                if (index % 3 != 0) assertEquals(tiles[index - 1].right, tile.left)
                if (index >= 3) assertEquals(tiles[index - 3].bottom, tile.top)
            }
        }
    }

    @Test
    fun bubbleTextColorAutoContrastsWhenThemeTextMatchesLightDecoratedBubble() {
        val onLightImage = resolveReadableBubbleTextColor(
            explicitCssColor = null,
            fallbackTextColor = Color.White,
            fallbackColor = Color(0xFF2A2A2A),
            cssBackgroundColor = null,
            cssGradient = null,
            sampledBitmapBg = Color.White,
            surfaceBackdrop = Color.White,
            fillAlpha = 0f,
        )
        assertTrue("White text on white image must switch to dark ink", onLightImage.red < 0.3f && onLightImage.alpha == 1f)

        val explicit = resolveReadableBubbleTextColor(
            explicitCssColor = Color(0xFF4A2E39),
            fallbackTextColor = Color.White,
            fallbackColor = Color.Black,
            cssBackgroundColor = Color.White,
            cssGradient = null,
            sampledBitmapBg = null,
            surfaceBackdrop = Color.White,
            fillAlpha = 1f,
        )
        assertEquals(Color(0xFF4A2E39), explicit)
    }

    @Test
    fun avatarFrameClearanceReservesRoomForScaledFrame() {
        assertEquals(0f, avatarFrameVerticalClearance("", 1.5f, 0f, 36f).second.value, 0.001f)
        val (_, bottom) = avatarFrameVerticalClearance("/frame.png", 1.5f, 0f, 36f)
        // 70% of ((36 * 0.5 / 2) + 3) = 8.4 dp
        assertEquals(8.4f, bottom.value, 0.01f)
    }

    @Test
    fun mirrorBubbleStyleHorizontallyFlipsCornersPaddingShadowAndGradientAngle() {
        val style = BubbleStyleCodeParser.parse(BUBBLE_DECORATION_PRESETS[0].code).style
        val mirrored = mirrorBubbleStyleHorizontally(style)
        assertEquals(style.bottomEndRadiusDp, mirrored.bottomStartRadiusDp)
        assertEquals(style.bottomStartRadiusDp, mirrored.bottomEndRadiusDp)
        assertEquals(style.topEndRadiusDp, mirrored.topStartRadiusDp)
        assertEquals(style.topStartRadiusDp, mirrored.topEndRadiusDp)
        assertEquals(225f, mirrored.gradient!!.angleDegrees, 0.01f)
        assertEquals(225f, mirrored.borderGradient!!.angleDegrees, 0.01f)
    }
}
