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
| 测试 | `app/src/test/java/me/rerere/rikkahub/theme/orange/`（4 个测试类 30 个用例） |
| APK | `release/OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk` |
| 构建产物 | `release/theme-manager-plugin/theme-manager-1.0.0.zip`、`release/orangechat-themes/*.zip` |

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
| **小计（新增）** | **30** | **✅ 30/30** | `build/test-orange.log`（最后一次 `BUILD SUCCESSFUL in 1m 1s`） |
| `StrictJsonTest`（既有） | 25 | ✅ | v1 解析基础设施回归 |
| `ThemePackageReaderTest`（既有 v1） | 25 | ✅ | v1 声明式主题包全部保留行为 |
| `PackageThemeColorsTest`（既有 v1） | 9 | ✅ | v1 package token → 颜色回归 |
| `PackageThemeSurfaceTest`（既有 v1） | 5 | ✅ | v1 package surface 回归 |
| `WebThemeTokensTest`（既有） | 8 | ✅ | Web 主题 token 回归 |
| `PagedChatImageExportTest`（聊天长图导出） | 9 | ✅ | 验证 `RikkahubTheme` 在没有 Koin 的独立渲染路径不会崩（theme.kt 安全取值生效）；`BUILD SUCCESSFUL in 3m 35s` |

- 说明：`PagedChatImageExportTest` 9/9 是在 `Theme.kt` 改为 `GlobalContext.getOrNull()` 安全取值**之后**、`OrangeThemeManager` 加 `withContext(Dispatchers.IO)` 之前跑的；该测试不经过管理器（无 Koin 时返回 null），故不受管理器 IO 调度改动影响。最终代码下新增 30 用例已全量重跑通过。
- 未运行仓库**全量** `testDebugUnitTest`（数千用例、耗时很长，且与本改动无关）；只跑了主题相关 + 受 `RikkahubTheme` 影响的无 Koin 渲染路径。
- 构建日志：`build/compile-stage2.log`、`build/test-orange.log`、`build/test-demo.log`、`build/test-theme-regression-final.log`、`build/assemble-videocoexist.log`。

### 插件/主题包的静态与端到端校验

- `python tools/build_theme_manager_plugin.py`：审计通过（仅 `theme.manage` 权限、`allowedHosts: []`、无 localStorage/fetch/XHR/eval、无外链资源、桥接方法均在 `ui/app.js` 出现）；生成 `release/theme-manager-plugin/theme-manager-1.0.0.zip`（16,221 B，SHA-256 `a0f9a1e8a8b0816a4d2091d98de7fbdce067b8bface23a195477f40c43632120`）。
- 插件 JS：Node 22 `node --check` 对 `main.js`、`ui/app.js` 语法检查通过。
- `python tools/build_demo_theme_packages.py`：两次运行输出逐字节一致（确定性 ZIP）；发布 ZIP 被 `OrangeThemeDemoPackagesTest` 真实解析、字体加载、管理器导入/应用/素材供给全链路通过，零 warning。
- 展示用的 `previews/*.png` 已人工目视检查（720×960，标题/色板/模拟气泡/思考链/代码块/输入框/深色条），自绘背景、空状态插图（480×300 睡觉小太阳）、16 帧加载 GIF（96×96）亦已抽取目视检查。

---

## 3. APK 产物

| 项 | 值 |
| --- | --- |
| 文件 | `release/OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk` |
| 大小 | 60,981,003 B |
| SHA-256 | `1a8438f5bf6449b9cd8e14b9adc244e359664a2e8d20a95af243f75665f359af` |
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

## 5. 实机验证（阶段 3）— **尚未执行**

当前环境证据：

- `adb devices` → `List of devices attached`（无设备）；
- `adb -H 127.0.0.1 -P 56317 devices` → `cannot connect to daemon at tcp:127.0.0.1:56317 ... 由于目标计算机积极拒绝`（旧「搞机助手」adb 服务未运行）；
- 本机无 AVD（沿用阶段一结论）。

**因此阶段二交付 = 代码/构建/自动化测试完成；实机验收待用户连接手机后进行。下列项目尚未验证，不能视为通过：**

