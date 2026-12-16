/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.theme.orange

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.theme.packageio.ThemeShapeTokens

/**
 * WatermelonChat 原生主题系统 v2（`OrangeChatTheme.zip`）的运行时模型。
 *
 * 设计目标：
 *  - 解析后的 [OrangeThemeSpec] 是**完整**的：任何缺失/非法字段都在解析期回退到内置默认主题，
 *    并记录到 [OrangeThemeSpec.warnings]；UI 层永远拿到可直接使用的值，不需要再判空。
 *  - light / dark 两套模式 token 同时解析；UI 按当前深色模式取 [mode]。
 *  - 与旧 v1 声明式主题包（`ThemeTokens`）并存、互不影响。
 */

enum class OrangeThemeAppearance { AUTO, LIGHT, DARK }

enum class OrangeThemeSource { DEFAULT, PACKAGE }

data class OrangeShadowTokens(
    val color: Color = Color.Transparent,
    val elevationDp: Float = 0f,
)

data class OrangeExtendedTokens(
    val cardBackground: Color,
    val cardBorder: Color,
    val menuBackground: Color,
    val dialogBackground: Color,
    val inputBackground: Color,
    val inputBorder: Color,
    val divider: Color,
    val shadow: Color,
    val selected: Color,
    val statusBar: Color,
    val navigationBar: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textPlaceholder: Color,
    val inputText: Color,
    val timestampText: Color,
    val specialText: Color,
)

data class OrangeBubbleStyle(
    val background: Color,
    val text: Color,
    val border: Color,
    val borderWidthDp: Float,
    val shadow: OrangeShadowTokens,
    val cornerRadiusDp: Float,
    val opacity: Float,
)

data class OrangeBubblesTokens(
    val user: OrangeBubbleStyle,
    val assistant: OrangeBubbleStyle,
)

data class OrangeReasoningTokens(
    val background: Color,
    val text: Color,
    val title: Color,
    val collapsedBackground: Color,
    val expandedBackground: Color,
    val border: Color,
    val cornerRadiusDp: Float,
    val opacity: Float,
)

/** 代码块语法高亮调色板（与 `HighlightTextColorPalette` 字段一一对应）。 */
data class OrangeSyntaxTokens(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val function: Color,
    val operator: Color,
    val punctuation: Color,
    val className: Color,
    val property: Color,
    val boolean: Color,
    val variable: Color,
    val tag: Color,
    val attrName: Color,
    val attrValue: Color,
    val fallback: Color,
)

data class OrangeCodeTokens(
    val background: Color,
    val text: Color,
    val border: Color,
    val headerBackground: Color,
    val syntax: OrangeSyntaxTokens,
)

data class OrangeQuoteTokens(
    val background: Color,
    val border: Color,
    val text: Color,
)

data class OrangeToolCallTokens(
    val background: Color,
    val text: Color,
    val border: Color,
    val running: Color,
    val success: Color,
    val error: Color,
)

data class OrangeSpecialTokens(
    val text: Color,
    val background: Color,
    val border: Color,
)

enum class OrangeBackgroundScale { CROP, FIT, FILL, INSIDE, NONE }

enum class OrangeBackgroundAlignment {
    CENTER, TOP, BOTTOM, START, END, TOP_START, TOP_END, BOTTOM_START, BOTTOM_END;

    companion object {
        fun parse(value: String?): OrangeBackgroundAlignment? = when (value?.trim()?.lowercase()) {
            "center" -> CENTER
            "top" -> TOP
            "bottom" -> BOTTOM
            "start", "left" -> START
            "end", "right" -> END
            "topstart", "top_start", "top-left", "topleft" -> TOP_START
            "topend", "top_end", "top-right", "topright" -> TOP_END
            "bottomstart", "bottom_start", "bottom-left", "bottomleft" -> BOTTOM_START
            "bottomend", "bottom_end", "bottom-right", "bottomright" -> BOTTOM_END
            else -> null
        }
    }
}

/**
 * 聊天背景 token。
 *
 * [color] 与 [imagePath] 都允许为 null：
 *  - color=null → 回退到当前模式 `scheme.background`；
 *  - imagePath=null → 不画主题背景图；
 *  - [overlayColor] 可空；[opacity] 作用于图片层（0..1）；[blurRadiusDp] 0 表示不模糊。
 */
data class OrangeChatBackgroundTokens(
    val color: Color?,
    val imagePath: String?,
    val scale: OrangeBackgroundScale,
    val alignment: OrangeBackgroundAlignment,
    val opacity: Float,
    val overlayColor: Color?,
    val blurRadiusDp: Float,
)

data class OrangeModeTokens(
    val dark: Boolean,
    val scheme: ColorScheme,
    val extended: OrangeExtendedTokens,
    val bubbles: OrangeBubblesTokens,
    val reasoning: OrangeReasoningTokens,
    val code: OrangeCodeTokens,
    val quote: OrangeQuoteTokens,
    val toolCall: OrangeToolCallTokens,
    val special: OrangeSpecialTokens,
    val chatBackground: OrangeChatBackgroundTokens,
)

