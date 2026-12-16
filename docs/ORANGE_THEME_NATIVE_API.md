# WatermelonChatTheme v2 — 原生主题接口、插件桥接与安全模型

> 适用版本：WatermelonChat 2.2.11+（`fix/review-2.2.11` → `feat/native-theme-system`）
> 主题包格式：[ORANGE_THEME_SPEC.md](ORANGE_THEME_SPEC.md)
> 实现位置：`app/src/main/java/me/rerere/rikkahub/theme/orange/`、`plugin/webview/ThemeWebBridge.kt`、`plugin/webview/PluginWebViewClient.kt`、`ui/pages/setting/OrangeThemeImportSection.kt`

---

## 1. 总览

```
 ┌──────────────────────┐   SAF Uri    ┌───────────────────────────┐
 │ 主题管理插件 WebView │─────────────▶│ ThemeWebBridge            │
 │ ui/app.js            │ bridge://    │ (theme.manage 权限校验)   │
 │ window.OrangeBridge  │◀─────────────│ 回调 __bridgeResult       │
 │ .themes.*            │ JSON         └───────────┬───────────────┘
 └──────────┬───────────┘                          │
            │ https://theme.invalid/...             ▼
 ┌──────────▼───────────┐              ┌───────────────────────────┐
 │ PluginWebViewClient  │              │ OrangeThemeManager        │
 │ shouldInterceptRequest│────────────▶│ 校验 / 隔离存储 / 原子替换│
 │ (受信页+权限+只读)   │  ThemeAsset  │ 应用 / 删除 / 恢复默认    │
 └──────────────────────┘              │ StateFlow<OrangeThemeUiState>
                                       └───────────┬───────────────┘
 ┌──────────────────────┐                          │ settingsFlow + loaded
 │ 原生设置 → 主题      │  OrangeThemeImportSection│
 │ 导入/应用/打开管理   │──────────────────────────┘
 │ RikkahubTheme        │◀── LocalOrangeThemeSpec / LocalOrangeModeTokens
 └──────────────────────┘        + 主题 scheme / Typography / Shapes
```

设计要点：

- **单一写入方**：所有安装/更新/应用/删除/恢复默认只经过 `OrangeThemeManager`；插件/UI 都不能直接读写 `filesDir/themes`。
- **独立设置字段**：v2 生效主题用 `Settings.orangeThemeId: String?`（DataStore key `orange_theme_id`）；旧 `themeId` / `customThemes` / v1 逻辑完全保留不动。
- **隔离存储**：每个主题一个目录 `filesDir/themes/<themeId>/`；预览仅在 `cacheDir/orange-theme-previews/<token>/`。
- **即时生效**：`OrangeThemeManager.state` 是 `StateFlow`，`RikkahubTheme` 收集它；`apply/restoreDefault` 更新 `settingsFlow` 后 Compose 自动重组，无需重启。
- **不崩溃降级**：主题损坏/被删/字体失败 → 自动回退内置默认视觉，不阻断聊天。

---

## 2. 存储布局与生命周期

```
filesDir/
  themes/
    com.watermelonchat.demo.sunset/         # 隔离目录 = themeId
      manifest.json                     # 原始清单（校验过）
      theme.json                        # 原始 token
      preview.png
      backgrounds/sunset-light.jpg
      fonts/ZCOOLXiaoWei-Regular.ttf
      illustrations/loading.gif
      install.json                      # 管理器写入：installedAtMs / sourceSha256 / appVersion / warnings
    .staging-<uuid>/                    # 导入暂存（成功后 rename 就位；失败/中断后清理）
    .backup-<uuid>/                     # 覆盖更新时的旧目录备份（成功后删；失败回滚）
cacheDir/
  orange-theme-previews/<token>/        # 仅预览用（previewZip）
  orange-theme-preview-*.zip / orange-theme-import-*.zip   # 瞬时 ZIP 副本，finally 删除
```

**安装/覆盖更新流程（`OrangeThemeManager.importZip`）**：

