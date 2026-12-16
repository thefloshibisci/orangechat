/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.theme.orange

import org.json.JSONArray
import org.json.JSONObject

/**
 * v2 主题的 JSON 序列化（给插件桥接 / 预览页用）。
 * 颜色统一输出 `#AARRGGBB` 十六进制；插件预览端负责转 CSS（rgba）。
 */
object OrangeThemeJson {
    fun summary(summary: OrangeThemeSummary): JSONObject = JSONObject().apply {
        put("id", summary.id)
        put("name", summary.name)
        put("author", summary.author)
        put("version", summary.version)
        put("description", summary.description)
        put("schemaVersion", summary.schemaVersion)
        put("previewFileName", summary.previewFileName ?: JSONObject.NULL)
        put("active", summary.active)
        put("installedAtMs", summary.installedAtMs)
        put("warningCount", summary.warningCount)
        put("source", summary.source)
    }

    fun summaryList(list: List<OrangeThemeSummary>, activeId: String?): JSONArray = JSONArray().apply {
        list.forEach { put(summary(it)) }
    }

    fun detail(detail: OrangeThemeDetail, assetBase: String): JSONObject = JSONObject().apply {
        put("summary", summary(detail.summary))
        put("warnings", JSONArray(detail.warnings))
        put("license", detail.license)
        put("minAppVersion", detail.minAppVersion ?: JSONObject.NULL)
        put("maxAppVersion", detail.maxAppVersion ?: JSONObject.NULL)
        put("resourcePaths", JSONArray(detail.resourcePaths))
        put("previewUrl", detail.summary.previewFileName?.let { assetBase + it } ?: JSONObject.NULL)
    }

    fun preview(preview: OrangeThemePreview, assetBase: String): JSONObject = JSONObject().apply {
        val spec = preview.theme
        put("id", spec.id)
        put("name", spec.name)
        put("author", spec.author)
        put("version", spec.version)
        put("description", spec.description)
        put("license", preview.manifest.license)
        put("schemaVersion", preview.manifest.schemaVersion)
        put("appearance", spec.appearance.name.lowercase())
        put("compatible", preview.compatible)
        put("compatibilityMessage", preview.compatibilityMessage)
        put("warnings", JSONArray(preview.warnings))
        put("assetBase", assetBase)
        put("assets", assets(spec, assetBase))
        put("light", mode(spec.light))
        put("dark", mode(spec.dark))
        put("shapes", JSONObject().apply {
            put("cornerSmallDp", spec.shapes.cornerSmallDp)
            put("cornerMediumDp", spec.shapes.cornerMediumDp)
            put("cornerLargeDp", spec.shapes.cornerLargeDp)
        })
        put("source", preview.source)
    }

    private fun assets(spec: OrangeThemeSpec, assetBase: String): JSONObject = JSONObject().apply {
        put("preview", spec.previewPath?.let { assetBase + it } ?: JSONObject.NULL)
        put("mainFont", spec.typography.mainFontPath?.let { assetBase + it } ?: JSONObject.NULL)
        put("secondaryFont", spec.typography.secondaryFontPath?.let { assetBase + it } ?: JSONObject.NULL)
        put("emptyState", spec.illustrations.emptyState?.let { assetBase + it } ?: JSONObject.NULL)
        put("emptyChat", spec.illustrations.emptyChat?.let { assetBase + it } ?: JSONObject.NULL)
        put("emptySearch", spec.illustrations.emptySearch?.let { assetBase + it } ?: JSONObject.NULL)
        put("loading", spec.illustrations.loading?.let { assetBase + it } ?: JSONObject.NULL)
    }

