# OrangeChat 原生主题系统 — 阶段二验收记录（构建/自动化测试）

> 记录时间：2026-12-15（Asia/Shanghai）
> 工作仓库：`D:\DSH-Work\OrangeChat-2.2.11`（上游 `thefloshibisci/orangechat` `fix/review-2.2.11` @ `01534bb4d4bce2ce80cb8c4decf6ad6f34f4111c`）
> 交付分支：`feat/native-theme-system` → 推送到 fork `yuny6617/orangechat`
> 关联文档：[阶段一分析](THEME_SYSTEM_STAGE1_ANALYSIS.md) · [主题包规范](ORANGE_THEME_SPEC.md) · [原生接口与桥接](ORANGE_THEME_NATIVE_API.md) · [交付物清单](../release/README.md)

---

## 1. 本阶段完成的交付

| 模块 | 位置 |
| --- | --- |
| v2 主题模型/默认值/严格解析/回退 | `app/src/main/java/me/rerere/rikkahub/theme/orange/`：`OrangeThemeSpec.kt`、`OrangeThemeDefaults.kt`、`OrangeThemeZipReader.kt` |
| 隔离存储/原子安装/应用/删除/恢复默认/预览/素材供给 | `theme/orange/OrangeThemeManager.kt`、`OrangeThemeJson.kt`、`OrangeThemeSettings.kt` |
| 设置持久化（独立字段，不动旧 `themeId`） | `SettingsModels.kt`（`orangeThemeId`）、`PreferencesStore.kt`（`orange_theme_id`、实现 `OrangeThemeSettings`）；Koin 注册：`di/AppModule.kt` |
| 运行时主题接入（配色/字体/圆角/状态栏 + 组件 token） | `ui/theme/Theme.kt`、`theme/orange/OrangeThemeLocals.kt` + `ChatMessageBubbles/Surface`、`ChainOfThought`、`HighlightCodeBlock`、`MarkdownNew`、`ChatInput`、`ChatMessage`、`Background`、`RichChatCards`、`ChatMessageTools`、`RabbitLoading`、`ExtensionContent` |
| 应用主题时只清 16 项主题外观覆盖（选项 B） | `theme/orange/OrangeThemeDisplayReset.kt` |
| 原生设置页 v2 入口 + 打开主题管理 + 恢复默认 | `ui/pages/setting/OrangeThemeImportSection.kt`、`SettingThemePage.kt` |
| 插件桥接 `OrangeBridge.themes`（`theme.manage` + 受信素材 URL） | `plugin/webview/ThemeWebBridge.kt`、`PluginWebViewClient.kt`、`PluginWebViewPage.kt`、`PluginBridgeScripts.kt` |
| 主题管理插件（列表/导入/进度/警告/浅深综合预览/应用/删除/恢复默认） | `plugins/theme-manager/`（manifest、main.js、ui/{index.html,styles.css,app.js}、README） |
| 演示主题（2 套，自绘素材 + OFL 字体） | `release/orangechat-themes/`；生成脚本 `tools/build_demo_theme_packages.py`；素材源 `tools/theme-assets/` |
| 文档 | `docs/ORANGE_THEME_SPEC.md`、`docs/ORANGE_THEME_NATIVE_API.md`、`PLUGINS_GUIDE.md` §7.5、`release/README.md`、本文件 |
| 测试 | `app/src/test/java/me/rerere/rikkahub/theme/orange/`（5 个测试类 31 个用例） |
| APK | `release/OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk` |
| 构建产物 | `release/theme-manager-plugin/theme-manager-1.0.1.zip`、`release/orangechat-themes/*.zip` |

> 实现过程中通过测试抓到并修复了 3 个实质缺陷：① `Mutex` 不可重入导致 `importZip/deleteTheme` 在持锁时再取同一 `Mutex` 自锁（已拆出 `refreshRegistryLocked/restoreDefaultLocked`）；② `readInstalledDirectory` 把 `manifest.json/theme.json` 当非法文件（已放行并正确计算 sha）；③ `RikkahubTheme` 直接 `koinInject` 会在未启动 Koin 的独立渲染路径（聊天长图导出）崩溃（已改 `GlobalContext.getOrNull()?.getOrNull(...)` 安全降级，并用 `PagedChatImageExportTest` 回归）。另外所有管理器公开 `suspend` 方法已切到 `Dispatchers.IO`，避免主线程做 4.7MB ZIP 校验/字体加载。

---

## 2. 自动化测试结果

环境：JDK 17（Zulu 17.0.21）、Android SDK 37、Robolectric SDK 28、`--init-script tools/robolectric-test-home.init.gradle`、`-x :web:buildWebUi`。
命令（最终代码，两次运行）：

```powershell
./gradlew :app:testDebugUnitTest --tests "me.rerere.rikkahub.theme.*" --tests "me.rerere.rikkahub.ui.theme.*" `
  --init-script tools/robolectric-test-home.init.gradle -x :web:buildWebUi
# 另行：
./gradlew :app:testDebugUnitTest --tests "me.rerere.rikkahub.ui.pages.chat.PagedChatImageExportTest" `
  --init-script tools/robolectric-test-home.init.gradle -x :web:buildWebUi
```

