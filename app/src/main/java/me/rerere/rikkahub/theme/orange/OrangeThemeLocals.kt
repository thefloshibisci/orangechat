/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.isSpecified
import me.rerere.rikkahub.theme.orange.OrangeModeTokens
import me.rerere.rikkahub.theme.orange.OrangeThemeSpec
import me.rerere.rikkahub.theme.orange.OrangeTypographyTokens

/**
 * 当前生效的 v2 主题（`OrangeChatTheme.zip`）。
 *
 *  - [LocalOrangeThemeSpec]：完整 spec；未启用 v2 主题包时为 null（旧主题逻辑原样工作）。
 *  - [LocalOrangeModeTokens]：**当前浅/深色模式**下已解析的完整 token；仅在 v2 主题包生效时
 *    由 `RikkahubTheme` 提供，未启用 v2 时为 null —— 所有组件都以 null 表示"走原有 Material/
 *    旧主题回退"，因此不要在未启用主题包时依赖这里取到默认 spec 的 token。
 *
 * 约定：当 v2 主题包生效时，`Theme.kt` 用 v2 的 scheme / typography / shapes 驱动
 * `MaterialTheme`；组件里凡是需要 Material 无槽位的样式（气泡、思考链、代码块、引用、
 * 工具区、聊天背景、插画等）都读 [LocalOrangeModeTokens]，为 null 时保持改造前逻辑。
 */
val LocalOrangeThemeSpec = compositionLocalOf<OrangeThemeSpec?> { null }
val LocalOrangeModeTokens = compositionLocalOf<OrangeModeTokens?> { null }

/** 便捷读取当前模式的 v2 token（未启用 v2 主题包或未在 `RikkahubTheme` 内时为 null → 组件保留原有回退）。 */
val orangeModeTokens: OrangeModeTokens?
    @Composable
    @ReadOnlyComposable
    get() = LocalOrangeModeTokens.current

/**
 * 由主题字体/字号 token 构建 Material `Typography`：
 *  - 主字体（mainFont）→ display / headline / title / body 全部正文类样式；
 *  - 次字体（secondaryFont）→ label 类样式（按钮、标签、时间戳等小字），未提供时跟随主字体；
 *  - 只有次字体没有主字体时：label 用次字体，正文保留系统默认字体；
 *  - `scale`（0.5–2.0）对 16 个文本样式独立生效，**不依赖**字体是否存在；
 *  - 主/次字体都未加载且 scale=1 → 原样返回静态 [Typography]。
 */
fun buildOrangeTypography(tokens: OrangeTypographyTokens): Typography {
    val main = tokens.mainFamily
    val secondary = tokens.secondaryFamily
    val scale = tokens.scale.coerceIn(0.5f, 2.0f)
    if (main == null && secondary == null && scale == 1f) return Typography()
    val base = Typography()
    fun TextStyle.tuned(family: FontFamily?): TextStyle {
        var style = this
        if (family != null) style = style.copy(fontFamily = family)
        if (scale != 1f) {
            style = style.copy(
                fontSize = if (style.fontSize.isSpecified) style.fontSize * scale else style.fontSize,
                lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * scale else style.lineHeight,
            )
        }
        return style
    }
    val secondaryFamily = secondary ?: main
    return Typography(
        displayLarge = base.displayLarge.tuned(main),
        displayMedium = base.displayMedium.tuned(main),
        displaySmall = base.displaySmall.tuned(main),
        headlineLarge = base.headlineLarge.tuned(main),
        headlineMedium = base.headlineMedium.tuned(main),
        headlineSmall = base.headlineSmall.tuned(main),
        titleLarge = base.titleLarge.tuned(main),
        titleMedium = base.titleMedium.tuned(main),
        titleSmall = base.titleSmall.tuned(main),
        bodyLarge = base.bodyLarge.tuned(main),
        bodyMedium = base.bodyMedium.tuned(main),
        bodySmall = base.bodySmall.tuned(main),
        labelLarge = base.labelLarge.tuned(secondaryFamily),
        labelMedium = base.labelMedium.tuned(secondaryFamily),
        labelSmall = base.labelSmall.tuned(secondaryFamily),
        // Material3 1.5 的 Emphasized 变体（App 的 titleSmallEmphasized/titleMediumEmphasized 等在用）；
        // 不映射的话会混入系统默认字体/字号，破坏整套主题字体一致性。
        displayLargeEmphasized = base.displayLargeEmphasized.tuned(main),
        displayMediumEmphasized = base.displayMediumEmphasized.tuned(main),
        displaySmallEmphasized = base.displaySmallEmphasized.tuned(main),
        headlineLargeEmphasized = base.headlineLargeEmphasized.tuned(main),
        headlineMediumEmphasized = base.headlineMediumEmphasized.tuned(main),
        headlineSmallEmphasized = base.headlineSmallEmphasized.tuned(main),
        titleLargeEmphasized = base.titleLargeEmphasized.tuned(main),
        titleMediumEmphasized = base.titleMediumEmphasized.tuned(main),
        titleSmallEmphasized = base.titleSmallEmphasized.tuned(main),
        bodyLargeEmphasized = base.bodyLargeEmphasized.tuned(main),
        bodyMediumEmphasized = base.bodyMediumEmphasized.tuned(main),
        bodySmallEmphasized = base.bodySmallEmphasized.tuned(main),
        labelLargeEmphasized = base.labelLargeEmphasized.tuned(secondaryFamily),
        labelMediumEmphasized = base.labelMediumEmphasized.tuned(secondaryFamily),
        labelSmallEmphasized = base.labelSmallEmphasized.tuned(secondaryFamily),
    )
}
