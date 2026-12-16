# WatermelonChat 2.2.11 原生主题系统 — R5 交付物（更名版）

分支：`feat/native-theme-system`（基于上游 `fix/review-2.2.11` @ `01534bb`），fork `yuny6617/orangechat`。**R5 已推送到 fork 的 `feat/native-theme-system` 分支（提交 `d5434ef`；后续文档提交同分支），2026-12-16。**
完整技术说明：[docs/ORANGE_THEME_SPEC.md](../docs/ORANGE_THEME_SPEC.md) · [docs/ORANGE_THEME_NATIVE_API.md](../docs/ORANGE_THEME_NATIVE_API.md) · [阶段二验收记录](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)

**美化包作者指南（独立制作标准 + 模板 + 校验/打包脚本 + 验收清单）**：[docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md](../docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md)

**美化包制作技能（Agent Skill，可在其他 AI 前端制作）**：[watermelonchat-theme-author-skill-1.0.0.zip](watermelonchat-theme-author-skill-1.0.0.zip)（9,459,645 B；SHA-256 `1d66393c2c3a920a15c501207a9da5e42b7146fe4e58dfc0a3adb57b4c1b9be2`）——将作者标准/完整指南、自包含图片生成器、自检/重算/打包脚本、官方演示模板与 OFL 字体打包为可移植的 `watermelonchat-theme-author` 技能；可放入 Claude Code / Codex / DSH 等支持 `SKILL.md` 的前端，其他前端用法见技能内 `README.md`。源目录 `.agents/skills/watermelonchat-theme-author/`，重建/审计：`python tools/build_theme_author_skill.py [--check]`。

**WorkBuddy 版技能包（符合 WorkBuddy 上架规范）**：[watermelonchat-theme-author-workbuddy-1.0.0.zip](watermelonchat-theme-author-workbuddy-1.0.0.zip)（**351,779 B**；SHA-256 `0dc9318ee7aa90ea374bee153351ea56d024b5ab9e220bae3967b8343a77d4d1`）——根层 `SKILL.md` + 8 个 frontmatter 必填字段 + examples 各 3 条 + 无外链 + 无字体轻量模板（`assets/templates/{sunset-light,mint-light}/`）；≤3 MB 可上传 WorkBuddy 开放平台/技能市场，也已安装到本机 `~/.workbuddy/skills/watermelonchat-theme-author/`。说明：[release/workbuddy/README.md](workbuddy/README.md)；源 `.codebuddy/skills/watermelonchat-theme-author/`；构建/审计：`python tools/build_workbuddy_theme_author_skill.py [--check]`。