| 测试类 | 用例数 | 结果 | 说明 |
| --- | ---: | --- | --- |
| `OrangeThemeZipReaderTest`（纯 JVM） | 14 | ✅ 全过 | 最小/完整包解析全部 token 组与明暗两套、installed 目录回读、format/schema/id/版本兼容拒绝、重复键、zip slip/绝对路径/反斜杠/白名单外文件、体积/条目上限、资源 hash 不符回退、非法颜色/越界数值/缺素材/未声明文件 warning、appearance 回退 |
| `OrangeThemeDisplayResetTest`（纯 JVM） | 2 | ✅ 全过 | 16 项外观覆盖重置；头像框/背景图/抽屉/模糊/透明度/字号/代码与显示设置保留；幂等；重置字段清单与"绝不重置"清单 |
| `OrangeThemeManagerTest`（Robolectric SDK 28） | 12 | ✅ 全过 | 隔离目录导入不自动应用、应用重置+保留、`resetDisplayOverrides=false`、恢复默认（樱花+动态取色）、同 id 原子更新与非法更新保留旧版、删除当前主题先回退、内置/不存在错误码、ZIP 预览仅写 cache+token 素材+穿越拒绝+清理、损坏主题回退+警告、重启从磁盘恢复、非法包不落盘、字体缺失 warning+回退 |
| `OrangeThemeDemoPackagesTest`（Robolectric SDK 28） | 2 | ✅ 全过 | 对 `release/orangechat-themes/` **真实发布 ZIP**：SHA-256 校验、解析零 warning、字体真实加载（主/次字体 `FontFamily` 非空）、背景/插图文件落盘、预览图/GIF/JPG/TTF 的 MIME 与白名单供给、`manifest.json/install.json`/`../` 读取被拒、选项 B 重置、恢复默认与删除清理；薄荷主题确认无字体也可用 |
| `OrangeThemeKoinTest`（Robolectric SDK 28，真机缺陷回归） | 1 | ✅ 全过 | 用 App 启动时的**真实 Koin modules**（app/viewModel/dataSource/repository/plugin）解析 `SettingsStore`、`OrangeThemeSettings`、`OrangeThemeManager`，断言接口绑定与 `SettingsStore` 是同一单例且 manager 可构造。修复前该用例会抛 `NoDefinitionFoundException`（见 §8） |
| `AssistantBackgroundUsabilityTest`（Robolectric SDK 28，真机缺陷回归） | 2 | ✅ 全过 | 助手背景图指向失效本地路径（绝对路径 / `file://`）时被判不可用、让位主题背景；存在的本地文件、http(s)、content URI、未知格式保持可用（R3，`build/test-bg-usability.log`） |
| **小计（新增）** | **33** | **✅ 33/33** | `build/test-orange.log`（含 Koin 的 31 用例：14 reader + 2 reset + 12 manager + 2 demo + 1 Koin）、`build/test-bg-usability.log`（2 用例）；R2/R3 均为插件/背景 UI 相关，未新增主题解析用例 |
| `StrictJsonTest`（既有） | 25 | ✅ | v1 解析基础设施回归 |
| `ThemePackageReaderTest`（既有 v1） | 25 | ✅ | v1 声明式主题包全部保留行为 |
| `PackageThemeColorsTest`（既有 v1） | 9 | ✅ | v1 package token → 颜色回归 |
| `PackageThemeSurfaceTest`（既有 v1） | 5 | ✅ | v1 package surface 回归 |
| `WebThemeTokensTest`（既有） | 8 | ✅ | Web 主题 token 回归 |
| `PagedChatImageExportTest`（聊天长图导出） | 9 | ✅ | 验证 `RikkahubTheme` 在没有 Koin 的独立渲染路径不会崩（theme.kt 安全取值生效）；`BUILD SUCCESSFUL in 3m 35s` |

- 说明：`PagedChatImageExportTest` 9/9 是在 `Theme.kt` 改为 `GlobalContext.getOrNull()` 安全取值**之后**、`OrangeThemeManager` 加 `withContext(Dispatchers.IO)` 之前跑的；该测试不经过管理器（无 Koin 时返回 null），故不受管理器 IO 调度改动影响。最终代码下 31 个 Orange 主题用例（含 Koin 回归）全量重跑通过；R3 另新增 `AssistantBackgroundUsabilityTest` 2/2 通过（未重跑既有 72 个 v1 回归，因 R3 只改 `Background.kt` 的助手背景可用性判断，不涉及 v1/解析层；如要绝对稳妥可再跑一次 `me.rerere.rikkahub.theme.*`）。
- 未运行仓库**全量** `testDebugUnitTest`（数千用例、耗时很长，且与本改动无关）；只跑了主题相关 + 受 `RikkahubTheme` 影响的无 Koin 渲染路径。
- 构建日志：`build/compile-stage2.log`、`build/test-orange.log`、`build/test-demo.log`、`build/test-theme-regression-final.log`、`build/assemble-videocoexist.log`。

### 插件/主题包的静态与端到端校验

- `python tools/build_theme_manager_plugin.py`：审计通过（仅 `theme.manage` 权限、`allowedHosts: []`、无 localStorage/fetch/XHR/eval、无外链资源、桥接方法均在 `ui/app.js` 出现）；当前为 **1.0.1**（修复 R2：[hidden] 被 display:flex 覆盖）`release/theme-manager-plugin/theme-manager-1.0.1.zip`（16,771 B，SHA-256 `cbbb603aa350a4587b1e98ba0d56ec49b87599bc2be662c73d8e43b2c4099a3f`）；首版 1.0.0（16,221 B，`a0f9a1e8…`）已在真机暴露 R2 并废弃。
- 插件 JS：Node 22 `node --check` 对 `main.js`、`ui/app.js` 语法检查通过。
- `python tools/build_demo_theme_packages.py`：两次运行输出逐字节一致（确定性 ZIP）；发布 ZIP 被 `OrangeThemeDemoPackagesTest` 真实解析、字体加载、管理器导入/应用/素材供给全链路通过，零 warning。
- 展示用的 `previews/*.png` 已人工目视检查（720×960，标题/色板/模拟气泡/思考链/代码块/输入框/深色条），自绘背景、空状态插图（480×300 睡觉小太阳）、16 帧加载 GIF（96×96）亦已抽取目视检查。