/**
 * 字体 token。
 *
 * [mainFontPath] / [secondaryFontPath] 是主题隔离目录内的相对路径（或已解析的绝对路径，
 * 由 Manager 在解析时规范化）；[mainFamily] / [secondaryFamily] 是加载成功后的 Compose
 * FontFamily（加载失败为 null → 回退默认字体）。
 */
data class OrangeTypographyTokens(
    val mainFontPath: String? = null,
    val secondaryFontPath: String? = null,
    val scale: Float = 1f,
    val mainFamily: FontFamily? = null,
    val secondaryFamily: FontFamily? = null,
)

data class OrangeIllustrationTokens(
    /** 通用空状态插图（ExtensionEmptyState 等现有空状态组件使用）。 */
    val emptyState: String? = null,
    /** 聊天列表空状态插图（协议预留；当前仓库无对应组件时降级为不绘制）。 */
    val emptyChat: String? = null,
    /** 搜索空结果插图（协议预留；当前仓库无对应组件时降级为不绘制）。 */
    val emptySearch: String? = null,
    /** 加载动画/占位素材（RabbitLoadingIndicator 使用；支持 GIF/WebP 动图）。 */
    val loading: String? = null,
)

data class OrangeThemeSpec(
    val id: String = DEFAULT_THEME_ID,
    val name: String = "默认主题",
    val author: String = "",
    val version: String = "",
    val description: String = "",
    val previewPath: String? = null,
    val appearance: OrangeThemeAppearance = OrangeThemeAppearance.AUTO,
    val light: OrangeModeTokens,
    val dark: OrangeModeTokens,
    val typography: OrangeTypographyTokens = OrangeTypographyTokens(),
    val shapes: ThemeShapeTokens = ThemeShapeTokens(),
    val illustrations: OrangeIllustrationTokens = OrangeIllustrationTokens(),
    val warnings: List<String> = emptyList(),
    val source: OrangeThemeSource = OrangeThemeSource.DEFAULT,
    /** 隔离目录绝对路径（仅 PACKAGE 来源有值）。 */
    val directory: String? = null,
) {
    fun mode(dark: Boolean): OrangeModeTokens = if (dark) this.dark else light

    val isPackage: Boolean get() = source == OrangeThemeSource.PACKAGE

    companion object {
        const val DEFAULT_THEME_ID = "watermelonchat.default"
    }
}

/** 解析期内部使用的错误类型：结构性问题（整包拒绝）。 */
class OrangeThemeFormatException(message: String) : IllegalArgumentException(message)

/** 解析结果：可导入的包（可能包含逐字段回退 warning）。 */
data class OrangeThemeDraft(
    val manifest: OrangeThemeManifest,
    val theme: OrangeThemeSpec,
)

/**
 * manifest.json 的强校验结果（结构性问题抛出 [OrangeThemeFormatException]）。
 */
data class OrangeThemeManifest(
    val format: String,
    val schemaVersion: Int,
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    val preview: String?,
    val license: String,
    val minAppVersion: String?,
    val maxAppVersion: String?,
    val resources: List<OrangeThemeResourceDecl>,
) {
    data class OrangeThemeResourceDecl(
        val path: String,
        val type: String,
        val role: String,
        val bytes: Long?,
        val sha256: String?,
    )
}

/** 主题包对外摘要（列表 / 桥接返回用）。 */
data class OrangeThemeSummary(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    val schemaVersion: Int,
    val formatVersion: String,
    val previewFileName: String?,
    val active: Boolean,
    val installedAtMs: Long,
    val warningCount: Int,
    val source: String,
)

/** 主题详情（已装主题）。 */
data class OrangeThemeDetail(
    val summary: OrangeThemeSummary,
    val warnings: List<String>,
    val license: String,
    val minAppVersion: String?,
    val maxAppVersion: String?,
    val resourcePaths: List<String>,
)

/** 预览/解析结果（用于插件预览、原生预览对话框）。不改当前主题。 */
data class OrangeThemePreview(
    val manifest: OrangeThemeManifest,
    val theme: OrangeThemeSpec,
    /** 已安装的临时预览目录（若有）；调用方用完后应调用 Manager.releasePreview。 */
    val stagingDir: String? = null,
    val source: String,
    val compatible: Boolean,
    val compatibilityMessage: String,
    val warnings: List<String>,
)

/** 导入/应用/删除等操作的结果。 */
data class OrangeThemeOpResult(
    val ok: Boolean,
    val code: String = "",
    val message: String = "",
    val warnings: List<String> = emptyList(),
    val themeId: String? = null,
    val details: Map<String, String> = emptyMap(),
)
