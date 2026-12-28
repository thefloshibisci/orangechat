package me.rerere.rikkahub.ui.pages.setting

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeManagerActionTest {
    private val legacy = "com.orangechat.theme.manager"
    private val current = "com.watermelonchat.theme.manager"

    @Test
    fun missingAndLegacyInstallationsOfferImport() {
        assertEquals(ThemeManagerAction.INSTALL, themeManagerAction(emptyMap()))
        assertEquals(ThemeManagerAction.MIGRATE, themeManagerAction(mapOf(legacy to true)))
    }

    @Test
    fun onlyEnabledCurrentManagerOpensEvenWhenBothAreInstalled() {
        assertEquals(ThemeManagerAction.OPEN, themeManagerAction(mapOf(current to true)))
        assertEquals(ThemeManagerAction.OPEN, themeManagerAction(mapOf(legacy to true, current to true)))
        assertEquals(ThemeManagerAction.ENABLE, themeManagerAction(mapOf(legacy to true, current to false)))
        assertEquals(ThemeManagerAction.REINSTALL, themeManagerAction(mapOf(current to true), loadFailed = true))
    }
}
