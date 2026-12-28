package me.rerere.rikkahub.ui.pages.chat

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import me.rerere.rikkahub.ui.pages.gongdu.extractDominantVinylColor
import me.rerere.rikkahub.ui.pages.gongdu.fallbackVinylColor
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SessionFloatingCardDeckTest {
    @Test
    fun newlyActivatedCardsArePrepended() {
        val current = listOf(FloatingCardKind.LISTEN, FloatingCardKind.CALL)
        assertEquals(
            listOf(FloatingCardKind.READ, FloatingCardKind.LISTEN, FloatingCardKind.CALL),
            reconcileFloatingDeckOrder(current, setOf(FloatingCardKind.CALL, FloatingCardKind.LISTEN, FloatingCardKind.READ)),
        )
    }

    @Test
    fun deactivatedCardsAreRemovedWithoutScramblingRemainingOrder() {
        val current = listOf(FloatingCardKind.READ, FloatingCardKind.CALL, FloatingCardKind.LISTEN)
        assertEquals(
            listOf(FloatingCardKind.READ, FloatingCardKind.LISTEN),
            reconcileFloatingDeckOrder(current, setOf(FloatingCardKind.READ, FloatingCardKind.LISTEN)),
        )
    }

    @Test
    fun deckCyclesForwardAndBackwardForTwoAndThreeCards() {
        val two = listOf(FloatingCardKind.CALL, FloatingCardKind.LISTEN)
        assertEquals(listOf(FloatingCardKind.LISTEN, FloatingCardKind.CALL), cycleDeckForward(two))
        assertEquals(listOf(FloatingCardKind.LISTEN, FloatingCardKind.CALL), cycleDeckBackward(two))

        val three = listOf(FloatingCardKind.CALL, FloatingCardKind.LISTEN, FloatingCardKind.READ)
        assertEquals(listOf(FloatingCardKind.LISTEN, FloatingCardKind.READ, FloatingCardKind.CALL), cycleDeckForward(three))
        assertEquals(listOf(FloatingCardKind.READ, FloatingCardKind.CALL, FloatingCardKind.LISTEN), cycleDeckBackward(three))
        assertEquals(emptyList<FloatingCardKind>(), cycleDeckForward(emptyList()))
        assertEquals(listOf(FloatingCardKind.CALL), cycleDeckBackward(listOf(FloatingCardKind.CALL)))
    }

    @Test
    fun fallbackVinylColorsAreOpaqueAndSongSpecific() {
        val first = fallbackVinylColor("Blue Hour", "Artist A")
        val second = fallbackVinylColor("Blue Hour", "Artist B")
        assertEquals(1f, first.alpha, 0f)
        assertEquals(1f, second.alpha, 0f)
        assertNotEquals(first, second)
    }

    @Test
    fun dominantVinylColorHandlesNullAndTransparentBitmaps() {
        assertEquals(null, extractDominantVinylColor(null))
        val transparent = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.TRANSPARENT)
        }
        assertEquals(null, extractDominantVinylColor(transparent))

        val colored = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(210, 55, 92))
        }
        val result = extractDominantVinylColor(colored)
        assertNotNull(result)
        assertTrue(result!!.alpha > 0f)
        assertTrue(result.red > result.green)
    }
}
