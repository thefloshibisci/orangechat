package me.rerere.rikkahub.data.ai.transformers

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.service.RikkaAccessibilityService
import me.rerere.rikkahub.service.traverseTree
import me.rerere.rikkahub.service.useNode
import java.util.concurrent.Executor
import kotlin.coroutines.resumeWithException

private data class ScreenWindow(val id: Int, val packageName: String)
private val ocrCompletionExecutor = Executor { it.run() }

private fun RikkaAccessibilityService.activeScreen(): ScreenWindow {
    if (RikkaAccessibilityService.instance !== this) throw ExtraInfoUnavailable(ExtraInfoIssue.ACCESSIBILITY)
    return rootInActiveWindow?.useNode { root ->
        val pkg = root.packageName?.toString()
        if (pkg.isNullOrBlank() || root.windowId < 0) throw ExtraInfoUnavailable(ExtraInfoIssue.WINDOW)
        ScreenWindow(root.windowId, pkg)
    } ?: throw ExtraInfoUnavailable(ExtraInfoIssue.WINDOW)
}

internal suspend fun readCurrentScreenText(): ExtraInfoCollectionResult = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) throw ExtraInfoUnavailable(ExtraInfoIssue.OCR_UNSUPPORTED)
    val service = RikkaAccessibilityService.instance ?: throw ExtraInfoUnavailable(ExtraInfoIssue.ACCESSIBILITY)
    val window = service.activeScreen()
    fun verifyWindow() {
        if (service.activeScreen() != window) throw ExtraInfoUnavailable(ExtraInfoIssue.WINDOW)
    }

    var screenshot = service.captureScreenshot(Display.DEFAULT_DISPLAY, window.id)
    if (screenshot is RikkaAccessibilityService.ScreenshotOutcome.Failure && screenshot.reason == "rate_limited") {
        delay(700)
        verifyWindow()
        screenshot = service.captureScreenshot(Display.DEFAULT_DISPLAY, window.id)
    }
    when (val capture = screenshot) {
        is RikkaAccessibilityService.ScreenshotOutcome.Failure -> throw ExtraInfoUnavailable(when (capture.reason) {
            "no_access" -> ExtraInfoIssue.ACCESSIBILITY
            "secure_window" -> ExtraInfoIssue.SCREEN_PROTECTED
            "rate_limited" -> ExtraInfoIssue.SCREEN_BUSY
            else -> ExtraInfoIssue.SCREEN_FAILED
        })
        is RikkaAccessibilityService.ScreenshotOutcome.Success -> {
            val bitmap = capture.bitmap
            var transferred = false
            try {
                verifyWindow()
                // Only Android 14+ per-window capture reliably reports SECURE_WINDOW;
                // on Android 11-13 full-display captures, avoid node-tree fallback so FLAG_SECURE areas cannot leak.
                val allowNodes = Build.VERSION.SDK_INT >= 34
                val bounds = Rect(0, 0, bitmap.width, bitmap.height)
                collectScreenTextWithFallback(
                    recognize = {
                        transferred = true
                        recognizeScreenBitmap(bitmap)
                    },
                    allowEmptyFallback = allowNodes,
                    visibleText = {
                        if (!allowNodes) throw ExtraInfoUnavailable(ExtraInfoIssue.SCREEN_PROTECTED)
                        val root = service.rootInActiveWindow ?: throw ExtraInfoUnavailable(ExtraInfoIssue.WINDOW)
                        root.useNode {
                            if (RikkaAccessibilityService.instance !== service || root.windowId != window.id ||
                                root.packageName?.toString() != window.packageName
                            ) throw ExtraInfoUnavailable(ExtraInfoIssue.WINDOW)
                            if (Build.VERSION.SDK_INT >= 34) root.getBoundsInScreen(bounds)
                            readVisibleWindowText(root, bounds)
                        }
                    },
                ).also { verifyWindow() }
            } finally {
                if (!transferred) bitmap.recycle()
            }
        }
    }
}

/** Takes ownership immediately; ML Kit retains the bitmap until its task completes, even on cancellation. */
internal suspend fun recognizeScreenBitmap(bitmap: Bitmap): String = suspendCancellableCoroutine { continuation ->
    if (!continuation.isActive) {
        bitmap.recycle()
        return@suspendCancellableCoroutine
    }
    var recognizer: TextRecognizer? = null
    fun release() {
        try { recognizer?.close() } catch (_: Exception) { /* Cleanup must not hide the result. */ }
        finally { bitmap.recycle() }
    }
    try {
        val client = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        recognizer = client
        client.process(InputImage.fromBitmap(bitmap, 0))
            .addOnCompleteListener(ocrCompletionExecutor) { task ->
                val result = if (task.isSuccessful) Result.success(task.result.text.trim())
                else Result.failure(ocrFailure(task.exception))
                release()
                if (continuation.isActive) continuation.resumeWith(result)
            }
    } catch (error: Exception) {
        val issue = if (recognizer == null) ExtraInfoUnavailable(ExtraInfoIssue.OCR_INITIALIZATION)
            else ocrFailure(error)
        release()
        if (continuation.isActive) continuation.resumeWithException(issue)
    } catch (_: LinkageError) {
        release()
        if (continuation.isActive) continuation.resumeWithException(ExtraInfoUnavailable(ExtraInfoIssue.OCR_INITIALIZATION))
    }
}

private fun ocrFailure(error: Exception?): ExtraInfoUnavailable = ExtraInfoUnavailable(when {
    error is MlKitException && error.errorCode == MlKitException.UNAVAILABLE -> ExtraInfoIssue.OCR_UNAVAILABLE
    error is MlKitException && error.errorCode == MlKitException.INVALID_ARGUMENT -> ExtraInfoIssue.OCR_IMAGE
    error is IllegalArgumentException -> ExtraInfoIssue.OCR_IMAGE
    else -> ExtraInfoIssue.OCR_RECOGNITION
}, diagnosticCode = (error as? MlKitException)?.errorCode)

/** Bounded visible text only: no password subtrees, hidden nodes or off-screen content. */
private suspend fun readVisibleWindowText(root: AccessibilityNodeInfo, screenBounds: Rect): String {
    val lines = StringBuilder()
    val bounds = Rect()
    val scan = traverseTree(root, cap = 500, maxVisits = 500, maxDepth = 40, budgetMs = 450) { node, _, _ ->
        node.getBoundsInScreen(bounds)
        if (Rect.intersects(screenBounds, bounds)) {
            val text = (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription)
                ?.takeLast(4_001)?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                if (lines.isNotEmpty()) lines.append('\n')
                lines.append(text)
                if (lines.length > 4_001) lines.delete(0, lines.length - 4_001)
            }
        }
        true
    }
    if (scan.truncated && lines.isNotEmpty()) lines.append("\n【部分节点未读取】")
    return lines.toString()
}
