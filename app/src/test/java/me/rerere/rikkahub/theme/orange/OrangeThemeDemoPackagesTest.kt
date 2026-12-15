package me.rerere.rikkahub.theme.orange

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 针对仓库里实际发布的演示主题 ZIP（release/orangechat-themes/）做端到端校验：
 * 真实产物必须零 warning 通过解析、能安装、能应用、素材能按白名单供给。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class OrangeThemeDemoPackagesTest {
    @get:Rule val temp = TemporaryFolder()

    private fun releaseDir(): File? = listOf(
        "../release/orangechat-themes",
        "release/orangechat-themes",
    ).map(::File).firstOrNull { it.isDirectory }

    private class FakeSettings(initial: Settings) : OrangeThemeSettings {
        override val settingsFlow = MutableStateFlow(initial)
        override suspend fun update(settings: Settings) { settingsFlow.value = settings }
        override suspend fun update(fn: (Settings) -> Settings) { settingsFlow.value = fn(settingsFlow.value) }
    }

    @Test
    fun `released sunset package is warning free and installs with fonts backgrounds and illustrations`() = runBlocking {
        val dir = releaseDir()
        assumeTrue("release/orangechat-themes not present in this checkout", dir != null)
        val zip = File(dir, "sunset-citrus-1.0.0.zip")
        assertTrue("missing ${zip.absolutePath}", zip.isFile)
        assertEquals(
            "043c4acd4573dfc7a6ed4690685ea44d16fcf637bb4ec36de7bb602d98ec8238",
            sha256(zip),
        )

        val reader = OrangeThemeZipReader("2.2.11")
        val draft = reader.read(zip, File(temp.root, "sunset-extract"))
        assertTrue("unexpected warnings: ${draft.theme.warnings}", draft.theme.warnings.isEmpty())
        assertEquals("com.orangechat.demo.sunset", draft.theme.id)
        assertEquals("落日橘光", draft.theme.name)
        assertEquals(OrangeThemeAppearance.AUTO, draft.theme.appearance)
        assertEquals(Color(0xFFE56B2C), draft.theme.light.scheme.primary)
        assertEquals(Color(0xFFFFB68F), draft.theme.dark.scheme.primary)
        assertEquals("backgrounds/sunset-light.jpg", draft.theme.light.chatBackground.imagePath)
        assertEquals("backgrounds/sunset-dark.jpg", draft.theme.dark.chatBackground.imagePath)
        assertEquals("fonts/ZCOOLXiaoWei-Regular.ttf", draft.theme.typography.mainFontPath)
        assertEquals("fonts/ZCOOLKuaiLe-Regular.ttf", draft.theme.typography.secondaryFontPath)
        assertEquals("illustrations/empty-state.png", draft.theme.illustrations.emptyState)
        assertEquals("illustrations/loading.gif", draft.theme.illustrations.loading)
        assertEquals("preview.png", draft.theme.previewPath)
        assertEquals(20, draft.theme.light.bubbles.user.cornerRadiusDp.toInt())
        assertTrue(draft.manifest.resources.size >= 7)

        // full manager round trip with a real Android context
        val context: Context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "themes").deleteRecursively()
        val settings = FakeSettings(Settings(init = false, themeId = "ocean", dynamicColor = false, displaySetting = DisplaySetting(userBubbleColor = 0xFF444444)))
        val manager = OrangeThemeManager(context, settings)
        val imported = manager.importZip(Uri.fromFile(zip))
        assertTrue(imported.message, imported.ok)
        assertTrue(imported.warnings.isEmpty())
        val applied = manager.apply("com.orangechat.demo.sunset")
        assertTrue(applied.message, applied.ok)
        val state = withTimeout(10000) { manager.state.first { it.activeSpec?.id == "com.orangechat.demo.sunset" } }
        val spec = state.activeSpec!!
        assertNotNull("main font should load", spec.typography.mainFamily)
        assertNotNull("secondary font should load", spec.typography.secondaryFamily)
        assertEquals(20f, spec.light.bubbles.user.cornerRadiusDp)
        val themeDir = File(context.filesDir, "themes/com.orangechat.demo.sunset")
        assertTrue(File(themeDir, "backgrounds/sunset-light.jpg").isFile)
        assertTrue(File(themeDir, "illustrations/loading.gif").isFile)
        // asset supply by whitelist, correct MIME
        assertEquals("image/png", manager.assetForInstalled("com.orangechat.demo.sunset", "preview.png")?.mime)
        assertEquals("image/gif", manager.assetForInstalled("com.orangechat.demo.sunset", "illustrations/loading.gif")?.mime)
        assertEquals("image/jpeg", manager.assetForInstalled("com.orangechat.demo.sunset", "backgrounds/sunset-dark.jpg")?.mime)
        assertEquals("font/ttf", manager.assetForInstalled("com.orangechat.demo.sunset", "fonts/ZCOOLXiaoWei-Regular.ttf")?.mime)
        assertNull(manager.assetForInstalled("com.orangechat.demo.sunset", "manifest.json"))
        assertNull(manager.assetForInstalled("com.orangechat.demo.sunset", "install.json"))
        assertNull(manager.assetForInstalled("com.orangechat.demo.sunset", "../com.orangechat.demo.sunset/theme.json"))
        // Option B: appearance overrides reset, personalization kept
        val s = settings.settingsFlow.value
        assertEquals("com.orangechat.demo.sunset", s.orangeThemeId)
        assertFalse(s.dynamicColor)
        assertNull(s.displaySetting.userBubbleColor)
        // restore default + cleanup
        val restored = manager.restoreDefault()
        assertTrue(restored.ok)
        assertNull(settings.settingsFlow.value.orangeThemeId)
        manager.deleteTheme("com.orangechat.demo.sunset")
        File(context.filesDir, "themes").deleteRecursively()
        Unit
    }

    @Test
    fun `released mint package has zero warnings and optional typography falls back to default`() = runBlocking {
        val dir = releaseDir()
        assumeTrue("release/orangechat-themes not present in this checkout", dir != null)
        val zip = File(dir, "mint-morning-1.0.0.zip")
        assertTrue("missing ${zip.absolutePath}", zip.isFile)
        assertEquals(
            "c7484586c41ae63ca2fb66ef951ab1fb15af31108d8a1c2f3c5dec3ff200ac45",
            sha256(zip),
        )
        val reader = OrangeThemeZipReader("2.2.11")
        val draft = reader.read(zip, File(temp.root, "mint-extract"))
        assertTrue("unexpected warnings: ${draft.theme.warnings}", draft.theme.warnings.isEmpty())
        assertEquals("com.orangechat.demo.mint", draft.theme.id)
        assertEquals("薄荷晨露", draft.theme.name)
        assertNull(draft.theme.typography.mainFontPath)
        assertNull(draft.theme.typography.mainFamily)
        assertEquals(Color(0xFF1F8A70), draft.theme.light.scheme.primary)
        assertEquals(Color(0xFF7CD9BC), draft.theme.dark.scheme.primary)
        assertEquals("backgrounds/mint-light.jpg", draft.theme.light.chatBackground.imagePath)
        assertEquals("illustrations/loading.gif", draft.theme.illustrations.loading)

        val context: Context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "themes").deleteRecursively()
        val settings = FakeSettings(Settings(init = false))
        val manager = OrangeThemeManager(context, settings)
        val imported = manager.importZip(Uri.fromFile(zip))
        assertTrue(imported.message, imported.ok)
        assertTrue(imported.warnings.isEmpty())
        assertTrue(manager.apply("com.orangechat.demo.mint").ok)
        val state = withTimeout(10000) { manager.state.first { it.activeSpec?.id == "com.orangechat.demo.mint" } }
        assertNull(state.activeSpec!!.typography.mainFamily)
        assertNull(state.activeSpec!!.typography.secondaryFamily)
        manager.restoreDefault()
        manager.deleteTheme("com.orangechat.demo.mint")
        File(context.filesDir, "themes").deleteRecursively()
        Unit
    }

    private fun sha256(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
