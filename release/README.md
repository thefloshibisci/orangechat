# OrangeChat 2.2.11 原生主题系统 — 阶段二交付物

分支：`feat/native-theme-system`（基于上游 `fix/review-2.2.11` @ `01534bb`），已推送到 fork `yuny6617/orangechat`。
完整技术说明：[docs/ORANGE_THEME_SPEC.md](../docs/ORANGE_THEME_SPEC.md) · [docs/ORANGE_THEME_NATIVE_API.md](../docs/ORANGE_THEME_NATIVE_API.md) · [阶段二验收记录](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)

## 一、安装包（APK）

| 文件 | 说明 |
| --- | --- |
| [OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk](OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk) | 测试/交付 APK（仅 arm64-v8a，可直接覆盖手机现有共存版） |

- 大小：60,986,111 B（约 58.2 MiB）；SHA-256：`98bfc4c68ce538d279261519d4f052143356dd2143aa83e8869ff5e5329068e5`
- 版本沿革：首版 `1a8438f5…`（真机暴露 R1 Koin 崩溃）→ `b6a5abf4…`（修 R1，真机暴露 R2/R3）→ 诊断版 `0217d2ea…` → `28a0ca1f…`（R3 修复）→ **当前 `98bfc4c6…`（R4 严格代码自审修复 + 插件 1.0.2，最新）**。详见 [验收记录 §8/§10](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)。
- 已安装到手机（`lastUpdateTime=2026-12-15 23:18:57`，`versionCode 167`/`versionName 2.2.11`），安装 `Success`；此时手机正被用户使用（QQ 前台），未再抢占前台截图，R4 版冷启动观感待用户确认。R3 版（`28a0ca1f…`）此前已确认主题/背景正常。
- 包名：`me.rerere.orangechat.videogifts`；`versionName 2.2.11` / `versionCode 167`；`minSdk 26` / `targetSdk 37`
- 签名：与仓库既有 `videoCoexist` 相同的 **debug 签名**（证书 SHA-256 `ff516315e577235b64ff356dbc856c053b7e589ae636dd8bc4301e528b46d116`），可与 `me.rerere.orangechat.videogifts` 现有安装覆盖升级；不能覆盖正式签名的 `me.rerere.orangechat`。
- 构建：`:app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi`（本机 r8 全量约 9.5 分钟）。

## 二、主题管理插件

| 文件 | 大小 | SHA-256 |
| --- | ---: | --- |
| [theme-manager-plugin/theme-manager-1.0.2.zip](theme-manager-plugin/theme-manager-1.0.2.zip) | 17,417 B | `080a693b142ee5596e30808291ac846259c4cfbadb7f51843fd43cf2108e7a21` |

> 1.0.2（R4 严格自审修复）：取消选 ZIP 后立即收起进度条；仅预览 ZIP / 导入 / 应用加并发保护；应用失败/进行中的提示改为显示在预览浮层内；`scale: inside` 映射为 contain；预览补齐 emptyChat/emptySearch；去掉不存在的 `reasoning.bgOpacity`。
>
> 1.0.1（R2 修复）：真机 WebView 中 `[hidden]` 被 `.tm-overlay { display:flex }` 等样式覆盖，导致预览层/确认弹窗一进页面就显示且点「取消/确定」关不掉；已加 `[hidden] { display:none !important; }` 并重置预览明暗按钮。**插件 ZIP 需在插件管理里再次「导入插件」同 id 即更新（授权/数据保留）。**

- 插件 id `com.orangechat.theme.manager`，权限仅 `theme.manage`，`allowedHosts: []`，无模型工具；宿主的 WebView 对声明 `theme.manage` 的插件页还会拦截除 `https://theme.invalid/` 素材外的全部 http(s) 子资源（离线）。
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

**真机（OPPO PKZ110 / Android 16 / SDK 36）已确认**：

- ✅ 覆盖安装/冷启动正常（同 debug 证书 `ff516315…`，数据保留；`2.2.10 (166)` → `2.2.11 (167)`）。
- ✅ 三个真机阻断缺陷均已定位、修复并复测：R1 Koin 接口绑定（打开主题页/插件页崩溃）、R2 插件 `[hidden]` 被 CSS 覆盖（预览层/弹窗关不掉）、R3 失效助手背景图抢占主题背景（聊天背景变纯色，现在正常显示暖橘渐变/云/飞鸟/山丘）。
- ✅ 用户在真机完成：主题管理插件导入（1.0.1）→ 列表/预览缩略图/当前生效卡片正常；导入并应用 `sunset-citrus` → 配色、字体、气泡、思考链、输入框、互动卡片、聊天背景生效；用户确认"可以正常显示背景图片了"。
- ⚠️ 尚未逐项实测：`设置→主题` 新卡片、深色模式、代码块/引用/思考链的视觉对比、加载/空状态插图、删除/重新应用/恢复默认、重启持久化、坏包/覆盖更新回滚、旧主题回归。**不会提前标记为通过。**

R4 严格代码自审记录（安全/正确性修复、测试结果、残余风险）见 [docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md) §10。完整证据与清单见 §5/§8。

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
./gradlew :app:testDebugUnitTest --tests "me.rerere.rikkahub.theme.*" \
  --tests "me.rerere.rikkahub.ui.pages.chat.AssistantBackgroundUsabilityTest" \
  --init-script tools/robolectric-test-home.init.gradle -x :web:buildWebUi
# 4) 测试 APK
./gradlew :app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi
```

> 注意：首次克隆需初始化 `material3/material-color-utilities` 子模块（本机网络拉取 git 子模块失败，改用 codeload tarball 解压了同一 commit `6fd88eb` 的源码，未纳入提交）。
