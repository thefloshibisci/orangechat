package me.rerere.rikkahub.ui.components.richtext

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.context.LocalSettings
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w420dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkdownBubbleWidthUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `chat renders direct and linked list images with their original labels`() {
        var openedUri: String? = null
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) { openedUri = uri }
        }
        val source = """
            4. ![小猫](file:///cat.png)
            5. [![小狗](file:///dog.png)](https://example.invalid/album)
        """.trimIndent()
        compose.setContent {
            CompositionLocalProvider(LocalSettings provides Settings(), LocalUriHandler provides uriHandler) {
                MaterialTheme { MarkdownBlock(content = source) }
            }
        }
        compose.waitUntil(10000) {
            compose.onAllNodes(hasContentDescription("小狗")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("4. ").assertIsDisplayed()
        compose.onNodeWithContentDescription("小猫").assertIsDisplayed()
        compose.onNodeWithContentDescription("小狗").assertIsDisplayed().performClick()
        assertEquals("https://example.invalid/album", openedUri)
    }

    @Test
    fun `linked paragraph mixing text and image preserves text link click`() {
        var openedUri: String? = null
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) { openedUri = uri }
        }
        val source = "[查看图集 ![小狗](file:///dog.png)](https://example.invalid/gallery)"
        compose.setContent {
            CompositionLocalProvider(LocalSettings provides Settings(), LocalUriHandler provides uriHandler) {
                MaterialTheme { MarkdownBlock(content = source) }
            }
        }
        compose.waitUntil(10000) {
            compose.onAllNodes(hasContentDescription("小狗")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("查看图集 ", substring = true).assertIsDisplayed().performClick()
        assertEquals("https://example.invalid/gallery", openedUri)
    }

    @Test
    fun `chat renders images in table headers and cells`() {
        compose.setContent {
            CompositionLocalProvider(LocalSettings provides Settings()) {
                MaterialTheme {
                    MarkdownBlock("| ![封面](file:///cover.png) |\n| --- |\n| ![插图](file:///page.png) |")
                }
            }
        }
        compose.waitUntil(10000) {
            compose.onAllNodes(hasContentDescription("插图")).fetchSemanticsNodes().isNotEmpty()
        }
        for (label in listOf("封面", "插图")) {
            // DataTable subcomposes each cell for measurement and again for placement.
            val images = compose.onAllNodes(hasContentDescription(label))
            val visible = images.fetchSemanticsNodes().indices.count { images[it].isDisplayed() }
            assertEquals(label, 1, visible)
        }
    }

    @Test
    fun `short plain markdown bubble wraps content width instead of filling parent`() {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalSettings provides Settings()) {
                    Box(Modifier.width(400.dp)) {
                        Box(Modifier.testTag("bubble")) {
                            MarkdownBlock(content = "嘀嘀咕咕")
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val width = compose.onNodeWithTag("bubble").getBoundsInRoot().width
        assertTrue("Expected wrapped bubble width > 0.dp, got $width", width > 0.dp)
        assertTrue("Expected short plain bubble width < 200.dp (not 400.dp), got $width", width < 200.dp)
    }

    @Test
    fun `centered html paragraph still fills width for alignment`() {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalSettings provides Settings()) {
                    Box(Modifier.width(400.dp)) {
                        Box(Modifier.testTag("centered")) {
                            MarkdownBlock(content = """<p style="text-align: center">居中</p>""")
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val width = compose.onNodeWithTag("centered").getBoundsInRoot().width
        assertTrue("Expected centered paragraph width >= 380.dp, got $width", width >= 380.dp)
    }
}