1. 把 SAF `Uri` 流式复制到 cache 临时 ZIP，超过 40 MB 立即中止并返回 `too_large_or_unreadable`；
2. `OrangeThemeZipReader.read(zip, staging)` 做白名单/路径/重复/JSON/清单/兼容性校验并解压到 `themes/.staging-<uuid>`；任何结构/安全错误 → `invalid_package`，清理暂存，保留旧主题与设置；
3. 成功解析后挂载字体（失败 → warning + 回退系统字体）；
4. 同 id 覆盖：旧 `themes/<id>` rename 为 `.backup-<uuid>` → staging rename 为 `themes/<id>` → 写 `install.json` → 删备份；任一步失败：删新目录、备份恢复原处，返回 `install_failed`；
5. `refreshRegistry()` 重新读取所有已安装目录并更新 `state.installed`；**不会自动应用**（不改 `orangeThemeId`）；
6. 返回 `OrangeThemeOpResult(code="installed", themeId, warnings, details{name,version,author})`。

**应用（`apply`）**：校验已加载主题存在 → `settingsStore.update { copy(orangeThemeId=id, dynamicColor=false, displaySetting = if(reset) displaySetting.resetOrangeThemeAppearanceOverrides() else displaySetting) }`。失败（不存在/已损坏）→ `not_found`，任何设置不变。

**恢复默认（`restoreDefault`）**：`orangeThemeId=null`、`themeId=PresetThemes[0].id`（樱花）、`dynamicColor=true`、外观覆盖重置（16 项）。

**删除（`deleteTheme`）**：`watermelonchat.default` → `forbidden`；目录不存在 → `not_found`；若为当前生效主题 → 先 `restoreDefault()` 再删目录；成功后 `refreshRegistry()`。

**损坏恢复**：`refreshRegistry` 对每个目录 `runCatching { loadInstalled }`，坏目录跳过并记日志；若 `orangeThemeId` 指向的 id 不在成功加载列表 → `activeId=null`、`activeSpec=null`、`activeWarning="当前主题包“<id>”不存在或已损坏，已回退内置默认主题"`。不会自动修改 `orangeThemeId`；用户重新安装同 id 即可恢复，或 `apply` 会返回 `not_found` 让 UI 提示，`deleteTheme` 可清理坏目录（同时回退默认）。

---

## 3. Kotlin API

包：`me.rerere.rikkahub.theme.orange`。Koin 注册（`di/AppModule.kt` + `di/DataSourceModule.kt`）：

```kotlin
// DataSourceModule.kt（紧跟 SettingsStore 的 single）
single<OrangeThemeSettings> { get<SettingsStore>() }

// AppModule.kt
single {
    OrangeThemeManager(
        context = get(),
        settingsStore = get<OrangeThemeSettings>(),
    )
}
```

> ⚠️ 不要写回 `OrangeThemeManager(get(), get())`：构造参数静态类型是接口 `OrangeThemeSettings`，Koin 的 `get()` 会按该接口查找定义，未做上面接口绑定时 `NoDefinitionFoundException`（真机首测即因此崩溃，见验收记录 §8）。`OrangeThemeKoinTest` 用 App 同款 modules 做回归。

```kotlin
class OrangeThemeManager(context: Context, settingsStore: OrangeThemeSettings) {
    val state: StateFlow<OrangeThemeUiState>          // 收集即驱动 RikkahubTheme / 设置页 / 插件桥接

    fun summaries(): List<OrangeThemeSummary>
    suspend fun detail(id: String): OrangeThemeDetail?
    suspend fun previewInstalled(id: String): OrangeThemePreview?     // 不改当前主题

    suspend fun previewZip(uri: Uri, onProgress: ((String) -> Unit)? = null): Result<OrangeThemePreview>
    suspend fun importZip(uri: Uri, onProgress: ((String) -> Unit)? = null): OrangeThemeOpResult

    suspend fun apply(id: String, resetDisplayOverrides: Boolean = true): OrangeThemeOpResult
    suspend fun restoreDefault(): OrangeThemeOpResult
    suspend fun deleteTheme(id: String): OrangeThemeOpResult

    fun clearPreviews()
    fun latestPreviewToken(): String?

    // 受信素材读取（只允许主题白名单内的图片/字体，canonical path 必须在主题目录内）
    fun assetForInstalled(themeId: String, relativePath: String): ThemeAsset?
    fun assetForPreview(token: String, relativePath: String): ThemeAsset?
}
```