**QQ/微信发不出 ZIP？** 见 [release/qq/README.md](qq/README.md)：提供与 ZIP 逐字节相同的 `.zip.txt` 副本（WorkBuddy 版已在 `release/qq/`；通用版本机 `D:\DSH-Work\rt\qq\` 也备了一份改好名的副本），发送后接收方改回 `.zip`；或直接发 GitHub 下载链接。

> R5（2026-12-16）：品牌更名 WatermelonChat、主题/插件 id 去 orangechat（作者深屿/馨馨）、移除关于页赞助入口与赞助页/100 次赞助弹窗、修复 MCP/Skills/扩展开关需"恢复助手默认"才生效的问题。R5 已推送 GitHub（`d5434ef`）；旧 OrangeChat 名下的哈希/产物均为历史（见验收记录 §11）。

## 一、安装包（APK）

| 文件 | 说明 |
| --- | --- |
| [WatermelonChat-2.2.11-theme-videoCoexist-arm64-v8a.apk](WatermelonChat-2.2.11-theme-videoCoexist-arm64-v8a.apk) | R5 测试/交付 APK（仅 arm64-v8a，可直接覆盖手机现有共存版） |

- 大小：**60,965,346 B**；SHA-256：`e6afb51365770bba5249eee44b80ec30c4fe2f49e92cdb40ef0f4bb786631f6d`
- 构建：`:app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi`（`BUILD SUCCESSFUL in 5m 15s`）；安装：`adb install -r` → **Success**（`lastUpdateTime=2026-12-16 13:27:20`，versionCode 167 / versionName 2.2.11）；冷启动正常，无 crash。
- 版本沿革：首版 `1a8438f5…`（真机 R1 Koin 崩溃）→ `b6a5abf4…`（修 R1，暴露 R2/R3）→ `0217d2ea…`（诊断）→ `28a0ca1f…`（R3 修复）→ `98bfc4c6…`（R4 严格自审）→ 诊断版 `e7467ca0…`（R5 工具审计日志）→ **当前 `e6afb513…`（R5 更名/赞助移除/工具开关即时生效，无调试日志，最终版）**。详见 [验收记录 §8/§10/§11](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)。
- 包名：`me.rerere.orangechat.videogifts`（**不改**；`versionName 2.2.11` / `versionCode 167`；`minSdk 26` / `targetSdk 37`）
- 签名：与仓库既有 `videoCoexist` 相同的 **debug 签名**（证书 SHA-256 `ff516315e577235b64ff356dbc856c053b7e589ae636dd8bc4301e528b46d116`），可与 `me.rerere.orangechat.videogifts` 现有安装覆盖升级；不能覆盖正式签名的 `me.rerere.orangechat`。

## 二、主题管理插件

| 文件 | 大小 | SHA-256 |
| --- | ---: | --- |
| [theme-manager-plugin/theme-manager-1.1.0.zip](theme-manager-plugin/theme-manager-1.1.0.zip) | 17,574 B | `5966f939c2b23aef0ce701fdb507eecb4d04ee19d379f1d8f7375bc3801b9e17` |

> **1.1.0（R5）**：品牌更名 WatermelonChat；插件 id 改为 **`com.watermelonchat.theme.manager`**（旧 `com.orangechat.theme.manager` 不会自动升级，请导入本包并在插件管理删除旧「主题管理 1.0.2」）；作者 深屿；其余功能同 1.0.2（含 R2 `[hidden]`、R4 取消/并发/浮层提示修复）。**旧 1.0.2 ZIP 已从发布目录与手机 Download 移除。**

- 插件 id `com.watermelonchat.theme.manager`，权限仅 `theme.manage`，`allowedHosts: []`，无模型工具；宿主的 WebView 对声明 `theme.manage` 的插件页还会拦截除 `https://theme.invalid/` 素材外的全部 http(s) 子资源（离线）。
- 在 设置 → 插件管理 → 导入插件 选择该 ZIP → 启用 → 进入「主题管理」（或插件详情页的「打开插件管理页面」）。
- 在 设置 → 显示设置 → 主题外观 → 自定义主题管理 →「打开主题管理」直接跳转（需先安装并启用新插件 1.1.0）。
- 能力：已装列表 / 导入 ZIP（原生 SAF + 进度 + 警告）/ 仅预览 ZIP / 浅深色综合预览 / 应用 / 删除 / 恢复默认 / 刷新。

## 三、演示主题包（`release/watermelonchat-themes/`）

| 文件 | 主题 / 作者 | 大小 | SHA-256 |
| --- | --- | ---: | --- |
| [watermelonchat-themes/sunset-citrus-1.0.0.zip](watermelonchat-themes/sunset-citrus-1.0.0.zip) | 落日橘光 · 深屿（完整：字体/背景/插图/GIF/全 token） | 4,687,982 B | `a40a29041bbc8d6f61517fc2d99e18b6a5961b85e5d5fd168a0e14f408b486c7` |
| [watermelonchat-themes/mint-morning-1.0.0.zip](watermelonchat-themes/mint-morning-1.0.0.zip) | 薄荷晨露 · 馨馨（无自定义字体的轻量示例） | 156,510 B | `b6ffccf1398a57e7b7c538ff725fa92c742b746c3e02cb16fc5fd29b956e40ca` |

- 主题 id：`com.watermelonchat.demo.sunset` / `com.watermelonchat.demo.mint`；format：`watermelonchat-theme`；**读取端兼容旧 `orangechat-theme`**（旧已装主题/旧 ZIP 仍可读，新包写新 format）。
- 详细内容、素材来源与字体 OFL 许可：[watermelonchat-themes/README.md](watermelonchat-themes/README.md)；许可原文在 `watermelonchat-themes/licenses/`；预览图在 `watermelonchat-themes/previews/`。
- 两套主题均为自绘素材 + OFL 字体（ZCOOL XiaoWei / ZCOOL KuaiLe），不含任何受版权限制的外部图片。

## 四、R5 已完成内容与真机验证