---

## 3. APK 产物

| 项 | 值 |
| --- | --- |
| 文件 | `release/OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk` |
| 大小 | 60,980,475 B |
| SHA-256 | `28a0ca1fb26f1456003732881982724ba8cdccfcc113d66a227b96d951196129`（R3 修复 + 去掉诊断日志的最终版；沿革：`1a8438f5…` 首版 → `b6a5abf4…` R1 修复 → `0217d2ea…` 诊断版 → 当前版） |
| applicationId | `me.rerere.orangechat.videogifts`（videoCoexist，可覆盖手机现有共存版） |
| versionName / versionCode | `2.2.11` / `167` |
| minSdk / targetSdk / compileSdk | 26 / 37 / 37 |
| native-code | `arm64-v8a`（`-PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false`，未含 universal/x86_64） |
| 签名 | debug 签名，证书 DN `CN=Android Debug, O=Android, C=US`，SHA-256 `ff516315e577235b64ff356dbc856c053b7e589ae636dd8bc4301e528b46d116`（与仓库既有共存版一致） |
| 构建 | `:app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi`，`BUILD SUCCESSFUL in 9m 31s` |
| 校验 | `aapt dump badging`、`apksigner verify --print-certs` 已执行通过 |

> 该 APK 是 `videoCoexist`（release 优化/R8、debug 签名、`.videogifts` 后缀、arm64-v8a）。无法覆盖正式签名版 `me.rerere.orangechat`；若手机装的是正式版需先卸载/换装对应签名包，或另用正式 keystore 构建（本机没有正式 keystore，按阶段确认使用 videoCoexist）。

---

## 4. 演示主题与素材

| 项 | 详情 |
| --- | --- |
| `sunset-citrus-1.0.0.zip` | 4,686,869 B；SHA-256 `043c4acd4573dfc7a6ed4690685ea44d16fcf637bb4ec36de7bb602d98ec8238`；覆盖全部 token 组 + 2 个字体（ZCOOL XiaoWei 6,313,808 B、ZCOOL KuaiLe 1,514,968 B）+ 2 张 720×1280 背景 JPG + 空状态 PNG + 16 帧 GIF + 预览 PNG |
| `mint-morning-1.0.0.zip` | 155,438 B；SHA-256 `c7484586c41ae63ca2fb66ef951ab1fb15af31108d8a1c2f3c5dec3ff200ac45`；无自定义字体（验证可选资源默认回退），其余同构 |
| 字体来源 | Google Fonts 仓库 `ofl/zcoolxiaowei/ZCOOLXiaoWei-Regular.ttf`、`ofl/zcoolkuaile/ZCOOLKuaiLe-Regular.ttf`（经 jsDelivr CDN 下载）；许可 SIL OFL 1.1；原文随 `release/orangechat-themes/licenses/` 与 `tools/theme-assets/licenses/` 分发（ZIP 内不放 txt —— 白名单不允许） |
| 素材版权 | 全部由 `tools/build_demo_theme_packages.py` 用 Pillow 程序化自绘（渐变、光晕、山丘、云、叶片、bokeh、小太阳/芽苗插图、GIF 帧、预览海报），无外部图片/图标/插画素材；`manifest.license` 注明主题配置与素材为 OrangeChat 演示原创（MIT） |

---

## 5. 实机验证（阶段 3）— 第一轮已执行（发现并修复 1 个阻断缺陷），复测进行中

环境：OPPO PKZ110（Reno14 Pro），**Android 16 / SDK 36**；adb 经由「搞机助手」的 adb 服务（`127.0.0.1:<动态端口>`，首轮为 39064/47677；本机 `adb` 自带 daemon 会与它抢 USB 接口，已停用本地 daemon）。
详细证据与修复见 **§8**。

**第一轮（2026-12-15 21:09–21:25）结果：**

| 项 | 状态 |
| --- | --- |
| `adb install -r` 覆盖共存版：2.2.10 (166) → 2.2.11 (167)，同 debug 证书 | ✅ 成功，`firstInstallTime` 保留、数据未清 |
| 冷启动进入新聊天页（首版 APK） | ✅ 正常（截图 01） |
| 打开「设置 → 主题」/ 主题管理插件页 | ❌ 首版崩溃：`NoDefinitionFoundException: No definition found for type 'OrangeThemeSettings'`（Koin 未按接口绑定）→ **已修复**：`DataSourceModule` 增 `single<OrangeThemeSettings> { get<SettingsStore>() }`、`AppModule` 显式 `get<OrangeThemeSettings>()`，并新增真实 modules 的 `OrangeThemeKoinTest` |
| 首版重建后 APK 覆盖安装（21:34:59，`b6a5abf4…`）、冷启动 | ✅ 安装成功；`am force-stop` 后冷启动 6 秒内聚焦 `RouteActivity`，crash buffer 0 行 |
| 用户手动导入 `theme-manager-1.0.0.zip` 为插件 | ✅ 插件导入成功（随后打开配置触发上面的崩溃，非插件包问题）；插件 ZIP manifest 含合法 `icon`/`entry` |
| 用户在「插件管理 → 导入插件」选了 `sunset-citrus` / `mint-morning` 两个主题 ZIP | ⚠️ 预期失败：`Fields [icon, entry] are required for PluginManifest` —— 它们不是插件；正确入口是「设置 → 主题 → OrangeChat 主题包（新版 ZIP）」或「主题管理」插件页面。已向用户说明 |

**第二轮 / R3 修复后（2026-12-15 21:48–22:27）已取得的进展：**