`OrangeThemeUiState`：

```kotlin
data class OrangeThemeUiState(
    val installed: List<OrangeThemeSummary> = emptyList(),
    val activeId: String? = null,        // 实际生效（已成功加载）的 v2 主题 id；未启用/损坏回退时为 null
    val activeSpec: OrangeThemeSpec? = null, // 解析后的完整主题（含已加载 FontFamily）；null → 走内置默认/旧主题逻辑
    val activeWarning: String? = null,   // 例如当前主题损坏/被删的提示
)
```

`OrangeThemeOpResult`：

| 字段 | 说明 |
| --- | --- |
| `ok: Boolean` | 是否成功 |
| `code: String` | `installed` / `applied` / `restored` / `deleted` / `invalid_package` / `too_large_or_unreadable` / `install_failed` / `not_found` / `forbidden` / `delete_failed` 等 |
| `message: String` | 面向用户的中文说明 |
| `warnings: List<String>` | 回退/容错提示（导入时） |
| `themeId: String?` | 相关主题 id |
| `details: Map<String, String>` | 例如 `name`、`version`、`author` |

`onProgress` 阶段：`validating` → `extracting` → `installing` → `completed`（import）；`validating` → `ready`（preview）。

`OrangeThemeSettings`（`theme/orange/OrangeThemeSettings.kt`）：管理器依赖的最小设置接口，`SettingsStore` 已实现（同一把 `updateMutex`、同一持久化 DataStore）：

```kotlin
interface OrangeThemeSettings {
    val settingsFlow: StateFlow<Settings>
    suspend fun update(settings: Settings)
    suspend fun update(fn: (Settings) -> Settings)
}
```

测试用内存 fake 即可驱动管理器，无需 Robolectric DataStore。

### 字体加载

`withFonts()` 在导入/启动读取时把 `typography.mainFontPath` / `secondaryFontPath` 转成 `FontFamily(Font(File(themeDir, rel)))`；失败时 warning + `mainFamily=null`。UI 侧：

- `RikkahubTheme` 用 `buildOrangeTypography(spec.typography)` 生成 Material `Typography`；
- `ChatMessage` 在用户未显式选择字体时用 `spec.typography.mainFamily`；
- 插件预览直接用 `https://theme.invalid/...` 的字体 URL 做 `@font-face`。

### Compose 接入

`ui/theme/OrangeThemeLocals.kt`：

```kotlin
val LocalOrangeThemeSpec = compositionLocalOf<OrangeThemeSpec?> { null }   // 当前生效 v2 主题（未启用 = null）
val LocalOrangeModeTokens = compositionLocalOf<OrangeModeTokens?> { null } // 当前浅/深模式的完整 token（未启用 = null）
val orangeModeTokens: OrangeModeTokens? @Composable @ReadOnlyComposable get() = LocalOrangeModeTokens.current
fun buildOrangeTypography(tokens: OrangeTypographyTokens): Typography
```

`RikkahubTheme` 负责提供两者；未启用 v2 时 `LocalOrangeModeTokens` 为 **null**，所有组件保留原 Material 回退，因此不影响预设/动态取色/v1 主题包。

新增消费点的写法：

```kotlin
val orange = me.rerere.rikkahub.ui.theme.LocalOrangeModeTokens.current
val bg = orange?.reasoning?.background ?: MaterialTheme.colorScheme.surfaceContainer
```

判定"是否用户显式覆盖"：`settings.displaySetting.<field>` 非默认（如 `userBubbleColor != null`、`chatBubbleTransparency > 0f`、`thinkingBubbleColor != null`、`bubbleCornerRadius != 16f`）时用户值优先。

---

## 4. 插件桥接 `window.OrangeBridge.themes`

`PluginBridgeScripts.kt` 在 `window.OrangeBridge` 增加 `themes` 命名空间，全部返回 `Promise`，结果即宿主 JSON 对象（不抛异常：错误表现为 `{ok:false, code, message}`；原生选择器取消为 `code:"cancelled"`）。

