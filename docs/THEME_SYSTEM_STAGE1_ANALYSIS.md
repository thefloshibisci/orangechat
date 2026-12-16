# OrangeChat 原生主题系统改造 + 主题管理插件

> **R5 更名提示（2026-12-16）**：本文是更名前的第一阶段调研/设计记录（OrangeChat 品牌、旧主题 id/格式）。当前实现与品牌已改为 WatermelonChat，见 [验收记录 §11](ORANGE_THEME_STAGE2_ACCEPTANCE.md) 与 [release/README.md](../release/README.md)。

## 第一阶段：仓库调研与架构分析（待确认）

> 状态：**仅调研分析，未修改任何应用源码、未构建**。确认后再进入第二阶段。
>
> 基线：`https://github.com/thefloshibisci/orangechat` 分支 `fix/review-2.2.11`，HEAD `01534bb`（2026-12-01），`versionName=2.2.11`，`versionCode=167`。本机克隆：`D:\DSH-Work\OrangeChat-2.2.11`（旧工作区 `D:\DSH-Work\OrangeChat` 未动）。

---

## 1. 仓库、技术栈与构建事实

### 1.1 模块结构（16 个 Gradle 模块）

`app`、`ai`、`common`、`document`、`highlight`、`search`、`speech`、`terminal`、`web`、`workspace`、`material3`、`reading`、`video`、`plugin-localdata`、`plugin-localtasks`、`web-ui`（前端，非 Gradle）。

- 相比旧 fork：`video`、`reading`、`plugin-localdata`、`plugin-localtasks` 已从 `app` 拆成独立模块（11-27 的重构），主题相关代码仍在 `app` 模块的 `ui/theme` 与 `theme/packageio`。
- 技术栈：Kotlin + Jetpack Compose（Material 3 Expressive）、Koin、Room、DataStore、Coil 3（含 gif / svg）、Kotlinx Serialization；插件引擎为 QuickJS，插件页面为 WebView。

### 1.2 构建命令与前置条件

| 项 | 事实 |
|---|---|
| JDK / Gradle | JDK 17（AGP 要求）；Gradle wrapper 9.4.1 |
| SDK | `android-37.0`，build-tools `37.0.0`（本机已装） |
| APK 变体 | `release`（需正式 keystore）、`performance`（`.liquidglass`）、`videoCoexist`（`.videogifts`，共享 debug 签名）——后两者无需私钥 |
| 推荐测试包 | `:app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false --no-daemon` → 包名 `me.rerere.orangechat.videogifts`，可直接覆盖你手机现有的共存版 |
| CI 参考 | `.github/workflows/build-apk.yml`：`assembleRelease / Performance / VideoCoexist` 三连、`-Pkotlin.compiler.execution.strategy=in-process`、`-Xmx6g` |
| 前置 1 | `material3/material-color-utilities` 子模块**需要初始化**（当前为空）：`git submodule update --init --depth 1 material3/material-color-utilities` |
| 前置 2 | `:web:buildWebUi` 需要 pnpm；本机无 pnpm 时可用 `-x :web:buildWebUi`（官方 AGENTS 推荐） |
| 前置 3 | 本机 `C:\Users\Administrator` 不可写 → Gradle 需 `GRADLE_USER_HOME`、`TEMP`、`JAVA_TOOL_OPTIONS` 指到 `D:\DSH-Work\...`；Robolectric 需 `user.home`、`maven.repo.local` 指向可写缓存（旧仓库已有同样 init-script 可复用） |
| 注意 | `app/google-services.json` 不存在，但 build 脚本未应用 google-services 插件，不影响构建 |

### 1.3 仓库权限（影响交付路径）

`yuny6617` 对 `thefloshibisci/orangechat` 只有读权限（`permissions.push = false`）。改动需要：
- 方案 A（推荐）：本地提交 → 推到你的 fork `yuny6617/orangechat` 的新分支（如 `feat/native-theme-system`）→ 朋友从该分支合并/开 PR 到 `fix/review-2.2.11`；
- 方案 B：只本地提交 + 导出 patch 给你转交。

### 1.4 实机联调条件（当前不满足）

- 当前 `adb devices` 无设备，之前用过的「搞机助手」adb 服务（端口 56317）未运行 / 手机未连接；
- 本机没有可用 AVD / emulator。
- → 阶段 3 实机验收需要你把手机连上并保持 USB 调试开启（或告知我你们约定的测试设备）。

---

## 2. 现有主题实现（精确到文件）

