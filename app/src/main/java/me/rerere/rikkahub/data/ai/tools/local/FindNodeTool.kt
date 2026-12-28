/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools.local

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
import me.rerere.rikkahub.data.ai.AgentTurnTracker
import me.rerere.rikkahub.data.ai.tools.ToolInvocationContext
import me.rerere.rikkahub.service.ActionLogEntry
import me.rerere.rikkahub.service.RikkaAccessibilityService
import me.rerere.rikkahub.service.readable
import me.rerere.rikkahub.service.releaseNode
import me.rerere.rikkahub.service.traverseTree
import me.rerere.rikkahub.service.useNode

private val ALLOWED_BY = setOf("text", "content_description", "view_id_resource_name")

internal fun matchesSelector(candidate: CharSequence?, value: String, exact: Boolean): Boolean =
    candidate != null && if (exact) candidate.toString() == value else candidate.contains(value)

private inline fun withAncestor(
    target: AccessibilityNodeInfo,
    predicate: (AccessibilityNodeInfo) -> Boolean,
    action: (AccessibilityNodeInfo) -> JsonObject,
): JsonObject? {
    var node = target
    repeat(49) {
        val parent = try {
            if (!node.readable) return null
            if (predicate(node)) return action(node)
            node.parent
        } finally {
            if (node !== target) node.releaseNode()
        }
        node = parent ?: return null
    }
    if (node !== target) node.releaseNode()
    return null
}

private suspend fun RikkaAccessibilityService.selectNodes(
    by: String,
    value: String,
    pkgFilter: String?,
    exact: Boolean,
    nth: Int? = null,
    action: ((AccessibilityNodeInfo) -> JsonObject)? = null,
): JsonObject {
    fun errorResult(reason: String, pkg: String? = null) = buildJsonObject {
        put("error", reason)
        if (pkg != null) put("current", pkg)
        if (nth == null) put("matches", buildJsonArray {})
    }
    val root = rootInActiveWindow ?: return errorResult("no_active_window")
    return root.useNode {
        val pkg = root.packageName?.toString().orEmpty()
        if (pkgFilter != null && pkgFilter != pkg) return errorResult("wrong_foreground_app", pkg.take(512))
        val output = NodeOutput()
        var count = 0
        var result: JsonObject? = null
        val scan = traverseTree(root, cap = if (nth == null) 50 else 4096, filter = { node, _ ->
            val candidate = when (by) {
                "text" -> node.text
                "content_description" -> node.contentDescription
                else -> node.viewIdResourceName
            }
            matchesSelector(candidate, value, exact)
        }) { node, _, _ ->
            val index = count++
            when {
                nth == null -> output.add(nodeToJson(node, root.windowId, index))
                index != nth -> true
                else -> {
                    result = checkNotNull(action)(node)
                    false
                }
            }
        }
        if (nth != null) return result ?: buildJsonObject {
            put("error", when {
                scan.truncated -> "search_truncated"
                count == 0 -> "no_match"
                else -> "nth_out_of_range"
            })
            put("available", count)
        }
        appendLog(ActionLogEntry("find_node", "$by -> ${output.nodes.size}", true, System.currentTimeMillis()))
        buildJsonObject {
            put("matches", buildJsonArray { output.nodes.forEach { add(it) } })
            put("truncated", scan.truncated)
        }
    }
}

private fun parseSelector(input: kotlinx.serialization.json.JsonElement): Triple<String?, String?, String?> {
    val by = input.jsonObject["by"]?.jsonPrimitive?.contentOrNull
    val value = input.jsonObject["value"]?.jsonPrimitive?.contentOrNull
    val pkg = input.jsonObject["package_name"]?.jsonPrimitive?.contentOrNull
    return Triple(by, value, pkg)
}