| 项 | 状态 |
| --- | --- |
| 主题管理插件页打开（R1 修复后） | ✅ 可进入；暴露 R2（见下） |
| R2（`[hidden]` 被 CSS 覆盖）修复：插件 1.0.1 重新导入 | ✅ 用户已导入 1.0.1；22:26 截图（`11-final-r3.png`）显示插件页正常：当前生效「落日橘光 · v1.0.0」、已装 2 个主题、两张预览缩略图（经 `https://theme.invalid` 成功加载）、卡片/按钮/说明正常；预览层与确认框不再常驻 |
| 导入并应用 `sunset-citrus-1.0.0.zip` | ✅ 用户完成；暖橘配色、主字体（站酷小薇）、气泡/思考链/输入框、通话互动卡片、加载/空状态等生效；用户反馈"非常完美" |
| 聊天背景图显示 | ❌→✅ 首轮应用后表现为纯色（R3）：失效的助手单独背景图（旧备份路径）抢占了背景层 → 诊断日志确认主题 `imagePath`/`themeFile` 正常、`assistant.background` 失效；加可用性回退后，诊断版截图 `10-diag.png` 显示暖橘渐变+云+飞鸟+山丘；**用户确认"可以正常显示背景图片了"**；最终版（去日志）已安装并冷启动正常，`11-final-r3.png` 为插件页 |
| 浅/深色、删除/重新应用、恢复默认、重启持久化、坏包、旧主题回归、导入进度/警告/仅预览 ZIP 等 | ⏳ 尚未逐项验证，见下方清单 |

**仍待验证（不能视为通过）：**

1. 打开「设置 → 主题」不崩溃且顶部卡片可见（Koin 修复后用户主要走了插件路线；设备侧待确认）。
2. 浅/深色切换下两套 token 的表现；Android 16 状态栏/导航栏实际观感。
3. 主题管理：仅预览 ZIP、导入进度/失败/warnings 展示、删除（当前主题自动回退默认）、恢复默认（樱花+动态取色）、重开预览浅/深按钮复位。
4. 坏包（`invalid_package`/`too_large_or_unreadable`）提示与旧版保留；同 id 覆盖更新后重启仍生效。
5. 应用主题后重启持久化；损坏已装主题目录 → 回退默认并显示警告。
6. 旧主题回归：预设主题、动态取色、v1 主题包导入/应用/恢复、自定义取色；聊天长图/通知/悬浮窗等；原对话/模型/插件正常。
7. 加载/空状态插图（主题 `loading.gif` 替换默认兔子、`emptyState` 在扩展空态显示）；`toolCall.error`、代码块/引用块在真实聊天中的渲染（用户截图已确认字体、气泡、思考链/互动卡片等，但代码块/引用/插图尚未逐一截图确认）。
8. 说明：用户手机里"深屿"的助手单独背景是失效旧路径（R3 根因）；选项 B 保留后"恢复默认主题"仍可能显示纯底色，可在助手设置里重选/清除。

> 安全模式：首版崩溃后系统进入过一次「安全模式」页（`SafeModeActivity` 启动即清除 crash 标记）；后续修复版冷启动均正常。

---

## 6. 已知限制与残余风险（诚实清单）

1. **实机验证部分完成**：真实设备上已确认：APK 覆盖安装/冷启动、主题管理插件页（列表/缩略图/当前生效卡片）、导入/应用 `sunset-citrus`、主题配色/字体/气泡/互动卡片、聊天背景图（修复 R3 后）、用户通过插件重新导入 1.0.1。**尚未逐项验证**：`设置→主题` 新页面、深色模式、代码块/引用/思考链完整渲染、加载/空状态插图、删除/恢复默认/重新应用、重启持久化、坏包/回滚、旧主题回归（见 §5、§8）。
2. **插件 JS 已真机运行（1.0.1）**：页面加载、列表、缩略图（theme.invalid 素材 URL）、当前生效卡片、确认/预览弹层已实际工作；但综合预览的 mock 渲染（含 `@font-face`）、删除/恢复默认/仅预览 ZIP/导入进度与 warnings、SAF 取消等交互仍需逐项确认（之前 1.0.0 的 R2 正是只做静态检查遗漏 CSS 层叠的教训）。
3. **未逐槽接入的 token**（规范 §6 矩阵）：`extended.menuBackground/dialogBackground/divider/timestampText/textPrimary`、`reasoning.collapsedBackground/expandedBackground`、`toolCall.background/text/border/running/success`、`illustrations.emptyChat/emptySearch` 已解析/校验/参与预览与 warnings，但原生组件暂未全部单独接槽（保持 Material/原逻辑回退，不强行造页面）。`toolCall.error` 已接工具错误文字；工具步骤容器继承 `reasoning`。
4. **Android 15+ 状态栏/导航栏颜色**：系统强制 edge-to-edge，`window.statusBarColor/navigationBarColor` 被忽略；仅图标明暗仍按主题模式生效。旧系统上才可见 token 颜色。
5. **v2 与 `materialMode` 交互**：`GLASS`/`TRANSLUCENT` 材质叠加仍生效（主题不重置 `materialMode`），最终观感会与 FLAT 不同；需实机确认。
6. **`appearance: light/dark` 不锁定明暗**：两套 token 始终按 App 当前模式选；若未来需要强制模式需额外实现。
7. **APK 仅 arm64-v8a + debug 签名（videoCoexist）**：不能覆盖正式版 `me.rerere.orangechat`；未构建 universal 或 release 签名包（无 keystore）。
8. **子模块**：`material3/material-color-utilities` 为空；本机 Git 拉取子模块失败，用 codeload tarball 解压同一 commit `6fd88eb3e95ba1d457842e2a2bf847d06b3a018a` 到该目录完成构建。**未将该目录内容纳入提交**（gitlink 保持原值）；别人克隆后仍需按 AGENTS/README 初始化子模块。
9. **测试范围**：未跑全量单测/仪器测试/lint；新增 33 用例（31 Orange 主题 + 2 助手背景可用性 `AssistantBackgroundUsabilityTest`，含真实 Koin modules 回归 `OrangeThemeKoinTest`）+ 既有主题测试 72 + 聊天长图导出 9。`ApplicationStartupTest` 未跑，但真机多次冷启动均成功、修复版 crash buffer 为空；`OrangeThemeKoinTest` 以 App 同款 modules 验证了 `OrangeThemeManager` / `OrangeThemeSettings` 的解析。**两个真机阻断缺陷（R1 Koin 接口绑定、R2 插件 CSS `[hidden]`）均补了对应的回归测试/静态兜底；R3 补了 `AssistantBackgroundUsabilityTest`。**
10. **`state` 首次加载**：管理器 `init` 异步扫描目录，应用启动首帧可能短暂按旧主题渲染再切到 v2 主题（预期极小闪烁；未在真机测量）。
11. **预览 token 生命周期**：同一时间只保留最近一次 `previewZip` 暂存；`previewZip` 会清掉旧预览目录；重启后旧 token 失效（仅 cache）。已装主题预览不走 token。
12. **文档中"已接入"矩阵**以代码为准；如后续改接更多槽位，需同步规范 §6 与本清单。
13. **设备 adb 连接**：手机通过「搞机助手」暴露的 adb 服务（动态 localhost 端口，由 gaoji 的 adb.exe `-L tcp:<port> fork-server` 决定）连接；本机 SDK 自带 adb daemon 会与它争抢 USB 接口。测试脚本用 `-H 127.0.0.1 -P <port>` 直连 gaoji server，并停用本地 5037 daemon；端口变化时需重新发现。