| 层 | 位置 | 现状 |
|---|---|---|
| 预设主题 | `ui/theme/PresetTheme.kt` + `presets/*` | 8 套：`sakura`（默认）、`ocean`、`pearltide`、`spring`、`autumn`、`black`、`claude`、`liquid_glass`；每套给出 light/dark `ColorScheme` |
| 自定义取色主题 | `ui/theme/CustomTheme.kt` | 用户给一个主色（可选 secondary/tertiary），material color utilities 生成方案；可带 `packageTokens` |
| 主题状态入口 | `ui/theme/Theme.kt` `RikkahubTheme` | 读 `settings.themeId / customThemes / dynamicColor / displaySetting`；优先级：动态取色（Android 12+）> 选中主题；再叠加显式主色/全局文字色/`interfaceSurfaceOpacity`/AMOLED 覆盖；`MaterialExpressiveTheme(colorScheme, typography=Typography(静态), shapes=packageTokens?.toShapes())` |
| 扩展色 | `ui/theme/Color.kt` | `ExtendColors`（red/orange/green/blue/gray 各 10 档，Tailwind 色板）+ `LocalExtendColors`；`CustomColors`（topBar/card/listItem 颜色） |
| 包主题额外 surface 角色 | `ui/theme/PackageThemeSurface.kt` | `cardBackground / cardBorder / mutedText / selected / shadow` → `LocalPackageSurfaceTokens`；已接入设置卡片、抽屉、会话列表 |
| 声明式主题包 v1 | `theme/packageio/ThemePackage.kt` + `ThemePackageReader.kt` | **只允许 JSON**（`manifest.json` + `themes/<id>.json`，最多 25 项/单文件 128KB/整包 512KB，**不落盘**）；要求 40 个 token 全量（light+dark 各自完整）+ shape（≤32dp）；`ThemeTokenSchema.validate` 严格校验；`StrictJson` 查重复键/UTF-8/BOM |
| v1 导入 UI | `ui/pages/setting/ThemePackageImport.kt` | SAF 选 ZIP → 校验 → 弹窗预览（颜色/形状）→ 应用：把每个主题写成 `CustomTheme(id="package:<pkg>:<theme>", packageTokens=…)` 存入 `settings.customThemes`，`themeId` 指向选中项、关闭 dynamicColor；“恢复导入前主题”存 SharedPreferences |
| 主题管理页 | `ui/pages/setting/SettingThemePage.kt`、`SettingDisplayThemePage.kt` | 预设/自定义主题列表、增删改、导入入口、显示主题页 |
| 插件页 WebView 主题变量 | `ui/theme/WebThemeTokens.kt` | `WebThemeTokens.current()` → `--primary/--surface/...`, `--cardBackground / --cardBorder / --mutedText / --selected / --shadow`、`--oc-radius-*`；`PluginWebViewClient.onPageFinished` 注入为 CSS 变量，加载时调用 `localData.themeTokens()` |
| 主题包规范文档 | `plugins/themes/README.md` + `theme-schema-v1/` | 只是 schema 声明与模板（**不是可安装插件**）；生成脚本 `tools/build_local_theme_packages.py` |

### 2.1 现有 `DisplaySetting` 中与视觉相关的字段（可复用的既有能力）

- 气泡：`userBubbleColor / assistantBubbleColor / chatBubbleTransparency / bubbleCornerRadius / userBubbleImagePath / assistantBubbleImagePath / userBubbleFrame / assistantBubbleFrame / bubbleImageOverlayEnabled`
- 文字：`chatTextColor / globalTextColor / inputFieldColor / thinkingBubbleColor / thinkingChainTransparency`
- 聊天背景：`chatBackgroundColor`（纯色）+ 每个助手自己的 `assistant.background`（图片、`backgroundOpacity`）
- 字体：`chatFontFamily`（DEFAULT/SERIF/MONOSPACE/CUSTOM）+ `customFontPath`（目前只在 `ChatMessage.kt` 的正文使用）
- 其他：`enableBlurEffect`、`interfaceBlurRadius`、`interfaceSurfaceOpacity`、`popupSurfaceOpacity`、`drawerBackgroundPath`、`settingsBackgroundPath`、`inputBackgroundPath`、头像框、`codeBlockAutoWrap` 等
- `Theme.kt` 只设了状态栏/导航栏**图标明暗**（`isAppearanceLightStatusBars`），没设颜色（`RouteActivity` 用 `enableEdgeToEdge()`）

### 2.2 各视觉维度实际渲染点（接入清单）

| 维度 | 现有文件 | 现状要点 |
|---|---|---|
| 全局颜色 | `ui/theme/Theme.kt`, `PackageThemeColors.kt`, `Color.kt` | Material roles 来自主题；状态栏/导航栏颜色未接；菜单/弹窗/输入框/分割线/阴影 token 不完整 |
| 聊天气泡 | `ui/components/message/ChatMessageBubbles.kt`, `ChatMessageBubbleSurface.kt`, `BubbleFrame.kt` | 颜色=display override ?: `scheme.secondaryContainer` / `surfaceContainerHigh`；透明度、圆角、边框、图片、毛玻璃已支持；无主题级气泡 token / 阴影 token |
| 思考链 | `ui/components/ui/ChainOfThought.kt`（`ChatMessageReasoning.kt` 使用） | `thinkingBubbleColor`、`thinkingChainTransparency` 已支持；无独立文字色/展开折叠色 |
| 代码块 | `ui/components/richtext/HighlightCodeBlock.kt`, `ui/theme/CodeColor.kt` | 语法高亮固定 Atom One Dark/Light（30 色）；背景用 Material 角色 |
| 引用块 | `MarkdownNew.kt`、`ChatMessageBubbles.kt`（`BubbleQuoteCard`） | 使用 `onSurface` alpha 硬编码 + 4 处 `Color(0x...)` |
| 工具调用区 | `ChatMessageTools.kt`, `ChatMessageToolPreviews.kt`, `ChatMessageWorkspaceTool.kt` | 主要跟 Material 角色；状态色硬编码 |
| 特殊消息 / 卡片 | `RichChatCards.kt`（`interactionColors(theme)` 3 套硬编码色）、`InteractionGiftDesign.kt`、`MusicGiftCard.kt`、`VideoCallGiftCard.kt` | 玻璃卡片颜色不随主题包变（v1 README 已列为“未覆盖”） |
| 聊天背景 | `ui/pages/chat/Background.kt` | `pearltide` 内置图（硬编码）、`assistant.background`（最高优先）→ `chatBackgroundColor` → 主题 background；无缩放/对齐/遮罩/模糊/主题图 |
| 输入框 | `ui/components/ai/ChatInput.kt` | `inputFieldColor`、`inputBackgroundPath`、real-time blur 已支持；占位文字/边框/文字色取自 Material |
| 字体 | `ui/theme/Type.kt`（静态 `Typography`）, `ChatMessage.kt`, `SettingDisplayMessagePage.kt` | `customFontPath` 仅聊天正文；`Typography` 是全局静态对象；无“主/次字体”概念 |
| 插画 / 加载 | `ui/components/ui/RabbitLoading.kt`、`ExtensionEmptyState` 等 | 加载指示器固定兔子动效；空状态分散；无主题插画插槽 |
| 抽屉 / 卡片 / 弹窗 | `PackageThemeSurface.kt`、`ChatDrawer.kt`、`popupContainerColor()` | 部分已接 `LocalPackageSurfaceTokens`；弹窗/菜单主要跟 `surfaceContainer*` |
| 状态/导航栏 | `RouteActivity.kt`（`enableEdgeToEdge`）、`Theme.kt` | 仅图标明暗 |

