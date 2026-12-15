# OrangeChat 2.2.11 原生主题系统 — 阶段二交付物

分支：`feat/native-theme-system`（基于上游 `fix/review-2.2.11` @ `01534bb`），已推送到 fork `yuny6617/orangechat`。
完整技术说明：[docs/ORANGE_THEME_SPEC.md](../docs/ORANGE_THEME_SPEC.md) · [docs/ORANGE_THEME_NATIVE_API.md](../docs/ORANGE_THEME_NATIVE_API.md) · [阶段二验收记录](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)

## 一、安装包（APK）

| 文件 | 说明 |
| --- | --- |
| [OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk](OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk) | 测试/交付 APK（仅 arm64-v8a，可直接覆盖手机现有共存版） |

- 大小：60,980,475 B（约 58.2 MiB）；SHA-256：`28a0ca1fb26f1456003732881982724ba8cdccfcc113d66a227b96d951196129`
- 版本沿革：首版 `1a8438f5…`（真机暴露 R1 Koin 崩溃）→ `b6a5abf4…`（修 R1，真机暴露 R2/R3）→ 诊断版 `0217d2ea…`（带背景诊断日志）→ **当前 `28a0ca1f…`（R3 修复 + 去掉诊断日志，最终版）**。详见 [验收记录 §8](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)。
- 包名：`me.rerere.orangechat.videogifts`；`versionName 2.2.11` / `versionCode 167`；`minSdk 26` / `targetSdk 37`
- 签名：与仓库既有 `videoCoexist` 相同的 **debug 签名**（证书 SHA-256 `ff516315e577235b64ff356dbc856c053b7e589ae636dd8bc4301e528b46d116`），可与 `me.rerere.orangechat.videogifts` 现有安装覆盖升级；不能覆盖正式签名的 `me.rerere.orangechat`。
- 构建：`:app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi`（本机 r8 全量约 9.5 分钟）。

## 二、主题管理插件

| 文件 | 大小 | SHA-256 |
| --- | ---: | --- |
| [theme-manager-plugin/theme-manager-1.0.1.zip](theme-manager-plugin/theme-manager-1.0.1.zip) | 16,771 B | `cbbb603aa350a4587b1e98ba0d56ec49b87599bc2be662c73d8e43b2c4099a3f` |

> 1.0.1（R2 修复）：真机 WebView 中 `[hidden]` 被 `.tm-overlay { display:flex }` 等样式覆盖，导致预览层/确认弹窗一进页面就显示且点「取消/确定」关不掉；已加 `[hidden] { display:none !important; }` 并重置预览明暗按钮。**已把 `theme-manager-1.0.1.zip` 推到手机 `/sdcard/Download/`，在插件管理里再次「导入插件」同 id 即更新（授权/数据保留）。**

- 插件 id `com.orangechat.theme.manager`，权限仅 `theme.manage`，`allowedHosts: []`，无模型工具；
- 在 设置 → 插件管理 → 导入插件 选择该 ZIP → 启用 → 进入「主题管理」；
- 或在 设置 → 主题 → 「打开主题管理」直接跳转（需先安装并启用该插件）；
- 能力：已装列表 / 导入 ZIP（原生 SAF + 进度 + 警告）/ 仅预览 ZIP / 浅深色综合预览 / 应用 / 删除 / 恢复默认 / 刷新。

## 三、演示主题包

| 文件 | 主题 | 大小 | SHA-256 |
| --- | --- | ---: | --- |
| [orangechat-themes/sunset-citrus-1.0.0.zip](orangechat-themes/sunset-citrus-1.0.0.zip) | 落日橘光（完整：字体/背景/插图/GIF/全 token） | 4,686,869 B | `043c4acd4573dfc7a6ed4690685ea44d16fcf637bb4ec36de7bb602d98ec8238` |
| [orangechat-themes/mint-morning-1.0.0.zip](orangechat-themes/mint-morning-1.0.0.zip) | 薄荷晨露（无自定义字体的轻量示例） | 155,438 B | `c7484586c41ae63ca2fb66ef951ab1fb15af31108d8a1c2f3c5dec3ff200ac45` |

- 详细内容、素材来源与字体 OFL 许可：[orangechat-themes/README.md](orangechat-themes/README.md)；许可原文在 `orangechat-themes/licenses/`；预览图在 `orangechat-themes/previews/`。
- 两套主题均为自绘素材 + OFL 字体（ZCOOL XiaoWei / ZCOOL KuaiLe），不含任何受版权限制的外部图片。

## 四、实机验证状态

