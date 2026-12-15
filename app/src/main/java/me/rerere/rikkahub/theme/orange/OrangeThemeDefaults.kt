/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.theme.orange

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import me.rerere.rikkahub.theme.packageio.ThemeShapeTokens
import me.rerere.rikkahub.ui.theme.AtomOneDarkPalette
import me.rerere.rikkahub.ui.theme.AtomOneLightPalette
import me.rerere.rikkahub.ui.theme.presets.SakuraThemePreset
import me.rerere.highlight.HighlightTextColorPalette

/**
 * 内置默认主题：完全内置，不依赖任何 ZIP。
 *
 * 基准色板取应用原本的默认预设（Sakura 浅/深色），其余 token 取当前各组件实际使用的
 * Material 角色 / `DisplaySetting` 默认值（气泡圆角 16dp、透明度 1.0、无边框无阴影、
 * 代码块使用 Atom One 调色板等）。这样"没有安装任何主题包"时应用外观与改造前一致。
 */
object OrangeThemeDefaults {
    const val DEFAULT_NAME = "默认主题（樱花）"

    fun defaultTheme(): OrangeThemeSpec = OrangeThemeSpec(
        id = OrangeThemeSpec.DEFAULT_THEME_ID,
        name = DEFAULT_NAME,
        author = "OrangeChat",
        version = "1.0.0",
        description = "原生内置默认主题（Sakura 预设色板），不依赖任何主题包。",
        previewPath = null,
        appearance = OrangeThemeAppearance.AUTO,
        light = mode(SakuraThemePreset.standardLight, dark = false),
        dark = mode(SakuraThemePreset.standardDark, dark = true),
        typography = OrangeTypographyTokens(),
        shapes = ThemeShapeTokens(),
        illustrations = OrangeIllustrationTokens(),
        warnings = emptyList(),
        source = OrangeThemeSource.DEFAULT,
        directory = null,
    )

    fun mode(scheme: ColorScheme, dark: Boolean): OrangeModeTokens = OrangeModeTokens(
        dark = dark,
        scheme = scheme,
        extended = extended(scheme),
        bubbles = OrangeBubblesTokens(
            user = OrangeBubbleStyle(
                background = scheme.secondaryContainer,
                text = scheme.onSecondaryContainer,
                border = Color.Transparent,
                borderWidthDp = 0f,
                shadow = OrangeShadowTokens(Color.Black.copy(alpha = 0.16f), 0f),
                cornerRadiusDp = 16f,
                opacity = 1f,
            ),
            assistant = OrangeBubbleStyle(
                background = scheme.surfaceContainerHigh,
                text = scheme.onSurface,
                border = Color.Transparent,
                borderWidthDp = 0f,
                shadow = OrangeShadowTokens(Color.Black.copy(alpha = 0.14f), 0f),
                cornerRadiusDp = 16f,
                opacity = 1f,
            ),
        ),
        reasoning = OrangeReasoningTokens(
            background = scheme.surfaceContainer,
            text = scheme.onSurfaceVariant,
            title = scheme.onSurfaceVariant,
            collapsedBackground = scheme.surfaceContainer,
            expandedBackground = scheme.surfaceContainer,
            border = scheme.outlineVariant,
            cornerRadiusDp = 12f,
            opacity = 1f,
        ),
        code = OrangeCodeTokens(
            background = scheme.surfaceContainerHigh,
            text = scheme.onSurface,
            border = scheme.outlineVariant,
            headerBackground = scheme.surfaceContainerHighest,
            syntax = syntax(if (dark) AtomOneDarkPalette else AtomOneLightPalette),
        ),
        quote = OrangeQuoteTokens(
            background = scheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f),
            border = scheme.primary.copy(alpha = 0.55f),
            text = scheme.onSurface.copy(alpha = 0.72f),
        ),
        toolCall = OrangeToolCallTokens(
            background = scheme.surfaceContainerLow,
            text = scheme.onSurface,
            border = scheme.outlineVariant,
            running = scheme.primary,
            success = Color(0xFF2E7D32),
            error = scheme.error,
        ),
        special = OrangeSpecialTokens(
            text = scheme.onSurface,
            background = scheme.surfaceContainerHigh,
            border = scheme.outlineVariant,
        ),
        chatBackground = OrangeChatBackgroundTokens(
            color = null,
            imagePath = null,
            scale = OrangeBackgroundScale.CROP,
            alignment = OrangeBackgroundAlignment.CENTER,
            opacity = 1f,
            overlayColor = null,
            blurRadiusDp = 0f,
        ),
    )

    private fun extended(scheme: ColorScheme) = OrangeExtendedTokens(
        cardBackground = scheme.surfaceContainer,
        cardBorder = scheme.outlineVariant,
        menuBackground = scheme.surfaceContainerHigh,
        dialogBackground = scheme.surfaceContainerHigh,
        inputBackground = scheme.surfaceContainerHigh,
        inputBorder = scheme.outlineVariant,
        divider = scheme.outlineVariant,
        shadow = Color.Black.copy(alpha = 0.18f),
        selected = scheme.secondaryContainer,
        statusBar = scheme.background,
        navigationBar = scheme.background,
        textPrimary = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        textPlaceholder = scheme.onSurfaceVariant.copy(alpha = 0.62f),
        inputText = scheme.onSurface,
        timestampText = scheme.onSurface.copy(alpha = 0.55f),
        specialText = scheme.primary,
    )

    fun syntax(palette: HighlightTextColorPalette): OrangeSyntaxTokens = OrangeSyntaxTokens(
        keyword = palette.keyword,
        string = palette.string,
        number = palette.number,
        comment = palette.comment,
        function = palette.function,
        operator = palette.operator,
        punctuation = palette.punctuation,
        className = palette.className,
        property = palette.property,
        boolean = palette.boolean,
        variable = palette.variable,
        tag = palette.tag,
        attrName = palette.attrName,
        attrValue = palette.attrValue,
        fallback = palette.fallback,
    )

    fun syntaxPalette(tokens: OrangeSyntaxTokens): HighlightTextColorPalette = HighlightTextColorPalette(
        keyword = tokens.keyword,
        string = tokens.string,
        number = tokens.number,
        comment = tokens.comment,
        function = tokens.function,
        operator = tokens.operator,
        punctuation = tokens.punctuation,
        className = tokens.className,
        property = tokens.property,
        boolean = tokens.boolean,
        variable = tokens.variable,
        tag = tokens.tag,
        attrName = tokens.attrName,
        attrValue = tokens.attrValue,
        fallback = tokens.fallback,
    )
}