```js
const list   = await OrangeBridge.themes.list();                 // {ok, activeId, activeWarning, themes:[summary]}
const active = await OrangeBridge.themes.active();               // {ok, activeId, activeWarning, active: previewModel|null}
const detail = await OrangeBridge.themes.detail(id);             // {ok, detail:{summary,warnings,license,min/maxAppVersion,resourcePaths,previewUrl}}
const prev   = await OrangeBridge.themes.preview(id);            // {ok, preview: previewModel}（已安装，不切主题）
const pz     = await OrangeBridge.themes.previewZip();           // 弹原生 SAF；{ok, token, preview}（仅校验+暂存，不安装）
const imp    = await OrangeBridge.themes.importZip();            // 弹原生 SAF；{ok, code, message, warnings, themeId, details}（安装，不自动应用）
const app    = await OrangeBridge.themes.apply(id, { resetDisplayOverrides: true }); // {ok, code, message,...}
const del    = await OrangeBridge.themes.remove(id);             // {ok, code, message,...}
const rst    = await OrangeBridge.themes.restoreDefault();       // {ok, code, message,...}
await OrangeBridge.themes.clearPreview();                        // {ok:true}
```

与原生方法的对应：

| JS (`OrangeBridge.themes.*`) | bridge method | 原生调用 | 备注 |
| --- | --- | --- | --- |
| `list()` | `themeList` | `state.value` | 摘要列表 + 生效 id + 损坏警告 |
| `active()` | `themeActive` | `previewInstalled(activeId)` | 返回预览模型（含 `assetBase`） |
| `detail(id)` | `themeDetail` | `detail(id)` | 不存在 → `not_found` |
| `preview(id)` | `themePreview` | `previewInstalled(id)` | 不改设置 |
| `previewZip()` | `themePreviewZip` | 原生 SAF → `previewZip(uri)` | 暂存在 cache；返回 `token` 与 `assetBase=https://theme.invalid/preview/<token>/`；不安装、不生效 |
| `importZip()` | `themeImport` | 原生 SAF → `importZip(uri)` | 安装到 `filesDir/themes/<id>/`；不自动应用；`warnings` 透传 |
| `apply(id, opts)` | `themeApply` | `apply(id, resetDisplayOverrides != false)` | 默认清 16 项主题外观覆盖（选项 B） |
| `remove(id)` | `themeDelete` | `deleteTheme(id)` | 删当前主题先回退默认 |
| `restoreDefault()` | `themeRestoreDefault` | `restoreDefault()` | 樱花预设 + 动态取色 + 外观重置 |
| `clearPreview()` | `themeClearPreview` | `clearPreviews()` | 清理预览暂存 |

**选择 ZIP 的机制**：宿主在 `PluginWebViewPage` 注册 `ActivityResultContracts.OpenDocument()`（MIME `application/zip` / `application/x-zip-compressed` / `application/octet-stream`）；插件点 `importZip()` / `previewZip()` 时，桥接调用 `onThemePickZip` 打开系统 SAF；用户取消 → `cancelled`。插件**不能**传路径/URI/base64 给宿主导入。

**进度事件**：宿主在导入/预览期间调用

```js
window.__orangeThemeProgress(stage);   // "validating" | "extracting" | "installing" | "completed" | "ready" | ""（清空）
```

插件可自行显示加载文案（`plugins/theme-manager/ui/app.js` 的 `window.__orangeThemeProgress` 即实现此协议）。

**预览模型（previewModel）**：供插件渲染综合预览，包含：

