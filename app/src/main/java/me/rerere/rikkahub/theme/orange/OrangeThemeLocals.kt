/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.ReadOnlyComposable
import me.rerere.rikkahub.theme.orange.OrangeModeTokens
import me.rerere.rikkahub.theme.orange.OrangeThemeSpec
import me.rerere.rikkahub.theme.orange.OrangeTypographyTokens

/**
 * 当前生效的 v2 主题（`OrangeChatTheme.zip`）。
 *
 *  - [LocalOrangeThemeSpec]：完整 spec；未启用 v2 主题包时为 null（旧主题逻辑原样工作）。
 *  - [LocalOrangeModeTokens]：**当前浅/深色模式**下已解析的完整 token；`RikkahubTheme` 始终
 *    提供（未启用 v2 时是内置默认 spec 的 token），因此 UI 组件可直接读取并据此绘制。
 *
 * 约定：当 v2 主题包生效时，`Theme.kt` 用 v2 的 scheme / typography / shapes 驱动
 * `MaterialTheme`；组件里凡是需要 Material 无槽位的样式（气泡、思考链、代码块、引用、
 * 工具区、聊天背景、插画等）都读 [LocalOrangeModeTokens] 并按其值绘制。
 * 未启用 v2 主题包时这些 token 等于内置默认值 —— 与改造前的 Material 角色一致。
 */
val LocalOrangeThemeSpec = compositionLocalOf<OrangeThemeSpec?> { null }
val LocalOrangeModeTokens = compositionLocalOf<OrangeModeTokens?> { null }

/** 便捷读取当前模式的 v2 token（未在 `RikkahubTheme` 内时为 null → 组件保留原有回退）。 */
val orangeModeTokens: OrangeModeTokens?
    @Composable
    @ReadOnlyComposable
    get() = LocalOrangeModeTokens.current

/**
 * 由主题字体 token 构建 Material `Typography`：
 *  - 主字体（mainFont）→ display / headline / title / body 全部正文类样式；
 *  - 次字体（secondaryFont）→ label 类样式（按钮、标签、时间戳等小字）；
 *  - 字体未加载 / 未提供 → 原样返回静态 [Typography]。
 */
fun buildOrangeTypography(tokens: OrangeTypographyTokens): Typography {
    val main = tokens.mainFamily ?: return Typography
    val secondary = tokens.secondaryFamily ?: main
    val base = Typography
    val scale = tokens.scale.coerceIn(0.5f, 2.0f)
    fun androidx.compose.ui.text.TextStyle.applyFamily(
        family: androidx.compose.ui.text.font.FontFamily,
    ): androidx.compose.ui.text.TextStyle = copy(
        fontFamily = family,
        fontSize = fontSize * scale,
        lineHeight = lineHeight * scale,
    )
    return Typography(
        displayLarge = base.displayLarge.applyFamily(main),
        displayMedium = base.displayMedium.applyFamily(main),
        displaySmall = base.displaySmall.applyFamily(main),
        headlineLarge = base.headlineLarge.applyFamily(main),
        headlineMedium = base.headlineMedium.applyFamily(main),
        headlineSmall = base.headlineSmall.applyFamily(main),
        titleLarge = base.titleLarge.applyFamily(main),
        titleMedium = base.titleMedium.applyFamily(main),
        titleSmall = base.titleSmall.applyFamily(main),
        bodyLarge = base.bodyLarge.applyFamily(main),
        bodyMedium = base.bodyMedium.applyFamily(main),
        bodySmall = base.bodySmall.applyFamily(main),
        labelLarge = base.labelLarge.applyFamily(secondary),
        labelMedium = base.labelMedium.applyFamily(secondary),
        labelSmall = base.labelSmall.applyFamily(secondary),
    )
}