**第一轮（2026-12-15 21:09–21:25，OPPO PKZ110 / Android 16 / SDK 36）已执行**：

- ✅ APK 覆盖安装成功：共存版 `2.2.10 (166)` → `2.2.11 (167)`，签名一致（证书 SHA-256 `ff516315…`），数据保留；冷启动、新聊天页正常。
- ❌ 首版 APK 暴露 1 个阻断缺陷：**Koin 没有按接口类型绑定 `OrangeThemeSettings`**，导致打开「设置 → 主题」（`OrangeThemeImportSection`）与主题管理插件页（`PluginWebViewPage`）时在 `OrangeThemeManager` 注入处崩溃（`NoDefinitionFoundException: No definition found for type 'me.rerere.rikkahub.theme.orange.OrangeThemeSettings'`）。已在 `DataSourceModule` 补 `single<OrangeThemeSettings> { get<SettingsStore>() }`、`AppModule` 显式按接口取参，并新增真实 Koin modules 的回归测试 `OrangeThemeKoinTest`。**重建后的 APK 已覆盖安装到手机**（21:34:59 更新、冷启动无崩溃），等待第二轮人工复测「设置→主题」与插件页。
- 说明：用户截图里「两个主题包导入失败：Fields [icon, entry] are required for PluginManifest」是因为在**插件管理 → 导入插件**里选择了 `sunset-citrus` / `mint-morning` —— 它们是 v2 **主题包**，应在「设置 → 主题 → OrangeChat 主题包（新版 ZIP）」或「主题管理」插件里导入；`theme-manager` 插件 ZIP 的 manifest 经核对含 `icon`/`entry`，可正常识别。

完整记录、logcat 证据与剩余实机清单见 [docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md) §5/§8。**第二轮复测（导入/预览/切换/删除/恢复/重启/坏包/回归）仍待完成，不会提前标记为通过。**

## 五、用你自己的图片制作主题包（发给模型 / 自己跑脚本）

演示主题的背景是程序化自绘的占位素材；想让聊天背景换成你喜欢的图，**直接把图片发给我（模型）或运行脚本即可**：

```bash
# 选一张或两张（浅色/深色）背景图，指定主题名与 id；配色沿用 sunset 暖色或 mint 薄荷预设
python tools/build_theme_from_image.py \
  --light D:/pics/my-bg-light.jpg --dark D:/pics/my-bg-dark.jpg \
  --name "我的主题" --id com.example.mytheme --author "我" --base sunset
# 可选：--no-fonts（不打包站酷字体，用系统字体）、--scale fit|crop|...、--alignment center、--tagline "…"
# 默认输出：release/custom-themes/<id最后一段>-<version>.zip 与 previews/*-preview.png
```

脚本会：读取你的图片（jpg/png/webp/gif，≤8MB，自动按 EXIF 旋转、长边压到 ≤1920、压成高质量 JPEG 确保 ≤8MB）→ 写入 `backgrounds/…` → 生成 720×960 预告海报 `preview.png` → 计算每个资源的 bytes/sha256 → 以 `sunset`/`mint` 的整套配色、气泡、思考链、代码高亮、圆角为底生成 `theme.json` + `manifest.json` → 确定性打包 ZIP。导入方式同演示包。

- 也可以直接把图片（以及想要的配色/风格说明）发到对话里：我会用这张图生成主题 ZIP 并给你预览图与下载路径，必要时再从图片取色调整 `colors`/`extended`。
- 仅使用你有权使用的图片；图片会被打进 ZIP（位于 `backgrounds/`，≤8MB），`manifest.license` 会注明背景图由主题作者提供。
- 配色默认跟 `--base` 预设走；想从图片自动提取主色、或基于图片调一整套 Material 配色，可以让模型来配 token（需要人工/模型把关对比度）。

## 六、构建与复现

```bash
# 1) 主题管理插件 ZIP（确定性）
python tools/build_theme_manager_plugin.py
# 2) 演示主题 ZIP + 预览图 + 许可副本（确定性；需要 Pillow）
python tools/build_demo_theme_packages.py
# 3) 单元 + Robolectric 测试（需 init-script 绕过不可写的 user.home）
./gradlew :app:testDebugUnitTest --tests "me.rerere.rikkahub.theme.orange.*" \
  --init-script tools/robolectric-test-home.init.gradle -x :web:buildWebUi
# 4) 测试 APK
./gradlew :app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi
```

> 注意：首次克隆需初始化 `material3/material-color-utilities` 子模块（本机网络拉取 git 子模块失败，改用 codeload tarball 解压了同一 commit `6fd88eb` 的源码，未纳入提交）。