```jsonc
{
  "id": "com.watermelonchat.demo.sunset", "name": "落日橘光", "author": "...", "version": "1.0.0",
  "description": "...", "license": "...", "schemaVersion": 2, "appearance": "auto",
  "compatible": true, "compatibilityMessage": "版本兼容：当前西瓜瓣 2.2.11",
  "warnings": ["…"], "assetBase": "https://theme.invalid/installed/<id>/",   // 或 preview/<token>/
  "assets": { "preview": "…/preview.png", "mainFont": "…/fonts/x.ttf", "secondaryFont": null,
              "emptyState": "…", "emptyChat": null, "emptySearch": null, "loading": "…/loading.gif" },
  "light": { "scheme": {36 色}, "extended": {17 色}, "bubbles": {user,assistant}, "reasoning": {…},
             "code": {…,"syntax":{15 色}}, "quote": {…}, "toolCall": {…}, "special": {…}, "chatBackground": {…} },
  "dark":  { …同上… },
  "shapes": { "cornerSmallDp": 12, "cornerMediumDp": 18, "cornerLargeDp": 26 },
  "source": "installed" | "zip"
}
```

颜色统一为 `#AARRGGBB`（插件预览用 `cssColor()` 转 `rgba`）。`chatBackground.image` 为相对路径，需拼 `assetBase`。

**安全校验（`ThemeWebBridge`）**：

1. 仅当 `pluginInfo.manifest.permissions` 含 `"theme.manage"` 才处理 `theme*` 方法；否则返回 `{ok:false, code:"permission_denied", message:"插件未声明 theme.manage 权限，无法调用主题接口"}`。`"theme"` 前缀方法在 `handleBridgeCall` 中先于其他分支分派，未声明权限的插件调用不会落到别的实现上。
2. 仍要求 `bridge://` 请求来自受信插件页面 + `pageToken` 有效（既有机制）。
3. 插件只能通过方法名 + `id`/`resetDisplayOverrides` 参数操作；所有 ZIP 由原生 SAF 选取；所有路径由管理器校验。
4. 回调结果通过 `window.__bridgeResult(callbackId, JSON.parse(jsonString))`（`pluginBridgeJsonJavascript` 安全转义）回传，不拼接原始 JS。

**素材 URL 协议（`https://theme.invalid/...`）**：

| URL | 读取 | 说明 |
| --- | --- | --- |
| `https://theme.invalid/installed/<themeId>/<relPath>` | `assetForInstalled(themeId, relPath)` | 已安装主题的素材 |
| `https://theme.invalid/preview/<token>/<relPath>` | `assetForPreview(token, relPath)` | 最近 `previewZip` 暂存的预览素材 |

`PluginWebViewClient.shouldInterceptRequest` 对该 host 的请求：

- 必须是 `GET`、`trustedPage == true`、`Referer` 为空或为受信插件页、且插件声明 `theme.manage`；否则 `403`；
- `installed` 的 `<themeId>` 必须先通过 `ThemeWebBridge.ID_REGEX`，并精确命中当前 registry 的已加载主题（`assetForInstalled` 不再用 `File(themesDir, themeId)` 直接拼路径）；`preview` 的 `<token>` 必须匹配 `TOKEN_REGEX`（`[a-f0-9]{12}`）且为当前暂存 token。编码斜杠（`..%2F..%2Fplugins%2Fx`）因此无法逃出 themes 目录（R4 P1 修复）。
- `relPath` 经 `normalizeZipName` + `isAllowedResourcePath`（只允许 `preview.*`、`fonts/*`、`backgrounds/*`、`illustrations/*`、`assets/*` 的允许扩展名）与 canonical path 复核，且大小不超过对应限制；**并且必须属于该主题 spec 实际引用且通过校验的素材集合**（`previewPath`、主/次字体、4 个插图、浅/深聊天背景图）——未声明、hash 不符、未引用的文件一律 404（R4）。`manifest.json`/`theme.json`/`install.json` 一律 404；
- 响应带正确 MIME（png/jpeg/webp/gif/ttf/otf）+ `Cache-Control: no-store` + `Access-Control-Allow-Origin: *`（供 `@font-face` 跨源加载）；不暴露真实文件路径；
- token 在 `previewZip` 成功时生成、`clearPreviews()` 或下一次 `previewZip()` 时失效；`previewZip`/`clearPreviews`/`assetForPreview` 由 `previewLock` 串行化，桥接优先以本次 `preview.stagingDir` 目录名为 token（不再竞态取 `latestPreviewToken`）；重启后预览 token 自然失效（仅 cache 暂存）。
- **离线约束（R4）**：声明 `theme.manage` 的插件页在 `shouldInterceptRequest` 中除 `theme.invalid` 素材外，所有 `http(s)` 子资源请求一律 `403`（`allowedHosts: []` 在 WebView 侧的落实）；普通插件保持原行为。