现有主题相关测试：`ThemePackageReaderTest`、`PackageThemeColorsTest`、`PackageThemeSurfaceTest`、`WebThemeTokensTest`（改动需保持通过）。

### 2.3 插件机制（用于第四阶段）

- 插件 = ZIP（`manifest.json` + `main.js`（QuickJS/ES5）+ 可选 `ui/`），安装到 app 私有目录；`PluginManager.importPlugin(uri)`；插件目录在 `filesDir/plugins/<pluginId>/`（由 `PluginScanner`/`PluginManager` 管理）。
- WebView 自定义页：`manifest.customPageWebView = { "entry": "ui/index.html" }`；由 `PluginWebViewPage` 加载 `file://...`，`ChatDrawer` / `PluginDetailPage` 有入口。
- **JS ↔ 原生桥**：`PluginBridgeScripts.bridgeJavascript` 注入 `window.Bridge` 与 `window.OrangeBridge`；调用方式是 `bridge://<method>?callbackId=...&pageToken=...` 导航，被 `PluginWebViewClient.shouldOverrideUrlLoading` 拦截 → `handleBridgeCall` → 结果用 `evaluateJavascript` 回调（`window.__bridgeResult`）。现有 `OrangeBridge.localData / localDataTask / localDataPickImages / localDataHostInfo`。
- 受信任资源：`shouldInterceptRequest` 白名单拦截 `https://localdata.invalid/...`（`isLocalDataMediaRequest`）→ `localData.openMedia(url)`。
- 插件权限：`manifest.permissions: List<String>`（自由字符串，按功能各自校验）；`localdata.*` 走 `grantedCapabilities()`。
- 现有示例插件：`plugins/local-moments`（WebView 页面 + `OrangeBridge.localData` + `tools/build_local_moments_package.py` 打包，`node --test` 测试）、`plugins/image-atelier`、`plugins/example/weather`。
- 插件里 `main.js` 不得使用 ES6（QuickJS ES5 子集）；WebView 的 `ui/app.js` 可用现代浏览器 JS（local-moments 即如此）。

---

## 3. 需求 vs 现状：差距与冲突清单

