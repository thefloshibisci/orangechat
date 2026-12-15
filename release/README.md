# OrangeChat 2.2.11 原生主题系统 — 阶段二交付物

分支：`feat/native-theme-system`（基于上游 `fix/review-2.2.11` @ `01534bb`），已推送到 fork `yuny6617/orangechat`。
完整技术说明：[docs/ORANGE_THEME_SPEC.md](../docs/ORANGE_THEME_SPEC.md) · [docs/ORANGE_THEME_NATIVE_API.md](../docs/ORANGE_THEME_NATIVE_API.md) · [阶段二验收记录](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)

## 一、安装包（APK）

| 文件 | 说明 |
| --- | --- |
| [OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk](OrangeChat-2.2.11-theme-videoCoexist-arm64-v8a.apk) | 测试/交付 APK（仅 arm64-v8a，可直接覆盖手机现有共存版） |

- 大小：60,981,003 B（约 58.2 MiB）；SHA-256：`1a8438f5bf6449b9cd8e14b9adc244e359664a2e8d20a95af243f75665f359af`
- 包名：`me.rerere.orangechat.videogifts`；`versionName 2.2.11` / `versionCode 167`；`minSdk 26` / `targetSdk 37`
- 签名：与仓库既有 `videoCoexist` 相同的 **debug 签名**（证书 SHA-256 `ff516315e577235b64ff356dbc856c053b7e589ae636dd8bc4301e528b46d116`），可与 `me.rerere.orangechat.videogifts` 现有安装覆盖升级；不能覆盖正式签名的 `me.rerere.orangechat`。
- 构建：`:app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi`（本机 r8 全量约 9.5 分钟）。

## 二、主题管理插件

| 文件 | 大小 | SHA-256 |
| --- | ---: | --- |
| [theme-manager-plugin/theme-manager-1.0.0.zip](theme-manager-plugin/theme-manager-1.0.0.zip) | 16,221 B | `a0f9a1e8a8b0816a4d2091d98de7fbdce067b8bface23a195477f40c43632120` |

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

截至本交付：**阶段 3 实机验证尚未进行** —— 本机 `adb devices` 无设备，旧「搞机助手」adb 服务（127.0.0.1:56317）也未运行。需要把装有共存版（`me.rerere.orangechat.videogifts`）的 Android 手机通过 USB 连接并授权调试后，再按 [验收记录](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md) 执行安装/导入/预览/切换/删除/恢复/重启/坏包回滚/回归测试并补截图与 logcat。**在此之前不会声称已实机验收通过。**

## 五、构建与复现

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
