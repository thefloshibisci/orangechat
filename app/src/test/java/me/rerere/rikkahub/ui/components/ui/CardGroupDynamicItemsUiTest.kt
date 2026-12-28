package me.rerere.rikkahub.ui.components.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class CardGroupDynamicItemsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `toggling switch inside CardGroup immediately expands and collapses conditional sub-item`() {
        compose.setContent {
            var setting by remember { mutableStateOf(DisplaySetting(pasteLongTextAsFile = false)) }
            CompositionLocalProvider(LocalDisplaySettings provides setting) {
                MaterialTheme {
                    CardGroup(title = { Text("交互") }) {
                        item(
                            headlineContent = { Text("粘贴长文本为文件") },
                            trailingContent = {
                                Switch(
                                    checked = setting.pasteLongTextAsFile,
                                    onCheckedChange = { setting = setting.copy(pasteLongTextAsFile = it) },
                                    modifier = Modifier.testTag("paste_long_text_switch"),
                                )
                            },
                        )
                        if (setting.pasteLongTextAsFile) {
                            item(
                                headlineContent = { Text("长文本阈值") },
                                supportingContent = { Text("${setting.pasteLongTextThreshold}") },
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("长文本阈值").assertDoesNotExist()
        compose.onNodeWithTag("paste_long_text_switch").performClick()
        compose.onNodeWithText("长文本阈值").assertIsDisplayed()
        compose.onNodeWithTag("paste_long_text_switch").performClick()
        compose.onNodeWithText("长文本阈值").assertDoesNotExist()
    }
}