**资源访问权限**：`plugin.manifest.permissions` 没有集中白名单枚举（自由字符串），因此宿主以 `ThemeWebBridge.allowed` 与 `shouldInterceptRequest` 两处显式校验 `theme.manage`；文档见 `PLUGINS_GUIDE.md`。

---

## 5. 原生 UI 入口

1. **设置 → 主题**（`SettingThemePage`）顶部新增 `OrangeThemeImportSection`：
   - 说明 + 当前 v2 生效主题名/版本（或损坏警告）；
   - **导入 ZIP 主题包**：SAF → `manager.importZip(uri)` → 成功后弹窗显示名称/版本/warnings → 「立即应用」（`manager.apply(id)`，默认清外观覆盖）或「稍后在主题管理中应用」；
   - **打开主题管理**：`navController.navigate(Screen.PluginWebView("com.watermelonchat.theme.manager", "ui/index.html"))`；
   - **恢复原生默认主题**（当前有 v2 生效**或 `activeWarning` 非空**时显示；R4 修复失效主题无法一键清理的问题）。
   - 原有 v1 `ThemePackageImport`（"导入主题包" JSON/ZIP 声明式主题）保留在其下方；**选择旧预设/旧主题包/插件 Web UI 主题会自动清 `orangeThemeId` 退出 v2**（R4 修复），旧 v1 导入本身的解析/应用逻辑不变。
2. **插件详情页**：`PluginWebViewPage` 按 `customPageWebView.entry` 加载 `ui/index.html`；插件 manifest `customPageWebView` 已声明；在插件管理导入 `theme-manager-1.1.0.zip` 并启用即可。
3. **主题管理插件**（`plugins/theme-manager`）：已装列表（预览图/名称/作者/版本/简介/当前徽标/提示数）、导入进度与结果/warnings、仅预览 ZIP（不安装）、综合预览（浅/深切换、聊天气泡、思考链、工具调用、代码块、引用、特殊消息、背景、字体、空状态/加载插图）、应用/删除/恢复默认确认、刷新。1.0.2 修 R4 的取消进度/并发/浮层提示/`inside` 映射/emptyChat/emptySearch。
4. **旧入口**：`SettingThemePage` 的 v1 导入、预设、自定义取色、`SettingDisplayThemePage` 原逻辑保留，但选中时会退出 v2（见上）。

---

## 6. 安全模型小结

| 威胁 | 防护 |
| --- | --- |
| 恶意 ZIP 路径穿越 / 绝对路径 / 盘符 / 反斜杠 | `normalizeZipName` + 解压前 canonical-path 复核（Zip Slip） |
| 压缩炸弹（巨大解压体积/条目数） | 归档 40MB、总解压 80MB、单文件限制、条目 200 —— 流式计数超限立即抛错，不信任 ZIP 声明大小 |
| 可执行内容（JS/HTML/SVG/dex） | 扩展名白名单 + 路径白名单（只允许 json/ttf/otf/png/jpg/jpeg/webp/gif；连 README.txt 也不允许进包） |
| JSON 注入/重复键歧义 | `StrictJson.requireUniqueKeys` 对 manifest 与 theme 全部对象查重；`theme.id` 必须等于 manifest.id |
| 资源替换/不匹配 | `manifest.resources` 的 bytes/sha256 校验；不匹配 → 警告 + 回退（不加载该资源）；未声明文件不被引用/供给（`resolveResource` 检查 declared；素材端点只供给 spec 实际引用且校验通过的路径；R4） |
| 恶意插件读任意文件 | 插件只经 `theme.manage` 桥接与白名单素材 URL；不能传路径；素材 URL 有 trusted page + referer + 权限三重校验 + **themeId 正则/已加载精确匹配 + preview token 正则 + 引用白名单**（R4 P1 修复：编码斜杠 `..%2F` 不能逃出 themes 目录）；manifest/theme JSON 不可通过素材 URL 读取；`theme.manage` 插件 WebView 禁止非 theme.invalid 的 http(s) 子资源 |
| 恶意插件篡改主题/自动应用 | 导入不自动应用；应用/删除/恢复默认需插件显式调用，每次由管理器原子执行；插件不能写 `Settings` 其它字段（`apply` 只改 `orangeThemeId`/`dynamicColor`/16 项外观覆盖；`restoreDefault` 只改 4 组字段） |
| 覆盖更新失败导致不可用 | 备份→替换→回滚；失败保留旧主题与旧设置；进程被杀后的 `.backup-*` 会在下次扫描恢复/清理，`.staging-*` 清理（R4） |
| 主题损坏导致 App 无法启动/崩溃 | 加载失败跳过该主题、`activeWarning` 提示（首次扫描完成前不误报，R4）、自动回退内置默认；解析层所有 token 容错回退；`apply` 重新校验磁盘（R4） |
| 字体文件异常 | 体积限制（installed 目录也强制 12MB/总量/条目上限）+ 魔数校验（TTF/OTF/TrueType/TTC）+ 解析失败回退系统字体（不崩溃）；垃圾字体给出 warning（R4） |
| 设置写入失败 | `apply`/`restoreDefault` 捕获异常返回 `settings_write_failed`，不抛出到未捕获协程；删除当前主题时若回退默认失败则中止删除（R4） |
| 预览污染正式主题 | 预览只写 `cacheDir/orange-theme-previews/<token>/`；不写 `filesDir/themes`、不改 `orangeThemeId` |

