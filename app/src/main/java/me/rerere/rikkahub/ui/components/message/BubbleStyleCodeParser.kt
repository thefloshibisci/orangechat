package me.rerere.rikkahub.ui.components.message

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import me.rerere.rikkahub.data.datastore.BubbleDecorationSetting
import me.rerere.rikkahub.data.datastore.BubbleImageRenderMode
import kotlin.math.roundToInt

internal data class BubbleGradientSpec(
    val colors: List<Color>,
    val radial: Boolean = false,
    val angleDegrees: Float = 180f,
)

internal data class BubbleShadowSpec(
    val offsetXDp: Float,
    val offsetYDp: Float,
    val blurRadiusDp: Float,
    val color: Color,
    val inset: Boolean = false,
)

internal enum class BubbleBorderStyle { SOLID, DASHED, DOTTED, DOUBLE }

internal data class BubbleBorderSpec(
    val widthDp: Float,
    val style: BubbleBorderStyle,
    val color: Color?,
    val gradient: BubbleGradientSpec?,
)

internal data class ParsedBubbleCodeStyle(
    val backgroundColor: Color? = null,
    val gradient: BubbleGradientSpec? = null,
    val borderWidthDp: Float? = null,
    val borderColor: Color? = null,
    val borderGradient: BubbleGradientSpec? = null,
    val borderStyle: BubbleBorderStyle? = null,
    val topStartRadiusDp: Float? = null,
    val topEndRadiusDp: Float? = null,
    val bottomEndRadiusDp: Float? = null,
    val bottomStartRadiusDp: Float? = null,
    val shadows: List<BubbleShadowSpec> = emptyList(),
    val textColor: Color? = null,
    val paddingStartDp: Float? = null,
    val paddingTopDp: Float? = null,
    val paddingEndDp: Float? = null,
    val paddingBottomDp: Float? = null,
    val opacity: Float? = null,
    val imageMode: BubbleImageRenderMode? = null,
    val sliceLeft: Float? = null,
    val sliceTop: Float? = null,
    val sliceRight: Float? = null,
    val sliceBottom: Float? = null,
    val imageOpacity: Float? = null,
    val frameOutsetHorizontalDp: Float? = null,
    val frameOutsetVerticalDp: Float? = null,
)

internal data class BubbleCodeParseResult(
    val style: ParsedBubbleCodeStyle,
    val warnings: List<String>,
    val hasOverrides: Boolean,
    val appliedPropertyCount: Int = 0,
)

internal data class BubbleCodePreset(val name: String, val code: String)

internal object BubbleStyleCodeParser {
    private const val MAX_CODE_LENGTH = 65_536
    private val whitespace = Regex("\\s+")
    private val blockComment = Regex("(?s)/\\*.*?(?:\\*/|$)")
    private val lineComment = Regex("//[^\\r\\n]*")
    private val propertyOnNewLine = Regex("\\r?\\n(?=[ \\t]*[\\w-]+[ \\t]*:)")
    private val numberPattern = Regex("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:e[+-]?\\d+)?", RegexOption.IGNORE_CASE)

    fun parse(source: String): BubbleCodeParseResult {
        if (source.length > MAX_CODE_LENGTH) {
            return BubbleCodeParseResult(
                ParsedBubbleCodeStyle(),
                listOf("代码过长，最多支持 65536 个字符"),
                false,
            )
        }
        val warnings = mutableListOf<String>()
        val declarations = if (source.trimStart().startsWith("{")) {
            parseJsonDeclarations(source, warnings)
        } else {
            parseCssDeclarations(source, warnings)
        }
        if (declarations.size > 128) warnings += "仅处理前 128 项属性"
        var style = ParsedBubbleCodeStyle()
        val appliedKeys = linkedSetOf<String>()
        for ((rawKey, rawValue) in declarations.take(128)) {
            val key = rawKey.trim().lowercase().take(64)
            val value = rawValue.trim().replace(whitespace, " ")
            if (key.isEmpty() || value.isEmpty()) {
                warnings += "发现空的属性名或属性值"
                continue
            }
            val previous = style
            try {
                style = parseProperty(style, key, value, warnings)
                if (style != previous) appliedKeys += key
            } catch (_: Exception) {
                warnings += "$key 无法解析"
            }
        }
        return BubbleCodeParseResult(style, warnings.distinct(), appliedKeys.isNotEmpty(), appliedKeys.size)
    }

