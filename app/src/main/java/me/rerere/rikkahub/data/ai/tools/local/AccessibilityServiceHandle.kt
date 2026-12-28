/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools.local

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.provider.Settings
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.rikkahub.RikkaHubApp
import me.rerere.rikkahub.service.RikkaAccessibilityService

enum class AccessibilityStatus(val label: String, val hint: String) {
    DISABLED("无障碍服务未开启", "请在系统无障碍设置中开启当前版本的西瓜瓣服务"),
    ENABLED_NOT_CONNECTED("无障碍服务已授权，未连接", "请重新开关服务，若反复断开，请检查后台运行和省电限制"),
    CONNECTED("无障碍服务已连接", "服务正在运行，可在系统设置中管理授权"),
}

internal fun accessibilityStatus(enabled: Boolean, connected: Boolean): AccessibilityStatus = when {
    !enabled -> AccessibilityStatus.DISABLED
    !connected -> AccessibilityStatus.ENABLED_NOT_CONNECTED
    else -> AccessibilityStatus.CONNECTED
}

internal fun containsComponent(enabled: String, expected: ComponentName): Boolean =
    enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == expected }

object AccessibilityServiceHandle {
    fun isEnabledInSettings(ctx: Context): Boolean = runCatching {
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        containsComponent(enabled, ComponentName(ctx, RikkaAccessibilityService::class.java))
    }.getOrDefault(false)

    fun isRunning(): Boolean = RikkaAccessibilityService.instance != null

    fun status(ctx: Context) = accessibilityStatus(isEnabledInSettings(ctx), isRunning())

    fun observe(ctx: Context): Flow<AccessibilityStatus> {
        val app = ctx.applicationContext
        val changes = callbackFlow<Unit> {
            val observer = object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) { trySend(Unit) }
            }
            val uri = Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val registered = runCatching { app.contentResolver.registerContentObserver(uri, false, observer) }.isSuccess
            trySend(Unit)
            awaitClose { if (registered) app.contentResolver.unregisterContentObserver(observer) }
        }
        return changes.combine(RikkaAccessibilityService.connectedFlow) { _, connected ->
            accessibilityStatus(isEnabledInSettings(app), connected)
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    fun openSettings(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "无法打开，请手动进入系统设置中的无障碍服务", Toast.LENGTH_LONG).show()
        }
    }

    suspend fun withService(
        block: suspend (RikkaAccessibilityService) -> JsonObject
    ): JsonObject = withContext(Dispatchers.IO) {
        val svc = RikkaAccessibilityService.instance
        val ctx = svc ?: RikkaHubApp.INSTANCE
        val state = ctx?.let { accessibilityStatus(isEnabledInSettings(it), svc != null) }
            ?: AccessibilityStatus.DISABLED
        if (svc == null || state != AccessibilityStatus.CONNECTED) notActiveEnvelope(state) else block(svc)
    }

    fun notActiveEnvelope(state: AccessibilityStatus = AccessibilityStatus.DISABLED): JsonObject = buildJsonObject {
        put("error", "AccessibilityService not active")
        put("status", state.name)
        put("recovery", state.hint)
    }
}
