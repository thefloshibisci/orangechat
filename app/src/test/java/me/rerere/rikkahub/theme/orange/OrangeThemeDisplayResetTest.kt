package me.rerere.rikkahub.theme.orange

import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrangeThemeDisplayResetTest {
    private fun customized(): DisplaySetting = DisplaySetting(
        // theme-appearance single-point overrides → must be reset
        primaryColor = 0xFF112233,
        globalTextColor = 0xFF222222,
        chatTextColor = 0xFF333333,
        userBubbleColor = 0xFF444444,
        assistantBubbleColor = 0xFF555555,
        thinkingBubbleColor = 0xFF666666,
        chatBubbleTransparency = 30f,
        thinkingChainTransparency = 25f,
        bubbleCornerRadius = 4f,
        userBubbleImagePath = "/u.png",
        assistantBubbleImagePath = "/a.png",
        bubbleImageOverlayEnabled = true,
        chatBackgroundColor = 0xFF777777,
        inputFieldColor = 0xFF888888,
        chatFontFamily = ChatFontFamily.CUSTOM,
        customFontPath = "/font.ttf",
        // personalisation that must survive a v2 theme switch
        fontSizeRatio = 1.25f,
        thinkingFontSizeRatio = 1.15f,
        interfaceSurfaceOpacity = 66f,
        popupSurfaceOpacity = 77f,
        interfaceBlurRadius = 14f,
        enableBlurEffect = true,
        chatBubbleRealtimeBlur = true,
        interfaceRealtimeRendering = true,
        inputBackgroundPath = "/input-bg.png",
        drawerBackgroundPath = "/drawer-bg.png",
        settingsBackgroundPath = "/settings-bg.png",
        drawerSurfaceOpacity = 80f,
        drawerItemAlpha = 0.7f,
        userAvatarFramePath = "/frame-user.png",
        aiAvatarFramePath = "/frame-ai.png",
        userAvatarFrameScale = 1.2f,
        aiAvatarFrameOffsetX = 4f,
        materialMode = DisplayMaterialMode.GLASS,
        showAssistantBubble = true,
        showUserAvatar = false,
        showThinkingContent = false,
        codeBlockAutoWrap = true,
        showLineNumbers = true,
        sendOnEnter = true,
        codeBlockAutoCollapse = true,
        enableLatexRendering = false,
    )

    @Test
    fun `reset only clears theme appearance overrides`() {
        val original = customized()
        val reset = original.resetOrangeThemeAppearanceOverrides()

        // --- reset fields ---
        assertNull(reset.primaryColor)
        assertNull(reset.globalTextColor)
        assertNull(reset.chatTextColor)
        assertNull(reset.userBubbleColor)
        assertNull(reset.assistantBubbleColor)
        assertNull(reset.thinkingBubbleColor)
        assertEquals(0f, reset.chatBubbleTransparency)
        assertEquals(0f, reset.thinkingChainTransparency)
        assertEquals(16f, reset.bubbleCornerRadius)
        assertEquals("", reset.userBubbleImagePath)
        assertEquals("", reset.assistantBubbleImagePath)
        assertFalse(reset.bubbleImageOverlayEnabled)
        assertNull(reset.chatBackgroundColor)
        assertNull(reset.inputFieldColor)
        assertEquals(ChatFontFamily.DEFAULT, reset.chatFontFamily)
        assertEquals("", reset.customFontPath)

        // --- preserved personalisation ---
        assertEquals(1.25f, reset.fontSizeRatio)
        assertEquals(1.15f, reset.thinkingFontSizeRatio)
        assertEquals(66f, reset.interfaceSurfaceOpacity)
        assertEquals(77f, reset.popupSurfaceOpacity)
        assertEquals(14f, reset.interfaceBlurRadius)
        assertTrue(reset.enableBlurEffect)
        assertTrue(reset.chatBubbleRealtimeBlur)
        assertTrue(reset.interfaceRealtimeRendering)
        assertEquals("/input-bg.png", reset.inputBackgroundPath)
        assertEquals("/drawer-bg.png", reset.drawerBackgroundPath)
        assertEquals("/settings-bg.png", reset.settingsBackgroundPath)
        assertEquals(80f, reset.drawerSurfaceOpacity)
        assertEquals(0.7f, reset.drawerItemAlpha)
        assertEquals("/frame-user.png", reset.userAvatarFramePath)
        assertEquals("/frame-ai.png", reset.aiAvatarFramePath)
        assertEquals(1.2f, reset.userAvatarFrameScale)
        assertEquals(4f, reset.aiAvatarFrameOffsetX)
        assertEquals(DisplayMaterialMode.GLASS, reset.materialMode)
        assertTrue(reset.showAssistantBubble)
        assertFalse(reset.showUserAvatar)
        assertFalse(reset.showThinkingContent)
        assertTrue(reset.codeBlockAutoWrap)
        assertTrue(reset.showLineNumbers)
        assertTrue(reset.sendOnEnter)
        assertTrue(reset.codeBlockAutoCollapse)
        assertFalse(reset.enableLatexRendering)
        assertEquals(original.userBubbleFrame, reset.userBubbleFrame)
        assertEquals(original.assistantBubbleFrame, reset.assistantBubbleFrame)
        // untouched equals original except the documented reset fields
        assertEquals(original.copy(
            primaryColor = null, globalTextColor = null, chatTextColor = null, userBubbleColor = null,
            assistantBubbleColor = null, thinkingBubbleColor = null, chatBubbleTransparency = 0f,
            thinkingChainTransparency = 0f, bubbleCornerRadius = 16f, userBubbleImagePath = "",
            assistantBubbleImagePath = "", bubbleImageOverlayEnabled = false, chatBackgroundColor = null,
            inputFieldColor = null, chatFontFamily = ChatFontFamily.DEFAULT, customFontPath = "",
        ), reset)
    }

    @Test
    fun `reset is idempotent and documents every reset field`() {
        val once = customized().resetOrangeThemeAppearanceOverrides()
        assertEquals(once, once.resetOrangeThemeAppearanceOverrides())
        val expected = setOf(
            "primaryColor", "globalTextColor", "chatTextColor", "userBubbleColor", "assistantBubbleColor",
            "thinkingBubbleColor", "chatBubbleTransparency", "thinkingChainTransparency", "bubbleCornerRadius",
            "userBubbleImagePath", "assistantBubbleImagePath", "bubbleImageOverlayEnabled", "chatBackgroundColor",
            "inputFieldColor", "chatFontFamily", "customFontPath",
        )
        assertEquals(expected, ORANGE_THEME_RESET_FIELDS.toSet())
        // fields that must never be in the reset list
        listOf(
            "fontSizeRatio", "interfaceSurfaceOpacity", "popupSurfaceOpacity", "enableBlurEffect",
            "inputBackgroundPath", "drawerBackgroundPath", "settingsBackgroundPath", "userAvatarFramePath",
            "aiAvatarFramePath", "assistantBackground", "userAvatar", "materialMode",
        ).forEach { field ->
            assertFalse("$field must not be reset by v2 theme switch", ORANGE_THEME_RESET_FIELDS.contains(field))
        }
    }
}
