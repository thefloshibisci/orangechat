package me.rerere.rikkahub.theme.orange

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OrangeThemeZipReaderTest {
    @get:Rule val temp = TemporaryFolder()

    private val reader = OrangeThemeZipReader("2.2.11")

    private val pngBytes: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
    )
    private val gifBytes: ByteArray = Base64.getDecoder().decode(
        "R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7",
    )

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun resource(path: String, bytes: ByteArray, type: String = "image"): String =
        """{"path":"$path","type":"$type","bytes":${bytes.size},"sha256":"${sha256(bytes)}"}"""

    private fun manifest(
        id: String = "com.watermelonchat.testdemo",
        name: String = "Test Demo",
        version: String = "1.0.0",
        format: String = "watermelonchat-theme",
        schemaVersion: Int = 2,
        preview: String? = null,
        minApp: String? = null,
        maxApp: String? = null,
        resources: List<String> = emptyList(),
        extra: String = "",
        license: String = "MIT",
    ): String {
        val previewPart = if (preview != null) ""","preview":"$preview"""" else ""
        val compat = buildList {
            if (minApp != null) add(""""minAppVersion":"$minApp"""")
            if (maxApp != null) add(""""maxAppVersion":"$maxApp"""")
        }.joinToString(",")
        val resourcesPart = resources.joinToString(",")
        return """{"format":"$format","schemaVersion":$schemaVersion,"id":"$id","name":"$name","version":"$version","author":"Tester","description":"demo","license":"$license"$previewPart,"compatibility":{$compat},"resources":[$resourcesPart]$extra}"""
    }

    private fun writeZip(
        manifestJson: String,
        themeJson: String = """{"name":"Test Demo"}""",
        extraEntries: List<Pair<String, ByteArray>> = emptyList(),
        fileName: String = "theme.zip",
    ): File {
        val file = File(temp.root, fileName)
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifestJson.toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("theme.json")); zip.write(themeJson.toByteArray()); zip.closeEntry()
            extraEntries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
        }
        return file
    }

    private fun dest(): File = File(temp.root, "out-${System.nanoTime()}")

    private fun assertRejected(
        manifestJson: String,
        themeJson: String = """{"name":"Test Demo"}""",
        extraEntries: List<Pair<String, ByteArray>> = emptyList(),
        reader: OrangeThemeZipReader = this.reader,
    ): OrangeThemeFormatException {
        val zip = writeZip(manifestJson, themeJson, extraEntries)
        val error = assertThrows(OrangeThemeFormatException::class.java) { reader.read(zip, dest()) }
        return error
    }

    // ------------------------------------------------------------------
    // happy paths
    // ------------------------------------------------------------------

    @Test
    fun `minimal package loads with built-in defaults`() {
        val draft = reader.read(writeZip(manifest()), dest())
        assertEquals("com.watermelonchat.testdemo", draft.manifest.id)
        assertEquals("com.watermelonchat.testdemo", draft.theme.id)
        assertEquals("Test Demo", draft.theme.name)
        assertEquals(OrangeThemeAppearance.AUTO, draft.theme.appearance)
        assertTrue(draft.theme.warnings.isEmpty())
        val defaults = OrangeThemeDefaults.defaultTheme()
        assertEquals(defaults.light.scheme.primary, draft.theme.light.scheme.primary)
        assertEquals(defaults.dark.bubbles.assistant.cornerRadiusDp, draft.theme.dark.bubbles.assistant.cornerRadiusDp)
        assertNull(draft.theme.chatBackgroundDefaultOrNull())
        assertNull(draft.theme.typography.mainFontPath)
        assertNull(draft.theme.previewPath)
    }

    @Test
    fun `full package parses every token group light and dark`() {
        val bg = "JPGDATA".toByteArray()
        val font = "FAKEFONT".toByteArray()
        val theme = """
        {
          "id": "com.watermelonchat.testdemo",
          "name": "落日测试",
          "appearance": "auto",
          "shapes": {"cornerSmallDp": 10, "cornerMediumDp": 16, "cornerLargeDp": 24},
          "colors": {
            "light": {"primary": "#112233", "onPrimary": "#FFFFFF", "surface": "#FFFAF0"},
            "dark": {"primary": "#AABBCC", "onPrimary": "#000000", "surface": "#101010"}
          },
          "extended": {
            "light": {"inputBackground": "#AABBCCDD", "textPrimary": "#111111", "statusBar": "#FFFAF0"},
            "dark": {"inputBackground": "#223344", "textPrimary": "#EEEEEE"}
          },
          "bubbles": {
            "light": {
              "user": {"background": "#FF8800", "text": "#FFFFFF", "border": "#CC6600", "borderWidthDp": 2, "cornerRadiusDp": 22, "opacity": 0.9, "shadow": {"color": "#33000000", "elevationDp": 3}},
              "assistant": {"background": "#FFFFFF", "text": "#222222", "borderWidthDp": 1, "border": "#EEEEEE", "cornerRadiusDp": 18, "opacity": 1.0}
            },
            "dark": {
              "user": {"background": "#332211", "text": "#FFEEDD", "cornerRadiusDp": 12, "opacity": 0.8},
              "assistant": {"background": "#222222", "text": "#DDDDDD", "cornerRadiusDp": 14}
            }
          },
          "reasoning": {
            "light": {"background": "#FFF1E5", "text": "#664433", "title": "#CC6600", "border": "#EEDDCC", "cornerRadiusDp": 14, "opacity": 0.95},
            "dark": {"background": "#221813", "text": "#DDCCBB", "title": "#FFAA77"}
          },
          "code": {
            "light": {"background": "#FFF9F3", "text": "#332211", "border": "#EEDDCC", "headerBackground": "#FCEBDD", "syntax": {"keyword": "#B02A5B", "string": "#3F7A3A"}},
            "dark": {"background": "#170F0A", "text": "#F5DED0", "border": "#3C2A20", "headerBackground": "#24170F", "syntax": {"keyword": "#FF9E7A"}}
          },
          "quote": {"light": {"background": "#FFF1E4", "border": "#E56B2C", "text": "#664433"}},
          "toolCall": {"light": {"background": "#FFF2E7", "text": "#4A3325", "border": "#F0D4BF", "running": "#C25A22", "success": "#3E7B45", "error": "#BA1A1A"}},
          "special": {"light": {"text": "#99471B", "background": "#FFE8D3", "border": "#FFC99F"}},
          "chatBackground": {
            "light": {"color": "#FFF2E4", "image": "backgrounds/bg.jpg", "scale": "fit", "alignment": "bottom_end", "opacity": 0.85, "overlayColor": "#33FFE7D2", "blurRadiusDp": 4},
            "dark": {"color": "#1E130D", "alignment": "top_start", "opacity": 1.0}
          },
          "typography": {"mainFont": "fonts/test.ttf", "scale": 1.1},
          "illustrations": {"emptyState": "illustrations/empty.gif", "emptyChat": "illustrations/empty.gif", "loading": "illustrations/loading.gif"}
        }
        """.trimIndent()
        val m = manifest(
            preview = "preview.png",
            resources = listOf(
                resource("preview.png", pngBytes),
                resource("backgrounds/bg.jpg", bg),
                resource("fonts/test.ttf", font, "font"),
                resource("illustrations/empty.gif", gifBytes),
                resource("illustrations/loading.gif", gifBytes),
            ),
        )
        val root = dest()
        val draft = reader.read(
            writeZip(
                m, theme,
                listOf(
                    "preview.png" to pngBytes,
                    "backgrounds/bg.jpg" to bg,
                    "fonts/test.ttf" to font,
                    "illustrations/empty.gif" to gifBytes,
                    "illustrations/loading.gif" to gifBytes,
                ),
            ),
            root,
        )
        val t = draft.theme
        assertTrue("expected no warnings but got ${t.warnings}", t.warnings.isEmpty())
        assertEquals("落日测试", t.name)
        assertEquals(Color(0xFF112233), t.light.scheme.primary)
        assertEquals(Color(0xFFAABBCC), t.dark.scheme.primary)
        assertEquals(Color(0xAABBCCDD), t.light.extended.inputBackground)
        assertEquals(Color(0xFF223344), t.dark.extended.inputBackground)
        assertEquals(Color(0xFF111111), t.light.extended.textPrimary)
        // bubble
        assertEquals(Color(0xFFFF8800), t.light.bubbles.user.background)
        assertEquals(22f, t.light.bubbles.user.cornerRadiusDp)
        assertEquals(2f, t.light.bubbles.user.borderWidthDp)
        assertEquals(0.9f, t.light.bubbles.user.opacity)
        assertEquals(3f, t.light.bubbles.user.shadow.elevationDp)
        assertEquals(Color(0x33000000), t.light.bubbles.user.shadow.color)
        assertEquals(12f, t.dark.bubbles.user.cornerRadiusDp)
        assertEquals(0.8f, t.dark.bubbles.user.opacity)
        // reasoning
        assertEquals(Color(0xFFFFF1E5), t.light.reasoning.background)
        assertEquals(Color(0xFFCC6600), t.light.reasoning.title)
        assertEquals(14f, t.light.reasoning.cornerRadiusDp)
        assertEquals(0.95f, t.light.reasoning.opacity)
        // code
        assertEquals(Color(0xFFB02A5B), t.light.code.syntax.keyword)
        assertEquals(Color(0xFF3F7A3A), t.light.code.syntax.string)
        assertEquals(Color(0xFFFF9E7A), t.dark.code.syntax.keyword)
        assertEquals(Color(0xFF170F0A), t.dark.code.background)
        // quote / toolCall / special
        assertEquals(Color(0xFFE56B2C), t.light.quote.border)
        assertEquals(Color(0xFF3E7B45), t.light.toolCall.success)
        assertEquals(Color(0xFF99471B), t.light.special.text)
        // chat background
        val bgLight = t.light.chatBackground
        assertEquals(Color(0xFFFFF2E4), bgLight.color)
        assertEquals("backgrounds/bg.jpg", bgLight.imagePath)
        assertEquals(OrangeBackgroundScale.FIT, bgLight.scale)
        assertEquals(OrangeBackgroundAlignment.BOTTOM_END, bgLight.alignment)
        assertEquals(0.85f, bgLight.opacity)
        assertEquals(Color(0x33FFE7D2), bgLight.overlayColor)
        assertEquals(4f, bgLight.blurRadiusDp)
        val bgDark = t.dark.chatBackground
        assertNull(bgDark.imagePath)
        assertEquals(OrangeBackgroundAlignment.TOP_START, bgDark.alignment)
        // typography / illustrations / shapes
        assertEquals("fonts/test.ttf", t.typography.mainFontPath)
        assertNull(t.typography.secondaryFontPath)
        assertEquals(1.1f, t.typography.scale)
        assertEquals("illustrations/empty.gif", t.illustrations.emptyState)
        assertEquals("illustrations/loading.gif", t.illustrations.loading)
        assertEquals(24f, t.shapes.cornerLargeDp)
        assertEquals("preview.png", t.previewPath)
        assertEquals(root.absolutePath, t.directory)
        assertTrue(File(root, "backgrounds/bg.jpg").isFile)
        assertFalse(File(root, "install.json").exists())
    }

    @Test
    fun `installed directory round trip matches the zip parse`() {
        val bg = "JPG".toByteArray()
        val root = dest()
        val zip = writeZip(
            manifest(resources = listOf(resource("backgrounds/bg.jpg", bg))),
            """{"colors":{"light":{"primary":"#123456"}},"chatBackground":{"light":{"image":"backgrounds/bg.jpg","color":"#FFFFFF"}}}""",
            listOf("backgrounds/bg.jpg" to bg),
        )
        val fromZip = reader.read(zip, root)
        File(root, "install.json").writeText("""{"installedAtMs":123,"sourceSha256":"abc"}""")
        val fromDir = reader.readInstalledDirectory(root)
        assertEquals(fromZip.manifest.id, fromDir.manifest.id)
        assertEquals(fromZip.theme.light.scheme.primary, fromDir.theme.light.scheme.primary)
        assertEquals(fromZip.theme.light.chatBackground.imagePath, fromDir.theme.light.chatBackground.imagePath)
        assertEquals(root.absolutePath, fromDir.theme.directory)
    }

    // ------------------------------------------------------------------
    // manifest structure / compatibility
    // ------------------------------------------------------------------

    @Test
    fun `rejects non v2 format and schema`() {
        val wrongFormat = assertRejected(manifest(format = "some-other-format"))
        assertTrue(wrongFormat.message!!.contains("format"))
        val wrongSchema = assertRejected(manifest(schemaVersion = 3))
        assertTrue(wrongSchema.message!!.contains("schemaVersion"))
        val wrongV1 = assertRejected(manifest(schemaVersion = 1))
        assertTrue(wrongV1.message!!.contains("schemaVersion"))
    }

    @Test
    fun `rejects invalid manifest ids and missing required fields`() {
        assertRejected(manifest(id = "Bad_ID"))
        assertRejected(manifest(id = "a"))
        val reserved = assertRejected(manifest(id = "watermelonchat.default"))
        assertTrue(reserved.message!!.contains("保留"))
        assertRejected(manifest(name = ""))
        assertRejected(manifest(version = ""))
        assertRejected("""{"format":"watermelonchat-theme","schemaVersion":2,"id":"com.x.y","name":"N"}""")
        assertRejected("""{"format":"watermelonchat-theme","schemaVersion":2,"id":"com.x.y","name":"N","version":"1.0.0","resources":[{"path":"../x.png"}]}""")
        assertRejected("""{"format":"watermelonchat-theme","schemaVersion":2,"id":"com.x.y","name":"N","version":"1.0.0","resources":[{"path":"backgrounds/x.png","sha256":"zzz"}]}""")
        assertRejected("""{"format":"watermelonchat-theme","schemaVersion":2,"id":"com.x.y","name":"N","version":"1.0.0","preview":"ui/index.html"}""")
        assertRejected("""{"format":"watermelonchat-theme","schemaVersion":2,"id":"com.x.y","name":"N","version":"1.0.0","preview":"preview.png"}""")
    }

    @Test
    fun `compatibility range is checked against current app version`() {
        // 2.2.11 is inside [2.2.0, 2.2.11]
        val ok = reader.read(writeZip(manifest(minApp = "2.2.0", maxApp = "2.2.11")), dest())
        assertEquals("2.2.0", ok.manifest.minAppVersion)
        assertEquals("2.2.11", ok.manifest.maxAppVersion)

        val tooNew = assertRejected(manifest(minApp = "2.3.0"))
        assertTrue(tooNew.message!!.contains("版本") || tooNew.message!!.contains("兼容"))
        val tooOld = assertRejected(manifest(maxApp = "2.2.10"))
        assertTrue(tooOld.message!!.contains("版本") || tooOld.message!!.contains("兼容"))
        val badVersion = assertRejected(manifest(minApp = "not-a-version"))
        assertTrue(badVersion.message!!.contains("版本"))
    }

    @Test
    fun `rejects duplicate manifest keys and duplicate theme keys`() {
        val dupManifest = """{"format":"watermelonchat-theme","schemaVersion":2,"id":"com.x.y","id":"com.x.y","name":"N","version":"1.0.0","resources":[]}"""
        assertRejected(dupManifest)
        val dupTheme = """{"name":"A","name":"B"}"""
        assertRejected(manifest(), themeJson = dupTheme)
        val escapedDup = """{"name":"A","nam\u0065":"B"}"""
        assertRejected(manifest(), themeJson = escapedDup)
    }

    @Test
    fun `rejects theme id mismatching manifest`() {
        val error = assertRejected(manifest(), themeJson = """{"id":"com.other.theme","name":"X"}""")
        assertTrue(error.message!!.contains("id"))
    }

    // ------------------------------------------------------------------
    // zip safety
    // ------------------------------------------------------------------

    @Test
    fun `rejects zip slip absolute backslash and disallowed files`() {
        val badNames = listOf(
            "../escape.png",
            "backgrounds/../../escape.png",
            "/abs.png",
            "C:/win.png",
            "backgrounds\\bg.png",
            "ui/index.html",
            "assets/run.js",
            "assets/sub/run.js",
            "backgrounds/vector.svg",
            "README.txt",
            "backgrounds/bg.png/extra",
            "backgrounds//bg.png",
            "backgrounds/.",
        )
        badNames.forEach { name ->
            val zip = writeZip(manifest(), extraEntries = listOf(name to pngBytes))
            val error = assertThrows("entry=$name", OrangeThemeFormatException::class.java) { reader.read(zip, dest()) }
            assertNotNull(error.message)
        }
    }

    @Test
    fun `rejects archive over size limit and too many entries`() {
        val zip = writeZip(manifest(), extraEntries = listOf("backgrounds/a.png" to ByteArray(2000) { 7 }))
        val smallReader = OrangeThemeZipReader("2.2.11", maxArchiveBytes = 500)
        assertThrows(OrangeThemeFormatException::class.java) { smallReader.read(zip, dest()) }

        val entriesReader = OrangeThemeZipReader("2.2.11", maxEntries = 1)
        assertThrows(OrangeThemeFormatException::class.java) { entriesReader.read(zip, dest()) }

        val totalReader = OrangeThemeZipReader("2.2.11", maxTotalBytes = 256)
        assertThrows(OrangeThemeFormatException::class.java) { totalReader.read(zip, dest()) }
    }

    // ------------------------------------------------------------------
    // graceful degradation
    // ------------------------------------------------------------------

    @Test
    fun `resource hash mismatch warns and falls back without failing`() {
        val bg = "REAL_BYTES".toByteArray()
        val wrong = """{"path":"backgrounds/bg.jpg","type":"image","bytes":1,"sha256":"${"0".repeat(64)}"}"""
        val wrongPreview = """{"path":"preview.png","type":"image","bytes":1,"sha256":"${"0".repeat(64)}"}"""
        val m = manifest(preview = "preview.png", resources = listOf(wrong, wrongPreview))
        val draft = reader.read(
            writeZip(m, """{"chatBackground":{"light":{"image":"backgrounds/bg.jpg"}}}""", listOf("backgrounds/bg.jpg" to bg, "preview.png" to pngBytes)),
            dest(),
        )
        assertTrue(draft.theme.warnings.any { it.contains("校验失败") })
        assertNull(draft.theme.light.chatBackground.imagePath)
        assertNull(draft.theme.previewPath)
    }

    @Test
    fun `bad colors out of range numbers missing resources and undeclared files degrade with warnings`() {
        val theme = """
        {
          "colors": {"light": {"primary": "not-a-color"}},
          "extended": {"light": {"inputBackground": "#12", "textPrimary": "#123456"}},
          "bubbles": {"light": {"user": {"cornerRadiusDp": 999, "opacity": 5, "background": "#FF0000"}}},
          "chatBackground": {"light": {"image": "backgrounds/missing.png", "scale": "stretch", "alignment": "diagonal", "opacity": 9}},
          "typography": {"mainFont": "../evil.ttf"},
          "illustrations": {"loading": "illustrations/none.gif"}
        }
        """.trimIndent()
        val draft = reader.read(
            writeZip(manifest(), theme, extraEntries = listOf("backgrounds/extra.png" to pngBytes)),
            dest(),
        )
        val t = draft.theme
        assertTrue(t.warnings.size >= 6)
        // invalid color falls back to default
        assertEquals(OrangeThemeDefaults.defaultTheme().light.scheme.primary, t.light.scheme.primary)
        assertEquals(OrangeThemeDefaults.defaultTheme().light.extended.inputBackground, t.light.extended.inputBackground)
        assertEquals(Color(0xFF123456), t.light.extended.textPrimary)
        // out of range numbers fall back
        assertEquals(16f, t.light.bubbles.user.cornerRadiusDp)
        assertEquals(1f, t.light.bubbles.user.opacity)
        assertEquals(Color(0xFFFF0000), t.light.bubbles.user.background)
        // missing / invalid background falls back to defaults (no image, crop, center, opacity 1)
        assertNull(t.light.chatBackground.imagePath)
        assertEquals(OrangeBackgroundScale.CROP, t.light.chatBackground.scale)
        assertEquals(OrangeBackgroundAlignment.CENTER, t.light.chatBackground.alignment)
        assertEquals(1f, t.light.chatBackground.opacity)
        // bad font path and missing illustration fall back to null
        assertNull(t.typography.mainFontPath)
        assertNull(t.illustrations.loading)
        assertTrue(t.warnings.any { it.contains("extra.png") })
    }

    @Test
    fun `unsupported appearance value degrades to auto`() {
        val draft = reader.read(writeZip(manifest(), """{"appearance":"neon"}"""), dest())
        assertEquals(OrangeThemeAppearance.AUTO, draft.theme.appearance)
        assertTrue(draft.theme.warnings.any { it.contains("appearance") })
    }

    @Test
    fun `manifest version v prefixes are accepted in compatibility range`() {
        val draft = reader.read(writeZip(manifest(minApp = "v2.0.0"), """{"name":"X"}"""), dest())
        assertEquals("v2.0.0", draft.manifest.minAppVersion)
    }

    @Test
    fun `legacy orangechat-theme format is still accepted for backward compatibility`() {
        val legacyManifest = manifest().replace("\"format\":\"watermelonchat-theme\"", "\"format\":\"orangechat-theme\"")
        assertTrue(legacyManifest.contains("\"format\":\"orangechat-theme\""))
        val draft = reader.read(writeZip(legacyManifest), dest())
        assertEquals("com.watermelonchat.testdemo", draft.theme.id)
    }

    @Test
    fun `installed directory with legacy orangechat-theme format still loads`() {
        val root = dest()
        root.mkdirs()
        File(root, "manifest.json").writeText(
            manifest().replace("\"format\":\"watermelonchat-theme\"", "\"format\":\"orangechat-theme\""),
        )
        File(root, "theme.json").writeText("""{"name":"X"}""")
        val draft = reader.readInstalledDirectory(root)
        assertEquals("com.watermelonchat.testdemo", draft.theme.id)
    }

    @Test
    fun `license up to 300 chars is preserved for bundled and custom themes`() {
        val longLicense = "Fonts: ZCOOL XiaoWei & ZCOOL KuaiLe (SIL OFL 1.1). " + "x".repeat(160)
        assertTrue(longLicense.length in 121..300)
        val draft = reader.read(writeZip(manifest(license = longLicense), """{"name":"X"}"""), dest())
        assertEquals(longLicense, draft.manifest.license)
    }

    @Test
    fun `undeclared and non-image background references are rejected with warnings`() {
        // 1) 文件在 ZIP 里但未在 manifest.resources 声明 → 不能作为背景引用
        val ghost = "JPG".toByteArray()
        val undeclared = reader.read(
            writeZip(
                manifest(),
                """{"chatBackground":{"light":{"image":"backgrounds/ghost.jpg","color":"#FFFFFF"}}}""",
                extraEntries = listOf("backgrounds/ghost.jpg" to ghost),
            ),
            dest(),
        )
        assertNull(undeclared.theme.light.chatBackground.imagePath)
        assertTrue(undeclared.theme.warnings.any { it.contains("ghost.jpg") && it.contains("未在 manifest.resources") })
        // 2) 已声明但类型不是图片（字体）→ 不能当背景图
        val fakeFont = "not-a-font".toByteArray()
        val nonImage = reader.read(
            writeZip(
                manifest(resources = listOf(resource("fonts/fake.ttf", fakeFont, type = "font"))),
                """{"chatBackground":{"light":{"image":"fonts/fake.ttf","color":"#FFFFFF"}}}""",
                extraEntries = listOf("fonts/fake.ttf" to fakeFont),
            ),
            dest(),
        )
        assertNull(nonImage.theme.light.chatBackground.imagePath)
        assertTrue(nonImage.theme.warnings.any { it.contains("必须是图片素材") })
    }

    @Test
    fun `installed directory enforces the same size limits as zip import`() {
        val root = dest()
        root.mkdirs()
        File(root, "manifest.json").writeText(manifest())
        File(root, "theme.json").writeText("""{"name":"X"}""")
        File(root, "backgrounds").mkdirs()
        File(root, "backgrounds/big.png").writeBytes(ByteArray((OrangeThemeZipReader.MAX_IMAGE_BYTES + 1).toInt()))
        val error = assertThrows(OrangeThemeFormatException::class.java) { reader.readInstalledDirectory(root) }
        val msg = error.message ?: ""
        assertTrue(msg, msg.contains("过大") || msg.contains("不允许"))
    }
}

private fun OrangeThemeSpec.chatBackgroundDefaultOrNull(): String? = light.chatBackground.imagePath
