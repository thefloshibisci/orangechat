/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.theme.orange

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import me.rerere.rikkahub.theme.packageio.StrictJson
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * OrangeChatTheme.zip（v2）读取与安全校验器。
 *
 * 职责边界：
 *  - 结构性/安全性问题 → 抛 [OrangeThemeFormatException]，整包拒绝，不产生任何可安装状态；
 *  - 单字段缺失/非法、素材缺失、哈希不符等局部问题 → 回退到原生默认主题对应项，
 *    并在 [OrangeThemeDraft.theme]`.warnings` 中给出明确中文提示。
 *
 * 安全措施：
 *  - 压缩包总大小、解压总量、条目数、单文件大小均设上限（Zip Bomb 防护，流式计数）；
 *  - 逐条目路径白名单 + 规范路径校验（Zip Slip 防护）+ 解压后 canonicalPath 复核；
 *  - 仅接受白名单扩展名（.json/.ttf/.otf/.png/.jpg/.jpeg/.webp/.gif），
 *    拒绝 js/html/svg/sh/exe/dex/so 等一切可执行/脚本/标记文件；
 *  - 严格 UTF-8（拒绝 BOM）、拒绝重复 JSON 键；
 *  - 解压只写入调用方给出的隔离目录（staging），绝不再用 ZIP 里的名字拼出目录外路径。
 */