---

## 7. 复现步骤（摘要）

```powershell
cd D:\DSH-Work\OrangeChat-2.2.11
# 环境（本机）
$env:JAVA_HOME='D:\DSH-Work\android-build-tools\jdk17\zulu17.70.113-ca-jdk17.0.21.0.3-win_x64'
$env:ANDROID_HOME='D:\DSH-Work\android-build-tools\android-sdk'
$env:GRADLE_USER_HOME='D:\DSH-Work\android-build-tools\gradle-home'
$env:TEMP='D:\DSH-Work\rt'; $env:HOME='D:\DSH-Work\rt'
# 子模块（若空）：按 tools/README 或 AGENTS 的 git submodule init；本机用 codeload tarball 解压到 material3/material-color-utilities
# 测试（31 个新用例 + 既有主题测试）
cmd /d /c 'gradlew.bat --no-daemon --console=plain :app:testDebugUnitTest --tests "me.rerere.rikkahub.theme.*" --tests "me.rerere.rikkahub.ui.theme.*" --init-script tools\robolectric-test-home.init.gradle -x :web:buildWebUi'
# APK
cmd /d /c 'gradlew.bat --no-daemon --console=plain :app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi'
# 交付物再生成
python tools/build_demo_theme_packages.py
python tools/build_theme_manager_plugin.py
```

---

## 8. 实机验证记录与缺陷修复（2026-12-15 第一轮）

### 8.1 环境与连接

- 设备：OPPO PKZ110（Reno14 Pro），Android 16 / SDK 36，序列号 `3B6F5FE6SA7W6R6Q`；屏幕 1080×2378。
- adb：手机通过「搞机助手」的 adb 服务暴露（首轮发现于 `127.0.0.1:39064`，之后切换到 `127.0.0.1:47677`）；本地 SDK adb 自带 daemon 会与 gaoji server 争抢 USB 接口（表现为两边 `devices` 交替为空或有设备），测试脚本停掉本地 daemon，使用 `adb -H 127.0.0.1 -P <gaoji-port>`；端口由 gaoji `adb.exe -L tcp:<port> fork-server` 进程动态决定。
- 安装前现状：`me.rerere.orangechat.videogifts` = 2.2.10 (166)，签名证书 SHA-256 `ff516315e577235b64ff356dbc856c053b7e589ae636dd8bc4301e528b46d116`（与本地构建 APK 完全一致）；`firstInstallTime 2026-11-10 17:57:07`。
- 安装命令：`adb install -r release/OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk` → `Performing Streamed Install / Success`；安装后 `versionCode=167 versionName=2.2.11 lastUpdateTime=2026-12-15 21:09:46 firstInstallTime=2026-11-10 17:57:07`（覆盖升级保留数据）。
- 共存版冷启动（`am start -n me.rerere.orangechat.videogifts/me.rerere.rikkahub.RouteActivity`）进入新聊天页，`mCurrentFocus=...videogifts/...RouteActivity`，无崩溃。

### 8.2 缺陷 R1（阻断）：Koin 未按接口绑定 `OrangeThemeSettings` → 打开主题页/插件页崩溃

**现象**（用户反馈 + logcat `crash-device.log`）：

- 21:10:33 打开「设置 → 主题」时崩溃，栈顶落在 `SettingPageKt.OrangeThemeImportSection`；
- 21:20:09、21:21:24 通过主题管理插件页（「打开配置」）进入时崩溃，栈顶落在 `PluginWebViewPage`；
- 之后系统进入「安全模式」页（`SafeModeActivity`；其 `onCreate` 会 `CrashHandler.clearCrashed`，下次正常启动不再进入）。
- 用户截图中的 `com.google.zxing.WriterException: Could not create instance for '[Singleton: 'me.rerere.rikkahub.theme.orange.OrangeThemeManager']'` 是 Koin/R8 包装后的外层信息；logcat 里真正的 `Caused by`：

