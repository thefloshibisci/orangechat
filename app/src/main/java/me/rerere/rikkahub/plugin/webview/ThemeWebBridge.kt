/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.plugin.webview

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.plugin.model.PluginInfo
import me.rerere.rikkahub.theme.orange.OrangeThemeJson
import me.rerere.rikkahub.theme.orange.OrangeThemeManager
import me.rerere.rikkahub.theme.orange.OrangeThemeOpResult
import me.rerere.rikkahub.theme.orange.OrangeThemeSpec
import org.json.JSONObject

/**
 * 主题管理桥接：只把 `OrangeThemeManager` 的受控操作暴露给声明了 `theme.manage` 权限的插件。
 *
 * 安全边界：
 *  - 插件不能指定任意文件路径：导入/预览 ZIP 一律由原生活动通过系统 SAF 选择器拿 Uri；
 *  - 插件不能直接读写 `filesDir/themes`：只能调 manager 的方法；
 *  - 主题素材通过 `https://theme.invalid/...` 的受信拦截 URL 提供（见 PluginWebViewClient）。
 */
internal class ThemeWebBridge(
    private val pluginInfo: PluginInfo,
    private val manager: OrangeThemeManager,
    private val scope: CoroutineScope,
    private val pickZip: ((Uri?) -> Unit) -> Unit,
    private val post: (String) -> Unit,
    private val progress: (String) -> Unit,
) {
    val allowed: Boolean
        get() = "theme.manage" in pluginInfo.manifest.permissions

    fun handle(method: String, params: Map<String, String>): Boolean {
        if (!method.startsWith("theme")) return false
        val callbackId = params["callbackId"]
        fun reply(obj: JSONObject) {
            post(pluginBridgeJsonJavascript(callbackId, obj.toString()))
        }
        if (!allowed) {
            reply(error("permission_denied", "插件未声明 theme.manage 权限，无法调用主题接口"))
            return true
        }
        try {
            when (method) {
                "themeList" -> scope.launch {
                    try {
                        val state = manager.state.value
                        reply(JSONObject().apply {
                            put("ok", true)
                            put("activeId", state.activeId ?: JSONObject.NULL)
                            put("activeWarning", state.activeWarning ?: JSONObject.NULL)
                            put("themes", OrangeThemeJson.summaryList(state.installed, state.activeId))
                        })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reply(error("unavailable", "读取主题列表失败：${e.message ?: "未知错误"}"))
                    }
                }

                "themeActive" -> scope.launch {
                    try {
                        val state = manager.state.value
                        val activeId = state.activeId
                        val active = activeId?.let { manager.previewInstalled(it) }
                        reply(JSONObject().apply {
                            put("ok", true)
                            put("activeId", activeId ?: JSONObject.NULL)
                            put("activeWarning", state.activeWarning ?: JSONObject.NULL)
                            put(
                                "active",
                                active?.let { OrangeThemeJson.preview(it, assetBaseInstalled(it.theme.id)) } ?: JSONObject.NULL,
                            )
                        })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reply(error("unavailable", "读取当前主题失败：${e.message ?: "未知错误"}"))
                    }
                }

                "themeDetail" -> {
                    val id = params["id"].orEmpty()
                    scope.launch {
                        try {
                            val detail = manager.detail(id)
                            if (detail == null) reply(error("not_found", "主题不存在：$id"))
                            else reply(JSONObject().apply {
                                put("ok", true)
                                put("detail", OrangeThemeJson.detail(detail, assetBaseInstalled(id)))
                            })
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            reply(error("unavailable", "读取主题详情失败：${e.message ?: "未知错误"}"))
                        }
                    }
                }

                "themePreview" -> {
                    val id = params["id"].orEmpty()
                    scope.launch {
                        try {
                            val preview = manager.previewInstalled(id)
                            if (preview == null) reply(error("not_found", "主题不存在：$id"))
                            else reply(JSONObject().apply {
                                put("ok", true)
                                put("preview", OrangeThemeJson.preview(preview, assetBaseInstalled(id)))
                            })
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            reply(error("unavailable", "预览主题失败：${e.message ?: "未知错误"}"))
                        }
                    }
                }

                "themePreviewZip" -> pickZip { uri ->
                    if (uri == null) {
                        progress("")
                        reply(error("cancelled", "已取消选择 ZIP"))
                    } else scope.launch {
                        try {
                            progress("validating")
                            val result = manager.previewZip(uri) { stage -> progress(stage) }
                            val preview = result.getOrElse { error ->
                                reply(error("invalid_package", error.message ?: "主题包校验失败"))
                                return@launch
                            }
                            // 直接用本次预览暂存目录名作 token（与 previewZip 串行化配合，避免被并发预览换掉）。
                            val token = preview.stagingDir
                                ?.substringAfterLast('/')
                                ?.takeIf { TOKEN_REGEX.matches(it) }
                                ?: manager.latestPreviewToken()
                            if (token == null) {
                                reply(error("unavailable", "无法暂存主题预览"))
                                return@launch
                            }
                            reply(JSONObject().apply {
                                put("ok", true)
                                put("token", token)
                                put("preview", OrangeThemeJson.preview(preview, assetBasePreview(token)))
                            })
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            reply(error("invalid_package", "主题包校验失败：${e.message ?: "未知错误"}"))
                        } finally {
                            progress("")
                        }
                    }
                }

                "themeImport" -> pickZip { uri ->
                    if (uri == null) {
                        progress("")
                        reply(error("cancelled", "已取消选择 ZIP"))
                    } else scope.launch {
                        try {
                            progress("validating")
                            val result = manager.importZip(uri) { stage -> progress(stage) }
                            reply(OrangeThemeJson.opResult(result).apply { put("ok", result.ok) })
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            reply(error("unavailable", "导入失败：${e.message ?: "未知错误"}"))
                        } finally {
                            progress("")
                        }
                    }
                }

                "themeApply" -> {
                    val id = params["id"].orEmpty()
                    val resetDisplayOverrides = params["resetDisplayOverrides"]?.lowercase() != "false" &&
                        params["resetDisplayOverrides"] != "0"
                    scope.launch {
                        try {
                            val result = manager.apply(id, resetDisplayOverrides)
                            reply(OrangeThemeJson.opResult(result))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            reply(error("unavailable", "应用主题失败：${e.message ?: "未知错误"}"))
                        }
                    }
                }

                "themeDelete" -> {
                    val id = params["id"].orEmpty()
                    scope.launch {
                        try {
                            val result = manager.deleteTheme(id)
                            reply(OrangeThemeJson.opResult(result))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            reply(error("unavailable", "删除主题失败：${e.message ?: "未知错误"}"))
                        }
                    }
                }

                "themeRestoreDefault" -> scope.launch {
                    try {
                        reply(OrangeThemeJson.opResult(manager.restoreDefault()))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reply(error("unavailable", "恢复默认主题失败：${e.message ?: "未知错误"}"))
                    }
                }

                "themeClearPreview" -> scope.launch {
                    try {
                        withContext(Dispatchers.IO) { manager.clearPreviews() }
                        reply(JSONObject().apply { put("ok", true) })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reply(error("unavailable", "清理预览缓存失败"))
                    }
                }

                else -> {
                    reply(error("unknown_method", "未知主题接口：$method"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "theme bridge error $method", e)
            reply(error("unavailable", "主题接口异常：${e.message ?: "未知错误"}"))
        }
        return true
    }

    private fun error(code: String, message: String): JSONObject = JSONObject().apply {
        put("ok", false)
        put("code", code)
        put("message", message)
    }

    companion object {
        private const val TAG = "ThemeWebBridge"
        const val THEME_ASSET_HOST = "theme.invalid"
        /** 与 OrangeThemeZipReader 的主题 id 规则一致；素材 URL 的 installed 段必须是合法 id。 */
        val ID_REGEX = Regex("[a-z0-9][a-z0-9._-]{1,63}")
        /** previewZip 生成的 12 位小写十六进制 token。 */
        val TOKEN_REGEX = Regex("[a-f0-9]{12}")

        fun assetBaseInstalled(themeId: String): String = "https://$THEME_ASSET_HOST/installed/$themeId/"
        fun assetBasePreview(token: String): String = "https://$THEME_ASSET_HOST/preview/$token/"
    }
}
