/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.theme.orange

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.ui.theme.PresetThemes
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** 主题管理器对 UI 暴露的状态（Compose 收集 `RikkahubTheme` 自动重组）。 */
data class OrangeThemeUiState(
    val installed: List<OrangeThemeSummary> = emptyList(),
    /** 当前生效的 v2 主题 id；null 表示未启用 v2 主题包。 */
    val activeId: String? = null,
    /** 当前生效的解析后 spec；null → 主题层使用内置默认（同时旧 themeId/预设逻辑继续生效）。 */
    val activeSpec: OrangeThemeSpec? = null,
    /** 例如"当前生效的主题包已损坏/被删除，已回退默认"提示。 */
    val activeWarning: String? = null,
    /** 是否已完成首次已安装主题扫描；为 false 时不要报"主题不存在/已损坏"的假警告。 */
    val registryLoaded: Boolean = false,
)

data class ThemeAsset(
    val bytes: ByteArray,
    val mime: String,
)

/**
 * WatermelonChat 原生主题管理器（v2 主题包）。
 *
 * 唯一的写入方：安装/更新/删除/应用/恢复默认全部经此；插件只能通过受权桥接调用它。
 * 存储布局：
 * ```
 * filesDir/themes/<themeId>/        # 每个主题独立隔离目录（manifest.json、theme.json、资源、install.json）
 * cacheDir/orange-theme-previews/   # 仅预览用暂存（不生效，随预览清理）
 * ```
 * 兼容：旧 v1 声明式主题包 / 预设主题 / 自定义取色主题完全由既有逻辑处理，本管理器不动它们；
 * 生效中的 v2 主题通过 `settings.orangeThemeId` 表达，清空即自动退回旧主题。
 */