| # | 需求 | 现状 | 冲突/缺口 | 建议处理 |
|---|---|---|---|---|
| 1 | 全局颜色全维度（主/次/强调、状态栏/导航栏、按钮交互态、菜单/卡片/弹窗背景、输入框/边框、分割线/阴影） | Material `ColorScheme` 40+ 角色；扩展 surface 5 角色 | 状态栏/导航栏颜色未接；menu/dialog/input/divider/shadow 无独立 token；交互态只能由 Material 派生 | v2 新增 `extended` 组；`Theme.kt` 用 `SideEffect` 设 `window.statusBarColor/navigationBarColor` 及图标明暗；菜单/弹窗/输入框/分割线/阴影分别接扩展 token；按钮态尽量走 Material roles（无法独立表达时由主色派生并说明） |
| 2 | 字体颜色（主/次/提示/输入框/时间状态/特殊消息） | `onSurface/onBackground/onSurfaceVariant/mutedText`；输入框用默认；时间用 `onSurface.copy(alpha=.55)` | 无独立 placeholder/input/timestamp/special 文字 token | `extended.text*` 组 + 逐点接入（ChatInput、ChatMessageBubbles 时间、RichChatCards 等） |
| 3 | 聊天气泡（背景/文字/边框/阴影/圆角/透明度，用户与 AI） | 已有 `BubbleSurface` 参数：色/透明度/圆角/图片/边框（按 materialMode 固定 alpha） | 无主题级气泡 token，无阴影、无独立边框色；透明度和圆角是全局 `displaySetting` 单一值 | `bubbles.user / bubbles.assistant` 组；`BubbleSurface` 增加可选 `borderColor / shadow / textColor`；优先级：用户显式 `displaySetting` 覆盖 > 主题包 > 内置默认 |
| 4 | 思考链、代码块、引用块、工具调用、特殊消息状态 | 思考链已有 2 个 display 字段；代码配色固定；引用/工具/特殊消息基本靠 Material 角色或硬编码 | 无完整 token；`RichChatCards` 3 套硬编码 | `reasoning / code(含 syntax 可选项) / quote / tool / special` 组；新增 `LocalOrangeTheme` 供组件读取；`interactionColors()` 改为优先取主题 token，回退原内置表 |
| 5 | 聊天背景（纯色/图片/缩放对齐/透明度/遮罩/模糊） | `assistant.background > chatBackgroundColor > 主题背景`；`pearltide` 特判图片；无对齐/遮罩/模糊 | 主题无背景图；图片对齐/遮罩/模糊缺口 | `chatBackground { color, image, scale, alignment, opacity, overlayColor, blurRadiusDp }`；`AssistantBackground` 接入；优先级：助手自定义图 > 用户 `chatBackgroundColor` > 主题背景（若想主题覆盖单点手动值，见 §5 Q2 选项） |
| 6 | 字体与素材（主/次字体、背景图、空状态插图、加载动画、可扩展资源） | 自定义字体仅聊天正文；加载动画固定；空状态零散 | 主题无法携带字体/插图；Compose `Typography` 静态 | `typography { mainFont, secondaryFont }`、`illustrations { emptyChat, emptySearch, loading }`、`assets` 通用声明；字体异步加载（失败回退）；加载器支持 GIF（Coil gif 已在依赖） |
| 7 | 版本化 ZIP 规范 + 兼容声明 + 资源清单 | v1 是纯 JSON token 包（512KB 上限、不落盘、无资源） | v1 无法承载字体/图片；大小限制与落盘模型完全不同 | 新增 **v2 `OrangeChatTheme.zip`**（`manifest.json` + `theme.json` + `fonts/ backgrounds/ illustrations/ assets/`）；保留 v1 解析与导入不动；选 ZIP 后按 manifest 自动判别 v1/v2 |
| 8 | 隔离存储 / 覆盖更新 / 删除不影响他人 | v1 把 token 写进 `settings.customThemes`；无独立目录 | 无 `files/themes/<id>/`；删除与回退靠 settings | 新增 `ThemeManager` + `files/themes/<id>/` 独立目录、索引扫描、原子安装/更新、删除只删该目录；生效 id 放**新字段** `orangeThemeId`（不改旧 `themeId` 语义） |
| 9 | 字段级回退 + 明确告警 | v1 是全量强校验（缺一个 token 整包失败） | v2 需“局部容错、整包可用” | v2 解析：结构错误/安全违规→拒绝整包；单个字段非法/缺省/素材缺失→回退内置默认 + 收集 `warnings[]`，导入结果与 UI 明示 |
| 10 | Zip Slip / Zip Bomb / 类型白名单 / 禁可执行代码 | v1 流式限长、只收 `.json`、不落盘 | v2 需真正落盘字体图片 | 目录白名单 + 逐项体积/总解压上限/条目数上限 + 规范路径校验 + 解压后 canonical 校验 + 类型白名单（见 §4.3） |
| 11 | 插件不得绕过原生存储 | 现无主题 API | 需新建 | 桥接方法只暴露 Manager 操作；持 `theme.manage` 权限的插件才能调用；ZIP 由原生 SAF 选；主题素材通过受信 `theme.invalid` 拦截 URL 提供，不暴露文件路径 |
| 12 | 切换即时刷新 / 字体等需重建 | `RikkahubTheme` 读 settings flow 天然重组 | 自定义字体需加载、部分 WebView/静态缓存页面不会自动换肤 | 颜色/气泡/背景/圆角/形状→即时；字体加载后即时重组，WebView/Gongdu 等独立页面需重进；文档明示边界，不影响当前会话 |
| 13 | 默认主题内置、失败回退 | 8 套预设 + `SakuraThemePreset` 默认 | v2 需要一份“内置默认 spec”作为所有 fallback 基准 | `DefaultOrangeTheme` 从现用色板/材质/默认值生成，不依赖任何 ZIP；切换失败/删除当前主题→回退到它或上一次主题 |

---

## 4. 建议技术方案（确认后实施）

### 4.1 新增/修改范围（尽量少动旧逻辑）

新增（`app` 模块内，不新开 Gradle 模块，减少构建改动）：
- `theme/model/OrangeThemeSpec.kt` — 解析后的完整主题 spec（light/dark 双份）、`OrangeThemeDefault`、
  `ThemeWarning`（字段/原因/回退值）
- `theme/packageio/v2/OrangeThemeManifestV2.kt`、`OrangeThemeV2.kt`（theme.json DTO）、
  `OrangeThemeZipReaderV2.kt`（安全读取/解压/校验）
- `theme/manager/OrangeThemeManager.kt`（Koin singleton）：注册表、安装/更新/删除/应用/恢复默认/预览
- `theme/manager/OrangeThemeRegistry.kt` — `files/themes/<id>/` 扫描与索引
- `theme/OrangeThemeLocals.kt` — `LocalOrangeTheme`（CompositionLocal，默认内置 spec）
- `plugin/webview/ThemeWebBridge.kt` — 主题桥接方法 + 主题素材 URL 拦截
- `ui/pages/setting/OrangeThemeImport.kt` — v2 ZIP 的原生导入/预览入口（与 v1 并存）
- `plugins/theme-manager/` — 配套插件（`manifest.json`、`main.js`、`ui/index.html|app.js|styles.css`、README）
- `tools/build_theme_manager_plugin.py`、`tools/build_demo_theme_packages.py`
- `docs/ORANGE_THEME_SPEC.md`（主题包规范）、`docs/ORANGE_THEME_NATIVE_API.md`（原生/桥接接口）、验收报告