1. 安装/覆盖 `me.rerere.orangechat.videogifts`、冷启动无崩溃、Koin 图（`OrangeThemeManager`）实际可注入、`RikkahubTheme` 收集状态。
2. 从设置 → 主题导入 `sunset-citrus-1.0.0.zip`；真实系统字体加载（主/次字体在气泡与标题的实际渲染）；背景图/空状态/加载 GIF 在聊天界面呈现。
3. 应用主题后：气泡/文字/思考链/代码块/引用/输入框/特殊卡片即时切换；选项 B 仅清 16 项、助手自定义背景/头像框/抽屉背景/模糊/透明度/字号保留。
4. 浅/深色切换（跟随 App 模式）下两套 token 的表现；Android 版本对应的状态栏/导航栏表现（本机 OPPO 的 Android 版本待记录；Android 15+ 预期系统栏透明）。
5. 主题管理插件：从设置 → 插件管理导入 ZIP 并启用、插件详情页/「打开主题管理」进入；已装列表/预览图；导入进度、错误与 warnings 展示；仅预览 ZIP；浅/深综合预览（含字体 `@font-face` 经 `https://theme.invalid` 拦截加载）；应用/删除/恢复默认确认；插件 SAF 选 ZIP 取消分支。
6. `theme.manifest` 冲突/坏包（`invalid_package`/`too_large_or_unreadable`）提示与旧版保留；同 id 覆盖更新后重启仍生效。
7. 删除当前主题 → 自动恢复樱花+动态取色；应用主题后重启持久化；损坏已装主题目录 → 回退默认并显示警告。
8. 旧主题回归：预设主题、动态取色、v1 主题包导入/应用/恢复、自定义取色；聊天长图/通知/悬浮窗等使用 `RikkahubTheme` 的路径；原对话/模型/插件正常。
9. 采集：`adb install -r` 输出、`am start`/冷启动、`logcat` 关键日志、每步截图、`dumpsys package` 确认版本/签名、`filesDir/themes` 目录结构（`run-as`/备份，若 debuggable=false 用其他方式）。

连接手机并授权 USB 调试后（或启动可用的 adb 连接，如「搞机助手」adb 服务），可继续执行阶段三并回填本文件。若手机当前安装的是不同签名/包名版本，请先告知，不要直接卸载用户数据。

---

## 6. 已知限制与残余风险（诚实清单）

1. **实机零验证**：以上全部为构建/单测/Robolectric/静态校验；UI 在真机上的排版、字体渲染、GIF 动图解码、WebView 桥接与 SAF 交互尚未经过设备验证（见 §5）。
2. **插件 JS 未在真实 WebView 执行**：只做了 `node --check` 语法检查、构建审计与静态 HTTP-like 数据模型对齐；预览 mock 的 DOM/CSS 细节、字体加载时序、进度事件展示需实机确认（`onPageFinished` 后注入 bridge，`app.js` 有轮询/事件等待）。
3. **未逐槽接入的 token**（规范 §6 矩阵）：`extended.menuBackground/dialogBackground/divider/timestampText/textPrimary`、`reasoning.collapsedBackground/expandedBackground`、`toolCall.background/text/border/running/success`、`illustrations.emptyChat/emptySearch` 已解析/校验/参与预览与 warnings，但原生组件暂未全部单独接槽（保持 Material/原逻辑回退，不强行造页面）。`toolCall.error` 已接工具错误文字；工具步骤容器继承 `reasoning`。
4. **Android 15+ 状态栏/导航栏颜色**：系统强制 edge-to-edge，`window.statusBarColor/navigationBarColor` 被忽略；仅图标明暗仍按主题模式生效。旧系统上才可见 token 颜色。
5. **v2 与 `materialMode` 交互**：`GLASS`/`TRANSLUCENT` 材质叠加仍生效（主题不重置 `materialMode`），最终观感会与 FLAT 不同；需实机确认。
6. **`appearance: light/dark` 不锁定明暗**：两套 token 始终按 App 当前模式选；若未来需要强制模式需额外实现。
7. **APK 仅 arm64-v8a + debug 签名（videoCoexist）**：不能覆盖正式版 `me.rerere.orangechat`；未构建 universal 或 release 签名包（无 keystore）。
8. **子模块**：`material3/material-color-utilities` 为空；本机 Git 拉取子模块失败，用 codeload tarball 解压同一 commit `6fd88eb3e95ba1d457842e2a2bf847d06b3a018a` 到该目录完成构建。**未将该目录内容纳入提交**（gitlink 保持原值）；别人克隆后仍需按 AGENTS/README 初始化子模块。
9. **测试范围**：未跑全量单测/仪器测试/lint；仅新增 30 用例 + 既有主题测试 72 + 聊天长图导出 9。`ApplicationStartupTest`（真实 App/Koin 启动）未运行——Koin 中 `OrangeThemeManager(get(), get())` 的解析依赖 `get<Application Context>` 与 `SettingsStore`（后者已实现接口），但真实 App 冷启动留待实机验证；建议阶段三安装后第一时间看冷启动。
10. **`state` 首次加载**：管理器 `init` 异步扫描目录，应用启动首帧可能短暂按旧主题渲染再切到 v2 主题（预期极小闪烁；未在真机测量）。
11. **预览 token 生命周期**：同一时间只保留最近一次 `previewZip` 暂存；`previewZip` 会清掉旧预览目录；重启后旧 token 失效（仅 cache）。已装主题预览不走 token。
12. **文档中"已接入"矩阵**以代码为准；如后续改接更多槽位，需同步规范 §6 与本清单。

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
# 测试（30 个新用例 + 既有主题测试）
cmd /d /c 'gradlew.bat --no-daemon --console=plain :app:testDebugUnitTest --tests "me.rerere.rikkahub.theme.*" --tests "me.rerere.rikkahub.ui.theme.*" --init-script tools\robolectric-test-home.init.gradle -x :web:buildWebUi'
# APK
cmd /d /c 'gradlew.bat --no-daemon --console=plain :app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi'
# 交付物再生成
python tools/build_demo_theme_packages.py
python tools/build_theme_manager_plugin.py
```