**代码变更**
- **插件/MCP 开关即时生效**：`ConversationConfig` 不再快照 `mcpServers`/`enabledSkills`/`modeInjectionIds`/`lorebookIds`；这些能力开关始终跟随实时助手；`ChatVM.updateAssistant` 对这类切换直接写回助手设置，所有该助手会话下一轮立即生效。旧会话/旧备份中的旧键由 `ignoreUnknownKeys` 忽略，无需迁移/重置。每会话的模型、思考、温度/TopP/maxTokens、上下文限制、流式、自定义头体、联网搜索等覆盖保持不变。聊天输入栏的 MCP/Skills 开关现在是助手级（影响该助手所有会话）。
- **赞助移除**：删除设置「关于」分组里的赞助入口、`SettingDonatePage` 整页（赞助方式/图片/按钮/赞助名单）、`SponsorAPI`/`Sponsor` 模型与 Koin 注册、路由 `SettingDonate`、启动 100 次赞助弹窗及其触发状态 `sponsorAlertDismissedAt`（DataStore 读写/Debug 编辑器）、6 个 locale 的 11 个专用字符串、`kofi.webp`/`afdian.xml`/`docs/donate.png`。`launchCount` 保留（统计页"应用启动次数"仍用）。`SettingAboutPage` 原本无赞助板块，未动。
- **品牌更名**：新主题系统与插件/生成器/发布目录全部 WatermelonChat 化（主题 id、保留 id `watermelonchat.default`、插件 id/版本 1.1.0、作者深屿/馨馨、format、预览文字）；App 用户可见的残留 OrangeChat 文案（条款里的"西瓜瓣（WatermelonChat）"、主题页/错误提示、启动恢复诊断/剪贴板、Codex 登录失败页、Mermaid/聊天导出水印、图表导出文件名、AppLock 工具描述等）已替换；`OrangeChat` 包名/类名/`orangeThemeId`/DB/外链/User-Agent/其它已有插件 id 等内部标识保持不变。

**真机实测（OPPO PKZ110 / Android 16 / 真实 `api.deepseek.com` deepseek-flash，同一已绑定会话、全程未点「恢复助手默认」）**

| 操作 | 实际出站 HTTP 请求 `tools` 数量 | 变化 |
| --- | ---: | --- |
| 基线（MCP 3 个 server；4 个带工具插件） | 141 | 44 个 `mcp_*`（3 组 18+18+8）+ 20 个 `plg_*`（4 插件） |
| 助手设置 → MCP 关掉「机吧♡」 | 133 | 少了该 server 的 8 个 `mcp_*`；插件 20 不变 |
| 助手设置 → MCP 打开原本关闭的「囚禁」 | 135 | 新增其 2 个 `mcp_a549…` 工具（`captivity_simulator*`） |
| 重新打开「机吧♡」并关掉「囚禁」（恢复原状） | 141 | 回到 18+18+8 组，无囚禁工具 |
| 插件管理关掉「水印工坊」 | 139 | `plg_*` 20→18，`watermark_help/result` 消失 |
| 重新打开「水印工坊」 | 141 | `plg_*` 回到 20，两个 watermark 工具恢复 |

证据：`D:\DSH-Work\rt\toolaudit-*.txt`（真实出站请求体解析出的工具名）与截图 `30`–`36`；详见 [验收记录 §11.3](../docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md)。测试后 MCP 选择与插件状态已全部恢复原样；测试消息仅发在「新聊天」新会话。

**自动化测试（R5 最终源码，无诊断日志）**：`build/test-r5-full.log` **144/144 通过**（Orange 主题 44、background 2、ConversationConfig 19、ConversationConfigPersistence 7、GongduRequestModel 5、AssistantSettingsEdits 10、ConversationSettingsDialog 3、ConversationSettingsEdit 4、StrictJson 25、ThemePackageReader 25）+ `build/test-r5-legacy.log` **31/31 通过** = **175/175**。R5 审核记录见验收记录 §11.5。

**升级迁移（已在真机完成，2026-12-16 13:27–13:38）**：因主题 id 与插件 id 变更，旧已装主题/旧插件不会被新代码自动引用或升级（旧 `orangechat-theme` 已装主题仍可读、升级后旧主题继续生效，不会崩溃/丢数据）。已在真机上完成：导入新插件 1.1.0（确认框显示 主题管理 / 1.1.0 / 深屿）→ 删除旧「主题管理 1.0.2」→ 导入并应用新 id 落日橘光（`com.watermelonchat.demo.sunset`，作者深屿）→ 导入新 id 薄荷晨露（`com.watermelonchat.demo.mint`，作者馨馨，仅安装未切换）→ 删除旧 `com.orangechat.demo.*` 主题。迁移后设备：新落日生效、新插件 1.1.0 启用、旧插件/旧主题已移除；`/sdcard/Download/` 仅有 3 个新包：`sunset-citrus-1.0.0.zip`、`mint-morning-1.0.0.zip`、`theme-manager-1.1.0.zip`。

## 五、用你自己的图片制作主题包（发给模型 / 自己跑脚本）

演示主题的背景是程序化自绘的占位素材；想让聊天背景换成你喜欢的图，**直接把图片发给我（模型）或运行脚本即可**。完整的独立制作标准、由浅入深教程、模板、校验/打包脚本与真机验收清单见 [docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md](../docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md)：