修改（接入既有 UI，不改其既有行为当主题未启用时）：
- `SettingsModels.kt`：`Settings` 增 `orangeThemeId: String? = null`（向后兼容默认 null）；`DisplaySetting` 不删字段
- `Theme.kt`：解析 `OrangeThemeSpec` → 并入既有覆盖链；`MaterialExpressiveTheme` 使用主题 `Typography`/`Shapes`；状态栏/导航栏颜色；提供 `LocalOrangeTheme`
- `Type.kt`（或新增 `ThemeTypography.kt`）：由主题主/次字体构造 `Typography`（异步加载、失败回退静态 `Typography`）
- `Background.kt`、`ChatMessageBubbles.kt`、`ChatMessageBubbleSurface.kt`、`ChainOfThought.kt`、`HighlightCodeBlock.kt`/`CodeColor.kt`、`MarkdownNew.kt`（引用/代码块背景）、`ChatMessageTools.kt`、`RichChatCards.kt`、`ChatInput.kt`、`RabbitLoading.kt` 等：读取 `LocalOrangeTheme`，无值时保持现状
- `WebThemeTokens.kt`：CSS 变量补充 v2 token；`PluginWebViewClient`：注册主题桥接方法 + `theme.invalid` 素材拦截
- `RouteActivity.kt`（若需要窗口颜色）
- `SettingThemePage.kt`：加“OrangeChat 主题包（v2）”与“打开主题管理插件”入口（与 v1 区域并存）
- `plugins/local-moments`/其他插件：不动；验证仍加载正常

### 4.2 主题包规范 v2（草案，详见后续 `docs/ORANGE_THEME_SPEC.md`）

目录：

```
OrangeChatTheme.zip
├── manifest.json        # 主题元信息与兼容性声明、资源清单
├── theme.json           # 完整视觉配置（结构化，可选字段可省略并回退）
├── preview.png          # 或 manifest.preview 指向的图片（列表/预览用）
├── fonts/               # 如 main.ttf / secondary.ttf（.ttf/.otf）
├── backgrounds/         # 聊天背景等
├── illustrations/       # 空状态、加载等插图（png/jpg/webp/gif）
└── assets/              # 其他可扩展视觉资源（图片/字体以外的白名单资源）
```

`manifest.json`（示例）：

```json
{
  "format": "orangechat-theme",
  "schemaVersion": 2,
  "id": "com.example.sunset",
  "name": "落日暖橙",
  "author": "OrangeChat Demo",
  "version": "1.0.0",
  "description": "暖橙日落主题，含自定义字体与聊天背景",
  "preview": "preview.png",
  "license": "CC-BY-4.0",
  "compatibility": { "minAppVersion": "2.2.11", "maxAppVersion": "2.99.99" },
  "resources": [
    { "path": "fonts/main.ttf", "type": "font", "role": "typography.mainFont", "bytes": 1234567, "sha256": "…" },
    { "path": "backgrounds/chat.jpg", "type": "image", "role": "chatBackground.image", "bytes": 234567, "sha256": "…" },
    { "path": "illustrations/empty.png", "type": "image", "role": "illustrations.emptyChat" },
    { "path": "preview.png", "type": "image", "role": "preview" }
  ]
}
```

- `id`：`[a-z0-9][a-z0-9._-]{1,63}`，主题唯一标识（隔离目录名）；`version` 语义化版本；重复导入同 id = 覆盖更新。
- `schemaVersion`：包格式版本，当前只接受 `2`（未来可升级）；`format` 固定 `orangechat-theme` 用于与 v1 包/插件包区分。
- `compatibility`：`minAppVersion` / `maxAppVersion`（含端点，语义化比较 `versionName`，如 2.2.11）；不在范围 → 导入被拒并明确显示“兼容性检查失败：需要 X~Y，当前 2.2.11”；缺省 → 只校验 schemaVersion。
- `resources`：声明所有非 JSON 资源（path 必须存在于包内且匹配所在目录的允许类型；`sha256`/`bytes` 可选，提供则校验）。未在清单中声明的额外文件 → 告警并忽略（或可按白名单允许未被引用素材，告警）；引用了但缺文件 → 告警 + 回退默认。
- `preview`：相对路径，允许 png/jpg/jpeg/webp；用于列表/预览。

`theme.json`（结构草案；所有字段可省略，缺省=默认主题值；非法值→告警+回退）：