    private fun parseJsonDeclarations(source: String, warnings: MutableList<String>): List<Pair<String, String>> {
        if (source.count { it == '{' || it == '[' } > 32) {
            warnings += "请使用单层 JSON 样式对象"
            return emptyList()
        }
        val root = try {
            Json.parseToJsonElement(source) as? JsonObject
        } catch (_: Exception) {
            null
        }
        if (root == null) {
            warnings += "JSON 格式有误，请检查双引号、逗号与花括号"
            return emptyList()
        }
        return root.mapNotNull { (key, value) ->
            val primitive = value as? JsonPrimitive
            val text = primitive?.contentOrNull
            if (text == null) {
                warnings += "${key.take(64)} 仅支持字符串或数字"
                null
            } else key to text
        }
    }

    private fun parseCssDeclarations(source: String, warnings: MutableList<String>): List<Pair<String, String>> {
        var css = source.replace(blockComment) { match ->
            if (match.value.startsWith("/*") && !match.value.endsWith("*/")) warnings += "注释缺少 */"
            " "
        }.replace(lineComment, " ").trim()
        if (css.startsWith(".bubble", ignoreCase = true)) {
            val open = css.indexOf('{')
            if (open < 0 || !css.substring(0, open).trim().equals(".bubble", ignoreCase = true)) {
                warnings += "请使用 .bubble { … } 包裹样式"
                return emptyList()
            }
            css = css.substring(open + 1)
            if (css.endsWith('}')) css = css.dropLast(1) else warnings += "气泡样式缺少右花括号"
        }
        val recovered = css.replace(propertyOnNewLine, ";")
        return recovered.split(';').mapNotNull { declaration ->
            if (declaration.isBlank()) return@mapNotNull null
            val colon = declaration.indexOf(':')
            if (colon <= 0) {
                warnings += "无法识别声明：${declaration.trim().take(80)}"
                null
            } else declaration.substring(0, colon).trim() to declaration.substring(colon + 1).trim()
        }
    }

