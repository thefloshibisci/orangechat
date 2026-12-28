/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools.local

import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.AgentTurnTracker
import me.rerere.rikkahub.data.ai.tools.ToolInvocationContext
import me.rerere.rikkahub.service.ActionLogEntry
import me.rerere.rikkahub.service.readable
import me.rerere.rikkahub.service.releaseNode
import me.rerere.rikkahub.service.traverseTree
import me.rerere.rikkahub.service.useNode

private val ALLOWED_DIRECTIONS = setOf("up", "down", "left", "right")
private const val SCROLL_GESTURE_MS = 300L

private fun scrollAction(direction: String) = when (direction) {
    "up" -> AccessibilityAction.ACTION_SCROLL_UP
    "down" -> AccessibilityAction.ACTION_SCROLL_DOWN
    "left" -> AccessibilityAction.ACTION_SCROLL_LEFT
    else -> AccessibilityAction.ACTION_SCROLL_RIGHT
}

internal fun scrollPath(bounds: Rect, direction: String, x: Int?, y: Int?): Path? {
    if (bounds.width() < 6 || bounds.height() < 6) return null
    val dx = bounds.width() / 6f
    val dy = bounds.height() / 6f
    val cx = (x?.toFloat() ?: bounds.exactCenterX()).coerceIn(bounds.left + dx, bounds.right - dx)
    val cy = (y?.toFloat() ?: bounds.exactCenterY()).coerceIn(bounds.top + dy, bounds.bottom - dy)
    val vertical = direction == "up" || direction == "down"
    val reverse = direction == "down" || direction == "right"
    val startX = if (vertical) cx else bounds.left + dx
    val endX = if (vertical) cx else bounds.right - dx
    val startY = if (vertical) bounds.top + dy else cy
    val endY = if (vertical) bounds.bottom - dy else cy
    return Path().apply {
        if (reverse) {
            moveTo(endX, endY)
            lineTo(startX, startY)
        } else {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
    }
}

fun scrollTool(
    invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
    streamer: InteractiveToolStreamer = InteractiveToolStreamer.NoOp,
): Tool = Tool(
    name = "scroll",
    description = """
        Scroll the active window in the given direction (up/down/left/right). If x and y are
        provided, scrolls the scrollable container at that point; otherwise scrolls the first
        scrollable container found. Falls back to a swipe gesture if no scrollable container
        can be located. Returns {success: bool, reason?: string}.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("direction", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        add("up"); add("down"); add("left"); add("right")
                    })
                })
                put("x", buildJsonObject { put("type", "number"); put("description", "Optional anchor px") })
                put("y", buildJsonObject { put("type", "number"); put("description", "Optional anchor px") })
            },
            required = listOf("direction")
        )
    },
    execute = { input ->
        AgentTurnTracker.recordAutomationAction()
        val direction = input.jsonObject["direction"]?.jsonPrimitive?.contentOrNull
        if (direction == null || direction !in ALLOWED_DIRECTIONS) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("error", "direction must be one of [up, down, left, right]")
                    }.toString()
                )
            )
        }
        val anchorX = input.jsonObject["x"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }
        val anchorY = input.jsonObject["y"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }

        val payload = AccessibilityServiceHandle.withService { svc ->
            val screen = svc.displayBounds()
            if ("x" in input.jsonObject || "y" in input.jsonObject) {
                if (anchorX == null || anchorY == null) {
                    return@withService buildJsonObject { put("error", "provide both x and y as finite numbers") }
                }
                screen.coordinateError(anchorX to anchorY)?.let { return@withService it }
            }
            wakeScreenIfNeeded(svc)?.let { return@withService it }
            val root = svc.rootInActiveWindow
                ?: return@withService buildJsonObject { put("error", "no_active_window") }
            val x = anchorX?.toInt()
            val y = anchorY?.toInt()
            val area = Rect()
            val action = scrollAction(direction)
            var usedNode = false
            val ok = root.useNode {
                root.getBoundsInScreen(area)
                if (!root.readable || !area.intersect(screen) || (x != null && y != null && !area.contains(x, y))) {
                    return@withService buildJsonObject { put("error", "no_visible_scroll_area") }
                }
                val window = Rect(area)
                var target: AccessibilityNodeInfo? = null
                var bestDepth = -1
                try {
                    traverseTree(root, cap = 4096) { node, depth, _ ->
                        if (depth > bestDepth && (node.isScrollable || action in node.actionList)) {
                            val bounds = Rect()
                            node.getBoundsInScreen(bounds)
                            if (bounds.intersect(window) && (x == null || y == null || bounds.contains(x, y))) {
                                @Suppress("DEPRECATION")
                                val copy = AccessibilityNodeInfo.obtain(node)
                                target?.releaseNode()
                                target = copy
                                bestDepth = depth
                                area.set(bounds)
                            }
                        }
                        x != null || target == null
                    }
                    target?.let { node ->
                        usedNode = action in node.actionList && runCatching { node.performAction(action.id) }
                            .getOrDefault(false)
                    }
                } finally {
                    target?.releaseNode()
                }
                if (usedNode) true else {
                    if (bestDepth < 0 && x != null && y != null) {
                        // No exposed container. Keep the swipe local to the supplied anchor.
                        val dx = (window.width() / 5).coerceAtLeast(1)
                        val dy = (window.height() / 5).coerceAtLeast(1)
                        area.intersect(x - dx, y - dy, x + dx, y + dy)
                    }
                    val path = scrollPath(area, direction, x, y) ?: return@useNode false
                    svc.dispatchGestureAsync(
                        GestureDescription.Builder()
                            .addStroke(GestureDescription.StrokeDescription(path, 0L, SCROLL_GESTURE_MS))
                            .build()
                    )
                }
            }
            svc.appendLog(
                ActionLogEntry(
                    type = "scroll",
                    paramsSummary = "$direction" + (if (usedNode) " (node)" else " (fallback swipe)"),
                    success = ok,
                    timestampMs = System.currentTimeMillis(),
                )
            )
            buildJsonObject {
                put("success", ok)
                if (!ok) put("reason", "no_scroll_action_accepted")
            }
        }
        streamer.streamIfHeadless(invocationContext, "Scroll $direction")
        listOf(UIMessagePart.Text(payload.toString()))
    }
)
