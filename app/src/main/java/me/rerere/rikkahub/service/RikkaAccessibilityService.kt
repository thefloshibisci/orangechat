/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import me.rerere.rikkahub.data.service.AppLockGuard
import me.rerere.rikkahub.workflow.trigger.AppForegroundDispatcher

private const val TAG = "RikkaAccService"
private const val LOG_RING_SIZE = 50

data class ActionLogEntry(
    val type: String,
    val paramsSummary: String,
    val success: Boolean,
    val timestampMs: Long,
)

class RikkaAccessibilityService : AccessibilityService() {

    private val gestures = GestureQueue()
    private val screenshots = Mutex()
    private var nextCaptureMs = 0L
    private var callbackThread: HandlerThread? = null

    @Synchronized
    private fun callbackHandler(): Handler? {
        if (instance !== this) return null
        val thread = callbackThread ?: HandlerThread("RikkaAcc-Callback").also {
            it.start()
            callbackThread = it
        }
        return Handler(thread.looper)
    }

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private val _lastActions = MutableStateFlow<List<ActionLogEntry>>(emptyList())
    val lastActions = _lastActions.asStateFlow()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _running.value = true
        connected.value = true
        Log.i(TAG, "AccessibilityService connected")
    }

    @Synchronized
    private fun disconnect() {
        if (instance === this) {
            instance = null
            connected.value = false
            AppLockGuard.onServiceDisconnected()
        }
        _running.value = false
        _lastActions.value = emptyList()
        callbackThread?.quitSafely()
        callbackThread = null
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val fallback = when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> event.packageName?.toString()?.takeIf { it.isNotBlank() }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> null
            else -> return
        }
        if (!AppLockGuard.needsForeground && !AppForegroundDispatcher.hasConsumers) return
        val foreground = runCatching { currentApplicationPackage(beneathOverlay = true) }.getOrNull()
        val pkg = foreground ?: fallback ?: return
        AppLockGuard.onForegroundChange(pkg, foreground)
        AppForegroundDispatcher.onForegroundChange(pkg)
    }

    override fun onInterrupt() {
        // Required override; no-op.
    }

    fun currentApplicationPackage(beneathOverlay: Boolean = false): String? {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val root = (apps.firstOrNull { it.isActive || it.isFocused }
            ?: if (beneathOverlay) apps.firstOrNull() else null)?.root
            ?: if (beneathOverlay) null else rootInActiveWindow
        return root?.useNode { it.packageName?.toString()?.takeIf(String::isNotBlank) }
    }

    fun appendLog(entry: ActionLogEntry) {
        _lastActions.update { (it + entry).takeLast(LOG_RING_SIZE) }
    }

    suspend fun dispatchGestureAsync(gesture: GestureDescription): Boolean {
        val duration = (0 until gesture.strokeCount).maxOf { index ->
            val stroke = gesture.getStroke(index)
            stroke.startTime + stroke.duration
        }
        return gestures.run(duration) { onComplete ->
            val handler = callbackHandler() ?: return@run false
            val callback = object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription) {
                    onComplete(true)
                }
                override fun onCancelled(d: GestureDescription) {
                    onComplete(false)
                }
            }
            dispatchGesture(gesture, callback, handler)
        }
    }

    fun buildTapPath(x: Float, y: Float): Path = Path().apply { moveTo(x, y) }

    fun buildSwipePath(sx: Float, sy: Float, ex: Float, ey: Float): Path = Path().apply {
        moveTo(sx, sy)
        lineTo(ex, ey)
    }

    /**
     * Captures a screenshot of the given display. Suspends until callback fires; returns
     * ScreenshotOutcome.Success(softwareBitmap) or Failure(reason). The success bitmap is a
     * software bitmap (ARGB_8888) — caller MUST call bitmap.recycle() when done to free
     * native memory. Returns Failure("api_too_low") on Android < 11 (API 30).
     */
    suspend fun captureScreenshot(displayId: Int, windowId: Int? = null): ScreenshotOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ScreenshotOutcome.Failure("api_too_low")
        }
        if (!screenshots.tryLock()) return ScreenshotOutcome.Failure("rate_limited")
        var result: ScreenshotOutcome? = null
        try {
            if (SystemClock.elapsedRealtime() < nextCaptureMs) return ScreenshotOutcome.Failure("rate_limited")
            nextCaptureMs = SystemClock.elapsedRealtime() + 500
            val completed = withTimeoutOrNull(4_000L) {
                result = requestScreenshot(displayId, windowId)
                true
            }
            if (completed == null) return ScreenshotOutcome.Failure("timeout")
            val outcome = checkNotNull(result)
            if (outcome == ScreenshotOutcome.Failure("rate_limited")) {
                nextCaptureMs = SystemClock.elapsedRealtime() + 650
            }
            result = null // Transfer ownership only after the timeout scope exits.
            return outcome
        } catch (_: SecurityException) {
            return ScreenshotOutcome.Failure("no_access")
        } catch (_: IllegalArgumentException) {
            return ScreenshotOutcome.Failure("invalid_capture_target")
        } finally {
            (result as? ScreenshotOutcome.Success)?.bitmap?.recycle()
            screenshots.unlock()
        }
    }

    @androidx.annotation.RequiresApi(30)
    private suspend fun requestScreenshot(displayId: Int, windowId: Int?): ScreenshotOutcome =
        suspendCancellableCoroutine { cont ->
            val executor = kotlinx.coroutines.Dispatchers.IO.asExecutor()
            val callback = object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        if (!cont.isActive) {
                            result.hardwareBuffer.close()
                            return
                        }
                        val bmp = try {
                            val hardware = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            try {
                                hardware?.copy(Bitmap.Config.ARGB_8888, false)
                            } finally {
                                hardware?.recycle()
                            }
                        } finally {
                            result.hardwareBuffer.close()
                        }
                        if (cont.isActive) {
                            cont.resume(
                                if (bmp != null) ScreenshotOutcome.Success(bmp)
                                else ScreenshotOutcome.Failure("bitmap_decode_failed"),
                                onCancellation = { _, outcome, _ ->
                                    (outcome as? ScreenshotOutcome.Success)?.bitmap?.recycle()
                                },
                            )
                        } else {
                            bmp?.recycle()
                        }
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.resume(ScreenshotOutcome.Failure("bitmap_decode_failed"))
                    }
                }

                override fun onFailure(errorCode: Int) {
                    val reason = when (errorCode) {
                        ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "rate_limited"
                        ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "no_access"
                        ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR -> "internal_error"
                        ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> "secure_window"
                        else -> "error_code_$errorCode"
                    }
                    if (cont.isActive) cont.resume(ScreenshotOutcome.Failure(reason))
                }
            }
            if (Build.VERSION.SDK_INT >= 34 && windowId != null) {
                takeScreenshotOfWindow(windowId, executor, callback)
            } else {
                takeScreenshot(displayId, executor, callback)
            }
        }

    sealed class ScreenshotOutcome {
        data class Success(val bitmap: Bitmap) : ScreenshotOutcome()
        data class Failure(val reason: String) : ScreenshotOutcome()
    }

    companion object {
        private val connected = MutableStateFlow(false)
        val connectedFlow = connected.asStateFlow()

        @Volatile
        var instance: RikkaAccessibilityService? = null
            private set
    }
}