```bash
# 选一张或两张（浅色/深色）背景图，指定主题名与 id；配色沿用 sunset 暖色或 mint 薄荷预设
python tools/build_theme_from_image.py \
  --light D:/pics/my-bg-light.jpg --dark D:/pics/my-bg-dark.jpg \
  --name "我的主题" --id com.example.mytheme --author "我" --base sunset
# 可选：--no-fonts（不打包站酷字体，用系统字体）、--scale fit|crop|...、--alignment center、--tagline "…"
# 默认输出：release/custom-themes/<id最后一段>-<version>.zip 与 previews/*-preview.png
# 作者必填，不可留空；保留 id：watermelonchat.default（不可用）
```

脚本会：读取你的图片（jpg/png/webp/gif，≤8MB，自动按 EXIF 旋转、长边压到 ≤1920、压成高质量 JPEG 确保 ≤8MB）→ 写入 `backgrounds/…` → 生成 720×960 预告海报 `preview.png` → 计算每个资源的 bytes/sha256 → 以 `sunset`/`mint` 的整套配色、气泡、思考链、代码高亮、圆角为底生成 `theme.json` + `manifest.json` → 确定性打包 ZIP。导入方式同演示包。

- 也可以直接把图片（以及想要的配色/风格说明）发到对话里：我会用这张图生成主题 ZIP 并给你预览图与下载路径，必要时再从图片取色调整 `colors`/`extended`。
- 仅使用你有权使用的图片；图片会被打进 ZIP（位于 `backgrounds/`，≤8MB），`manifest.license` 会注明背景图由主题作者提供。
- 配色默认跟 `--base` 预设走；想从图片自动提取主色、或基于图片调一整套 Material 配色，可以让模型来配 token（需要人工/模型把关对比度）。

## 六、构建与复现

```bash
# 1) 主题管理插件 ZIP（确定性；输出 theme-manager-1.1.0.zip）
python tools/build_theme_manager_plugin.py
# 2) 演示主题 ZIP + 预览图 + 许可副本（确定性；需要 Pillow；输出 release/watermelonchat-themes/）
python tools/build_demo_theme_packages.py
# 3) 单元 + Robolectric 测试（需 init-script 绕过不可写的 user.home）
./gradlew :app:testDebugUnitTest --tests "me.rerere.rikkahub.theme.*" \
  --tests "me.rerere.rikkahub.ui.pages.chat.AssistantBackgroundUsabilityTest" \
  --tests "me.rerere.rikkahub.data.model.ConversationConfigTest" \
  --tests "me.rerere.rikkahub.data.repository.ConversationConfigPersistenceTest" \
  --tests "me.rerere.rikkahub.data.gongdu.GongduRequestModelTest" \
  --tests "me.rerere.rikkahub.ui.pages.chat.ConversationSettingsEditTest" \
  --init-script tools/robolectric-test-home.init.gradle -x :web:buildWebUi
# 4) 测试 APK（输出 app/build/...；发布文件为 release/WatermelonChat-2.2.11-theme-videoCoexist-arm64-v8a.apk）
./gradlew :app:assembleVideoCoexist -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false -x :web:buildWebUi
# 5) 美化包制作 Agent Skill ZIP（确定性；输出 release/watermelonchat-theme-author-skill-1.0.0.zip；--check 校验现有发布包）
python tools/build_theme_author_skill.py
# 6) WorkBuddy 版技能包（根层 SKILL.md + 8 必填字段 + 无外链 + ≤3MB 审计；输出 release/watermelonchat-theme-author-workbuddy-1.0.0.zip）
python tools/build_workbuddy_theme_author_skill.py
```

> 注意：首次克隆需初始化 `material3/material-color-utilities` 子模块（本机网络拉取 git 子模块失败，改用 codeload tarball 解压了同一 commit `6fd88eb` 的源码，未纳入提交）。

## 七、已知边界（R5）

- 旧 id 主题/旧插件不自动迁移（本次已在真机手动完成迁移并删除旧项；见上「升级迁移」与验收 §11.7）。
- 内部标识/外链/旧 v1 主题 id/其它已有插件/网站与 Cloud Functions 中的旧品牌未改（按"只改界面显示文字"要求）。
- 其它带工具插件（薄荷绘图·看图版 / 存钱罐 / 机机抽卡♡）与其余 MCP server 未逐一开关实测（走同一链路）；MCP 仅实测「机吧♡」「囚禁」，插件仅实测「水印工坊」。
- 未跑全仓全部单测（仅 175 项相关测试）；R4 已知限制（GLASS 实时模糊取样不含主题背景图、special 部分专用界面、输入框边框仅 GLASS/TRANSLUCENT、启动首帧短暂旧主题等）仍适用，见 [SPEC §6/§8](../docs/ORANGE_THEME_SPEC.md)。
