/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools.local

import android.content.Context
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.view.Display
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Suppress("DEPRECATION")
internal fun Context.displayBounds(): Rect {
    val size = android.graphics.Point()
    getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.getRealSize(size)
    return Rect(0, 0, size.x, size.y)
}

internal fun Rect.coordinateError(vararg points: Pair<Double, Double>): JsonObject? {
    if (points.all { (x, y) -> x >= 0 && y >= 0 && x.toFloat() < width() && y.toFloat() < height() }) return null
    return buildJsonObject {
        put("error", if (isEmpty) "display_unavailable" else "coordinates_out_of_bounds")
        put("width", width())
        put("height", height())
        put("recovery", "Use screen pixels with 0 <= x < ${width()} and 0 <= y < ${height()}")
    }
}

internal suspend fun wakeScreenIfNeeded(context: Context): JsonObject? {
    try {
        if (ScreenWaker.isInteractive(context)) return null
        ScreenWaker.wakeIfOff(context)
        repeat(10) {
            delay(50)
            if (ScreenWaker.isInteractive(context)) return null
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: RuntimeException) {
        // A device policy can prevent waking the display.
    }
    return buildJsonObject { put("error", "screen_not_interactive") }
}