```jsonc
{
  "schemaVersion": 2,
  "id": "com.example.sunset",
  "name": "落日暖橙",
  "appearance": "auto",              // auto(跟随系统) | light | dark；默认 auto
  "colors": {                        // Material 3 角色（可选字段，缺省回退默认主题）
    "light": { "primary": "#E8722D", "onPrimary": "#FFFFFF", "secondary": "…", "surface": "…", "onSurface": "…", "outline": "…", "...": "…" },
    "dark":  { "primary": "#FFB07A", "...": "…" }
  },
  "extended": {                      // 非 Material 角色（Material 无槽位的）
    "light": {
      "cardBackground": "#FFF7EE", "cardBorder": "#FFD9B8", "menuBackground": "#FFFBF5",
      "dialogBackground": "#FFFBF5", "inputBackground": "#FFFFFF", "inputBorder": "#EBD3BA",
      "divider": "#F0DCC8", "shadow": "#331F1208", "selected": "#FFE6D1",
      "statusBar": "#FFF3E4", "navigationBar": "#FFF3E4",
      "textPrimary": "#2B1B10", "textSecondary": "#7A5B44", "textPlaceholder": "#B79C86",
      "inputText": "#2B1B10", "timestampText": "#A88263", "specialText": "#B45309"
    },
    "dark": { "...": "…" }
  },
  "bubbles": {
    "user":      { "background": "#E8722D", "text": "#FFFFFF", "border": "#C95A1B", "borderWidthDp": 1,
                   "shadow": { "color": "#332D1A0F", "elevationDp": 2 }, "cornerRadiusDp": 20, "opacity": 0.96 },
    "assistant": { "background": "#FFFFFF", "text": "#2B1B10", "border": "#FFE0C7", "borderWidthDp": 1,
                   "shadow": { "color": "#1A2D1A0F", "elevationDp": 0 }, "cornerRadiusDp": 20, "opacity": 0.94 }
  },
  "reasoning": { "background": "#FFF4E8", "text": "#6B4A32", "titleColor": "#B45309",
                 "collapsedBackground": "#FFF4E8", "expandedBackground": "#FFF4E8",
                 "border": "#FFD9B8", "cornerRadiusDp": 14, "opacity": 1.0 },
  "code": { "background": "#2B2118", "text": "#F3E9DC", "border": "#5A452F", "headerBackground": "#3A2C1E",
            "syntax": { "keyword": "#FFB07A", "string": "#A7D49B", "number": "#FFCB6B", "comment": "#A68A72",
                        "function": "#8FC7FF", "operator": "#F2D7B6", "punctuation": "#E6D5C3",
                        "className": "#FFD580", "property": "#FF8E7A", "boolean": "#FFCB6B",
                        "variable": "#FF8E7A", "tag": "#FF8E7A", "attrName": "#FFD580", "attrValue": "#A7D49B",
                        "fallback": "#E6D5C3" } },
  "quote": { "background": "#FFF1E2", "border": "#E8722D", "text": "#6B4A32" },
  "toolCall": { "background": "#FFF8F0", "text": "#3B2A1A", "border": "#F0D5BC",
                "running": "#B45309", "success": "#15803D", "error": "#DC2626" },
  "special": { "text": "#B45309", "background": "#FFF3E4", "border": "#F5CEAA" },
  "chatBackground": {
    "color": "#FFF6EC",
    "image": "backgrounds/chat.jpg",
    "scale": "crop",                 // crop | fit | fill | inside | none
    "alignment": "center",           // center | top | bottom | start | end | topStart | topEnd | bottomStart | bottomEnd
    "opacity": 0.85,
    "overlayColor": "#33FFF1E0",
    "blurRadiusDp": 0
  },
  "typography": { "mainFont": "fonts/main.ttf", "secondaryFont": "fonts/secondary.ttf", "scale": 1.0 },
  "shapes": { "cornerSmallDp": 8, "cornerMediumDp": 12, "cornerLargeDp": 20 },
  "illustrations": { "emptyChat": "illustrations/empty-chat.png", "emptySearch": null, "loading": "illustrations/loading.gif" },
  "extensions": { }                  // 预留：未知节点原样忽略并保留；供后续扩展
}
```

规则：
- 颜色统一 `#RRGGBB` / `#AARRGGBB`；数值有范围（圆角 0..48dp、透明度 0..1、模糊 0..40dp 等）；越界→告警+回退。
- 未知字段默认忽略并记 warning（向前兼容）；已知字段类型错误→告警+回退该字段。
- 缺省字段回退 `DefaultOrangeTheme` 同名字段；缺失资源回退对应默认/无图（并告警）。
- 结构性错误（非 JSON、缺 manifest、id 不合法、引用路径非法）→ 整包拒绝；其余局部问题→部分可用 + warning 列表。

### 4.3 安全 / 存储 / 失败安全

**ZIP 校验（v2）**
- 只接受 ZIP；拒绝加密/目录以外的异常条目；条目数上限（如 200）；压缩包 ≤ 40MB；解压总量 ≤ 80MB；单文件 ≤ 12MB（字体 ≤ 12MB、图片 ≤ 8MB）；累计解压率异常即中止。
- 路径：只允许 `manifest.json`、`theme.json`、`preview.(png|jpg|jpeg|webp)`、`fonts/*.(ttf|otf)`、`backgrounds/*`、`illustrations/*`、`assets/*`；段内只允许 `[A-Za-z0-9._-]`，禁止 `..`、`.`、空段、反斜杠、绝对路径、盘符、NUL/控制字符、超长路径；禁止目录条目（除空目录）或跳过；解压时逐条检查目标 canonical path 位于隔离目录内（Zip Slip 防护）；同名重复条目拒绝。
- 类型白名单：`.json`（仅根两个）、`.ttf/.otf`、`.png/.jpg/.jpeg/.webp/.gif`。**拒绝** `.js/.html/.htm/.svg/.xml/.dex/.so/.apk/.jar/.class/.sh/.bat/.exe` 等一切可执行/脚本/标记语言文件（`.svg` 暂不允许，避免脚本/实体风险；Coil svg 能力保留给应用内资源）。
- JSON：UTF-8 严格解码、禁 BOM、拒绝重复 key（复用 `StrictJson` 思路）；限制 JSON 大小（theme.json ≤ 512KB）；未知字段忽略并告警。
- 不把任何 ZIP 条目名直接当作文件系统路径；所有落盘路径由白名单+规范化后生成。