    private fun parseProperty(
        current: ParsedBubbleCodeStyle,
        key: String,
        value: String,
        warnings: MutableList<String>,
    ): ParsedBubbleCodeStyle {
        fun invalid(): ParsedBubbleCodeStyle {
            warnings += "$key 无法解析：${value.take(80)}"
            return current
        }
        return when (key) {
            "background", "background-color" -> {
                val gradient = parseGradient(value)
                if (gradient != null) current.copy(gradient = gradient, backgroundColor = null)
                else parseColor(value)?.let { current.copy(backgroundColor = it, gradient = null) } ?: invalid()
            }
            "border" -> {
                val border = parseBorder(value) ?: return invalid()
                current.copy(
                    borderWidthDp = border.widthDp,
                    borderStyle = border.style,
                    borderColor = border.color,
                    borderGradient = border.gradient,
                )
            }
            "border-width" -> parseLength(value)?.let {
                current.copy(borderWidthDp = it.coerceIn(0f, 12f))
            } ?: invalid()
            "border-color" -> parseColor(value)?.let {
                current.copy(borderColor = it, borderGradient = null)
            } ?: invalid()
            "border-style" -> parseBorderStyle(value)?.let { current.copy(borderStyle = it) } ?: invalid()
            "border-radius" -> {
                val lengths = parseLengths(value, setOf(1, 2, 4)) ?: return invalid()
                val corners = expandCss(lengths).map { it.coerceIn(0f, 64f) }
                current.copy(
                    topStartRadiusDp = corners[0],
                    topEndRadiusDp = corners[1],
                    bottomEndRadiusDp = corners[2],
                    bottomStartRadiusDp = corners[3],
                )
            }
            "box-shadow", "glow" -> {
                val pieces = splitTopLevel(value, ',')
                val shadows = pieces.take(6).mapNotNull { parseShadow(it) }
                if (shadows.isEmpty()) return invalid()
                if (pieces.size > 6) warnings += "$key 最多支持 6 层阴影"
                if (shadows.size < pieces.size.coerceAtMost(6)) warnings += "$key 已跳过格式错误的阴影"
                current.copy(shadows = shadows)
            }
            "color" -> parseColor(value)?.let { current.copy(textColor = it) } ?: invalid()
            "padding" -> {
                val padding = expandCss(parseLengths(value, setOf(1, 2, 4)) ?: return invalid())
                    .map { it.coerceIn(2f, 48f) }
                current.copy(
                    paddingTopDp = padding[0],
                    paddingEndDp = padding[1],
                    paddingBottomDp = padding[2],
                    paddingStartDp = padding[3],
                )
            }
            "opacity" -> parseUnit(value, 1f)?.let { current.copy(opacity = it) } ?: invalid()
            "image-mode" -> when (value.lowercase()) {
                "nine-slice", "nine_slice" -> current.copy(imageMode = BubbleImageRenderMode.NINE_SLICE)
                "stretch" -> current.copy(imageMode = BubbleImageRenderMode.STRETCH)
                "crop" -> current.copy(imageMode = BubbleImageRenderMode.CROP)
                else -> invalid()
            }
            "slice", "border-image-slice" -> {
                val slice = expandCss(parseSlices(value) ?: return invalid())
                current.copy(sliceTop = slice[0], sliceRight = slice[1], sliceBottom = slice[2], sliceLeft = slice[3])
            }
            "image-opacity" -> parseUnit(value, 1f)?.let { current.copy(imageOpacity = it) } ?: invalid()
            "frame-outset" -> {
                val outset = expandCss(parseLengths(value, setOf(1, 2)) ?: return invalid())
                current.copy(
                    frameOutsetVerticalDp = outset[0].coerceIn(0f, 16f),
                    frameOutsetHorizontalDp = outset[1].coerceIn(0f, 16f),
                )
            }
            else -> {
                warnings += "未识别属性：${key.take(64)}"
                current
            }
        }
    }

    fun toEditableCss(setting: BubbleDecorationSetting): String {
        val value = setting.normalized()
        fun format(number: Float): String = number.toString().removeSuffix(".0")
        fun percent(number: Float): String =
            java.math.BigDecimal(format(number)).movePointRight(2).stripTrailingZeros().toPlainString() + "%"
        val slices = listOf(value.sliceTop, value.sliceRight, value.sliceBottom, value.sliceLeft)
            .joinToString(" ", transform = ::percent)
        val padding = listOf(
            value.contentPaddingTopDp,
            value.contentPaddingEndDp,
            value.contentPaddingBottomDp,
            value.contentPaddingStartDp,
        ).joinToString(" ") { "${format(it)}px" }
        return """.bubble {
  image-mode: ${value.imageMode.name.lowercase().replace('_', '-')};
  slice: $slices;
  image-opacity: ${format(value.imageOpacity)};
  padding: $padding;
  frame-outset: ${format(value.frameOutsetVerticalDp)}px ${format(value.frameOutsetHorizontalDp)}px;
}"""
    }

    private fun parseBorder(value: String): BubbleBorderSpec? {
        val match = Regex(
            "(?i)^(?:(\\d+(?:\\.\\d+)?|\\.\\d+)\\s*px\\s+)?(solid|dashed|dotted|double)\\s+(.+)$",
        ).matchEntire(value.trim()) ?: return null
        val widthText = match.groupValues[1]
        val width = if (widthText.isEmpty()) 1f else parseLength(widthText) ?: return null
        val lineStyle = parseBorderStyle(match.groupValues[2]) ?: return null
        val colorText = match.groupValues[3].trim()
        val gradient = parseGradient(colorText)
        val color = if (gradient == null) parseColor(colorText) ?: return null else null
        return BubbleBorderSpec(width.coerceIn(0f, 12f), lineStyle, color, gradient)
    }