class OrangeThemeManager(
    context: Context,
    private val settingsStore: OrangeThemeSettings,
) {
    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val previewDirs = ConcurrentHashMap<String, File>()
    /** 每个预览 token 允许通过受信 URL 读取的素材相对路径（来自校验后的 spec 实际引用）。 */
    private val previewAllowed = ConcurrentHashMap<String, Set<String>>()
    /** 预览暂存的创建/清理/读取用同一把锁，避免并发 previewZip/clearPreviews 互删目录。 */
    private val previewLock = Any()

    private val themesDir: File
        get() = File(appContext.filesDir, "themes").apply { if (!exists()) mkdirs() }
    private val previewRoot: File
        get() = File(appContext.cacheDir, "orange-theme-previews").apply { if (!exists()) mkdirs() }

    private data class LoadedTheme(
        val spec: OrangeThemeSpec,
        val manifest: OrangeThemeManifest,
        val installedAtMs: Long,
    )

    private val loaded = MutableStateFlow<List<LoadedTheme>>(emptyList())
    private val registryReady = MutableStateFlow(false)

    /** 当前生效 v2 主题 + 已安装列表。RikkahubTheme 订阅它实现即时切换。 */
    val state: StateFlow<OrangeThemeUiState> =
        combine(settingsStore.settingsFlow, loaded, registryReady) { settings, themes, ready ->
            val requestedId = settings.orangeThemeId?.takeIf { it.isNotBlank() }
            val active = requestedId?.let { id -> themes.firstOrNull { it.spec.id == id } }
            OrangeThemeUiState(
                installed = themes.map { summary(it, active?.spec?.id == it.spec.id) },
                activeId = if (active != null) active.spec.id else null,
                activeSpec = active?.spec,
                activeWarning = if (ready && requestedId != null && active == null) {
                    "当前主题包“$requestedId”不存在或已损坏，已回退内置默认主题"
                } else null,
                registryLoaded = ready,
            )
        }.stateIn(scope, SharingStarted.Eagerly, OrangeThemeUiState())

    init {
        scope.launch {
            runCatching { refreshRegistry() }
                .onFailure { Log.e(TAG, "load installed themes failed", it) }
        }
    }

    // ------------------------------------------------------------------
    // Registry
    // ------------------------------------------------------------------

    private fun reader(): OrangeThemeZipReader = OrangeThemeZipReader(BuildConfig.VERSION_NAME)

    private suspend fun refreshRegistry() = ioMutex.withLock { refreshRegistryLocked() }

    /** 重新扫描已安装主题；调用方必须已持有 [ioMutex]。 */
    private suspend fun refreshRegistryLocked() {
        recoverInterruptedInstallsLocked()
        val dirs = themesDir.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }
        val result = dirs.mapNotNull { dir -> runCatching { loadInstalled(dir) }.getOrNull() }
            .sortedBy { it.spec.name.lowercase() }
        loaded.value = result
        registryReady.value = true
    }

    /**
     * 崩溃恢复：安装/覆盖更新在"旧目录改名为 .backup-* → 暂存改名为正式目录"之间进程被杀时，
     * 下次启动把仍是合法主题的备份恢复到缺失的正式目录；其余残留暂存/备份清理掉。
     * 仅在持有 [ioMutex] 的扫描开始时调用（此时没有进行中的导入）。
     */
    private fun recoverInterruptedInstallsLocked() {
        val hidden = themesDir.listFiles().orEmpty().filter { it.isDirectory && it.name.startsWith(".") }
        for (dir in hidden) {
            when {
                dir.name.startsWith(".staging-") -> runCatching { dir.deleteRecursively() }
                dir.name.startsWith(".backup-") -> {
                    val backupId = runCatching { reader().readInstalledDirectory(dir).manifest.id }.getOrNull()
                    val target = backupId?.takeIf { ID_PATTERN.matches(it) }?.let { File(themesDir, it) }
                    if (target != null && !target.exists()) {
                        if (!runCatching { dir.renameTo(target) }.getOrDefault(false)) {
                            Log.w(TAG, "cannot restore interrupted theme backup: ${dir.name}")
                        }
                    } else {
                        runCatching { dir.deleteRecursively() }
                    }
                }
            }
        }
    }

    private fun loadInstalled(dir: File): LoadedTheme {
        val draft = reader().readInstalledDirectory(dir)
        val spec = withFonts(draft.theme)
        val meta = readInstallMeta(dir)
        val installedAt = (meta?.get("installedAtMs") as? JsonPrimitive)?.longOrNull ?: dir.lastModified()
        return LoadedTheme(spec = spec, manifest = draft.manifest, installedAtMs = installedAt)
    }

    private fun summary(theme: LoadedTheme, active: Boolean): OrangeThemeSummary = OrangeThemeSummary(
        id = theme.spec.id,
        name = theme.spec.name,
        author = theme.spec.author,
        version = theme.spec.version,
        description = theme.spec.description,
        schemaVersion = theme.manifest.schemaVersion,
        formatVersion = theme.manifest.version,
        previewFileName = theme.spec.previewPath,
        active = active,
        installedAtMs = theme.installedAtMs,
        warningCount = theme.spec.warnings.size,
        source = "zip",
    )

    /** 给已安装主题挂上字体（失败回退默认字体）。 */
    private fun withFonts(theme: OrangeThemeSpec): OrangeThemeSpec {
        val dir = theme.directory?.let(::File) ?: return theme
        val warnings = theme.warnings.toMutableList()
        fun load(rel: String?, label: String): FontFamily? {
            if (rel == null) return null
            val file = File(dir, rel)
            if (!file.isFile) {
                warnings += "$label 字体文件不存在：$rel，已回退默认字体"
                return null
            }
            if (!looksLikeFontFile(file)) {
                warnings += "$label 字体文件格式无效（非 TTF/OTF）：$rel，已回退默认字体"
                return null
            }
            return runCatching { FontFamily(Font(file)) }
                .onFailure { warnings += "$label 字体加载失败（${it.message ?: "未知错误"}），已回退默认字体" }
                .getOrNull()
        }
        val main = load(theme.typography.mainFontPath, "主字体")
        val secondary = load(theme.typography.secondaryFontPath, "次字体") ?: main
        return theme.copy(
            typography = theme.typography.copy(mainFamily = main, secondaryFamily = secondary),
            warnings = warnings.toList(),
        )
    }

    private fun readInstallMeta(dir: File): JsonObject? = runCatching {
        val file = File(dir, OrangeThemeZipReader.INSTALL_META_NAME)
        if (!file.isFile) return null
        json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }.getOrNull()

    private fun writeInstallMeta(dir: File, meta: JsonObject) {
        runCatching { File(dir, OrangeThemeZipReader.INSTALL_META_NAME).writeText(meta.toString(), Charsets.UTF_8) }
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    fun summaries(): List<OrangeThemeSummary> = state.value.installed

    suspend fun detail(id: String): OrangeThemeDetail? = withContext(Dispatchers.IO) {
        val theme = loaded.value.firstOrNull { it.spec.id == id } ?: return@withContext null
        OrangeThemeDetail(
            summary = summary(theme, state.value.activeId == id),
            warnings = theme.spec.warnings,
            license = theme.manifest.license,
            minAppVersion = theme.manifest.minAppVersion,
            maxAppVersion = theme.manifest.maxAppVersion,
            resourcePaths = theme.manifest.resources.map { it.path },
        )
    }

    /** 已安装主题的预览数据（不修改当前生效主题）。 */
    suspend fun previewInstalled(id: String): OrangeThemePreview? = withContext(Dispatchers.IO) {
        val theme = loaded.value.firstOrNull { it.spec.id == id } ?: return@withContext null
        val compat = reader().checkCompatibility(theme.manifest)
        OrangeThemePreview(
            manifest = theme.manifest,
            theme = theme.spec,
            stagingDir = null,
            source = "installed",
            compatible = compat.compatible,
            compatibilityMessage = compat.message,
            warnings = theme.spec.warnings,
        )
    }

    /**
     * 校验并暂存一个 ZIP 用于预览：不安装、不生效。返回的 [OrangeThemePreview.stagingDir]
     * 是缓存目录，素材可经 `assetForPreview(token, path)` 读取；下次预览或 [clearPreviews] 时清理。
     */
    suspend fun previewZip(uri: Uri, onProgress: ((String) -> Unit)? = null): Result<OrangeThemePreview> =
        withContext(Dispatchers.IO) {
            synchronized(previewLock) {
                runCatching {
                    onProgress?.invoke("validating")
                    val token = UUID.randomUUID().toString().replace("-", "").take(12)
                    clearPreviewsInternal()
                    val staging = File(previewRoot, token)
                    val tempZip = File.createTempFile("orange-theme-preview-", ".zip", appContext.cacheDir)
                    try {
                        copyBounded(uri, tempZip, OrangeThemeZipReader.MAX_ARCHIVE_BYTES)
                        val draft = reader().read(tempZip, staging)
                        val spec = withFonts(draft.theme)
                        previewDirs[token] = staging
                        previewAllowed[token] = referencedAssetPaths(spec)
                        onProgress?.invoke("ready")
                        OrangeThemePreview(
                            manifest = draft.manifest,
                            theme = spec.copy(directory = staging.absolutePath),
                            stagingDir = staging.absolutePath,
                            source = "zip",
                            compatible = true,
                            compatibilityMessage = "版本兼容：当前西瓜瓣 ${BuildConfig.VERSION_NAME}",
                            warnings = spec.warnings,
                        )
                    } catch (error: Exception) {
                        runCatching { staging.deleteRecursively() }
                        throw error
                    } finally {
                        runCatching { tempZip.delete() }
                    }
                }
            }
        }

    /**
     * 最近一次 previewZip 的 token。并发预览被 [previewLock] 串行化且每次 previewZip 先清理旧暂存，
     * 所以正常情况下最多只有一个 token；桥接优先直接用 `preview.stagingDir` 的目录名作为 token。
     */
    fun latestPreviewToken(): String? = synchronized(previewLock) { previewDirs.keys.lastOrNull() }

    fun clearPreviews() = synchronized(previewLock) { clearPreviewsInternal() }

    private fun clearPreviewsInternal() {
        previewDirs.values.forEach { runCatching { it.deleteRecursively() } }
        previewDirs.clear()
        previewAllowed.clear()
        runCatching { previewRoot.listFiles()?.forEach { it.deleteRecursively() } }
    }

    // ------------------------------------------------------------------
    // Mutations
    // ------------------------------------------------------------------

    /**
     * 安装/更新主题包（不自动应用）。同 id 视为覆盖更新；更新失败时保留旧目录与旧状态。
     */
    suspend fun importZip(uri: Uri, onProgress: ((String) -> Unit)? = null): OrangeThemeOpResult =
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
        onProgress?.invoke("validating")
        val tempZip = File.createTempFile("orange-theme-import-", ".zip", appContext.cacheDir)
        val staging = File(themesDir, ".staging-${UUID.randomUUID()}")
        try {
            try {
                copyBounded(uri, tempZip, OrangeThemeZipReader.MAX_ARCHIVE_BYTES)
            } catch (error: Exception) {
                return@withLock OrangeThemeOpResult(
                    ok = false,
                    code = "too_large_or_unreadable",
                    message = "无法读取所选 ZIP：${error.message ?: "文件过大或不可读"}",
                )
            }
            onProgress?.invoke("extracting")
            val draft = try {
                reader().read(tempZip, staging)
            } catch (error: OrangeThemeFormatException) {
                runCatching { staging.deleteRecursively() }
                return@withLock OrangeThemeOpResult(ok = false, code = "invalid_package", message = error.message ?: "主题包校验失败")
            } catch (error: Exception) {
                runCatching { staging.deleteRecursively() }
                return@withLock OrangeThemeOpResult(ok = false, code = "invalid_package", message = "主题包校验失败：${error.message ?: "未知错误"}")
            }
            onProgress?.invoke("installing")
            val spec = withFonts(draft.theme)
            val id = draft.manifest.id
            val target = File(themesDir, id)
            val backup = File(themesDir, ".backup-${UUID.randomUUID()}")
            val zipSha = sha256(tempZip)
            // 原子替换：旧目录改名备份 → 新目录就位 → 失败则恢复。任何一步失败都保留旧主题。
            try {
                if (target.exists() && !target.renameTo(backup)) {
                    throw IllegalStateException("无法备份旧主题目录")
                }
                if (!staging.renameTo(target)) {
                    if (backup.exists()) backup.renameTo(target)
                    throw IllegalStateException("无法写入新主题目录")
                }
                writeInstallMeta(
                    target,
                    buildJsonObject {
                        put("installedAtMs", System.currentTimeMillis())
                        put("sourceSha256", zipSha)
                        put("appVersion", BuildConfig.VERSION_NAME)
                        put("warnings", buildJsonArray { spec.warnings.forEach { add(JsonPrimitive(it)) } })
                    },
                )
                runCatching { backup.deleteRecursively() }
            } catch (error: Exception) {
                runCatching { staging.deleteRecursively() }
                if (!target.exists() && backup.exists()) runCatching { backup.renameTo(target) }
                return@withLock OrangeThemeOpResult(
                    ok = false,
                    code = "install_failed",
                    message = "安装失败，已保留原有主题：${error.message ?: "未知错误"}",
                )
            }
            refreshRegistryLocked()
            onProgress?.invoke("completed")
            OrangeThemeOpResult(
                ok = true,
                code = "installed",
                message = "已安装主题「${spec.name}」${spec.version}".trim(),
                warnings = spec.warnings,
                themeId = id,
                details = mapOf("name" to spec.name, "version" to spec.version, "author" to spec.author),
            )
        } finally {
            runCatching { tempZip.delete() }
            if (staging.exists()) runCatching { staging.deleteRecursively() }
        }
            }
        }

    /**
     * 应用指定 v2 主题。成功时：
     *  - `settings.orangeThemeId = id`，`dynamicColor = false`（让主题包配色生效）；
     *  - 若 [resetDisplayOverrides] 为 true（默认），清理**主题外观级**单点覆盖，使整套主题可见；
     *    助手自定义背景图/头像框/抽屉背景等个性化设置不受影响。
     * 失败时不修改任何设置，当前主题保持不变。
     */
    suspend fun apply(id: String, resetDisplayOverrides: Boolean = true): OrangeThemeOpResult =
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                if (id == OrangeThemeSpec.DEFAULT_THEME_ID) return@withLock restoreDefaultLocked()
                // 应用前重新从磁盘校验：缓存可能在启动后被删除/改动（SPEC §5：启动/切换时都需验证）。
                val fresh = runCatching { loadInstalled(File(themesDir, id)) }.getOrNull()
                if (fresh == null || fresh.spec.name.isBlank()) {
                    refreshRegistryLocked()
                    return@withLock OrangeThemeOpResult(ok = false, code = "not_found", message = "主题不存在或已损坏，已回退默认：$id")
                }
                val current = loaded.value
                loaded.value = if (current.any { it.spec.id == id }) {
                    current.map { if (it.spec.id == id) fresh else it }
                } else {
                    current + fresh
                }
                try {
                    settingsStore.update { settings ->
                        settings.copy(
                            orangeThemeId = id,
                            dynamicColor = false,
                            displaySetting = if (resetDisplayOverrides) {
                                settings.displaySetting.resetOrangeThemeAppearanceOverrides()
                            } else {
                                settings.displaySetting
                            },
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.e(TAG, "apply theme: settings write failed", error)
                    return@withLock OrangeThemeOpResult(
                        ok = false,
                        code = "settings_write_failed",
                        message = "保存主题设置失败，当前主题未切换：${error.message ?: "未知错误"}",
                        themeId = id,
                    )
                }
                OrangeThemeOpResult(ok = true, code = "applied", message = "已应用主题「${fresh.spec.name}」", themeId = id)
            }
        }

    /**
     * 恢复原生默认主题：清空 v2 生效主题、回到内置默认预设（关闭动态取色，让用户可直接选择原有配色），
     * 并把主题外观级单点覆盖还原为默认值（其他设置、每助手个性化不变）。
     */
    suspend fun restoreDefault(): OrangeThemeOpResult = withContext(Dispatchers.IO) {
        ioMutex.withLock { restoreDefaultLocked() }
    }

    /** 恢复默认主题的核心实现；调用方必须已持有 [ioMutex]（避免 Mutex 不可重入导致自锁）。 */
    private suspend fun restoreDefaultLocked(): OrangeThemeOpResult {
        return try {
            settingsStore.update { settings ->
                settings.copy(
                    orangeThemeId = null,
                    themeId = PresetThemes[0].id,
                    dynamicColor = false,
                    displaySetting = settings.displaySetting.resetOrangeThemeAppearanceOverrides(),
                )
            }
            OrangeThemeOpResult(ok = true, code = "restored", message = "已恢复原生默认主题")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "restore default theme: settings write failed", error)
            OrangeThemeOpResult(
                ok = false,
                code = "settings_write_failed",
                message = "保存主题设置失败，主题未恢复默认：${error.message ?: "未知错误"}",
            )
        }
    }

    /**
     * 删除指定主题：只清理该主题的隔离目录。
     * 如果删除的是当前生效主题，先安全回退到原生默认主题（与 restoreDefault 相同），再删除目录。
     */
    suspend fun deleteTheme(id: String): OrangeThemeOpResult = withContext(Dispatchers.IO) {
        ioMutex.withLock {
        if (id == OrangeThemeSpec.DEFAULT_THEME_ID) {
            return@withLock OrangeThemeOpResult(ok = false, code = "forbidden", message = "内置默认主题不可删除")
        }
        val dir = File(themesDir, id)
        val canonicalRoot = themesDir.canonicalPath + File.separator
        if (!dir.canonicalPath.startsWith(canonicalRoot)) {
            return@withLock OrangeThemeOpResult(ok = false, code = "forbidden", message = "非法主题目录")
        }
        if (!dir.exists()) {
            return@withLock OrangeThemeOpResult(ok = false, code = "not_found", message = "主题不存在：$id")
        }
        val wasActive = settingsStore.settingsFlow.value.orangeThemeId == id
        if (wasActive) {
            val restored = restoreDefaultLocked()
            if (!restored.ok) return@withLock restored
        }
        val deleted = runCatching { dir.deleteRecursively() }.getOrDefault(false)
        refreshRegistryLocked()
        if (deleted) {
            OrangeThemeOpResult(
                ok = true,
                code = "deleted",
                message = if (wasActive) "已删除当前主题，并恢复为原生默认主题" else "已删除主题",
                themeId = id,
            )
        } else {
            OrangeThemeOpResult(ok = false, code = "delete_failed", message = "删除主题目录失败")
        }
        }
    }

    // ------------------------------------------------------------------
    // Assets（供插件 WebView 受信 URL 拦截使用）
    // ------------------------------------------------------------------

    /**
     * 已安装主题素材读取：只允许读取**当前 registry 中合法主题**实际引用、且通过校验的素材
     * （preview / 主次字体 / 插图 / 浅深色聊天背景）；主题 id 必须精确命中已加载主题，
     * 因此 URL 里的编码斜杠/../ 无法逃逸到其他目录。
     */
    fun assetForInstalled(themeId: String, relativePath: String): ThemeAsset? {
        val theme = loaded.value.firstOrNull { it.spec.id == themeId } ?: return null
        val rel = runCatching { OrangeThemeZipReader.normalizeZipName(relativePath) }.getOrNull() ?: return null
        if (rel !in referencedAssetPaths(theme.spec)) return null
        return readAsset(File(themesDir, themeId), rel)
    }

    fun assetForPreview(token: String, relativePath: String): ThemeAsset? {
        synchronized(previewLock) {
            val dir = previewDirs[token] ?: return null
            val allowed = previewAllowed[token] ?: return null
            val rel = runCatching { OrangeThemeZipReader.normalizeZipName(relativePath) }.getOrNull() ?: return null
            if (rel !in allowed) return null
            return readAsset(dir, rel)
        }
    }

    /** 主题 spec 实际引用、且已通过 reader 校验的素材相对路径（预览/已安装受信 URL 的白名单）。 */
    private fun referencedAssetPaths(spec: OrangeThemeSpec): Set<String> = buildSet {
        spec.previewPath?.let(::add)
        spec.typography.mainFontPath?.let(::add)
        spec.typography.secondaryFontPath?.let(::add)
        spec.illustrations.emptyState?.let(::add)
        spec.illustrations.emptyChat?.let(::add)
        spec.illustrations.emptySearch?.let(::add)
        spec.illustrations.loading?.let(::add)
        spec.light.chatBackground.imagePath?.let(::add)
        spec.dark.chatBackground.imagePath?.let(::add)
    }

    private fun readAsset(dir: File, normalizedRelativePath: String): ThemeAsset? {
        val rel = normalizedRelativePath
        if (!OrangeThemeZipReader.isAllowedResourcePath(rel)) return null
        val file = File(dir, rel)
        if (!file.isFile) return null
        val rootPrefix = dir.canonicalPath + File.separator
        if (!file.canonicalPath.startsWith(rootPrefix)) return null
        val limit = if (rel.endsWith(".ttf") || rel.endsWith(".otf")) {
            OrangeThemeZipReader.MAX_FONT_BYTES
        } else {
            OrangeThemeZipReader.MAX_IMAGE_BYTES
        }
        if (file.length() > limit) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return ThemeAsset(bytes = bytes, mime = mimeOf(rel))
    }

    private fun mimeOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        else -> "application/octet-stream"
    }

    // ------------------------------------------------------------------
    // IO helpers
    // ------------------------------------------------------------------

    /** 粗略校验字体文件魔数（TTF/OTF/TTC）；避免垃圾 .ttf 被 Compose 静默当成空字体而无 warning。 */
    private fun looksLikeFontFile(file: File): Boolean = runCatching {
        val header = ByteArray(4)
        file.inputStream().use { input ->
            var read = 0
            while (read < 4) {
                val n = input.read(header, read, 4 - read)
                if (n < 0) break
                read += n
            }
            if (read < 4) return@runCatching false
        }
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF
        (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) || // TrueType
            (b0 == 0x4F && b1 == 0x54 && b2 == 0x54 && b3 == 0x4F) || // "OTTO" CFF OpenType
            (b0 == 0x74 && b1 == 0x72 && b2 == 0x75 && b3 == 0x65) || // "true"
            (b0 == 0x74 && b1 == 0x79 && b2 == 0x70 && b3 == 0x31) || // "typ1"
            (b0 == 0x74 && b1 == 0x74 && b2 == 0x63 && b3 == 0x66) // "ttcf" collection
    }.getOrDefault(false)

    private fun copyBounded(uri: Uri, target: File, maxBytes: Long) {
        val input: InputStream = appContext.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法打开所选文件")
        input.use { source ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) {
                        throw OrangeThemeFormatException(
                            "主题包超过 ${maxBytes / 1024 / 1024} MB 大小限制",
                        )
                    }
                    output.write(buffer, 0, read)
                }
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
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

    companion object {
        private const val TAG = "OrangeThemeManager"
        private val ID_PATTERN = Regex("[a-z0-9][a-z0-9._-]{1,63}")
    }
}