**隔离存储**
- 根目录 `filesDir/themes/`；每个主题 `filesDir/themes/<themeId>/`（`manifest.json`、`theme.json`、资源、`install.json` 记录安装时间/来源 SHA-256/warnings）。
- 安装：ZIP 先复制到 `cacheDir` 临时文件（有界）→ 校验 → 解压到 `themes/.staging-<uuid>/` → 完整校验 → 原子替换 `themes/<id>/`（旧目录先改名备份，成功后删；失败恢复旧目录）。
- 更新失败：保留旧目录与当前生效主题不变（满足“ZIP 更新失败保留旧主题”）。
- 删除：只删 `themes/<id>/`；若该主题正在生效 → 先把 `orangeThemeId` 清空/切换默认，再删目录；绝不影响其他主题、原 preset/自定义主题、聊天记录、模型配置、其他插件。
- 恢复默认：清 `orangeThemeId`、把 `themeId` 设为内置默认（`sakura`）、`dynamicColor` 恢复默认；不改用户其他手动设置（除非用户选择“清理覆盖”选项）。

**失败安全**
- 应用/切换：先完成全部文件存在性与加载检查再改 `orangeThemeId`；任何异常 → 保持原主题并返回错误；运行期主题 spec 解析失败 → 回退内置默认并告警。
- 读取已装主题时若目录损坏 → 标记为不可用（不崩溃），允许删除/重装。

### 4.4 生效与刷新边界

| 类别 | 生效方式 |
|---|---|
| 全局颜色、扩展色、卡片/弹窗/菜单、气泡颜色/圆角/透明度/边框/阴影、思考链、代码/引用/工具、背景色/图片/遮罩/对齐/模糊、插图 | **即时**（`RikkahubTheme` 观察 `ThemeManager.state` / settings flow 重组；Compose 自动刷新） |
| 状态栏/导航栏颜色与图标 | `SideEffect` 更新窗口参数，即时 |
| 自定义字体 | 应用时异步加载（有界大小）；加载完成触发主题状态更新 → 即时重组正文/标题字体；WebView 插件页、部分缓存布局/独立 Activity（如部分阅读/公都页面）需**重进页面/重开应用**后才完全生效；加载失败回退默认字体并告警 |
| 自定义背景图 | Coil 异步加载 → 加载完即时显示（先显示 baseColor），失败回退纯色并告警 |
| 当前会话/输入框内容 | 不重建 Activity、不切路由 → 上下文不丢 |

### 4.5 主题管理器接口（原生）

```kotlin
interface OrangeThemeManager {
    val state: StateFlow<OrangeThemeState>          // installed, activeId, activeSpec, busy, lastError
    suspend fun list(): List<OrangeThemeSummary>
    suspend fun detail(id: String): OrangeThemeDetail?
    suspend fun previewZip(uri: Uri): OrangeThemePreview   // 校验 ZIP + 解析 resolved config + warnings；不改当前主题
    suspend fun previewInstalled(id: String): OrangeThemePreview
    suspend fun importZip(uri: Uri): OrangeThemeOpResult   // 校验 + 解压隔离目录 + 注册；(不自动应用)
    suspend fun apply(id: String, options: ApplyOptions = ApplyOptions()): OrangeThemeOpResult
    suspend fun delete(id: String): OrangeThemeOpResult
    suspend fun restoreDefault(): OrangeThemeOpResult
    fun asset(themeId: String, relativePath: String): ThemeAsset?  // Web 资源用（供拦截器）
}
```

- 桥接（`window.OrangeBridge.themes`，仅 `theme.manage` 权限插件可调，且 `trustedPage` 校验）：
  `pickZipAndPreview`（原生 SAF 选 ZIP → 预览/校验结果，不安装）、`importPickedZip`（同上流程后安装）、`list`、`active`、`detail(id)`、`apply(id, optionsJson)`、`delete(id)`、`restoreDefault`、`preview(id)`（已装主题的解析配置 + 素材 URL）。
- 素材访问：`https://theme.invalid/<themeId>/<relativePath>`，由 `PluginWebViewClient.shouldInterceptRequest` 校验 referer/trustedPage 后从 Manager 读取，返回正确 MIME；插件预览页用 `<img src>`/`@font-face url()` 即可加载，主题素材不经插件目录、也不暴露真实路径。
- 插件状态与原生严格同步：所有 mutation 由 Manager 完成并更新 `state`，插件页面通过回调刷新（不自己写存储）。

### 4.6 配套插件（第四阶段）

- 目录 `plugins/theme-manager/`（manifest id 建议 `com.orangechat.theme.manager`；`permissions: ["theme.manage"]`；`customPageWebView.entry = "ui/index.html"`；`allowedHosts: []`；`main.js` 保持 ES5 最小占位，遵循现有插件规范）。
- 页面：
  1. 主题库：卡片列表（预览图/名称/作者/简介/版本/当前使用标记）；激活、删除（原生确认或页面确认）、恢复默认；
  2. 导入：原生选 ZIP → 显示进度（校验中→解析→安装）→ 成功/失败 + 版本兼容性结果 + warning 明细（缺资源/字段回退）；
  3. 预览：选中主题（已装或刚选的 ZIP）→ 综合预览页：用原生返回的 resolved token + 素材 URL 渲染模拟聊天（顶栏、用户/AI 气泡、思考链、代码块、引用、聊天背景、主/次字体、插图、浅色/深色切换）；**预览不改当前生效主题**；
  4. 当前生效信息展示与刷新。