---

## 7. 测试与验证

单元/Robolectric 测试（`app/src/test/java/me/rerere/rikkahub/theme/orange/`）：

- `OrangeThemeZipReaderTest`：最小/完整主题解析、36 色与全部 token 组、明暗两套、installed 目录回读、format/schema/id/版本兼容性拒绝、重复键、zip slip/绝对/反斜杠/白名单外文件、体积/条目上限、资源 hash 不符回退、非法颜色/越界数值/缺失素材/未声明文件 warnings、appearance 非法回退；纯 JVM，无需 Robolectric。
- `OrangeThemeDisplayResetTest`：16 项外观覆盖重置；头像框/背景图/模糊/透明度/字号/代码设置等保留；幂等。
- `OrangeThemeManagerTest`（Robolectric SDK 28）：隔离目录安装且不自动应用、应用清覆盖并保留个性化、`resetDisplayOverrides=false`、恢复默认（樱花+动态取色）、同 id 原子更新与非法更新回滚、删除当前主题先回退、删除内置/不存在错误码、ZIP 预览仅 cache/素材按 token 供给/路径穿越拒绝/清理、损坏主题回退+警告、重启从磁盘恢复、非法包不落盘、字体缺失 warning+回退；R4 补：垃圾字体魔数 warning、`apply` 重新校验损坏磁盘、`registryLoaded`、未声明/未引用素材不供给、穿越 themeId 拒绝、中断 `.backup-*` 恢复与 `.staging-*` 清理。
- `OrangeThemeTypographyTest`（纯 JVM，R4）：30 个样式（含 Emphasized）字体/scale、仅次字体与无字体 scale 语义。
- `OrangeThemeDemoPackagesTest`（Robolectric SDK 28）：对 `release/watermelonchat-themes/` 的真实发布 ZIP 做 SHA-256 / 解析零 warning / 字体真实加载 / 管理器导入应用 / 素材 MIME 与路径安全 / 恢复默认清理的端到端校验。
- `OrangeThemeKoinTest`（Robolectric SDK 28）：用 App 同款真实 Koin modules 解析 `SettingsStore`、`OrangeThemeSettings`、`OrangeThemeManager`；防止接口绑定缺失（真机首测崩溃 R1）回归。
- `AssistantBackgroundUsabilityTest`（`ui/pages/chat/`，Robolectric SDK 28）：失效助手背景本地路径让位主题背景（真机 R3 回归）。

运行（仓库根目录；本机 `user.home` 不可写需 init-script 指到可写目录）：