    private fun parseShadow(value: String): BubbleShadowSpec? {
        val text = value.trim()
        val functionColor = Regex("(?i)(rgba?\\([^)]*\\))$").find(text)
        val hexColor = Regex("(?i)(#[0-9a-f]{3,8})$").find(text)
        val colorMatch = functionColor ?: hexColor ?: return null
        val prefix = text.substring(0, colorMatch.range.first).trim()
        val color = parseColor(colorMatch.value) ?: return null
        val tokens = prefix.split(whitespace).filter(String::isNotEmpty).toMutableList()
        val inset = tokens.removeAll { it.equals("inset", true) || it.equals("inner", true) }
        tokens.removeAll { it.equals("outer", true) }
        if (tokens.size !in 2..3) return null
        val x = parseLength(tokens[0]) ?: return null
        val y = parseLength(tokens[1]) ?: return null
        val blur = if (tokens.size == 3) parseLength(tokens[2]) ?: return null else 0f
        return BubbleShadowSpec(
            x.coerceIn(-32f, 32f), y.coerceIn(-32f, 32f), blur.coerceIn(0f, 48f), color, inset,
        )
    }

    private fun parseGradient(value: String): BubbleGradientSpec? {
        val match = Regex("(?i)^(linear-gradient|radial-gradient)\\s*\\((.*)\\)$")
            .matchEntire(value.trim()) ?: return null
        val radial = match.groupValues[1].equals("radial-gradient", true)
        val parts = splitTopLevel(match.groupValues[2], ',')
        if (parts.size !in 2..7) return null
        var angle = 180f
        var colorParts = parts
        if (!radial) {
            val direction = parts.first().lowercase()
            val degrees = Regex("^(-?(?:\\d+(?:\\.\\d*)?|\\.\\d+))deg$")
                .matchEntire(direction)?.groupValues?.get(1)?.toFloatOrNull()
            val keyword = when (direction) {
                "to right" -> 90f
                "to left" -> 270f
                "to bottom" -> 180f
                "to top" -> 0f
                "to bottom right", "to right bottom" -> 135f
                "to bottom left", "to left bottom" -> 225f
                "to top right", "to right top" -> 45f
                "to top left", "to left top" -> 315f
                else -> null
            }
            if (degrees != null && !degrees.isFinite()) return null
            if (degrees != null || keyword != null) {
                angle = (degrees ?: keyword ?: return null).mod(360f)
                colorParts = parts.drop(1)
            }
        }
        if (colorParts.size !in 2..6) return null
        val colors = colorParts.map { parseColor(it) ?: return null }
        return BubbleGradientSpec(colors, radial, angle)
    }

    private fun parseColor(raw: String): Color? {
        val value = raw.trim().lowercase()
        if (value == "transparent") return Color.Transparent
        if (value.startsWith('#')) {
            val hex = value.drop(1)
            if (hex.any { it !in "0123456789abcdef" }) return null
            val expanded = when (hex.length) {
                3 -> "ff" + hex.map { "$it$it" }.joinToString("")
                4 -> hex.map { "$it$it" }.joinToString("")
                6 -> "ff$hex"
                8 -> hex
                else -> return null
            }
            return expanded.toLongOrNull(16)?.let { Color(it) }
        }
        val match = Regex("(?i)^(rgba|rgb)\\((.*)\\)$").matchEntire(value) ?: return null
        val channels = splitTopLevel(match.groupValues[2], ',')
        if (channels.size != (if (match.groupValues[1] == "rgba") 4 else 3)) return null
        val rgb = channels.take(3).map { channel ->
            val number = channel.removeSuffix("%").toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
            val scaled = if (channel.endsWith('%')) number * 2.55f else number
            (scaled.coerceIn(0f, 255f).roundToInt() / 255f)
        }
        val alpha = if (channels.size == 4) parseUnit(channels[3], 1f) ?: return null else 1f
        return Color(rgb[0], rgb[1], rgb[2], alpha)
    }

    private fun parseLengths(value: String, allowedSizes: Set<Int>): List<Float>? {
        val parts = value.split(whitespace).filter(String::isNotEmpty)
        if (parts.size !in allowedSizes) return null
        return parts.map { parseLength(it) ?: return null }
    }

