package me.rerere.rikkahub.theme.orange

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.ui.theme.buildOrangeTypography
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 纯 JVM 回归（R4）：buildOrangeTypography 必须覆盖 scale、仅次字体、以及 Material3 的 15 个 Emphasized 样式。
 */
class OrangeThemeTypographyTest {
    private val base = Typography()

    @Test
    fun `no fonts and default scale keeps the static typography`() {
        assertEquals(base, buildOrangeTypography(OrangeTypographyTokens()))
    }

    @Test
    fun `scale applies without any font and covers emphasized styles`() {
        val t = buildOrangeTypography(OrangeTypographyTokens(scale = 1.5f))
        assertEquals(base.bodyMedium.fontSize.value * 1.5f, t.bodyMedium.fontSize.value, 0.01f)
        assertEquals(base.headlineSmall.fontSize.value * 1.5f, t.headlineSmall.fontSize.value, 0.01f)
        assertEquals(base.titleSmallEmphasized.fontSize.value * 1.5f, t.titleSmallEmphasized.fontSize.value, 0.01f)
        assertEquals(base.titleMediumEmphasized.fontSize.value * 1.5f, t.titleMediumEmphasized.fontSize.value, 0.01f)
        assertEquals(base.labelSmallEmphasized.fontSize.value * 1.5f, t.labelSmallEmphasized.fontSize.value, 0.01f)
        // 没有字体时保持系统默认 family，只缩放字号/行高
        assertEquals(base.bodyMedium.fontFamily, t.bodyMedium.fontFamily)
    }

    @Test
    fun `secondary-only font applies to labels and emphasized labels`() {
        val t = buildOrangeTypography(OrangeTypographyTokens(secondaryFamily = FontFamily.Serif))
        assertEquals(FontFamily.Serif, t.labelLarge.fontFamily)
        assertEquals(FontFamily.Serif, t.labelSmall.fontFamily)
        assertEquals(FontFamily.Serif, t.labelLargeEmphasized.fontFamily)
        assertEquals(FontFamily.Serif, t.labelSmallEmphasized.fontFamily)
        assertEquals(base.bodyMedium.fontFamily, t.bodyMedium.fontFamily)
        assertEquals(base.titleMediumEmphasized.fontFamily, t.titleMediumEmphasized.fontFamily)
    }

    @Test
    fun `main font drives body and emphasized title while labels fall back to main`() {
        val t = buildOrangeTypography(OrangeTypographyTokens(mainFamily = FontFamily.Monospace))
        assertEquals(FontFamily.Monospace, t.bodyLarge.fontFamily)
        assertEquals(FontFamily.Monospace, t.titleMediumEmphasized.fontFamily)
        assertEquals(FontFamily.Monospace, t.labelSmall.fontFamily)
        assertEquals(FontFamily.Monospace, t.labelSmallEmphasized.fontFamily)
    }
}
