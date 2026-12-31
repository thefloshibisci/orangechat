package me.rerere.rikkahub.ui.pages.setting

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.ai.mcp.McpCommonOptions
import me.rerere.rikkahub.data.ai.mcp.McpServerConfig
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.service.ProactiveActivity
import me.rerere.rikkahub.data.service.ProactiveToolDetail
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProactiveMcpSettingsCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `one configured server can be selected and turned off without automatic opt in`() {
        val first = McpServerConfig.StreamableHTTPServer(commonOptions = McpCommonOptions(name = "乌有乡"))
        val disabled = McpServerConfig.StreamableHTTPServer(commonOptions = McpCommonOptions(name = "已关闭服务", enable = false))
        val selected = mutableStateOf<String?>(null)
        compose.setContent {
            CompositionLocalProvider(LocalDisplaySettings provides DisplaySetting()) {
                MaterialTheme { Surface {
                    Column(Modifier.width(360.dp).verticalScroll(rememberScrollState())) {
                        ProactiveMcpSettingsCard(selected.value, listOf(first, disabled), true) { selected.value = it }
                    }
                } }
            }
        }
        assertNull(selected.value)
        compose.onNodeWithText("已关闭服务").assertDoesNotExist()
        compose.onNodeWithText("乌有乡").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(first.id.toString(), selected.value) }
        compose.onNodeWithText("关闭后台 MCP").performScrollTo().performClick()
        compose.runOnIdle { assertNull(selected.value) }
    }

    @Test fun `activity detail shows tool outcome in a scrollable dialog`() {
        var dismissed = false
        val record = ProactiveActivity("run-1", 1, "这轮没有发消息", "到了河边", toolDetails = listOf(
            ProactiveToolDetail("call-1", "walk", "completed", "{\"direction\":\"N\"}", "脚下是河岸石板。"),
        ))
        compose.setContent { MaterialTheme { ProactiveActivityDetailsDialog(record) { dismissed = true } } }
        compose.onNodeWithText("这次醒来做了什么").assertIsDisplayed()
        compose.onNodeWithText("1. walk").assertExists()
        compose.onNodeWithText("返回\n脚下是河岸石板。").assertExists()
        compose.onNodeWithText("关闭").performClick()
        assertTrue(dismissed)
    }
}