    fun mode(mode: OrangeModeTokens): JSONObject = JSONObject().apply {
        put("scheme", scheme(mode.scheme))
        put("extended", JSONObject().apply {
            val e = mode.extended
            put("cardBackground", hex(e.cardBackground))
            put("cardBorder", hex(e.cardBorder))
            put("menuBackground", hex(e.menuBackground))
            put("dialogBackground", hex(e.dialogBackground))
            put("inputBackground", hex(e.inputBackground))
            put("inputBorder", hex(e.inputBorder))
            put("divider", hex(e.divider))
            put("shadow", hex(e.shadow))
            put("selected", hex(e.selected))
            put("statusBar", hex(e.statusBar))
            put("navigationBar", hex(e.navigationBar))
            put("textPrimary", hex(e.textPrimary))
            put("textSecondary", hex(e.textSecondary))
            put("textPlaceholder", hex(e.textPlaceholder))
            put("inputText", hex(e.inputText))
            put("timestampText", hex(e.timestampText))
            put("specialText", hex(e.specialText))
        })
        put("bubbles", JSONObject().apply {
            put("user", bubble(mode.bubbles.user))
            put("assistant", bubble(mode.bubbles.assistant))
        })
        put("reasoning", JSONObject().apply {
            val r = mode.reasoning
            put("background", hex(r.background))
            put("text", hex(r.text))
            put("title", hex(r.title))
            put("collapsedBackground", hex(r.collapsedBackground))
            put("expandedBackground", hex(r.expandedBackground))
            put("border", hex(r.border))
            put("cornerRadiusDp", r.cornerRadiusDp)
            put("opacity", r.opacity)
        })
        put("code", JSONObject().apply {
            val c = mode.code
            put("background", hex(c.background))
            put("text", hex(c.text))
            put("border", hex(c.border))
            put("headerBackground", hex(c.headerBackground))
            put("syntax", JSONObject().apply {
                val s = c.syntax
                put("keyword", hex(s.keyword)); put("string", hex(s.string)); put("number", hex(s.number))
                put("comment", hex(s.comment)); put("function", hex(s.function)); put("operator", hex(s.operator))
                put("punctuation", hex(s.punctuation)); put("className", hex(s.className)); put("property", hex(s.property))
                put("boolean", hex(s.boolean)); put("variable", hex(s.variable)); put("tag", hex(s.tag))
                put("attrName", hex(s.attrName)); put("attrValue", hex(s.attrValue)); put("fallback", hex(s.fallback))
            })
        })
        put("quote", JSONObject().apply {
            val q = mode.quote
            put("background", hex(q.background)); put("border", hex(q.border)); put("text", hex(q.text))
        })
        put("toolCall", JSONObject().apply {
            val t = mode.toolCall
            put("background", hex(t.background)); put("text", hex(t.text)); put("border", hex(t.border))
            put("running", hex(t.running)); put("success", hex(t.success)); put("error", hex(t.error))
        })
        put("special", JSONObject().apply {
            val s = mode.special
            put("text", hex(s.text)); put("background", hex(s.background)); put("border", hex(s.border))
        })
        put("chatBackground", JSONObject().apply {
            val b = mode.chatBackground
            put("color", b.color?.let { hex(it) } ?: JSONObject.NULL)
            put("image", b.imagePath ?: JSONObject.NULL)
            put("scale", b.scale.name.lowercase())
            put("alignment", b.alignment.name.lowercase())
            put("opacity", b.opacity)
            put("overlayColor", b.overlayColor?.let { hex(it) } ?: JSONObject.NULL)
            put("blurRadiusDp", b.blurRadiusDp)
        })
    }

    private fun scheme(s: androidx.compose.material3.ColorScheme): JSONObject = JSONObject().apply {
        put("primary", hex(s.primary)); put("onPrimary", hex(s.onPrimary))
        put("primaryContainer", hex(s.primaryContainer)); put("onPrimaryContainer", hex(s.onPrimaryContainer))
        put("secondary", hex(s.secondary)); put("onSecondary", hex(s.onSecondary))
        put("secondaryContainer", hex(s.secondaryContainer)); put("onSecondaryContainer", hex(s.onSecondaryContainer))
        put("tertiary", hex(s.tertiary)); put("onTertiary", hex(s.onTertiary))
        put("tertiaryContainer", hex(s.tertiaryContainer)); put("onTertiaryContainer", hex(s.onTertiaryContainer))
        put("background", hex(s.background)); put("onBackground", hex(s.onBackground))
        put("surface", hex(s.surface)); put("onSurface", hex(s.onSurface))
        put("surfaceVariant", hex(s.surfaceVariant)); put("onSurfaceVariant", hex(s.onSurfaceVariant))
        put("surfaceBright", hex(s.surfaceBright)); put("surfaceDim", hex(s.surfaceDim))
        put("surfaceContainerLowest", hex(s.surfaceContainerLowest)); put("surfaceContainerLow", hex(s.surfaceContainerLow))
        put("surfaceContainer", hex(s.surfaceContainer)); put("surfaceContainerHigh", hex(s.surfaceContainerHigh))
        put("surfaceContainerHighest", hex(s.surfaceContainerHighest))
        put("outline", hex(s.outline)); put("outlineVariant", hex(s.outlineVariant))
        put("error", hex(s.error)); put("onError", hex(s.onError))
        put("errorContainer", hex(s.errorContainer)); put("onErrorContainer", hex(s.onErrorContainer))
        put("scrim", hex(s.scrim)); put("inverseSurface", hex(s.inverseSurface))
        put("inverseOnSurface", hex(s.inverseOnSurface)); put("inversePrimary", hex(s.inversePrimary))
    }

    private fun bubble(b: OrangeBubbleStyle): JSONObject = JSONObject().apply {
        put("background", hex(b.background)); put("text", hex(b.text)); put("border", hex(b.border))
        put("borderWidthDp", b.borderWidthDp); put("cornerRadiusDp", b.cornerRadiusDp); put("opacity", b.opacity)
        put("shadowColor", hex(b.shadow.color)); put("shadowElevationDp", b.shadow.elevationDp)
    }

    private fun hex(color: androidx.compose.ui.graphics.Color): String = OrangeThemeZipReader.colorToHex(color)

    fun opResult(result: OrangeThemeOpResult): JSONObject = JSONObject().apply {
        put("ok", result.ok)
        put("code", result.code)
        put("message", result.message)
        put("warnings", JSONArray(result.warnings))
        put("themeId", result.themeId ?: JSONObject.NULL)
        put("details", JSONObject(result.details as Map<*, *>))
    }
}
