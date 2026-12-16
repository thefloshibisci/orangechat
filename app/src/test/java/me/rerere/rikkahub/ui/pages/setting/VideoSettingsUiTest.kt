package me.rerere.rikkahub.ui.pages.setting

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.video.VideoCallSetting
import me.rerere.rikkahub.data.video.VideoFrameCaptureMode
import me.rerere.rikkahub.data.video.VideoGiftCatalog
import me.rerere.rikkahub.data.video.VideoVoiceInputMode
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "zh-rCN-w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoSettingsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val initial = VideoCallSetting(
        voiceInputMode = VideoVoiceInputMode.AUTO,
        frameCaptureMode = VideoFrameCaptureMode.CONTINUOUS_SEQUENCE,
    )
    private val setting = mutableStateOf(initial)
    private var exits = 0

    private fun show(dark: Boolean = false) {
        compose.setContent {
            CompositionLocalProvider(LocalDisplaySettings provides DisplaySetting()) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    VideoCallSettingsScreen(setting.value, { setting.value = it }, { exits++ })
                }
            }
        }
    }

    private fun tap(title: String) {
        compose.onNodeWithText(title).performScrollTo().performClick()
    }

    private fun back() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun giftSoundCanBeMutedWithoutChangingGiftPermissionOrVolume() {
        show()
        tap("视频通话礼物")
        compose.onNodeWithText("音效音量  25%").assertIsDisplayed()
        tap("礼物音效")
        compose.onNodeWithText("音效音量  25%").assertDoesNotExist()
        assertEquals(initial.copy(giftSoundEnabled = false), setting.value)
        assertEquals(0f, setting.value.giftSoundGain)
        compose.onNodeWithText("礼物音效").assertIsOff()
        compose.onNodeWithText("礼物音效").performTouchInput { click() }
        compose.onNodeWithText("音效音量  25%").assertIsDisplayed()
        assertEquals(initial, setting.value)
        assertEquals(.25f, setting.value.giftSoundGain)
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(60f) }
        compose.onNodeWithText("音效音量  60%").assertIsDisplayed()
        assertEquals(initial.copy(giftSoundVolume = 60), setting.value)
    }

    @Test
    fun choicesAreNestedAndBothBackActionsReturnOneLevel() {
        show()
        compose.onNodeWithText("语音转文字").assertDoesNotExist()
        compose.onNodeWithText("保存提示词").assertDoesNotExist()
        capture("menu")
        tap("语音输入")
        compose.onNodeWithText("自动抓帧").assertDoesNotExist()
        tap("语音转文字")
        capture("voice")
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.onNodeWithText("语音输入").assertIsDisplayed()
        assertEquals(initial.copy(voiceInputMode = VideoVoiceInputMode.ASR), setting.value)
        assertEquals(0, exits)
        back()
        assertEquals(1, exits)
    }

    @Test
    fun captureModeControlsFrameCountAndGiftPreviewDoesNotWrite() {
        show()
        tap("连续画面帧数")
        tap("9 张")
        back()
        tap("自动抓帧")
        tap(VideoFrameCaptureMode.OFF.displayName)
        back()
        compose.onNodeWithText("连续画面帧数").assertDoesNotExist()
        tap("礼物与特效预览")
        tap(VideoGiftCatalog.all.first().displayName)
        back()
        tap("送礼提示词")
        compose.onNodeWithText("保存提示词").performScrollTo().assertIsDisplayed()
        back()
        assertEquals(initial.copy(rollingFrameCount = 9, frameCaptureMode = VideoFrameCaptureMode.OFF), setting.value)
        assertEquals(0, exits)
    }

    @Test
    fun giftDraftSurvivesNavigationAndOnlySaveWritesIt() {
        show()
        tap("礼物名称与文案")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("星光")
        back()
        tap("礼物与特效预览")
        compose.onNodeWithText("星光").assertIsDisplayed()
        assertEquals(initial, setting.value)
        back()
        tap("礼物名称与文案")
        tap("保存")
        compose.runOnIdle {
            assertEquals("星光", setting.value.giftDisplayNames[VideoGiftCatalog.all.first().id])
        }
    }

    @Test
    fun galleryPreviewsAreIsolatedAndBackOrSkipRestoresTheList() {
        show()
        tap("礼物与特效预览")
        capture("gallery")
        compose.mainClock.autoAdvance = false
        for (gift in VideoGiftCatalog.all.drop(2)) {
            tap(gift.displayName)
            compose.mainClock.advanceTimeBy(4000)
            compose.onNodeWithText("气泡").assertDoesNotExist()
            capture(gift.id)
            if (gift == VideoGiftCatalog.all.last()) {
                back()
            } else {
                compose.onNodeWithText("跳过特效").performClick()
            }
            compose.mainClock.advanceTimeBy(350)
            compose.onNodeWithText("气泡").assertExists()
        }
        compose.mainClock.autoAdvance = true
        assertEquals(initial, setting.value)
        assertEquals(0, exits)
    }

    @Test
    fun darkGalleryAndNameEditorShowOnlyFriendlyNames() {
        show(dark = true)
        tap("礼物与特效预览")
        capture("gallery-dark")
        back()
        tap("礼物名称与文案")
        capture("names-dark")
        VideoGiftCatalog.all.forEach {
            compose.onNodeWithText(it.id, substring = true).assertDoesNotExist()
        }
    }

    private fun capture(name: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/test-screenshots/video-settings/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
