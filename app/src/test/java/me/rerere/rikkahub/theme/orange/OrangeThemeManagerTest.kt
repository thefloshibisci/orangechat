package me.rerere.rikkahub.theme.orange

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.theme.PresetThemes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class OrangeThemeManagerTest {
    @get:Rule val temp = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var settings: FakeThemeSettings
    private lateinit var manager: OrangeThemeManager

    private val pngBytes: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
    )
    private val gifBytes: ByteArray = Base64.getDecoder().decode(
        "R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7",
    )

    private class FakeThemeSettings(initial: Settings) : OrangeThemeSettings {
        override val settingsFlow = MutableStateFlow(initial)
        override suspend fun update(settings: Settings) { settingsFlow.value = settings }
        override suspend fun update(fn: (Settings) -> Settings) { settingsFlow.value = fn(settingsFlow.value) }
    }

    private fun personalizedDisplay(): DisplaySetting = DisplaySetting(
        primaryColor = 0xFF112233,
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
        // preserved
        fontSizeRatio = 1.25f,
        interfaceSurfaceOpacity = 66f,
        popupSurfaceOpacity = 77f,
        enableBlurEffect = true,
        chatBubbleRealtimeBlur = true,
        inputBackgroundPath = "/input-bg.png",
        drawerBackgroundPath = "/drawer-bg.png",
        settingsBackgroundPath = "/settings-bg.png",
        userAvatarFramePath = "/frame-user.png",
        aiAvatarFramePath = "/frame-ai.png",
        materialMode = me.rerere.rikkahub.data.datastore.DisplayMaterialMode.GLASS,
        showAssistantBubble = true,
        codeBlockAutoWrap = true,
        showLineNumbers = true,
    )

    private fun defaultSettings(display: DisplaySetting = personalizedDisplay()): Settings = Settings(
        init = false,
        themeId = "ocean",
        dynamicColor = false,
        orangeThemeId = null,
        displaySetting = display,
    )

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "themes").deleteRecursively()
        File(context.cacheDir, "orange-theme-previews").deleteRecursively()
        settings = FakeThemeSettings(defaultSettings())
        manager = OrangeThemeManager(context, settings)
    }

    @After
    fun tearDown() {
        File(context.filesDir, "themes").deleteRecursively()
        File(context.cacheDir, "orange-theme-previews").deleteRecursively()
    }

    // ------------------------------------------------------------------
    // zip helpers
    // ------------------------------------------------------------------

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun bundledFont(): File? = listOf(
        "../tools/theme-assets/fonts/ZCOOLKuaiLe-Regular.ttf",
        "tools/theme-assets/fonts/ZCOOLKuaiLe-Regular.ttf",
    ).map(::File).firstOrNull { it.isFile }

    private fun themeZip(
        id: String = "com.watermelonchat.managed.demo",
        name: String = "Managed Demo",
        version: String = "1.0.0",
        lightPrimary: String = "#E56B2C",
        darkPrimary: String = "#FFB68F",
        withFont: Boolean = false,
        extraResources: Map<String, ByteArray> = emptyMap(),
        themeOverride: String? = null,
    ): File {
        val files = linkedMapOf<String, ByteArray>()
        files["preview.png"] = pngBytes
        files["backgrounds/bg.png"] = pngBytes
        files["illustrations/loading.gif"] = gifBytes
        extraResources.forEach { (k, v) -> files[k] = v }
        val fontFile = if (withFont) bundledFont() else null
        if (fontFile != null) files["fonts/ZCOOLKuaiLe-Regular.ttf"] = fontFile.readBytes()
        val resources = files.entries.joinToString(",") { (path, bytes) ->
            val type = if (path.endsWith(".ttf")) "font" else "image"
            val role = when {
                path == "preview.png" -> "preview"
                path.startsWith("backgrounds/") -> "chatBackground.light"
                path.startsWith("fonts/") -> "font.main"
                path.startsWith("illustrations/") -> "illustration.loading"
                else -> "asset"
            }
            """{"path":"$path","type":"$type","role":"$role","bytes":${bytes.size},"sha256":"${sha256(bytes)}"}"""
        }
        val manifest = """{"format":"watermelonchat-theme","schemaVersion":2,"id":"$id","name":"$name","version":"$version","author":"Tester","description":"managed test","license":"MIT","preview":"preview.png","compatibility":{"minAppVersion":"2.2.0","maxAppVersion":"2.99.99"},"resources":[$resources]}"""
        val typography = if (fontFile != null) ""","typography":{"mainFont":"fonts/ZCOOLKuaiLe-Regular.ttf","scale":1.0}""" else ""
        val theme = themeOverride ?: """
        {
          "id":"$id",
          "name":"$name",
          "appearance":"auto",
          "colors":{"light":{"primary":"$lightPrimary"},"dark":{"primary":"$darkPrimary"}},
          "extended":{"light":{"inputBackground":"#FFF1E5","inputBorder":"#EFD3BF","textPlaceholder":"#B49A88"}},
          "bubbles":{"light":{"user":{"background":"#E56B2C","text":"#FFFFFF","cornerRadiusDp":22,"opacity":0.95},"assistant":{"background":"#FFFDFB","text":"#2C1D14","border":"#F0D6C4","borderWidthDp":1,"cornerRadiusDp":20}}},
          "reasoning":{"light":{"background":"#FFF0E3","text":"#6B4E3D","title":"#C25A22","cornerRadiusDp":16,"opacity":1.0}},
          "chatBackground":{"light":{"color":"#FFF2E4","image":"backgrounds/bg.png","scale":"crop","alignment":"bottom","opacity":1.0},"dark":{"color":"#1E130D"}},
          "illustrations":{"loading":"illustrations/loading.gif"}${typography}
        }
        """.trimIndent()
        val zip = File(temp.root, "$id-$version-${System.nanoTime()}.zip")
        ZipOutputStream(FileOutputStream(zip)).use { out ->
            out.putNextEntry(ZipEntry("manifest.json")); out.write(manifest.toByteArray()); out.closeEntry()
            out.putNextEntry(ZipEntry("theme.json")); out.write(theme.toByteArray()); out.closeEntry()
            files.forEach { (path, bytes) ->
                out.putNextEntry(ZipEntry(path)); out.write(bytes); out.closeEntry()
            }
        }
        return zip
    }

    private suspend fun awaitState(predicate: (OrangeThemeUiState) -> Boolean): OrangeThemeUiState =
        withTimeout(8000) { manager.state.first(predicate) }

    private fun themesDir(): File = File(context.filesDir, "themes")

    private fun install(zip: File, manager: OrangeThemeManager = this.manager): OrangeThemeOpResult =
        runBlocking { manager.importZip(Uri.fromFile(zip)) }

    // ------------------------------------------------------------------
    // import / registry
    // ------------------------------------------------------------------

    @Test
    fun `import installs into isolated directory without activating or changing settings`() = runBlocking {
        val result = install(themeZip(withFont = true))
        assertTrue(result.message, result.ok)
        assertEquals("com.watermelonchat.managed.demo", result.themeId)
        val dir = File(themesDir(), "com.watermelonchat.managed.demo")
        assertTrue(dir.isDirectory)
        assertTrue(File(dir, "manifest.json").isFile)
        assertTrue(File(dir, "theme.json").isFile)
        assertTrue(File(dir, "preview.png").isFile)
        assertTrue(File(dir, "install.json").isFile)
        val meta = File(dir, "install.json").readText()
        assertTrue(meta.contains("sourceSha256"))
        // no staging/backup leftovers
        assertTrue(themesDir().listFiles()!!.none { it.name.startsWith(".") })

        val state = awaitState { it.installed.any { theme -> theme.id == "com.watermelonchat.managed.demo" } }
        assertTrue(state.registryLoaded)
        val summary = state.installed.single()
        assertEquals("Managed Demo", summary.name)
        assertEquals("1.0.0", summary.version)
        assertEquals("Tester", summary.author)
        assertEquals("preview.png", summary.previewFileName)
        assertFalse(summary.active)
        assertTrue(summary.warningCount == 0)
        assertNull(state.activeId)
        assertNull(state.activeSpec)

        // importing does not switch anything
        assertNull(settings.settingsFlow.value.orangeThemeId)
        assertFalse(settings.settingsFlow.value.dynamicColor)
        assertEquals("ocean", settings.settingsFlow.value.themeId)
        assertEquals(0xFF444444, settings.settingsFlow.value.displaySetting.userBubbleColor)
    }

    @Test
    fun `apply switches v2 theme resets appearance overrides and keeps personalization`() = runBlocking {
        install(themeZip(withFont = true))
        val result = manager.apply("com.watermelonchat.managed.demo")
        assertTrue(result.message, result.ok)

        val s = settings.settingsFlow.value
        assertEquals("com.watermelonchat.managed.demo", s.orangeThemeId)
        assertFalse(s.dynamicColor)
        assertEquals("ocean", s.themeId)
        val d = s.displaySetting
        assertNull(d.primaryColor)
        assertNull(d.chatTextColor)
        assertNull(d.userBubbleColor)
        assertNull(d.assistantBubbleColor)
        assertNull(d.thinkingBubbleColor)
        assertEquals(0f, d.chatBubbleTransparency)
        assertEquals(0f, d.thinkingChainTransparency)
        assertEquals(16f, d.bubbleCornerRadius)
        assertEquals("", d.userBubbleImagePath)
        assertEquals("", d.assistantBubbleImagePath)
        assertFalse(d.bubbleImageOverlayEnabled)
        assertNull(d.chatBackgroundColor)
        assertNull(d.inputFieldColor)
        assertEquals(ChatFontFamily.DEFAULT, d.chatFontFamily)
        assertEquals("", d.customFontPath)
        // preserved
        assertEquals(1.25f, d.fontSizeRatio)
        assertEquals(66f, d.interfaceSurfaceOpacity)
        assertEquals(77f, d.popupSurfaceOpacity)
        assertTrue(d.enableBlurEffect)
        assertTrue(d.chatBubbleRealtimeBlur)
        assertEquals("/input-bg.png", d.inputBackgroundPath)
        assertEquals("/drawer-bg.png", d.drawerBackgroundPath)
        assertEquals("/settings-bg.png", d.settingsBackgroundPath)
        assertEquals("/frame-user.png", d.userAvatarFramePath)
        assertEquals("/frame-ai.png", d.aiAvatarFramePath)
        assertTrue(d.showAssistantBubble)
        assertTrue(d.codeBlockAutoWrap)

        val state = awaitState { it.activeSpec?.id == "com.watermelonchat.managed.demo" }
        assertEquals("com.watermelonchat.managed.demo", state.activeId)
        val spec = state.activeSpec!!
        assertEquals(Color(0xFFE56B2C), spec.light.scheme.primary)
        assertEquals(Color(0xFFFFB68F), spec.dark.scheme.primary)
        assertEquals(22f, spec.light.bubbles.user.cornerRadiusDp)
        assertEquals("backgrounds/bg.png", spec.light.chatBackground.imagePath)
        assertTrue("expected active summary", state.installed.single().active)
        if (bundledFont() != null) {
            assertNotNull("theme font should be attached", spec.typography.mainFamily)
        }
    }

    @Test
    fun `apply missing theme fails and leaves settings untouched`() = runBlocking {
        val before = settings.settingsFlow.value
        val result = manager.apply("com.watermelonchat.nope")
        assertFalse(result.ok)
        assertEquals("not_found", result.code)
        assertEquals(before, settings.settingsFlow.value)
        assertNull(manager.state.value.activeSpec)
    }

    @Test
    fun `apply with resetDisplayOverrides false keeps user overrides`() = runBlocking {
        install(themeZip())
        val result = manager.apply("com.watermelonchat.managed.demo", resetDisplayOverrides = false)
        assertTrue(result.message, result.ok)
        val s = settings.settingsFlow.value
        assertEquals("com.watermelonchat.managed.demo", s.orangeThemeId)
        assertFalse(s.dynamicColor)
        assertEquals(0xFF444444, s.displaySetting.userBubbleColor)
        assertEquals(4f, s.displaySetting.bubbleCornerRadius)
        assertEquals(ChatFontFamily.CUSTOM, s.displaySetting.chatFontFamily)
    }

    @Test
    fun `restoreDefault returns to builtin default preset without enabling dynamic color and clears overrides`() = runBlocking {
        install(themeZip())
        manager.apply("com.watermelonchat.managed.demo")
        assertNotNull(settings.settingsFlow.value.orangeThemeId)

        val restored = manager.restoreDefault()
        assertTrue(restored.ok)
        val s = settings.settingsFlow.value
        assertNull(s.orangeThemeId)
        assertEquals(PresetThemes[0].id, s.themeId)
        assertFalse(s.dynamicColor)
        assertNull(s.displaySetting.userBubbleColor)
        assertNull(s.displaySetting.primaryColor)
        assertEquals(16f, s.displaySetting.bubbleCornerRadius)
        assertEquals(1.25f, s.displaySetting.fontSizeRatio)
        assertEquals("/drawer-bg.png", s.displaySetting.drawerBackgroundPath)

        val state = awaitState { it.activeSpec == null && it.activeId == null }
        assertNull(state.activeSpec)
        assertTrue(state.installed.isNotEmpty()) // installed themes are kept
    }

    @Test
    fun `updating same id replaces theme and invalid update preserves previous install`() = runBlocking {
        install(themeZip(version = "1.0.0", name = "Managed Demo", lightPrimary = "#E56B2C"))
        manager.apply("com.watermelonchat.managed.demo")
        awaitState { it.activeSpec?.version == "1.0.0" }

        val updated = install(themeZip(version = "2.0.0", name = "Managed Demo v2", lightPrimary = "#116699"))
        assertTrue(updated.message, updated.ok)
        val state = awaitState { it.activeSpec?.version == "2.0.0" }
        assertEquals(1, state.installed.size)
        assertEquals("Managed Demo v2", state.installed.single().name)
        assertEquals(Color(0xFF116699), state.activeSpec!!.light.scheme.primary)
        assertEquals("com.watermelonchat.managed.demo", settings.settingsFlow.value.orangeThemeId)
        assertTrue(themesDir().listFiles()!!.none { it.name.startsWith(".") })

        // invalid update for the same id must not damage the active version
        val badZip = File(temp.root, "bad-update.zip")
        ZipOutputStream(FileOutputStream(badZip)).use { out ->
            out.putNextEntry(ZipEntry("manifest.json")); out.write("""{"format":"watermelonchat-theme","schemaVersion":2,"id":"com.watermelonchat.managed.demo","name":"Broken","version":"3.0.0","resources":[]}""".toByteArray()); out.closeEntry()
            out.putNextEntry(ZipEntry("theme.json")); out.write("{not valid".toByteArray()); out.closeEntry()
        }
        val bad = install(badZip)
        assertFalse(bad.ok)
        assertEquals("invalid_package", bad.code)
        val still = awaitState { it.activeSpec?.version == "2.0.0" }
        assertEquals(Color(0xFF116699), still.activeSpec!!.light.scheme.primary)
        assertTrue(File(themesDir(), "com.watermelonchat.managed.demo/theme.json").isFile)
        assertTrue(themesDir().listFiles()!!.none { it.name.startsWith(".") })
    }

    @Test
    fun `delete active theme falls back to default first and removes only its directory`() = runBlocking {
        install(themeZip(id = "com.watermelonchat.theme.a", name = "A"))
        install(themeZip(id = "com.watermelonchat.theme.b", name = "B"))
        manager.apply("com.watermelonchat.theme.a")
        awaitState { it.activeId == "com.watermelonchat.theme.a" }

        val deleteInactive = manager.deleteTheme("com.watermelonchat.theme.b")
        assertTrue(deleteInactive.ok)
        assertFalse(File(themesDir(), "com.watermelonchat.theme.b").exists())
        assertEquals("com.watermelonchat.theme.a", settings.settingsFlow.value.orangeThemeId)
        awaitState { it.installed.size == 1 && it.activeId == "com.watermelonchat.theme.a" }

        val deleteActive = manager.deleteTheme("com.watermelonchat.theme.a")
        assertTrue(deleteActive.message, deleteActive.ok)
        assertFalse(File(themesDir(), "com.watermelonchat.theme.a").exists())
        val s = settings.settingsFlow.value
        assertNull(s.orangeThemeId)
        assertEquals(PresetThemes[0].id, s.themeId)
        assertFalse(s.dynamicColor)
        val state = awaitState { it.installed.isEmpty() && it.activeSpec == null && it.activeId == null }
        assertNull(state.activeSpec)

        val builtIn = manager.deleteTheme(OrangeThemeSpec.DEFAULT_THEME_ID)
        assertFalse(builtIn.ok)
        assertEquals("forbidden", builtIn.code)
        val missing = manager.deleteTheme("com.watermelonchat.unknown")
        assertFalse(missing.ok)
        assertEquals("not_found", missing.code)
    }

    @Test
    fun `preview zip stages only in cache never installs and serves assets by token`() = runBlocking {
        install(themeZip(id = "com.watermelonchat.theme.active", name = "Active"))
        manager.apply("com.watermelonchat.theme.active")
        awaitState { it.activeId == "com.watermelonchat.theme.active" }

        val zip = themeZip(id = "com.watermelonchat.theme.previewed", name = "Previewed")
        val preview = manager.previewZip(Uri.fromFile(zip)).getOrThrow()
        assertEquals("zip", preview.source)
        assertTrue(preview.compatible)
        assertEquals("com.watermelonchat.theme.previewed", preview.theme.id)
        assertEquals("Previewed", preview.theme.name)
        val staged = File(preview.stagingDir!!)
        assertTrue(staged.isDirectory)
        assertTrue(staged.canonicalPath.startsWith(File(context.cacheDir, "orange-theme-previews").canonicalPath))
        assertFalse(File(themesDir(), "com.watermelonchat.theme.previewed").exists())
        assertEquals("com.watermelonchat.theme.active", settings.settingsFlow.value.orangeThemeId)
        assertEquals("com.watermelonchat.theme.active", manager.state.value.activeId)
        assertEquals(1, manager.state.value.installed.size)

        val token = manager.latestPreviewToken()
        assertNotNull(token)
        val png = manager.assetForPreview(token!!, "preview.png")
        assertNotNull(png)
        assertEquals("image/png", png!!.mime)
        assertTrue(png.bytes.contentEquals(pngBytes))
        val gif = manager.assetForPreview(token, "illustrations/loading.gif")
        assertEquals("image/gif", gif?.mime)
        val bg = manager.assetForPreview(token, "backgrounds/bg.png")
        assertEquals("image/png", bg?.mime)
        // only whitelisted theme assets, never metadata or traversal
        assertNull(manager.assetForPreview(token, "manifest.json"))
        assertNull(manager.assetForPreview(token, "theme.json"))
        assertNull(manager.assetForPreview(token, "../manifest.json"))
        assertNull(manager.assetForPreview(token, "backgrounds/../../etc/passwd"))
        assertNull(manager.assetForPreview("unknown", "preview.png"))

        // installed assets are also whitelisted & path-safe
        assertEquals("image/png", manager.assetForInstalled("com.watermelonchat.theme.active", "preview.png")?.mime)
        assertNull(manager.assetForInstalled("com.watermelonchat.theme.active", "manifest.json"))
        assertNull(manager.assetForInstalled("com.watermelonchat.theme.active", "../com.watermelonchat.theme.active/preview.png"))
        assertNull(manager.assetForInstalled("com.watermelonchat.missing", "preview.png"))
        // 编码斜杠/路径穿越的 themeId 不得读到其他目录（R4 P1 回归）
        assertNull(manager.assetForInstalled("../com.watermelonchat.theme.active", "preview.png"))
        assertNull(manager.assetForInstalled("../../plugins/com.watermelonchat.theme.manager", "assets/x.png"))
        assertNull(manager.assetForPreview("../../files", "preview.png"))

        manager.clearPreviews()
        assertNull(manager.assetForPreview(token, "preview.png"))
        assertFalse(staged.exists())
        assertTrue(File(context.cacheDir, "orange-theme-previews").listFiles()!!.isEmpty())
    }

    @Test
    fun `corrupted active theme falls back to builtin with warning and keeps user choice untouched`() = runBlocking {
        install(themeZip())
        manager.apply("com.watermelonchat.managed.demo")
        awaitState { it.activeSpec != null }
        // simulate on-disk corruption after installation
        File(themesDir(), "com.watermelonchat.managed.demo/theme.json").writeText("{broken json")

        manager = OrangeThemeManager(context, settings)
        val state = awaitState { it.activeSpec == null && it.activeWarning != null }
        assertNull(state.activeId)
        assertTrue(state.installed.isEmpty())
        assertTrue(state.activeWarning!!.contains("com.watermelonchat.managed.demo"))
        assertEquals("com.watermelonchat.managed.demo", settings.settingsFlow.value.orangeThemeId)

        // manager APIs treat the broken theme as unavailable
        val applyResult = manager.apply("com.watermelonchat.managed.demo")
        assertFalse(applyResult.ok)
        val deleteResult = manager.deleteTheme("com.watermelonchat.managed.demo")
        assertTrue(deleteResult.ok) // cleans up the broken directory, restores default first
        assertNull(settings.settingsFlow.value.orangeThemeId)
        assertFalse(File(themesDir(), "com.watermelonchat.managed.demo").exists())
    }

    @Test
    fun `restart reloads installed themes and active spec from disk`() = runBlocking {
        install(themeZip(withFont = true))
        manager.apply("com.watermelonchat.managed.demo")
        awaitState { it.activeSpec != null }

        val restarted = OrangeThemeManager(context, settings)
        val state = withTimeout(8000) {
            restarted.state.first { it.activeSpec?.id == "com.watermelonchat.managed.demo" }
        }
        assertEquals("com.watermelonchat.managed.demo", state.activeId)
        assertEquals("Managed Demo", state.installed.single().name)
        assertEquals(Color(0xFFE56B2C), state.activeSpec!!.light.scheme.primary)
        if (bundledFont() != null) assertNotNull(state.activeSpec!!.typography.mainFamily)
        // imported v2 theme keeps working alongside legacy fields
        assertEquals("ocean", settings.settingsFlow.value.themeId)
        assertEquals(1.25f, settings.settingsFlow.value.displaySetting.fontSizeRatio)
    }

    @Test
    fun `invalid package reports error without touching filesystem or settings`() = runBlocking {
        val before = settings.settingsFlow.value
        val notZip = File(temp.root, "not-a-theme.zip").apply { writeText("this is not a zip") }
        val bad = manager.importZip(Uri.fromFile(notZip))
        assertFalse(bad.ok)
        assertEquals("invalid_package", bad.code)
        assertTrue(bad.message.isNotBlank())
        assertEquals(before, settings.settingsFlow.value)
        assertTrue(themesDir().listFiles()!!.isEmpty())
        assertNull(manager.state.value.activeSpec)

        // wrong format (v1 package) gives a clear compatibility message
        val v1 = File(temp.root, "v1.zip")
        ZipOutputStream(FileOutputStream(v1)).use { out ->
            out.putNextEntry(ZipEntry("manifest.json")); out.write("""{"format":"watermelonchat-theme","schemaVersion":1,"id":"com.watermelonchat.v1","name":"Old","version":"1.0.0","resources":[]}""".toByteArray()); out.closeEntry()
            out.putNextEntry(ZipEntry("theme.json")); out.write("{}".toByteArray()); out.closeEntry()
        }
        val old = manager.importZip(Uri.fromFile(v1))
        assertFalse(old.ok)
        assertEquals("invalid_package", old.code)
        assertTrue(old.message.contains("schemaVersion"))
        assertTrue(themesDir().listFiles()!!.isEmpty())
    }

    @Test
    fun `missing or mismatched font resource degrades with warning instead of failing install`() = runBlocking {
        val override = """
        {
          "id":"com.watermelonchat.managed.demo",
          "name":"Managed Demo",
          "colors":{"light":{"primary":"#E56B2C"}},
          "typography":{"mainFont":"fonts/missing.ttf"},
          "chatBackground":{"light":{"color":"#FFFFFF"}}
        }
        """.trimIndent()
        val result = install(themeZip(themeOverride = override))
        assertTrue(result.message, result.ok)
        assertTrue(result.warnings.any { it.contains("字体") || it.contains("mainFont") || it.contains("回退") })
        manager.apply("com.watermelonchat.managed.demo")
        val state = awaitState { it.activeSpec != null }
        assertNull(state.activeSpec!!.typography.mainFamily)
        assertTrue(state.activeSpec!!.warnings.isNotEmpty())
    }

    @Test
    fun `garbage font bytes degrade with warning instead of silently claiming a font`() = runBlocking {
        val override = """
        {
          "id":"com.watermelonchat.managed.demo",
          "name":"Managed Demo",
          "colors":{"light":{"primary":"#E56B2C"}},
          "typography":{"mainFont":"fonts/bad.ttf","scale":1.0},
          "chatBackground":{"light":{"color":"#FFFFFF"}}
        }
        """.trimIndent()
        val result = install(themeZip(extraResources = mapOf("fonts/bad.ttf" to "this is not a font".toByteArray()), themeOverride = override))
        assertTrue(result.message, result.ok)
        assertTrue(result.warnings.any { it.contains("字体") && (it.contains("格式") || it.contains("无效")) })
        manager.apply("com.watermelonchat.managed.demo")
        val state = awaitState { it.activeSpec != null }
        assertNull(state.activeSpec!!.typography.mainFamily)
        assertTrue(state.activeSpec!!.warnings.any { it.contains("字体") })
    }

    @Test
    fun `apply after on-disk corruption revalidates and falls back with warning`() = runBlocking {
        install(themeZip())
        assertTrue(manager.apply("com.watermelonchat.managed.demo").ok)
        val state1 = awaitState { it.activeSpec?.id == "com.watermelonchat.managed.demo" }
        assertTrue(state1.registryLoaded)

        // 模拟主题目录在启动扫描后被破坏：apply 必须重新校验磁盘，不能直接返回成功。
        val dir = File(themesDir(), "com.watermelonchat.managed.demo")
        assertTrue(File(dir, "theme.json").delete())
        val result = manager.apply("com.watermelonchat.managed.demo")
        assertFalse(result.ok)
        assertEquals("not_found", result.code)
        val state2 = awaitState { it.activeSpec == null && it.registryLoaded }
        assertTrue(state2.installed.none { it.id == "com.watermelonchat.managed.demo" })
        assertNotNull(state2.activeWarning)
        // 设置值保留以便显示警告；用户可一键恢复默认
        assertEquals("com.watermelonchat.managed.demo", settings.settingsFlow.value.orangeThemeId)
    }

    @Test
    fun `asset endpoint serves only resources referenced by the validated spec`() = runBlocking {
        val result = install(themeZip(extraResources = mapOf("backgrounds/extra.png" to pngBytes)))
        assertTrue(result.message, result.ok)
        awaitState { it.installed.any { t -> t.id == "com.watermelonchat.managed.demo" } }
        assertNotNull(manager.assetForInstalled("com.watermelonchat.managed.demo", "preview.png"))
        assertNotNull(manager.assetForInstalled("com.watermelonchat.managed.demo", "backgrounds/bg.png"))
        assertNotNull(manager.assetForInstalled("com.watermelonchat.managed.demo", "illustrations/loading.gif"))
        // 已声明但未被主题 spec 引用的素材不再通过 theme.invalid 暴露（R4 P2）
        assertNull(manager.assetForInstalled("com.watermelonchat.managed.demo", "backgrounds/extra.png"))
    }

    @Test
    fun `startup recovers interrupted backup swap and cleans stale staging`() = runBlocking {
        install(themeZip(id = "com.watermelonchat.theme.keep", name = "Keep"))
        awaitState { it.installed.any { t -> t.id == "com.watermelonchat.theme.keep" } }
        val keepDir = File(themesDir(), "com.watermelonchat.theme.keep")
        val backupDir = File(themesDir(), ".backup-interrupted-test")
        assertTrue(keepDir.renameTo(backupDir))
        val staleStaging = File(themesDir(), ".staging-stale-test").apply { mkdirs() }
        File(staleStaging, "junk.txt").writeText("junk")

        // 下一次 refresh（由 importZip 触发）应先恢复 .backup-*，并清掉 .staging-*。
        val other = install(themeZip(id = "com.watermelonchat.theme.other", name = "Other"))
        assertTrue(other.message, other.ok)
        val state = awaitState { s -> s.installed.any { it.id == "com.watermelonchat.theme.keep" } && s.installed.any { it.id == "com.watermelonchat.theme.other" } }
        assertTrue(keepDir.isDirectory)
        assertTrue(File(keepDir, "theme.json").isFile)
        assertFalse(backupDir.exists())
        assertFalse(staleStaging.exists())
        assertEquals(2, state.installed.size)
    }
}