class OrangeThemeZipReader(
    private val appVersionName: String,
    private val maxArchiveBytes: Long = MAX_ARCHIVE_BYTES,
    private val maxTotalBytes: Long = MAX_TOTAL_BYTES,
    private val maxEntries: Int = MAX_ENTRIES,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    /**
     * 校验并解压到 [destDir]。调用方保证 [destDir] 是一个全新的隔离目录（例如
     * `themes/.staging-<uuid>/`）；失败时调用方负责删除。
     *
     * @throws OrangeThemeFormatException 结构/安全/兼容性不通过
     */
    fun read(zipFile: File, destDir: File): OrangeThemeDraft {
        require(zipFile.isFile) { "主题包文件不存在" }
        if (zipFile.length() !in 1..maxArchiveBytes) {
            throw OrangeThemeFormatException(
                "主题包大小超出限制：${zipFile.length()} 字节（允许 1 字节～${maxArchiveBytes / 1024 / 1024} MB）",
            )
        }
        val root = destDir.canonicalFile
        if (!root.exists() && !root.mkdirs()) throw OrangeThemeFormatException("无法创建主题暂存目录")
        val rootPrefix = root.path + File.separator

        val extracted = linkedMapOf<String, ExtractedFile>()
        var total = 0L
        var count = 0
        ZipInputStream(zipFile.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                count++
                if (count > maxEntries) throw OrangeThemeFormatException("主题包条目过多（超过 $maxEntries 个）")
                val name = entry.name
                if (name.isBlank()) throw OrangeThemeFormatException("主题包包含空文件名条目")
                if (entry.isDirectory) {
                    // 常见 ZIP 工具会带目录条目；校验名字合法后跳过，不写盘。
                    val normalizedDir = normalizeZipName(name.trimEnd('/'))
                    if (!isAllowedDirectory(normalizedDir)) {
                        throw OrangeThemeFormatException("主题包包含不允许的目录：$normalizedDir")
                    }
                    input.closeEntry()
                    continue
                }
                val normalized = normalizeZipName(name)
                val ext = normalized.substringAfterLast('.', "").lowercase()
                if (ext !in ALLOWED_EXTENSIONS) {
                    throw OrangeThemeFormatException("主题包包含不允许的文件类型：$normalized（仅允许 json/ttf/otf/png/jpg/jpeg/webp/gif）")
                }
                if (!isAllowedFile(normalized)) {
                    throw OrangeThemeFormatException("主题包包含不在白名单路径内的文件：$normalized")
                }
                if (extracted.containsKey(normalized)) throw OrangeThemeFormatException("主题包包含重复条目：$normalized")
                val limit = when {
                    normalized == "manifest.json" || normalized == "theme.json" -> MAX_JSON_BYTES
                    ext == "ttf" || ext == "otf" -> MAX_FONT_BYTES
                    else -> MAX_IMAGE_BYTES
                }
                val dest = File(root, normalized)
                val destPath = dest.canonicalPath
                if (!destPath.startsWith(rootPrefix)) {
                    throw OrangeThemeFormatException("主题包路径越界（Zip Slip）：$normalized")
                }
                dest.parentFile?.let { parent ->
                    if (!parent.exists() && !parent.mkdirs()) throw OrangeThemeFormatException("无法创建主题子目录：$normalized")
                }
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        size += read
                        if (size > limit) {
                            throw OrangeThemeFormatException("主题包条目过大：$normalized（超过 ${limit / 1024} KB）")
                        }
                        total += read
                        if (total > maxTotalBytes) {
                            throw OrangeThemeFormatException("主题包解压总量超出限制（超过 ${maxTotalBytes / 1024 / 1024} MB）")
                        }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
                extracted[normalized] = ExtractedFile(
                    path = normalized,
                    size = size,
                    sha256 = digest.digest().joinToString("") { "%02x".format(it) },
                )
                input.closeEntry()
            }
        }
        if (extracted.isEmpty()) throw OrangeThemeFormatException("主题包是空的")
        return parseExtracted(root, extracted)
    }

    /**
     * 重新读取已安装在隔离目录里的主题（启动/刷新注册表时用）。
     * 与 ZIP 导入走同一套 manifest/theme 校验与回退逻辑，保证"安装后读回"与"导入时校验"一致。
     */
    fun readInstalledDirectory(directory: File): OrangeThemeDraft {
        val root = directory.canonicalFile
        if (!root.isDirectory) throw OrangeThemeFormatException("主题目录不存在")
        val rootPrefix = root.path + File.separator
        val extracted = linkedMapOf<String, ExtractedFile>()
        var total = 0L
        var count = 0
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            val rel = file.relativeTo(root).invariantSeparatorsPath
            if (rel == INSTALL_META_NAME) return@forEach
            count++
            if (count > MAX_ENTRIES) throw OrangeThemeFormatException("主题目录文件过多（超过 $MAX_ENTRIES 个）")
            val canonical = file.canonicalPath
            if (!canonical.startsWith(rootPrefix)) throw OrangeThemeFormatException("主题目录路径越界：$rel")
            val isJson = rel == "manifest.json" || rel == "theme.json"
            if (!isJson) {
                val ext = file.extension.lowercase()
                if (!isAllowedFile(rel) || ext !in ALLOWED_EXTENSIONS) {
                    throw OrangeThemeFormatException("主题目录包含不允许的文件：$rel")
                }
            }
            val limit = when {
                isJson -> MAX_JSON_BYTES
                file.extension.lowercase() in FONT_EXT -> MAX_FONT_BYTES
                else -> MAX_IMAGE_BYTES
            }
            val length = file.length()
            if (length > limit) {
                throw OrangeThemeFormatException("主题资源过大：$rel（超过 ${limit / 1024} KB）")
            }
            total += length
            if (total > MAX_TOTAL_BYTES) {
                throw OrangeThemeFormatException("主题目录总大小超出限制（超过 ${MAX_TOTAL_BYTES / 1024 / 1024} MB）")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            extracted[rel] = ExtractedFile(rel, length, digest.digest().joinToString("") { "%02x".format(it) })
        }
        if ("manifest.json" !in extracted) throw OrangeThemeFormatException("主题目录缺少 manifest.json")
        if ("theme.json" !in extracted) throw OrangeThemeFormatException("主题目录缺少 theme.json")
        return parseExtracted(root, extracted)
    }

    private fun parseExtracted(root: File, extracted: Map<String, ExtractedFile>): OrangeThemeDraft {
        if ("manifest.json" !in extracted) throw OrangeThemeFormatException("缺少 manifest.json")

        val manifest = runCatching { parseManifest(File(root, "manifest.json").readText(Charsets.UTF_8), extracted) }
            .getOrElse { error ->
                if (error is OrangeThemeFormatException) throw error
                throw OrangeThemeFormatException("manifest.json 无法解析：${error.message ?: "格式错误"}")
            }
        if ("theme.json" !in extracted) throw OrangeThemeFormatException("缺少 theme.json")
        val compatibility = checkCompatibility(manifest)
        if (!compatibility.compatible) throw OrangeThemeFormatException(compatibility.message)

        val themeFile = File(root, "theme.json")
        val themeText = runCatching { themeFile.readText(Charsets.UTF_8) }.getOrElse {
            throw OrangeThemeFormatException("theme.json 无法读取")
        }
        val warnings = mutableListOf<String>()
        val theme = runCatching { parseTheme(manifest, themeText, root, extracted, warnings) }.getOrElse { error ->
            if (error is OrangeThemeFormatException) throw error
            throw OrangeThemeFormatException("theme.json 无法解析：${error.message ?: "格式错误"}")
        }
        return OrangeThemeDraft(manifest = manifest, theme = theme.copy(warnings = warnings.toList()))
    }

    // ------------------------------------------------------------------
    // manifest.json
    // ------------------------------------------------------------------

    private fun parseManifest(text: String, extracted: Map<String, ExtractedFile>): OrangeThemeManifest {
        val root = parseStrictObject(text, "manifest.json")
        fun str(name: String): String? = (root[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun required(name: String, max: Int): String {
            val v = str(name) ?: throw OrangeThemeFormatException("manifest.json 缺少字段 $name")
            if (v.isBlank() || v.length > max) throw OrangeThemeFormatException("manifest.json 的 $name 不合法（长度 1..$max）")
            return v
        }

        val format = required("format", 64)
        if (format != FORMAT_NAME && format != LEGACY_FORMAT_NAME) throw OrangeThemeFormatException("不是 WatermelonChat v2 主题包：format 应为 $FORMAT_NAME（实际 $format）")
        val schema = (root["schemaVersion"] as? JsonPrimitive)?.intOrNull
            ?: throw OrangeThemeFormatException("manifest.json 缺少 schemaVersion")
        if (schema != SCHEMA_VERSION) {
            throw OrangeThemeFormatException("不支持的主题包格式版本 schemaVersion=$schema（当前支持 $SCHEMA_VERSION）")
        }
        val id = required("id", 64)
        if (!ID_REGEX.matches(id)) {
            throw OrangeThemeFormatException("主题 id 不合法：$id（需匹配 [a-z0-9][a-z0-9._-]{1,63}）")
        }
        if (id == OrangeThemeSpec.DEFAULT_THEME_ID) {
            throw OrangeThemeFormatException("主题 id 不能使用保留名：${OrangeThemeSpec.DEFAULT_THEME_ID}")
        }
        val name = required("name", 80)
        val version = required("version", 40)
        val author = str("author")?.takeIf { it.length <= 80 } ?: ""
        val description = str("description")?.takeIf { it.length <= 500 } ?: ""
        val license = str("license")?.takeIf { it.length <= MAX_LICENSE_CHARS } ?: ""
        val preview = str("preview")?.takeIf { it.isNotBlank() }?.also {
            if (!isAllowedPreview(it)) throw OrangeThemeFormatException("manifest.preview 指向了不允许的路径或类型：$it")
            if (it !in extracted) throw OrangeThemeFormatException("manifest.preview 指向的文件不存在：$it")
        }
        val compat = root["compatibility"] as? JsonObject
        val minVersion = (compat?.get("minAppVersion") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
        val maxVersion = (compat?.get("maxAppVersion") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
        for ((label, value) in listOf("minAppVersion" to minVersion, "maxAppVersion" to maxVersion)) {
            if (value != null && semver(value) == null) {
                throw OrangeThemeFormatException("compatibility.$label 不是合法版本号：$value")
            }
        }
        val resources = mutableListOf<OrangeThemeManifest.OrangeThemeResourceDecl>()
        (root["resources"] as? JsonArray)?.forEachIndexed { index, element ->
            val obj = element as? JsonObject ?: throw OrangeThemeFormatException("manifest.resources[$index] 不是对象")
            val path = (obj["path"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw OrangeThemeFormatException("manifest.resources[$index] 缺少 path")
            if (!isAllowedResourcePath(path)) throw OrangeThemeFormatException("manifest.resources[$index] 路径不在白名单内：$path")
            if (path !in extracted) throw OrangeThemeFormatException("manifest.resources 声明的文件不存在：$path")
            val type = (obj["type"] as? JsonPrimitive)?.content?.lowercase() ?: "file"
            val role = (obj["role"] as? JsonPrimitive)?.content ?: ""
            val bytes = (obj["bytes"] as? JsonPrimitive)?.doubleOrNull?.toLong()
            val sha = (obj["sha256"] as? JsonPrimitive)?.content?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (sha != null && !Regex("[0-9a-f]{64}").matches(sha)) {
                throw OrangeThemeFormatException("manifest.resources[$index].sha256 不是 64 位十六进制")
            }
            resources += OrangeThemeManifest.OrangeThemeResourceDecl(path, type, role, bytes, sha)
        }
        return OrangeThemeManifest(
            format = format,
            schemaVersion = schema,
            id = id,
            name = name,
            author = author,
            version = version,
            description = description,
            preview = preview,
            license = license,
            minAppVersion = minVersion,
            maxAppVersion = maxVersion,
            resources = resources,
        )
    }

    private fun parseStrictObject(text: String, label: String): JsonObject {
        if (text.isEmpty()) throw OrangeThemeFormatException("$label 为空")
        if (text.startsWith('\uFEFF')) throw OrangeThemeFormatException("$label 不能以 BOM 开头")
        if (text.toByteArray(Charsets.UTF_8).size > MAX_JSON_BYTES) throw OrangeThemeFormatException("$label 超过大小限制")
        try {
            StrictJson.requireUniqueKeys(text)
        } catch (error: Exception) {
            throw OrangeThemeFormatException("$label 不是合法 JSON 或包含重复键：${error.message ?: ""}")
        }
        return try {
            json.parseToJsonElement(text) as? JsonObject
                ?: throw OrangeThemeFormatException("$label 顶层必须是 JSON 对象")
        } catch (error: OrangeThemeFormatException) {
            throw error
        } catch (error: Exception) {
            throw OrangeThemeFormatException("$label 不是合法 JSON：${error.message ?: ""}")
        }
    }

    // ------------------------------------------------------------------
    // theme.json
    // ------------------------------------------------------------------

    private fun parseTheme(
        manifest: OrangeThemeManifest,
        text: String,
        rootDir: File,
        extracted: Map<String, ExtractedFile>,
        warnings: MutableList<String>,
    ): OrangeThemeSpec {
        val root = parseStrictObject(text, "theme.json")
        val defaults = OrangeThemeDefaults.defaultTheme()

        val declared = manifest.resources.associateBy { it.path }
        // 资源声明校验：size / sha256 不符 → 警告（该资源视作不可用，回退默认）
        val invalidResources = mutableSetOf<String>()
        for (decl in manifest.resources) {
            val actual = extracted[decl.path] ?: continue
            var mismatch: String? = null
            if (decl.bytes != null && decl.bytes != actual.size) mismatch = "声明 ${decl.bytes} 字节，实际 ${actual.size} 字节"
            if (decl.sha256 != null && decl.sha256 != actual.sha256) mismatch = "sha256 不匹配"
            if (mismatch != null) {
                invalidResources += decl.path
                warnings += "资源 ${decl.path} 校验失败（$mismatch），已回退默认"
            }
        }
        // 未被 manifest.resources 引用的额外文件：提示但不阻断（允许素材库携带备用资源）。
        val undeclared = extracted.keys - declared.keys - setOf("manifest.json", "theme.json")
        if (undeclared.isNotEmpty()) {
            warnings += "以下文件未在 manifest.resources 中声明，将被忽略：${undeclared.sorted().joinToString(", ")}"
        }

        fun resolveResource(rel: String?, label: String): String? {
            if (rel.isNullOrBlank()) return null
            if (!isAllowedResourcePath(rel)) {
                warnings += "$label 指向不允许的路径：$rel，已回退默认"
                return null
            }
            if (rel !in declared) {
                warnings += "$label 引用了未在 manifest.resources 中声明的素材：$rel，已回退默认"
                return null
            }
            if (rel !in extracted) {
                warnings += "$label 素材缺失：$rel，已回退默认"
                return null
            }
            if (rel in invalidResources) return null
            return rel
        }

        /** 与 [resolveResource] 相同，但额外要求是图片扩展名（背景图/插图不能指向字体等非图片素材）。 */
        fun resolveImage(rel: String?, label: String): String? {
            val resolved = resolveResource(rel, label) ?: return null
            if (resolved.substringAfterLast('.', "").lowercase() !in IMAGE_EXT) {
                warnings += "$label 必须是图片素材（png/jpg/jpeg/webp/gif）：$resolved，已回退默认"
                return null
            }
            return resolved
        }

        // 顶层可选字段
        val rawThemeName = (root["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (rawThemeName != null && rawThemeName.isNotBlank() && rawThemeName.length > 80) {
            warnings += "theme.json.name 超过 80 字符，已回退 manifest.name"
        }
        val themeName = rawThemeName?.takeIf { it.isNotBlank() && it.length <= 80 }
            ?: manifest.name
        val themeId = (root["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (themeId != null && themeId != manifest.id) {
            throw OrangeThemeFormatException("theme.json 的 id（$themeId）与 manifest.json（${manifest.id}）不一致")
        }
        val appearance = when ((root["appearance"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.lowercase()) {
            null, "", "auto" -> OrangeThemeAppearance.AUTO
            "light" -> OrangeThemeAppearance.LIGHT
            "dark" -> OrangeThemeAppearance.DARK
            else -> {
                warnings += "appearance 取值不合法，已回退 auto"
                OrangeThemeAppearance.AUTO
            }
        }
        val shapeBag = Bag(root["shapes"] as? JsonObject, "shapes", warnings)
        val shape = me.rerere.rikkahub.theme.packageio.ThemeShapeTokens(
            cornerSmallDp = shapeBag.float("cornerSmallDp", defaults.shapes.cornerSmallDp, 0f..48f),
            cornerMediumDp = shapeBag.float("cornerMediumDp", defaults.shapes.cornerMediumDp, 0f..48f),
            cornerLargeDp = shapeBag.float("cornerLargeDp", defaults.shapes.cornerLargeDp, 0f..48f),
        )

        // 字体（路径需在 fonts/ 下或 assets 下允许字体）
        val typoBag = Bag(root["typography"] as? JsonObject, "typography", warnings)
        val mainFontRel = typoBag.string("mainFont", "")?.takeIf { it.isNotBlank() }?.let { rel ->
            if (!isAllowedFontPath(rel)) {
                warnings += "typography.mainFont 路径不合法：$rel，已回退默认"
                null
            } else resolveResource(rel, "typography.mainFont")
        }
        val secondaryFontRel = typoBag.string("secondaryFont", "")?.takeIf { it.isNotBlank() }?.let { rel ->
            if (!isAllowedFontPath(rel)) {
                warnings += "typography.secondaryFont 路径不合法：$rel，已回退默认"
                null
            } else resolveResource(rel, "typography.secondaryFont")
        }
        val typography = OrangeTypographyTokens(
            mainFontPath = mainFontRel,
            secondaryFontPath = secondaryFontRel,
            scale = typoBag.float("scale", 1f, 0.5f..2.0f),
        )

        // 插画
        val illBag = Bag(root["illustrations"] as? JsonObject, "illustrations", warnings)
        val illustrations = OrangeIllustrationTokens(
            emptyState = resolveImage(illBag.string("emptyState", ""), "illustrations.emptyState"),
            emptyChat = resolveImage(illBag.string("emptyChat", ""), "illustrations.emptyChat"),
            emptySearch = resolveImage(illBag.string("emptySearch", ""), "illustrations.emptySearch"),
            loading = resolveImage(illBag.string("loading", ""), "illustrations.loading"),
        )

        // 颜色：Material 角色，按 light/dark 各自覆盖
        val colorsObj = root["colors"] as? JsonObject
        val colorsLight = colorsObj?.let { modeJson(it, dark = false) }
        val colorsDark = colorsObj?.let { modeJson(it, dark = true) }
        val lightScheme = applySchemeOverrides(defaults.light.scheme, colorsLight, "colors.light", warnings)
        val darkScheme = applySchemeOverrides(defaults.dark.scheme, colorsDark, "colors.dark", warnings)

        val light = parseMode(
            dark = false,
            scheme = lightScheme,
            default = defaults.light,
            root = root, rootDir = rootDir, extracted = extracted, declared = declared,
            warnings = warnings, resolveImage = ::resolveImage,
        )
        val dark = parseMode(
            dark = true,
            scheme = darkScheme,
            default = defaults.dark,
            root = root, rootDir = rootDir, extracted = extracted, declared = declared,
            warnings = warnings, resolveImage = ::resolveImage,
        )
        val previewRel = manifest.preview?.let { rel ->
            if (rel in invalidResources) null else rel
        }

        return OrangeThemeSpec(
            id = manifest.id,
            name = themeName,
            author = manifest.author,
            version = manifest.version,
            description = manifest.description,
            previewPath = previewRel,
            appearance = appearance,
            light = light,
            dark = dark,
            typography = typography,
            shapes = shape,
            illustrations = illustrations,
            warnings = warnings.toList(),
            source = OrangeThemeSource.PACKAGE,
            directory = rootDir.absolutePath,
        )
    }

    private fun parseMode(
        dark: Boolean,
        scheme: ColorScheme,
        default: OrangeModeTokens,
        root: JsonObject,
        rootDir: File,
        extracted: Map<String, ExtractedFile>,
        declared: Map<String, OrangeThemeManifest.OrangeThemeResourceDecl>,
        warnings: MutableList<String>,
        resolveImage: (String?, String) -> String?,
    ): OrangeModeTokens {
        val mode = if (dark) "dark" else "light"
        val extendedJson = (root["extended"] as? JsonObject)?.let { modeJson(it, dark) }
        val extBag = Bag(extendedJson, "extended.$mode", warnings)
        val e = default.extended
        val extended = OrangeExtendedTokens(
            cardBackground = extBag.color("cardBackground", e.cardBackground),
            cardBorder = extBag.color("cardBorder", e.cardBorder),
            menuBackground = extBag.color("menuBackground", e.menuBackground),
            dialogBackground = extBag.color("dialogBackground", e.dialogBackground),
            inputBackground = extBag.color("inputBackground", e.inputBackground),
            inputBorder = extBag.color("inputBorder", e.inputBorder),
            divider = extBag.color("divider", e.divider),
            shadow = extBag.color("shadow", e.shadow),
            selected = extBag.color("selected", e.selected),
            statusBar = extBag.color("statusBar", e.statusBar),
            navigationBar = extBag.color("navigationBar", e.navigationBar),
            textPrimary = extBag.color("textPrimary", e.textPrimary),
            textSecondary = extBag.color("textSecondary", e.textSecondary),
            textPlaceholder = extBag.color("textPlaceholder", e.textPlaceholder),
            inputText = extBag.color("inputText", e.inputText),
            timestampText = extBag.color("timestampText", e.timestampText),
            specialText = extBag.color("specialText", e.specialText),
        )

        // bubbles
        val bubblesGroup = (root["bubbles"] as? JsonObject)?.let { modeJson(it, dark) }
        val userBag = Bag((bubblesGroup?.get("user") as? JsonObject), "bubbles.$mode.user", warnings)
        val aiBag = Bag((bubblesGroup?.get("assistant") as? JsonObject), "bubbles.$mode.assistant", warnings)
        val bubbles = OrangeBubblesTokens(
            user = bubble(userBag, default.bubbles.user, "bubbles.$mode.user"),
            assistant = bubble(aiBag, default.bubbles.assistant, "bubbles.$mode.assistant"),
        )

        // reasoning
        val rBag = Bag((root["reasoning"] as? JsonObject)?.let { modeJson(it, dark) }, "reasoning.$mode", warnings)
        val r = default.reasoning
        val reasoning = OrangeReasoningTokens(
            background = rBag.color("background", r.background),
            text = rBag.color("text", r.text),
            title = rBag.color("title", r.title),
            collapsedBackground = rBag.color("collapsedBackground", r.background),
            expandedBackground = rBag.color("expandedBackground", r.background),
            border = rBag.color("border", r.border),
            cornerRadiusDp = rBag.float("cornerRadiusDp", r.cornerRadiusDp, 0f..48f),
            opacity = rBag.float("opacity", r.opacity, 0f..1f),
        )

        // code
        val cBag = Bag((root["code"] as? JsonObject)?.let { modeJson(it, dark) }, "code.$mode", warnings)
        val cd = default.code
        val syntaxBag = Bag(cBag.subObject("syntax"), "code.$mode.syntax", warnings)
        val sd = cd.syntax
        val syntax = OrangeSyntaxTokens(
            keyword = syntaxBag.color("keyword", sd.keyword),
            string = syntaxBag.color("string", sd.string),
            number = syntaxBag.color("number", sd.number),
            comment = syntaxBag.color("comment", sd.comment),
            function = syntaxBag.color("function", sd.function),
            operator = syntaxBag.color("operator", sd.operator),
            punctuation = syntaxBag.color("punctuation", sd.punctuation),
            className = syntaxBag.color("className", sd.className),
            property = syntaxBag.color("property", sd.property),
            boolean = syntaxBag.color("boolean", sd.boolean),
            variable = syntaxBag.color("variable", sd.variable),
            tag = syntaxBag.color("tag", sd.tag),
            attrName = syntaxBag.color("attrName", sd.attrName),
            attrValue = syntaxBag.color("attrValue", sd.attrValue),
            fallback = syntaxBag.color("fallback", sd.fallback),
        )
        val code = OrangeCodeTokens(
            background = cBag.color("background", cd.background),
            text = cBag.color("text", cd.text),
            border = cBag.color("border", cd.border),
            headerBackground = cBag.color("headerBackground", cd.headerBackground),
            syntax = syntax,
        )

        // quote
        val qBag = Bag((root["quote"] as? JsonObject)?.let { modeJson(it, dark) }, "quote.$mode", warnings)
        val qd = default.quote
        val quote = OrangeQuoteTokens(
            background = qBag.color("background", qd.background),
            border = qBag.color("border", qd.border),
            text = qBag.color("text", qd.text),
        )

        // toolCall
        val tBag = Bag((root["toolCall"] as? JsonObject)?.let { modeJson(it, dark) }, "toolCall.$mode", warnings)
        val td = default.toolCall
        val toolCall = OrangeToolCallTokens(
            background = tBag.color("background", td.background),
            text = tBag.color("text", td.text),
            border = tBag.color("border", td.border),
            running = tBag.color("running", td.running),
            success = tBag.color("success", td.success),
            error = tBag.color("error", td.error),
        )

        // special
        val sBag = Bag((root["special"] as? JsonObject)?.let { modeJson(it, dark) }, "special.$mode", warnings)
        val sd2 = default.special
        val special = OrangeSpecialTokens(
            text = sBag.color("text", sd2.text),
            background = sBag.color("background", sd2.background),
            border = sBag.color("border", sd2.border),
        )

        // chatBackground
        val bgBag = Bag((root["chatBackground"] as? JsonObject)?.let { modeJson(it, dark) }, "chatBackground.$mode", warnings)
        val bd = default.chatBackground
        val bgImageRel = resolveImage(bgBag.string("image", ""), "chatBackground.$mode.image")
        val scale = when (bgBag.string("scale", "")?.lowercase()) {
            null, "" -> bd.scale
            "crop" -> OrangeBackgroundScale.CROP
            "fit" -> OrangeBackgroundScale.FIT
            "fill" -> OrangeBackgroundScale.FILL
            "inside" -> OrangeBackgroundScale.INSIDE
            "none" -> OrangeBackgroundScale.NONE
            else -> {
                warnings += "chatBackground.$mode.scale 取值不合法，已回退默认"
                bd.scale
            }
        }
        val alignmentRaw = bgBag.string("alignment", "")
        val alignment = if (alignmentRaw.isNullOrBlank()) bd.alignment else OrangeBackgroundAlignment.parse(alignmentRaw) ?: run {
            warnings += "chatBackground.$mode.alignment 取值不合法（$alignmentRaw），已回退默认"
            bd.alignment
        }
        val chatBackground = OrangeChatBackgroundTokens(
            color = bgBag.colorOrNull("color", bd.color),
            imagePath = bgImageRel,
            scale = scale,
            alignment = alignment,
            opacity = bgBag.float("opacity", bd.opacity, 0f..1f),
            overlayColor = bgBag.colorOrNull("overlayColor", bd.overlayColor),
            blurRadiusDp = bgBag.float("blurRadiusDp", bd.blurRadiusDp, 0f..40f),
        )

        return OrangeModeTokens(
            dark = dark,
            scheme = scheme,
            extended = extended,
            bubbles = bubbles,
            reasoning = reasoning,
            code = code,
            quote = quote,
            toolCall = toolCall,
            special = special,
            chatBackground = chatBackground,
        )
    }

    private fun bubble(bag: Bag, default: OrangeBubbleStyle, path: String): OrangeBubbleStyle {
        val shadowBag = Bag(bag.subObject("shadow"), "$path.shadow", bag.warnings)
        return OrangeBubbleStyle(
            background = bag.color("background", default.background),
            text = bag.color("text", default.text),
            border = bag.color("border", default.border),
            borderWidthDp = bag.float("borderWidthDp", default.borderWidthDp, 0f..12f),
            shadow = OrangeShadowTokens(
                color = shadowBag.color("color", default.shadow.color),
                elevationDp = shadowBag.float("elevationDp", default.shadow.elevationDp, 0f..24f),
            ),
            cornerRadiusDp = bag.float("cornerRadiusDp", default.cornerRadiusDp, 0f..48f),
            opacity = bag.float("opacity", default.opacity, 0f..1f),
        )
    }

    private fun modeJson(obj: JsonObject, dark: Boolean? = null): JsonObject {
        val light = obj["light"] as? JsonObject
        val darkJson = obj["dark"] as? JsonObject
        if (light == null && darkJson == null) return obj
        return when (dark) {
            true -> darkJson ?: light ?: obj
            false -> light ?: darkJson ?: obj
            null -> error("unreachable")
        }
    }

    private fun applySchemeOverrides(
        base: ColorScheme,
        overrides: JsonObject?,
        path: String,
        warnings: MutableList<String>,
    ): ColorScheme {
        if (overrides == null) return base
        var s = base
        for ((key, value) in overrides) {
            val raw = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (raw == null) {
                warnings += "$path.$key 不是颜色字符串，已忽略"
                continue
            }
            val color = parseOrangeColor(raw)
            if (color == null) {
                warnings += "$path.$key 色值非法（$raw），已回退默认"
                continue
            }
            s = when (key) {
                "primary" -> s.copy(primary = color)
                "onPrimary" -> s.copy(onPrimary = color)
                "primaryContainer" -> s.copy(primaryContainer = color)
                "onPrimaryContainer" -> s.copy(onPrimaryContainer = color)
                "secondary" -> s.copy(secondary = color)
                "onSecondary" -> s.copy(onSecondary = color)
                "secondaryContainer" -> s.copy(secondaryContainer = color)
                "onSecondaryContainer" -> s.copy(onSecondaryContainer = color)
                "tertiary" -> s.copy(tertiary = color)
                "onTertiary" -> s.copy(onTertiary = color)
                "tertiaryContainer" -> s.copy(tertiaryContainer = color)
                "onTertiaryContainer" -> s.copy(onTertiaryContainer = color)
                "background" -> s.copy(background = color)
                "onBackground" -> s.copy(onBackground = color)
                "surface" -> s.copy(surface = color)
                "onSurface" -> s.copy(onSurface = color)
                "surfaceVariant" -> s.copy(surfaceVariant = color)
                "onSurfaceVariant" -> s.copy(onSurfaceVariant = color)
                "outline" -> s.copy(outline = color)
                "outlineVariant" -> s.copy(outlineVariant = color)
                "scrim" -> s.copy(scrim = color)
                "error" -> s.copy(error = color)
                "onError" -> s.copy(onError = color)
                "errorContainer" -> s.copy(errorContainer = color)
                "onErrorContainer" -> s.copy(onErrorContainer = color)
                "inverseSurface" -> s.copy(inverseSurface = color)
                "inverseOnSurface" -> s.copy(inverseOnSurface = color)
                "inversePrimary" -> s.copy(inversePrimary = color)
                "surfaceDim" -> s.copy(surfaceDim = color)
                "surfaceBright" -> s.copy(surfaceBright = color)
                "surfaceContainerLowest" -> s.copy(surfaceContainerLowest = color)
                "surfaceContainerLow" -> s.copy(surfaceContainerLow = color)
                "surfaceContainer" -> s.copy(surfaceContainer = color)
                "surfaceContainerHigh" -> s.copy(surfaceContainerHigh = color)
                "surfaceContainerHighest" -> s.copy(surfaceContainerHighest = color)
                "surfaceTint" -> s.copy(surfaceTint = color)
                "cardBackground", "cardBorder", "mutedText", "selected", "shadow" -> {
                    warnings += "$path.$key 属于 extended 组，已忽略 colors 中的写法"
                    s
                }
                else -> {
                    warnings += "$path.$key 不是已知的 Material 颜色角色，已忽略"
                    s
                }
            }
        }
        return s
    }

    // ------------------------------------------------------------------
    // compatibility
    // ------------------------------------------------------------------

    data class Compatibility(val compatible: Boolean, val message: String)

    fun checkCompatibility(manifest: OrangeThemeManifest): Compatibility {
        val current = semver(appVersionName)
            ?: return Compatibility(true, "无法解析应用版本号（$appVersionName），跳过版本范围校验")
        val min = manifest.minAppVersion?.let { semver(it) }
        val max = manifest.maxAppVersion?.let { semver(it) }
        val range = buildString {
            append(min?.let { "≥${manifest.minAppVersion}" } ?: "无下限")
            append("，")
            append(max?.let { "≤${manifest.maxAppVersion}" } ?: "无上限")
        }
        return when {
            min != null && compareSemver(current, min) < 0 ->
                Compatibility(false, "版本不兼容：主题要求西瓜瓣版本 $range，当前为 $appVersionName")
            max != null && compareSemver(current, max) > 0 ->
                Compatibility(false, "版本不兼容：主题要求西瓜瓣版本 $range，当前为 $appVersionName")
            else -> Compatibility(true, "版本兼容：需要 $range，当前 $appVersionName")
        }
    }

    // ------------------------------------------------------------------
    // JSON helpers
    // ------------------------------------------------------------------

    /** 带路径的宽松读取器：缺失→默认；类型/取值非法→警告 + 默认。 */
    private class Bag(
        val obj: JsonObject?,
        val path: String,
        val warnings: MutableList<String>,
    ) {
        fun subObject(name: String): JsonObject? = obj?.get(name) as? JsonObject

        fun color(name: String, default: Color): Color {
            val element = obj?.get(name) ?: return default
            val raw = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (raw == null) {
                warnings += "$path.$name 不是颜色字符串，已回退默认"
                return default
            }
            val parsed = parseOrangeColor(raw)
            if (parsed == null) {
                warnings += "$path.$name 色值非法（$raw），已回退默认"
                return default
            }
            return parsed
        }

        fun colorOrNull(name: String, default: Color?): Color? {
            val element = obj?.get(name) ?: return default
            if (element is JsonNull) return null
            val raw = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: run {
                warnings += "$path.$name 不是颜色字符串，已回退默认"
                return default
            }
            if (raw.isBlank() || raw.equals("none", true) || raw.equals("transparent", true)) return null
            val parsed = parseOrangeColor(raw)
            if (parsed == null) {
                warnings += "$path.$name 色值非法（$raw），已回退默认"
                return default
            }
            return parsed
        }

        fun float(name: String, default: Float, range: ClosedFloatingPointRange<Float>): Float {
            val element = obj?.get(name) ?: return default
            val number = (element as? JsonPrimitive)?.doubleOrNull
            if (number == null) {
                warnings += "$path.$name 不是数字，已回退默认"
                return default
            }
            val value = number.toFloat()
            if (value !in range) {
                warnings += "$path.$name=$value 超出范围 ${range.start}..${range.endInclusive}，已回退默认"
                return default
            }
            return value
        }

        fun string(name: String, default: String?): String? {
            val element = obj?.get(name) ?: return default
            if (element is JsonNull) return null
            val value = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (value == null) {
                warnings += "$path.$name 不是字符串，已回退默认"
                return default
            }
            return value
        }
    }

    private data class ExtractedFile(val path: String, val size: Long, val sha256: String)

    companion object {
        const val FORMAT_NAME = "watermelonchat-theme"
        /** 旧版 v2 主题包的 format 标识；仅用于向后兼容读取已安装/旧 ZIP，新包一律写 FORMAT_NAME。 */
        const val LEGACY_FORMAT_NAME = "orangechat-theme"
        const val SCHEMA_VERSION = 2
        /** 隔离目录内的安装元数据（不属于主题包内容）。 */
        const val INSTALL_META_NAME = "install.json"
        const val MAX_ARCHIVE_BYTES = 40L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 80L * 1024 * 1024
        const val MAX_ENTRIES = 200
        const val MAX_JSON_BYTES = 512L * 1024
        const val MAX_FONT_BYTES = 12L * 1024 * 1024
        const val MAX_IMAGE_BYTES = 8L * 1024 * 1024
        /** manifest.license 上限；演示/自定义构建脚本的 OFL 说明（126/199 字符）需完整保留。 */
        const val MAX_LICENSE_CHARS = 300

        private val ALLOWED_EXTENSIONS = setOf("json", "ttf", "otf", "png", "jpg", "jpeg", "webp", "gif")
        private val ID_REGEX = Regex("[a-z0-9][a-z0-9._-]{1,63}")
        private val SEGMENT_REGEX = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,80}")
        private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "webp", "gif")
        private val FONT_EXT = setOf("ttf", "otf")

        fun isAllowedDirectory(path: String): Boolean {
            val segments = path.trimEnd('/').split('/')
            if (segments.size > 2) return false
            if (segments.any { it.isEmpty() || !SEGMENT_REGEX.matches(it) }) return false
            val top = segments.first()
            return top == "fonts" || top == "backgrounds" || top == "illustrations" || top == "assets"
        }

        fun isAllowedFile(path: String): Boolean {
            if (path == "manifest.json" || path == "theme.json") return true
            val segments = path.split('/')
            if (segments.size > 3) return false
            if (segments.any { it.isEmpty() || !SEGMENT_REGEX.matches(it) }) return false
            val file = segments.last()
            val ext = file.substringAfterLast('.', "").lowercase()
            val top = segments.first()
            return when {
                segments.size == 1 -> top.startsWith("preview.") && ext in IMAGE_EXT
                top == "fonts" -> segments.size == 2 && ext in FONT_EXT
                top == "backgrounds" || top == "illustrations" || top == "assets" ->
                    (segments.size == 2 || (segments.size == 3 && top == "assets")) && ext in IMAGE_EXT
                else -> false
            }
        }

        fun isAllowedResourcePath(path: String): Boolean = isAllowedFile(path) && path != "manifest.json" && path != "theme.json"

        fun isAllowedFontPath(path: String): Boolean {
            val ext = path.substringAfterLast('.', "").lowercase()
            return ext in FONT_EXT && (path.startsWith("fonts/") || path.startsWith("assets/")) && isAllowedFile(path)
        }

        fun isAllowedPreview(path: String): Boolean = path.startsWith("preview.") && path.substringAfterLast('.', "").lowercase() in IMAGE_EXT

        /**
         * ZIP 条目名规范化与安全校验：拒绝绝对路径、盘符、反斜杠、NUL/控制字符、`.`/`..`/空段。
         * 返回去掉前导 `./` 后的相对路径。
         */
        fun normalizeZipName(name: String): String {
            if (name.isEmpty() || name.length > 240) throw OrangeThemeFormatException("主题包条目名长度不合法")
            if ('\\' in name) throw OrangeThemeFormatException("主题包条目名含反斜杠（不允许）：$name")
            if ('\u0000' in name) throw OrangeThemeFormatException("主题包条目名含 NUL 字符")
            if (name.any { it.code < 0x20 }) throw OrangeThemeFormatException("主题包条目名含控制字符")
            if (name.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(name)) {
                throw OrangeThemeFormatException("主题包条目名不允许绝对路径：$name")
            }
            var cleaned = name
            while (cleaned.startsWith("./")) cleaned = cleaned.removePrefix("./")
            val pieces = cleaned.split('/')
            if (pieces.any { it.isEmpty() || it == "." || it == ".." }) {
                throw OrangeThemeFormatException("主题包条目名含非法路径段：$name")
            }
            return pieces.joinToString("/")
        }

        fun parseOrangeColor(raw: String): Color? {
            val value = raw.trim()
            if (!value.startsWith("#")) return null
            val hex = value.substring(1)
            if (hex.length != 6 && hex.length != 8) return null
            if (!hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
            val argb = if (hex.length == 6) "FF$hex" else hex
            return runCatching { Color(argb.toLong(16)) }.getOrNull()
        }

        fun colorToHex(color: Color): String {
            val argb = (color.value shr 32).toLong() and 0xFFFFFFFFL
            return "#%08X".format(argb)
        }

        fun semver(value: String): Triple<Int, Int, Int>? {
            val cleaned = value.trim().removePrefix("v").substringBefore('-').substringBefore('+')
            val parts = cleaned.split('.')
            if (parts.isEmpty() || parts.size > 3) return null
            val nums = parts.map { it.toIntOrNull() ?: return null }
            if (nums.any { it < 0 }) return null
            return Triple(nums.getOrElse(0) { 0 }, nums.getOrElse(1) { 0 }, nums.getOrElse(2) { 0 })
        }

        fun compareSemver(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int = when {
            a.first != b.first -> a.first.compareTo(b.first)
            a.second != b.second -> a.second.compareTo(b.second)
            else -> a.third.compareTo(b.third)
        }
    }
}