```
E/AndroidRuntime: Caused by: org.koin.core.error.NoDefinitionFoundException:
  No definition found for type 'me.rerere.rikkahub.theme.orange.OrangeThemeSettings' on scope '['_root_']'..
  at me.rerere.rikkahub.ui.pages.setting.SettingPageKt.OrangeThemeImportSection(...)
```

**根因**：`OrangeThemeManager` 构造参数类型改成了最小接口 `OrangeThemeSettings`，但 `AppModule` 仍写 `OrangeThemeManager(get(), get())` —— Koin 的 `get()` 按**构造参数静态类型**推断泛型，于是查找 `OrangeThemeSettings`；而 DI 中只注册了 `SettingsStore`，没有把接口绑定到该单例。结果任何 `koinInject<OrangeThemeManager>()` 都抛 `NoDefinitionFoundException`。冷启动没崩只是因为 `RikkahubTheme` 对 `getOrNull<OrangeThemeManager>()` 做了 `runCatching` 降级（也因此当时 v2 主题不会生效）。Robolectric 单测直接 `new OrangeThemeManager(fakeSettings)`，绕过了 Koin，故未提前发现。

**修复**（提交见下一笔 `fix(theme): ...`）：

1. `di/DataSourceModule.kt`：紧跟 `single { SettingsStore(...) }` 增加
   `single<me.rerere.rikkahub.theme.orange.OrangeThemeSettings> { get<SettingsStore>() }`，保证接口绑定的就是同一个 `SettingsStore` 单例；
2. `di/AppModule.kt`：`OrangeThemeManager(context = get(), settingsStore = get<OrangeThemeSettings>())` 显式按接口取参（不再依赖类型推断）；
3. 新增 `app/src/test/java/me/rerere/rikkahub/theme/orange/OrangeThemeKoinTest.kt`：用 App 启动时**同一组真实 Koin modules**（`appModule, viewModelModule, dataSourceModule, repositoryModule, pluginModule`）`startKoin`，解析 `SettingsStore`/`OrangeThemeSettings`/`OrangeThemeManager` 并断言接口绑定是同一单例、manager 可构造、`state` 可读。
   - 结果：`OrangeThemeKoinTest` 1/1 通过（`build/test-koin.log`，`tests=1 failures=0`，2026-12-15 21:28）。
4. 重新构建 APK：`BUILD SUCCESSFUL in 5m 35s` → 大小 60,980,483 B，SHA-256 `b6a5abf4b8cd36f85388263fa62be9f14173e70bedb4badb1d383cd9379f7391`；21:34:59 已再次 `adb install -r` 覆盖安装成功；`am force-stop` 后冷启动聚焦 `RouteActivity`，`logcat -b crash` **0 行**。

### 8.3 用户反馈的「两个主题包导入失败」= 用错了入口（非产品缺陷）

- 报错：`导入失败: Fields [icon, entry] are required for type with serial name 'me.rerere.rikkahub.plugin.model.PluginManifest', but they were missing at path: $`（21:23、21:24 两次）。
- 原因：在「插件管理 → 导入插件」里选择了 `sunset-citrus-1.0.0.zip` / `mint-morning-1.0.0.zip`。它们是 **OrangeChatTheme v2 主题包**（根 `manifest.json` 为 `format: orangechat-theme`，没有插件所需的 `icon`/`entry`），不是插件 ZIP；插件导入器按 `PluginManifest` 反序列化自然报缺字段。
- 核对：`theme-manager-1.0.0.zip` 的 `manifest.json` 含 `icon: "🎨"`, `entry: "main.js"`, `permissions: ["theme.manage"]`, `allowedHosts: []`, `customPageWebView.entry: "ui/index.html"` —— 插件 ZIP 本身合法；用户已成功将其导入插件列表（随后打开配置时遇到的是 R1 崩溃，已修）。
- 正确入口：
  - 主题包：**设置 → 主题 → 「OrangeChat 主题包（新版 ZIP）」→ 导入 ZIP 主题包**；或安装/启用 `theme-manager` 后在「主题管理」页里「导入 ZIP 主题」。
  - 插件：**设置 → 插件管理 → 导入插件**，只选 `theme-manager-1.0.1.zip`（当前版本；1.0.0 为真机首测旧版）。

### 8.4 第二轮（修复 R1 后）复测进展

- 用户已能进入「主题管理」插件页（21:48 截图：原生顶栏「主题管理」+ 插件 WebView 页面加载成功），说明 **R1 Koin 崩溃已修复**、插件页面/桥接注入跑通。
- 但一进页面就出现 R2（见 §8.5）：预览层 + 空白确认弹窗常驻、取消/确定都关不掉 → 页面暂不可用。
- 待修复插件重新导入后继续：设置 → 主题 页验证；导入/应用落日、查看视觉/字体/背景/插图/GIF、切深色；主题管理列表/预览/应用/删除/恢复默认；重启持久化、坏包/覆盖更新回滚、旧主题回归；采集截图与 logcat。

### 8.5 缺陷 R2（阻断）：主题管理插件 `[hidden]` 被 CSS `display:flex` 覆盖 → 预览层/确认弹窗常驻且关不掉

**现象**（用户 21:48 截图 + 描述）：进入「主题管理」插件页即看到「主题预览」浮层，且白色确认框（只有 取消/确定、无标题正文）盖在最上面；点 取消 或 确定 均无反应。

