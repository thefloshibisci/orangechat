/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message

import me.rerere.rikkahub.data.datastore.ChatDisplayMode
import androidx.compose.ui.util.fastForEachIndexed
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.ToolApprovalState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import me.rerere.rikkahub.ui.components.charts.ChartSpec

/**
 * 思考步骤类型，用于分组 Reasoning 和 Tool
 */
sealed interface ThinkingStep {
    data class ReasoningStep(
        val reasoning: UIMessagePart.Reasoning,
    ) : ThinkingStep

    data class ToolStep(
        val tool: UIMessagePart.Tool,
    ) : ThinkingStep
}

/** Presentation only: pending confirmations/questions must remain reachable in everyday chat. */
internal fun List<ThinkingStep>.forChatDisplay(mode: ChatDisplayMode): List<ThinkingStep> =
    if (mode == ChatDisplayMode.STANDARD) this
    else filter { it is ThinkingStep.ToolStep && !it.tool.isExecuted && it.tool.isPending }

/**
 * 消息部分块类型，用于保持渲染顺序
 */
sealed interface MessagePartBlock {
    data class ThinkingBlock(val steps: List<ThinkingStep>) : MessagePartBlock
    data class ContentBlock(val part: UIMessagePart, val index: Int) : MessagePartBlock
    data class ChartBlock(val spec: ChartSpec, val index: Int) : MessagePartBlock
    data class ToolImageBlock(val image: UIMessagePart.Image, val index: Int) : MessagePartBlock
}

/**
 * 将 parts 分组成 ThinkingBlock 和 ContentBlock
 * 连续的 Reasoning 和 Tool 会被分组到一个 ThinkingBlock 中
 */
fun List<UIMessagePart>.groupMessageParts(): List<MessagePartBlock> {
    val result = mutableListOf<MessagePartBlock>()
    var currentThinkingSteps = mutableListOf<ThinkingStep>()

    fun flushThinkingSteps() {
        if (currentThinkingSteps.isNotEmpty()) {
            result.add(MessagePartBlock.ThinkingBlock(currentThinkingSteps.toList()))
            currentThinkingSteps = mutableListOf()
        }
    }

    this.fastForEachIndexed { index, part ->
        when (part) {
            is UIMessagePart.Reasoning -> {
                currentThinkingSteps.add(ThinkingStep.ReasoningStep(part))
            }

            is UIMessagePart.Tool -> {
                currentThinkingSteps.add(ThinkingStep.ToolStep(part))
                val chart = part.displayedChart()
                val singleImage = part.singleDisplayedToolImage()
                if (chart != null || singleImage != null) {
                    flushThinkingSteps()
                    chart?.let { result.add(MessagePartBlock.ChartBlock(it, index)) }
                    singleImage?.let { result.add(MessagePartBlock.ToolImageBlock(it, index)) }
                }
            }

            else -> {
                flushThinkingSteps()
                result.add(MessagePartBlock.ContentBlock(part, index))
            }
        }
    }
    flushThinkingSteps()
    return result
}

/** Only an acknowledged successful chart call can produce visible content. */
internal fun UIMessagePart.Tool.displayedChart(): ChartSpec? {
    if (toolName != "chart_display" || !isExecuted ||
        approvalState is ToolApprovalState.Pending || approvalState is ToolApprovalState.Denied) return null
    val result = output.singleOrNull() as? UIMessagePart.Text ?: return null
    val payload = runCatching { Json.parseToJsonElement(result.text) as? JsonObject }.getOrNull() ?: return null
    val success = payload["success"] as? JsonPrimitive ?: return null
    if (success.isString || success.booleanOrNull != true || "error" in payload) return null
    return runCatching { ChartSpec.fromJson(Json.parseToJsonElement(input)) }.getOrNull()
}

private val SINGLE_TOOL_IMAGE_EXCLUDED_TOOLS = setOf("chat_images", "image_hub")
private val EMPTY_BASE64_IMAGE_REGEX = Regex("^data:image/[^;]*;base64,\\s*$")

/**
 * When an executed tool returns exactly one valid image (e.g. `generate_image` or an image plugin),
 * render a clean tool bar above and display the image as a standalone URL-style large image below.
 * Multi-image tool outputs keep the compact thumbnail strip inside the tool card.
 */
internal fun UIMessagePart.Tool.singleDisplayedToolImage(): UIMessagePart.Image? {
    if (!isExecuted ||
        approvalState is ToolApprovalState.Pending ||
        approvalState is ToolApprovalState.Denied ||
        toolName in SINGLE_TOOL_IMAGE_EXCLUDED_TOOLS
    ) return null
    val validImages = output.filterIsInstance<UIMessagePart.Image>()
        .filter { image ->
            image.url.isNotBlank() && !EMPTY_BASE64_IMAGE_REGEX.matches(image.url)
        }
    return validImages.singleOrNull()
}