    private fun parseSlices(value: String): List<Float>? {
        val parts = value.split(whitespace).filter(String::isNotEmpty)
        if (parts.size !in setOf(1, 2, 4)) return null
        return parts.map { parseUnit(it, 0.48f) ?: return null }
    }

    private fun parseLength(value: String): Float? {
        val numeric = value.trim().lowercase().removeSuffix("px")
        if (!numberPattern.matches(numeric)) return null
        return numeric.toFloatOrNull()?.takeIf { it.isFinite() }
    }

    private fun parseUnit(value: String, maximum: Float): Float? {
        val percentage = value.trim().endsWith('%')
        val number = (if (percentage) value.trim().dropLast(1) else value.trim()).toDoubleOrNull() ?: return null
        val fraction = if (percentage) number / 100.0 else number
        return fraction.toFloat().takeIf { it.isFinite() && it in 0f..maximum }
    }

    private fun parseBorderStyle(value: String): BubbleBorderStyle? = when (value.lowercase()) {
        "solid" -> BubbleBorderStyle.SOLID
        "dashed" -> BubbleBorderStyle.DASHED
        "dotted" -> BubbleBorderStyle.DOTTED
        "double" -> BubbleBorderStyle.DOUBLE
        else -> null
    }

    private fun expandCss(values: List<Float>): List<Float> = when (values.size) {
        1 -> List(4) { values[0] }
        2 -> listOf(values[0], values[1], values[0], values[1])
        else -> values.take(4)
    }

    private fun splitTopLevel(value: String, separator: Char): List<String> {
        val results = mutableListOf<String>()
        var depth = 0
        var start = 0
        for ((index, char) in value.withIndex()) {
            when (char) {
                '(' -> depth++
                ')' -> {
                    if (depth == 0) return emptyList()
                    depth--
                }
                separator -> if (depth == 0) {
                    results += value.substring(start, index).trim()
                    start = index + 1
                }
            }
        }
        if (depth != 0) return emptyList()
        results += value.substring(start).trim()
        return results
    }
}

internal fun toEditableCss(setting: BubbleDecorationSetting): String = BubbleStyleCodeParser.toEditableCss(setting)

internal val BUBBLE_DECORATION_PRESETS: List<BubbleCodePreset> = listOf(
    BubbleCodePreset("极光轻玻", """.bubble {
  background: linear-gradient(135deg, rgba(248, 251, 255, 0.92), rgba(239, 244, 255, 0.88));
  border: 1.2px solid linear-gradient(135deg, #9AD7FF, #C6B2FF);
  border-radius: 18px 18px 6px 18px;
  box-shadow: 0 3px 12px rgba(120, 145, 200, 0.16);
  color: #283244;
  padding: 7px 11px;
}"""),
    BubbleCodePreset("云朵奶霜", """.bubble {
  background: linear-gradient(180deg, #FFFDFA, #F8F3EB);
  border: 1px solid rgba(214, 198, 178, 0.78);
  border-radius: 18px 18px 6px 18px;
  box-shadow: 0 2px 10px rgba(130, 108, 84, 0.10);
  color: #3A322B;
  padding: 7px 11px;
}"""),
    BubbleCodePreset("晨雾青瓷", """.bubble {
  background: linear-gradient(135deg, #F3F8F6, #E5F0EC);
  border: 1px solid rgba(173, 204, 194, 0.74);
  border-radius: 16px 16px 6px 16px;
  box-shadow: 0 3px 10px rgba(82, 122, 110, 0.12);
  color: #253B35;
  padding: 7px 11px;
}"""),
    BubbleCodePreset("暮樱浅笺", """.bubble {
  background: linear-gradient(135deg, #FFF7F9, #FBEBF0);
  border: 1px solid rgba(227, 176, 194, 0.76);
  border-radius: 18px 18px 6px 18px;
  box-shadow: 0 2px 10px rgba(182, 118, 140, 0.13);
  color: #4A2E39;
  padding: 7px 11px;
}"""),
    BubbleCodePreset("透明免扣框模式", """.bubble {
  background: transparent;
  image-mode: nine-slice;
  slice: 28%;
  image-opacity: 1;
  padding: 15px 18px;
}"""),
)