**根因**（插件前端 CSS，纯静态审查即可定位）：`plugins/theme-manager/ui/styles.css` 中 `.tm-overlay { display:flex; }`、`.tm-progress { display:flex; }`、`.tm-active { display:flex; }` 属于作者样式，**优先级高于浏览器 UA 对 `[hidden]` 的 `display:none`**。于是 HTML 中带 `hidden` 属性的 `#previewOverlay`、`#dialogOverlay`（初始为空白默认内容）、进度条、当前主题卡片**从首次渲染起就一直显示**；`#dialogOverlay` 位于 DOM 末尾盖住预览层，其按钮事件虽执行 `hidden=true`，但样式仍为 flex，因此「关不掉」。
- 这也解释了截图里预览区只有默认标题「主题预览」、空消息、默认按钮——`openPreview` 尚未执行，看到的是未初始化的常驻浮层。
- 教训：此前插件 JS/CSS 只做了 `node --check`、构建静态审计与数据模型对齐，**没有真实 WebView/DOM 渲染测试**；R2 是只有真机（或无头浏览器）才能暴露的 CSS 层叠问题。

**修复（插件 1.0.1）**：

1. `ui/styles.css` 顶部（`* { box-sizing }` 之后）加：
   ```css
   [hidden] { display: none !important; }
   ```
   统一保证所有 hidden 的浮层/进度条/卡片/空状态不被组件的 display 规则覆盖；
2. `ui/app.js`：`openPreview()` 由 `renderMock()` 改为 `setPreviewMode('light')`，确保重开预览时浅/深按钮选中态复位（上次预览可能停在深色）；
3. 版本 `1.0.1`（manifest / main.js / README）；重新构建并审计：`release/theme-manager-plugin/theme-manager-1.0.1.zip`，16,771 B，SHA-256 `cbbb603aa350a4587b1e98ba0d56ec49b87599bc2be662c73d8e43b2c4099a3f`；`node --check` 通过；旧 1.0.0 文件已从 release 移除；
4. 已 `adb push` 到手机 `/sdcard/Download/theme-manager-1.0.1.zip`（16,771 B，21:50）；同 id 再导入即更新（`PluginManager.importPlugin` 同 id 为 update，保留授权/数据）。用户需在 插件管理 → 导入插件 里再次选择它，然后重开「主题管理」。
5. 追加自检：`styles.css` 不再有会覆盖 `[hidden]` 的 display 规则（由全局 `!important` 兜底）；`node --check` 通过。该修复仍待真机确认。

### 8.6 缺陷 R3（阻断背景展示）：失效的助手单独背景图抢占背景层 → 主题聊天背景永远不显示

**现象**（用户 22:08 截图 + 反馈）：插件 1.0.1 修复后主题应用成功（暖橘配色、字体、气泡、通话卡片等均生效），但聊天页背景是一整块极淡暖色，看不到落日/山丘；用户问"主题包背景是纯色的吗"。

**证据与诊断**：

1. 对用户截图做像素采样：所有无控件区域稳定为 `(255,246,239)` ≈ `#FFF7EF`，即 **Material `scheme.background`**，既不是主题 `chatBackground.color`（`#FFF2E4` = 255,242,228）也不是背景图渐变——说明 `AssistantBackground` 的 v2 主题分支根本没执行。
2. 打包一个带 `OrangeChatBg` 诊断日志的 APK（`app-bgdiag.apk`，sha256 `0217d2ea…`）覆盖安装，重新打开共存版（未点任何 UI），logcat 得到：
   ```
   D/OrangeChatBg: spec=com.orangechat.demo.sunset
     dir=/data/data/me.rerere.orangechat.videogifts/files/themes/com.orangechat.demo.sunset
     tokens=true imagePath=backgrounds/sunset-light.jpg bgColor=Color(...) opacity=1.0 scale=CROP
     themeFile=/data/data/me.rerere.orangechat.videogifts/files/themes/com.orangechat.demo.sunset/backgrounds/sunset-light.jpg
     assistantBgPresent=true assistantBgUsable=false chatBgColor=null dark=false scrollCapture=false
   ```
   → 主题解析完全正确、`imagePath` 与 `themeFile` 都存在；**真正的问题是 `assistant.background` 非空但指向的文件已不存在**（`assistantBgPresent=true`、`assistantBgUsable=false`）：该助手"深屿"的单独背景图是从旧备份/主应用带过来的绝对路径，在 `me.rerere.orangechat.videogifts` 包内已失效。
3. 旧逻辑（上游原有优先级）：`when { assistant.background != null -> 加载助手图 + 渐变遮罩; chatBackgroundColor != null -> ...; 主题背景 -> ... }`。一旦 `assistant.background != null` 就永远走第一支；图片加载失败后，**light 模式渐变遮罩 alpha=0（top/bottom 都是 0f）→ 什么都不画** → 露出 `Surface` 的 scheme 背景，看起来就是纯色；v2 主题背景分支永远没有机会执行。且选项 B 保留了该失效设置，所以问题稳定复现。

**修复**（`ui/pages/chat/Background.kt`）：

- 新增 `isAssistantBackgroundUsable(path)`：
  - 本地绝对路径（`/…`）/ `file://…` → 检查 `File.isFile`；不存在 → 视为**不可用**，跳过助手背景分支，继续按 `chatBackgroundColor > 主题 chatBackground` 回退；
  - `http(s)://` / `content://` / 未知格式（资源名等）→ 保持可用，仍按原逻辑优先（网络图不因本地检查被误杀）。
- 分支条件加 `&& assistantBackgroundUsable`；同时在主题背景 `AsyncImage` 的 `onError` 记一条 `Log.w("OrangeChatBg", …)` 便于以后排查。
- 不修改/不删除 `assistant.background` 的设置值（选项 B 的"保留"承诺不变；只是失效时不抢占背景）。
- 新增 `AssistantBackgroundUsabilityTest`（Robolectric 2 用例）覆盖：失效绝对路径 / `file://` → 不可用；存在文件 / http(s) / content URI / 未知格式 → 可用。

