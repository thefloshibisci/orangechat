package me.rerere.rikkahub.ui.pages.chat

import android.app.Application
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 真机 R3 回归：助手单独背景图指向已失效的本地文件（例如恢复旧备份 / 换包名后绝对路径失效）时，
 * 不能继续抢占背景层，否则主题聊天背景或用户纯色背景永远显示不出来（旧代码 light 模式渐变 alpha=0 → 纯 scheme 底色）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AssistantBackgroundUsabilityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `missing local assistant background is treated as unusable`() {
        assertFalse(isAssistantBackgroundUsable(null))
        assertFalse(isAssistantBackgroundUsable(""))
        assertFalse(isAssistantBackgroundUsable("   "))
        // 典型场景：备份/旧安装残留的绝对路径在共存版里不存在
        assertFalse(isAssistantBackgroundUsable("/data/user/0/me.rerere.orangechat/files/old-assistant-bg.jpg"))
        assertFalse(isAssistantBackgroundUsable("file:///data/user/0/me.rerere.orangechat/files/old-assistant-bg.jpg"))
        assertFalse(isAssistantBackgroundUsable("file:///data/user/0/me.rerere.orangechat.videogifts/files/themes/x/bg.jpg"))
    }

    @Test
    fun `existing files remote urls and unknown formats keep working`() {
        val file = temp.newFile("assistant-bg.jpg")
        assertTrue(isAssistantBackgroundUsable(file.absolutePath))
        assertTrue(isAssistantBackgroundUsable("https://example.com/background.jpg"))
        assertTrue(isAssistantBackgroundUsable("http://example.com/background.jpg"))
        assertTrue(isAssistantBackgroundUsable("content://media/external/images/media/42"))
        // 资源名 / 相对地址等未知格式交给原加载链，不擅自判定失效
        assertTrue(isAssistantBackgroundUsable("assistant_bg_custom"))
    }
}