internal class GestureQueue {
    private data class InFlight(val done: CompletableDeferred<Boolean>, val timeoutMs: Long)

    private val mutex = Mutex()
    private val inFlightLock = Any()
    private var inFlight: InFlight? = null

    suspend fun run(durationMs: Long, dispatch: (onComplete: (Boolean) -> Unit) -> Boolean): Boolean = mutex.withLock {
        currentCoroutineContext().ensureActive()
        val previous = synchronized(inFlightLock) { inFlight }
        if (previous != null && !previous.done.isCompleted) {
            withTimeoutOrNull(previous.timeoutMs) { previous.done.await() }
        }
        val timeoutMs = durationMs.coerceAtLeast(0L) + 2_000L
        val done = CompletableDeferred<Boolean>()
        synchronized(inFlightLock) { inFlight = InFlight(done, timeoutMs) }
        val started = try {
            dispatch { ok -> done.complete(ok) }
        } catch (t: Throwable) {
            done.complete(false)
            synchronized(inFlightLock) { if (inFlight?.done === done) inFlight = null }
            throw t
        }
        if (!started) {
            done.complete(false)
            synchronized(inFlightLock) { if (inFlight?.done === done) inFlight = null }
            return false
        }
        val outcome = try {
            withTimeoutOrNull(timeoutMs) { done.await() }
        } finally {
            if (done.isCompleted) {
                synchronized(inFlightLock) { if (inFlight?.done === done) inFlight = null }
            }
        }
        if (outcome == null) {
            synchronized(inFlightLock) { if (inFlight?.done === done) inFlight = null }
            return false
        }
        return outcome
    }
}

