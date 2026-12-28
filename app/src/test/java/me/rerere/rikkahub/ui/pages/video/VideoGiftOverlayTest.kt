package me.rerere.rikkahub.ui.pages.video

import android.app.Application
import android.graphics.Bitmap
import android.media.AudioAttributes
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import me.rerere.rikkahub.data.video.VideoGiftEffect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoGiftOverlayTest {
    @Test
    fun giftSoundUsesVoiceCommunicationInCallAndMediaInPreview() {
        val inCall = giftSoundAudioAttributes(inCall = true)
        assertEquals(AudioAttributes.USAGE_VOICE_COMMUNICATION, inCall.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, inCall.contentType)

        val preview = giftSoundAudioAttributes(inCall = false)
        assertEquals(AudioAttributes.USAGE_MEDIA, preview.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, preview.contentType)
    }

    @Test
    fun portraitKeyboardAndLandscapeStayTranslucentWithoutOpaqueBackdrop() {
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
                    var alphaSum = 0L
                    var opaquePixels = 0
                    for (pixel in pixels) {
                        val a = pixel ushr 24
                        alphaSum += a
                        if (a >= 220) opaquePixels++
                    }
                    visible = visible || alphaSum > 0L
                    val meanAlpha = alphaSum.toFloat() / (pixels.size * 255f)
                    val opaqueRatio = opaquePixels.toFloat() / pixels.size
                    check(meanAlpha < 0.22f) {
                        "$effect ${w}x$h frame $frame is too dense (meanAlpha=$meanAlpha)"
                    }
                    check(opaqueRatio < 0.08f) {
                        "$effect ${w}x$h frame $frame has too many opaque pixels (opaqueRatio=$opaqueRatio)"
                    }
                }
                check(visible) { "$effect never appeared" }
            }
            bitmap.recycle()
        }
    }

    @Test
    fun effectsRemainLegibleOnBothBrightDaylightAndDarkBackdrops() {
        val w = 360
        val h = 780
        val scope = CanvasDrawScope()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap.asImageBitmap())
        val pixels = IntArray(w * h)
        val backdrops = listOf(
            "light" to Color(0xFFF2F4F8),
            "dark" to Color(0xFF161E34),
        )
        val dir = File("build/test-screenshots/video-settings").apply { mkdirs() }

        for (effect in VideoGiftEffect.entries.filterNot { it == VideoGiftEffect.Bubble }) {
            for ((label, bg) in backdrops) {
                val bgR = (bg.red * 255f).toInt()
                val bgG = (bg.green * 255f).toInt()
                val bgB = (bg.blue * 255f).toInt()
                bitmap.eraseColor(0)
                scope.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(w.toFloat(), h.toFloat())) {
                    drawRect(bg)
                    giftOverlay(effect, 0.49f)
                }
                if (label == "light") {
                    File(dir, "light_${effect.name.lowercase()}.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                var contrasted = 0
                for (pixel in pixels) {
                    val dr = abs(((pixel shr 16) and 0xFF) - bgR)
                    val dg = abs(((pixel shr 8) and 0xFF) - bgG)
                    val db = abs((pixel and 0xFF) - bgB)
                    if (dr + dg + db >= 36) contrasted++
                }
                val minVisiblePixels = if (effect == VideoGiftEffect.GalaxyTrain) 3_500 else 1_200
                check(contrasted >= minVisiblePixels) {
                    "$effect on $label backdrop only had $contrasted visible contrast pixels (< $minVisiblePixels)"
                }
            }
        }
        bitmap.recycle()
    }
}
