package me.rerere.rikkahub.ui.pages.video

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import me.rerere.rikkahub.data.video.VideoGiftEffect
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoGiftOverlayTest {
    @Test
    fun portraitKeyboardAndLandscapeKeepTheCameraCenterClear() {
        val scope = CanvasDrawScope()
        for ((w, h) in listOf(180 to 400, 180 to 240, 320 to 180)) {
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap.asImageBitmap())
            val pixels = IntArray(w * h)
            VideoGiftEffect.entries.filterNot { it == VideoGiftEffect.Bubble }.forEach { effect ->
                var visible = false
                for (frame in 1 until 50) {
                    bitmap.eraseColor(0)
                    scope.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(w.toFloat(), h.toFloat())) {
                        giftOverlay(effect, frame / 50f)
                    }
                    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                    visible = visible || pixels.any { it != 0 }
                    for (y in h / 4 until h * 65 / 100) {
                        for (x in w / 4 until w * 3 / 4) {
                            check(pixels[y * w + x] == 0) { "$effect ${w}x$h frame $frame covers $x,$y" }
                        }
                    }
                }
                check(visible) { "$effect never appeared" }
            }
            bitmap.recycle()
        }
    }
}