```powershell
./gradlew :app:testDebugUnitTest --tests "me.rerere.rikkahub.theme.*" `
  --tests "me.rerere.rikkahub.ui.pages.chat.AssistantBackgroundUsabilityTest" `
  --init-script tools/robolectric-test-home.init.gradle -x :web:buildWebUi
```

既有 v1 主题测试（`ThemePackageReaderTest`、`PackageThemeColorsTest`、`PackageThemeSurfaceTest`、`WebThemeTokensTest`、`StrictJsonTest`）保持不变，应一并回归；R4 后它们与 `PagedChatImageExportTest` 已全部重跑通过（72 个既有主题用例 + 9 个聊天长图用例；新 44 用例 → 合计 125/125）。

---

## 8. 已知边界与后续扩展

- **API 35+ 系统栏颜色**：`window.statusBarColor/navigationBarColor` 在 Android 15+ 被系统忽略（强制 edge-to-edge）；图标明暗 v2 按 bar token 亮度决定（R4），非 v2 仍按 `!darkTheme`；仅在 v2 生效时写窗口颜色，退出时恢复透明。若未来要强制着色，需在页面层加 scrim 组件（未在本次实现）。
- **未逐槽接入的 token**：见规范 §6 矩阵（`extended.menuBackground/dialogBackground/divider/timestampText/textPrimary`、`reasoning.collapsedBackground/expandedBackground`、`toolCall` 部分状态色、`illustrations.emptyChat/emptySearch`）。这些值已完整解析、类型安全、参与插件预览与 warnings；原生组件在缺失对应槽位时维持现有 Material/硬编码回退，不强行造页面。
- **新增桥接方法**：在 `ThemeWebBridge.handle` 增加 `themeXxx` 分支 → 在 `PluginBridgeScripts.kt` 的 `OrangeBridge.themes` 加封装 → 在 `ThemeWebBridge` 做权限检查（统一入口已校验 `allowed`）→ 在 `plugins/theme-manager/README`/本文件更新表；原生选择器必须继续走 `pickZip`。
- **新增素材目录/类型**：需同时更新 `OrangeThemeZipReader` 的 `isAllowedDirectory` / `isAllowedFile` / `ALLOWED_EXTENSIONS`、大小上限、`assetForInstalled` 的 MIME/大小逻辑、`PLUGINS_GUIDE.md` 与本规范；测试 `OrangeThemeZipReaderTest` 中白名单用例需同步。
- **新增主题 token 消费点**：读 `LocalOrangeModeTokens.current`，保持"未启用=null→旧回退"；应用主题重置策略如需新增/移除覆盖字段，同步 `OrangeThemeDisplayReset.kt`、`ORANGE_THEME_RESET_FIELDS`、`OrangeThemeDisplayResetTest` 与规范 §4。
- **`OrangeThemeSettings` 接口**：`SettingsStore` 实现它只增加了 3 个 `override` 标注；若未来重构设置层，保持 `settingsFlow` 与 `update(fn)` 语义即可。
- **预览 token 生命周期**：`previewZip` 会清理旧预览目录，因此同一时间只保留最近一次 ZIP 预览；`previewZip`/`clearPreviews`/`assetForPreview`/`latestPreviewToken` 由 `previewLock` 串行化（R4），桥接优先用本次 `stagingDir` 目录名作 token；`themePreviewZip` 返回的 token 在下次预览/清理前有效。已安装主题的预览/素材不依赖 token（按 themeId 从已加载 registry 匹配并只供给 spec 引用的素材）。
- **性能**：每次 `refreshRegistry` 会重新校验/解析所有已安装主题（主题通常仅数套、几十 KB～几 MB）；字体加载仅在加载阶段。导入/校验/文件 IO 都在 `Dispatchers.IO`（管理器自建 `SupervisorJob + Dispatchers.IO` 作用域），不阻塞主线程；`state` 合并计算极轻（列表/查找）。
- **并发**：写操作（导入/应用/恢复默认/删除）由 `Mutex` 串行化；`apply` 在锁内重新读盘校验；预览操作由独立 `previewLock` 串行化（与导入不共享目录）；读取（详情/列表）不加锁（`loaded` 为不可变列表替换）。