fun findNodeTool(
    invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
    streamer: InteractiveToolStreamer = InteractiveToolStreamer.NoOp,
): Tool = Tool(
    name = "find_node",
    description = """
        Find accessibility nodes in the active window matching a selector. by: text |
        content_description | view_id_resource_name. Returns {matches: [...]} with at most 50
        node summaries. Use read_window_tree first to see what's available, then this for
        targeted lookups.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("by", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray { add("text"); add("content_description"); add("view_id_resource_name") })
                    put("description", "Selector axis")
                })
                put("value", buildJsonObject {
                    put("type", "string")
                    put("description", "Selector value")
                })
                put("exact", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Exact match by default. Set false for case-sensitive substring matching.")
                })
                put("package_name", buildJsonObject {
                    put("type", "string")
                    put("description", "Optional foreground package guard")
                })
            },
            required = listOf("by", "value")
        )
    },
    execute = { input ->
        val (by, value, pkgFilter) = parseSelector(input)
        val exact = input.jsonObject["exact"]?.jsonPrimitive?.booleanOrNull
            ?: if ("exact" in input.jsonObject) return@Tool listOf(UIMessagePart.Text(
                buildJsonObject { put("error", "exact must be boolean") }.toString()
            )) else true
        if (by == null || by !in ALLOWED_BY || value == null || (!exact && value.isBlank())) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("error", "by must be one of [text, content_description, view_id_resource_name] and value is required")
                    }.toString()
                )
            )
        }
        val payload = AccessibilityServiceHandle.withService { svc ->
            wakeScreenIfNeeded(svc)?.let { return@withService it }
            svc.selectNodes(by, value, pkgFilter, exact)
        }
        streamer.streamIfHeadless(invocationContext, "FindNode $by")
        listOf(UIMessagePart.Text(payload.toString()))
    }
)

fun clickNodeTool(
    invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
    streamer: InteractiveToolStreamer = InteractiveToolStreamer.NoOp,
): Tool = Tool(
    name = "click_node",
    description = """
        Find an accessibility node by selector and tap it via ACTION_CLICK. If the matched node
        is not clickable but a clickable ancestor exists, the ancestor is clicked instead.
        nth (default 0) disambiguates when multiple nodes match. Returns {success, clicked, ...}
        or a structured error.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("by", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray { add("text"); add("content_description"); add("view_id_resource_name") })
                })
                put("value", buildJsonObject { put("type", "string") })
                put("exact", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Exact match by default. Set false for case-sensitive substring matching.")
                })
                put("package_name", buildJsonObject { put("type", "string") })
                put("nth", buildJsonObject {
                    put("type", "integer")
                    put("description", "Zero-based index when multiple nodes match (default 0)")
                })
            },
            required = listOf("by", "value")
        )
    },
    execute = { input ->
        AgentTurnTracker.recordAutomationAction()
        val (by, value, pkgFilter) = parseSelector(input)
        val exact = input.jsonObject["exact"]?.jsonPrimitive?.booleanOrNull
            ?: if ("exact" in input.jsonObject) return@Tool listOf(UIMessagePart.Text(
                buildJsonObject { put("error", "exact must be boolean") }.toString()
            )) else true
        val nth = input.jsonObject["nth"]?.jsonPrimitive?.intOrNull ?: if ("nth" in input.jsonObject) -1 else 0
        if (by == null || by !in ALLOWED_BY || value == null || (!exact && value.isBlank())) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("error", "by must be one of [text, content_description, view_id_resource_name] and value is required")
                    }.toString()
                )
            )
        }
        if (nth < 0) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("error", "nth must be >= 0")
                    }.toString()
                )
            )
        }
        val payload = AccessibilityServiceHandle.withService { svc ->
            wakeScreenIfNeeded(svc)?.let { return@withService it }
            svc.selectNodes(by, value, pkgFilter, exact, nth) { target ->
                withAncestor(target, { it.isClickable }) { clickable ->
                    val ok = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    svc.appendLog(ActionLogEntry("click_node", "$by nth=$nth", ok, System.currentTimeMillis()))
                    buildJsonObject {
                        put("success", ok)
                        put("clicked", buildJsonObject {
                            val rect = android.graphics.Rect()
                            clickable.getBoundsInScreen(rect)
                            put("bounds", buildJsonArray {
                                add(rect.left); add(rect.top); add(rect.right); add(rect.bottom)
                            })
                            put("text", clickable.text?.toString()?.take(512).orEmpty())
                            put("resolved_via_ancestor", clickable !== target)
                        })
                    }
                } ?: buildJsonObject { put("error", "no_clickable_ancestor") }
            }
        }
        streamer.streamIfHeadless(invocationContext, "ClickNode $by")
        listOf(UIMessagePart.Text(payload.toString()))
    }
)