@Suppress("DEPRECATION")
internal fun AccessibilityWindowInfo.releaseWindow() {
    if (Build.VERSION.SDK_INT < 33) recycle()
}

@Suppress("DEPRECATION")
internal fun AccessibilityNodeInfo.releaseNode() {
    if (Build.VERSION.SDK_INT < 33) recycle()
}

internal inline fun <T> AccessibilityNodeInfo.useNode(block: (AccessibilityNodeInfo) -> T): T =
    try { block(this) } finally { releaseNode() }

internal val AccessibilityNodeInfo.readable: Boolean
    get() = isVisibleToUser && !isPassword

private class Frame(val node: AccessibilityNodeInfo, var next: Int = -1)

internal data class TreeScan(val emitted: Int, val seen: Int, val truncated: Boolean)

// Root belongs to the caller. Children are borrowed only during the visitor call.
// Count null child lookups too, so a sparse or stale tree cannot exhaust the budget.
internal suspend fun traverseTree(
    root: AccessibilityNodeInfo,
    cap: Int,
    maxVisits: Int = 4_096,
    maxDepth: Int = 48,
    budgetMs: Long = 700,
    filter: (AccessibilityNodeInfo, Int) -> Boolean = { _, _ -> true },
    emit: (AccessibilityNodeInfo, Int, Int) -> Boolean,
): TreeScan {
    val stack = ArrayDeque<Frame>()
    stack.addLast(Frame(root))
    val start = SystemClock.elapsedRealtime()
    val context = currentCoroutineContext()
    var seen = 0
    var attempts = 1
    var emitted = 0
    var truncated = false
    fun pop() {
        val node = stack.removeLast().node
        if (node !== root) node.releaseNode()
    }
    try {
        while (stack.isNotEmpty()) {
            context.ensureActive()
            if (emitted >= cap || attempts > maxVisits || SystemClock.elapsedRealtime() - start >= budgetMs) {
                truncated = true
                break
            }
            val frame = stack.last()
            val node = frame.node
            val depth = stack.lastIndex
            if (frame.next < 0) {
                seen++
                if (!node.readable) {
                    pop()
                    continue
                }
                if (filter(node, depth)) {
                    emitted++
                    if (!emit(node, depth, seen) || emitted >= cap) {
                        truncated = true
                        break
                    }
                }
                frame.next = 0
            }
            if (frame.next >= node.childCount) {
                pop()
            } else if (depth >= maxDepth) {
                truncated = true
                pop()
            } else if (attempts >= maxVisits) {
                truncated = true
                break
            } else {
                attempts++
                node.getChild(frame.next++)?.let { stack.addLast(Frame(it)) }
            }
        }
    } finally {
        while (stack.isNotEmpty()) pop()
    }
    return TreeScan(emitted, seen, truncated)
}