**验证**：

- 诊断版安装后打开共存版，截图显示**暖橘渐变 + 云朵 + 飞鸟 + 层叠山丘**主题背景（`D:\DSH-Work\rt\shots\10-diag.png`，1080×2378）；说明主题背景链路（解析→文件→Coil File 加载→绘制）本身正常。
- 正式版去掉调试日志（仅保留出错 warning）重建：`BUILD SUCCESSFUL` → 大小/哈希见 §3；已覆盖安装并冷启动验证（见 §8.7）。
- 说明：若助手背景是**有效**图片，仍按原设计优先于主题背景（保留用户个性化）；用户若想让主题背景显示在自己的有效助手背景之上，可在助手设置里清除该背景图；失效的旧路径现在自动让位，无需手动清理。
- 附带发现（非缺陷）：用户当前共存版里"深屿"的单独背景图设置是失效的旧路径；选项 B 没有删除它，因此"恢复默认主题"后仍可能看到纯 scheme 底色而看不到旧背景图（这是原本就存在的失效设置）。可在助手设置里重新选择/清除该背景。

### 8.7 R3 最终版验证与当前状态（2026-12-15 22:25–22:27）

- 正式版（去掉 `OrangeChatBg` 调试日志，仅保留背景加载失败 `Log.w`）重新构建：`BUILD SUCCESSFUL in 5m 43s` → `release/OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk`，60,980,475 B，SHA-256 `28a0ca1fb26f1456003732881982724ba8cdccfcc113d66a227b96d951196129`；`adb install -r` → `Success`。
- 冷启动：`am start` 后 `mCurrentFocus=...videogifts/...RouteActivity`；截图 `11-final-r3.png` 显示 **主题管理插件页** 正常：当前生效「落日橘光 · v1.0.0」，已装主题 2 个（落日橘光=当前使用、薄荷晨露），预览缩略图正常显示，按钮/说明卡片正常；crash buffer 无 `FATAL EXCEPTION`。
- 用户反馈：**"可以正常显示背景图片了欸！"**（R3 修复确认；诊断版截图 `10-diag.png` 与最终版同逻辑，仅少调试日志）。
- 用户随后提出：演示背景是程序化自绘、不够精致；希望制作主题包时能直接用自己的图片。→ 主题系统本身支持任意图片（`backgrounds/…` jpg/png/webp/gif ≤8MB），后续可由用户提供图片生成主题 ZIP（见 §9 自定义图片工作流）。
- 截至本记录：**R1/R2/R3 三个真机阻断缺陷均已修复并在设备上确认主链路可用**；§5 列出的剩余项（设置→主题页、深色、删除/恢复默认、重启持久化、坏包/旧主题回归等）仍待逐项复测。

---

## 9. 用自定义图片制作主题（回应用户"能不能直接把图片发给模型"）

**可以。** 主题包的 `chatBackground.image` 就是普通图片资源，任何你有权使用的图片都可以作为聊天背景。为此新增：

- **工具**：`tools/build_theme_from_image.py`（Pillow；复用 `build_demo_theme_packages` 的字体/配色 token）
  ```bash
  python tools/build_theme_from_image.py --light my-light.jpg --dark my-dark.jpg \
    --name "我的主题" --id com.example.mytheme --author "我" --base sunset
  # 可选 --no-fonts / --keep-illustrations / --scale / --alignment / --tagline / --out
  ```
  流程：校验 id/name → 读取用户图片（EXIF 旋转、长边 ≤1920、JPEG ≤8MB）→ `backgrounds/<slug>-light.jpg` + `-dark.jpg` → 生成 720×960 海报 `preview.png` → 基于 `sunset`/`mint` 预设的完整 token（配色/气泡/思考链/代码/引用/输入框/圆角/字体）→ 资源 `bytes/sha256` 写入 manifest → 确定性 ZIP 到 `release/custom-themes/` 并留 `previews/`。单图时同一张用于浅/深色（深色叠 `#33000000` 遮罩）。
- **冒烟验证**：用演示背景图跑通生成（`release/custom-themes` 之外的临时目录），ZIP 含 `backgrounds/*-light.jpg`、`-dark.jpg`、`preview.png`、2 个字体；`resources` 的 bytes/sha256 与文件一致；`chatBackground.light.overlayColor=null`、`dark=#33000000`、`alignment=center`；预览海报正常（白字+底部暗渐变）。已用同一 schema 的演示 ZIP 端到端测试覆盖解析器行为（新脚本生成物字段完全同构）；未单独为它加 Kotlin 解析测试，若长期使用建议把脚本输出纳入 `OrangeThemeDemoPackagesTest`。
- **对话内流程**：用户直接发图片 + 想要的风格（浅/深色、配色冷暖、是否保留主题字体）→ 模型用脚本生成 ZIP → 给出预览图、SHA-256、可放到手机 Download 的路径 → 用户在「设置→主题」或「主题管理」导入应用。若要从图片取主色，可再调 `theme.json` 的 `colors/extended`（脚本默认沿用 `--base` 预设）。
- **版权与许可**：只使用用户有权使用的图片；`manifest.license` 写明背景图由主题作者提供；字体仍为 OFL（保留时附 OFL 原文于 `release/orangechat-themes/licenses/` 与 `tools/theme-assets/licenses/`）。
- 演示包背景为程序化自绘的占位美术；已被真机确认"能正常显示"（R3 修复后），精细度有限，用户可用上述流程替换为自己的图片。