/**
 * Type text into an editable accessibility node by selector. Works on standard input fields
 * (URL bars, search boxes, form fields, IME-driven text views). Does NOT work on terminals
 * like Termux because they render to a Surface and do not expose editable nodes; for Termux
 * use termux_run_command instead.
 */
fun setTextTool(
    invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
    streamer: InteractiveToolStreamer = InteractiveToolStreamer.NoOp,
): Tool = Tool(
    name = "set_text",
    description = """
        Type or replace text in an editable input field on screen. Find the field by selector
        (text / content_description / view_id_resource_name). Works for URL bars, search boxes,
        form fields. Does NOT work for terminals like Termux that render natively - for Termux
        run shell commands directly via termux_run_command. Returns {success, set_to, ...} or
        a structured error.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("by", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray { add("text"); add("content_description"); add("view_id_resource_name") })
                    put("description", "Selector axis to find the editable node")
                })
                put("value", buildJsonObject {
                    put("type", "string")
                    put("description", "Selector value to match against")
                })
                put("text", buildJsonObject {
                    put("type", "string")
                    put("description", "The text to set on the matched node")
                })
                put("exact", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Exact match by default. Set false for case-sensitive substring matching.")
                })
                put("package_name", buildJsonObject {
                    put("type", "string")
                    put("description", "Optional foreground package guard")
                })
                put("nth", buildJsonObject {
                    put("type", "integer")
                    put("description", "Zero-based index when multiple nodes match (default 0)")
                })
            },
            required = listOf("by", "value", "text")
        )
    },
    execute = { input ->
        AgentTurnTracker.recordAutomationAction()
        val (by, value, pkgFilter) = parseSelector(input)
        val exact = input.jsonObject["exact"]?.jsonPrimitive?.booleanOrNull
            ?: if ("exact" in input.jsonObject) return@Tool listOf(UIMessagePart.Text(
                buildJsonObject { put("error", "exact must be boolean") }.toString()
            )) else true
        val nth = input.jsonObject["nth"]?.jsonPrimitive?.intOrNull ?: if ("nth" in input.jsonObject) -1 else 0
        val newText = input.jsonObject["text"]?.jsonPrimitive?.contentOrNull
        if (by == null || by !in ALLOWED_BY || value == null || (!exact && value.isBlank()) || newText == null) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("error", "by, value, and text are required; by must be one of [text, content_description, view_id_resource_name]")
                    }.toString()
                )
            )
        }
        if (nth < 0) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject { put("error", "nth must be >= 0") }.toString()
                )
            )
        }
        val payload = AccessibilityServiceHandle.withService { svc ->
            wakeScreenIfNeeded(svc)?.let { return@withService it }
            svc.selectNodes(by, value, pkgFilter, exact, nth) { target ->
                withAncestor(target, { it.isEditable }) { editable ->
                    val args = android.os.Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
                    }
                    val ok = editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    svc.appendLog(ActionLogEntry("set_text", "$by nth=$nth", ok, System.currentTimeMillis()))
                    buildJsonObject {
                        put("success", ok)
                        if (!ok) put("reason", "action_rejected")
                        put("set_to", newText.take(512))
                    }
                } ?: buildJsonObject {
                    put("error", "node_not_editable")
                    put("recovery", "Select an editable field. For Termux use termux_run_command.")
                }
            }
        }
        streamer.streamIfHeadless(invocationContext, "SetText $by")
        listOf(UIMessagePart.Text(payload.toString()))
    }
)