- 打包脚本 `tools/build_theme_manager_plugin.py`（沿用 local-moments 的确定性 ZIP 打包方式），Node 测试（或 UI smoke）。

### 4.7 演示主题（至少 1 套，计划 2 套）

- 自绘素材（Pillow 生成背景图、空状态插图、加载 GIF、preview 图，全部自有版权），主题色板手工设计；
- 字体：从 Google Fonts / 开源字体仓库获取 OFL 许可中文字体（如站酷系列、霞鹜文楷等，挑体积 ≤ 8MB 的），文件内附 LICENSE 与来源；若网络不可用再选替代方案并告知；
- 演示包提供：全字段完整版（含字体/背景/插图/代码配色/气泡/思考链）+ 一个“最小字段/带非法字段”的容错演示包用于验收回退与告警。

### 4.8 验证计划

- **JVM/Robolectric 单测**（新增）：
  - v2 读取/校验：合法包、缺字段回退、非法色值回退、缺素材回退、未知字段告警、重复键拒绝、非法 id、版本不兼容提示；
  - 安全：Zip Slip（`../`、绝对路径、反斜杠）、Zip Bomb（超限流式中止）、非法文件类型（.js/.html/.svg/.sh）、重复条目、超大 JSON；
  - Manager：安装→列表→应用→切换→删除→默认恢复；同 id 覆盖更新成功/失败保留旧；删除当前主题回退；隔离存储互不影响；
  - 既有主题测试（`ThemePackageReaderTest`、`PackageThemeColorsTest`、`PackageThemeSurfaceTest`、`WebThemeTokensTest` 等）保持通过；相关模块编译。
- **APK 构建**：`assembleVideoCoexist` 产出可安装包 + 记录 SHA-256/大小；`app:compileDebugKotlin` 等编译检查。
- **实机**（需手机连接）：安装 APK → 导入演示主题 ZIP → 看进度/告警 → 预览 → 应用（浅/深色）→ 观察颜色/气泡/背景/思考链/代码块/引用/工具调用/输入框/插图/字体即时刷新 → 切换回默认/其他主题 → 删除当前主题验证回退 → 导入坏 ZIP 验证不破坏现有 → 重启验证持久化 → 原聊天、朋友圈插件、既有设置页回归（截图/Logcat 为证）。
- 实机不可用时的降级：仅 Robolectric + 构建成功 + 告知未真机验证（不冒充已验收）。

---

## 5. 需要你确认的决策点

1. **推送/交付路径**：你对 `thefloshibisci/orangechat` 无写权限。是否按：我提交到本地分支，并推到你 fork `yuny6617/orangechat` 的新分支（如 `feat/native-theme-system`），你朋友从该分支合并/PR？还是只本地提交 + 给你 patch？
2. **主题包 vs 你之前的手动外观设置（优先级）**：
   - 选项 A（保守）：主题包只填“你没手动设过”的项；你以前在设置里改过的气泡色/背景色/文字色/输入框色继续优先（可能看不出整套换肤效果）；
   - 选项 B（推荐）：应用 v2 主题包时**接管整套聊天外观**——清空旧的主题级单点覆盖（气泡色/背景色/聊天文字色/输入框色/思考链色/圆角/透明度/聊天气泡图/输入背景图），让 ZIP 的整套视觉生效；但**保留**每个助手各自设置的头像/背景图/头像框、以及你显式选的动态取色偏好（应用主题包会将 `dynamicColor` 关掉，与 v1 行为一致）。导入预览页给“同时套用主题聊天样式”开关（默认开）。
   请选 A 或 B。
3. **v1 声明式主题包保留不动、与 v2 并存**（选 ZIP 后自动识别）；新主题用独立字段 `orangeThemeId`，不动旧 `themeId` / `customThemes`；恢复默认 = 回到内置默认（樱花预设 + 默认动态配色），不改你其他手动设置。同意吗？
4. **测试/交付 APK 渠道**：用 `videoCoexist`（包名 `me.rerere.orangechat.videogifts`，共享 debug 签名，可覆盖你手机现有共存版）作为安装验收包；正式 `release` 需要你或朋友的正式 keystore，本地无法签。是否同意？
5. **实机测试**：阶段 3 需要你把手机连上（USB 调试）并让 adb 可用（之前用的「搞机助手」adb 服务现在没跑）。可以吗？如果暂时不方便，是否接受先做 Robolectric/构建验证、实机步骤等你方便时再补？
6. **演示主题素材**：自绘背景/插图/预览 + 使用 OFL 开源中文字体打包（附许可），可以吗？
7. **入口**：除插件详情页里的入口（现成 `customPageWebView` 机制）外，我计划在「主题设置」页加一个“打开主题管理”按钮，并让现有“导入主题 ZIP”同时支持 v1/v2。可以吗？
8. **深浅色**：v2 主题包内 `theme.json` 同时提供 `light` / `dark` 两套 token（可只写一套，另一套回退内置默认），跟随 App 当前深浅色模式，不用主题包强行锁定明暗。可以吗？

---

> 以上均为分析结论与草案，未改任何应用代码。你确认后（或指出要调整的点），我再按第二阶段开始改造。
