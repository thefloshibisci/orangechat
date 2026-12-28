/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools.local

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.ToolInvocationContext
import me.rerere.rikkahub.service.ActionLogEntry
import me.rerere.rikkahub.service.readable
import me.rerere.rikkahub.service.releaseWindow
import me.rerere.rikkahub.service.traverseTree
import me.rerere.rikkahub.service.useNode

private const val DEFAULT_MAX_NODES = 500
private const val MAX_NODES_HARD_CEILING = 2000

internal class NodeOutput {
    val nodes = mutableListOf<JsonObject>()
    private var remaining = 128_000

    fun add(node: JsonObject): Boolean {
        remaining -= node.toString().length + 1
        if (remaining < 0) return false
        nodes.add(node)
        return true
    }
}

internal fun nodeToJson(
    node: AccessibilityNodeInfo,
    windowId: Int,
    traversalIndex: Int,
): JsonObject {
    if (!node.readable) return buildJsonObject { }
    val rect = Rect()
    node.getBoundsInScreen(rect)
    return buildJsonObject {
        put("node_id", "${windowId}:${traversalIndex}")
        put("bounds", buildJsonArray {
            add(rect.left); add(rect.top); add(rect.right); add(rect.bottom)
        })
        put("class", node.className?.toString()?.take(512) ?: "")
        node.text?.toString()?.take(512)?.takeIf { it.isNotEmpty() }?.let { put("text", it) }
        node.contentDescription?.toString()?.take(512)?.takeIf { it.isNotEmpty() }?.let {
            put("content_description", it)
        }
        node.viewIdResourceName?.take(512)?.takeIf { it.isNotEmpty() }?.let { put("view_id", it) }
        put("clickable", node.isClickable)
        put("scrollable", node.isScrollable)
        put("editable", node.isEditable)
        put("enabled", node.isEnabled)
    }
}

internal fun defaultFilter(n: AccessibilityNodeInfo, depth: Int): Boolean {
    if (!n.readable) return false
    if (n.isClickable || n.isScrollable || n.isEditable) return true
    return !n.text.isNullOrEmpty() || !n.contentDescription.isNullOrEmpty()
}

fun readWindowTreeTool(
    invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
    streamer: InteractiveToolStreamer = InteractiveToolStreamer.NoOp,
): Tool = Tool(
    name = "read_window_tree",
    description = "Snapshot of the active window's a11y node tree. Default filters to visible nodes that are clickable / scrollable / editable / have text or content_description. verbose=true includes other visible non-password nodes (use sparingly). max_nodes caps result (default 500, max 2000). package_name optionally restricts + errors if the foreground app doesn't match.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("verbose", buildJsonObject {
                    put("type", "boolean")
                    put("description", "If true, return all visible non-password nodes (default false applies the filter)")
                })
                put("max_nodes", buildJsonObject {
                    put("type", "integer")
                    put("description", "Cap on returned nodes (default 500, max 2000)")
                })
                put("package_name", buildJsonObject {
                    put("type", "string")
                    put("description", "If set, return wrong_foreground_app error if the foreground app does not match")
                })
            }
        )
    },
    execute = { input ->
        val verbose = input.jsonObject["verbose"]?.jsonPrimitive?.booleanOrNull
        val limit = input.jsonObject["max_nodes"]?.jsonPrimitive?.intOrNull
        if (("verbose" in input.jsonObject && verbose == null) || ("max_nodes" in input.jsonObject && limit == null)) {
            return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                put("error", "verbose must be boolean and max_nodes must be an integer")
            }.toString()))
        }
        val maxNodesRaw = limit ?: DEFAULT_MAX_NODES
        val maxNodes = maxNodesRaw.coerceIn(1, MAX_NODES_HARD_CEILING)
        val pkgFilter = input.jsonObject["package_name"]?.jsonPrimitive?.contentOrNull

        val payload = AccessibilityServiceHandle.withService { svc ->
            wakeScreenIfNeeded(svc)?.let { return@withService it }
            val root = svc.rootInActiveWindow
            if (root == null) {
                svc.appendLog(
                    ActionLogEntry(
                        type = "read_window_tree",
                        paramsSummary = "no_active_window",
                        success = false,
                        timestampMs = System.currentTimeMillis(),
                    )
                )
                return@withService buildJsonObject {
                    put("error", "no_active_window")
                    put("nodes", buildJsonArray { })
                }
            }
            root.useNode {
                val pkg = root.packageName?.toString()?.take(512).orEmpty()
                if (pkgFilter != null && pkgFilter != pkg) {
                    svc.appendLog(
                        ActionLogEntry(
                            type = "read_window_tree",
                            paramsSummary = "wrong_pkg current=$pkg",
                            success = false,
                            timestampMs = System.currentTimeMillis(),
                        )
                    )
                    return@withService buildJsonObject {
                        put("error", "wrong_foreground_app")
                        put("current", pkg)
                        put("nodes", buildJsonArray { })
                    }
                }
                val output = NodeOutput()
                val (emitted, seen, truncated) = traverseTree(
                    root = root,
                    filter = if (verbose == true) ({ _, _ -> true }) else (::defaultFilter),
                    cap = maxNodes,
                    emit = { n, _, idx ->
                        output.add(nodeToJson(n, root.windowId, idx))
                    }
                )
                svc.appendLog(
                    ActionLogEntry(
                        type = "read_window_tree",
                        paramsSummary = "$emitted/$seen nodes, pkg=$pkg" + if (verbose == true) ", verbose" else "",
                        success = true,
                        timestampMs = System.currentTimeMillis(),
                    )
                )
                buildJsonObject {
                    put("nodes", buildJsonArray { output.nodes.forEach { add(it) } })
                    put("truncated", truncated)
                    put("total_seen", seen)
                    put("package", pkg)
                    val window = if (root.readable) root.window else null
                    try {
                        put("window_title", window?.title?.toString()?.take(512).orEmpty())
                    } finally {
                        window?.releaseWindow()
                    }
                }
            }
        }
        streamer.streamIfHeadless(invocationContext, "ReadWindowTree")
        listOf(UIMessagePart.Text(payload.toString()))
    }
)
