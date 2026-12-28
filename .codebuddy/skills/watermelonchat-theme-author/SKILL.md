---
name: watermelonchat-theme-author
display_name: 西瓜瓣美化包制作
display_name_en: WatermelonTheme
description: 制作、修改、校验和打包 WatermelonChat 美化包（WatermelonChatTheme v2 主题包，WatermelonChat 2.2.11+）。当用户想做西瓜瓣主题、美化包，或要换聊天背景、配色、气泡、字体、插图，或检查、修复、重新打包主题 ZIP 时使用。
description_zh: 按 WatermelonChat 官方标准从图片或模板制作、校验、打包 v2 美化包；内置脚本与模板，可离线完成。
description_en: Create, validate, and package WatermelonChatTheme v2 beautification packs from images or templates, offline-ready with bundled scripts.
examples_zh: ["用 watermelonchat-theme-author 帮我做一个薄荷海盐主题，浅色图 day.jpg、深色图 night.jpg", "把内置模板改成海盐汽水主题，id com.shenyu.theme.seasalt，重新打包并自检", "检查我这个主题 ZIP 为什么导入有 warning，修好再打包"]
examples_en: ["Create a mint seasalt theme from day.jpg and night.jpg using watermelonchat-theme-author", "Customize the bundled template to a seasalt theme with id com.shenyu.theme.seasalt and repackage it", "Check why my theme ZIP imports with warnings and fix it"]
version: 1.0.0
author: 深屿
---

# WatermelonChat 美化包制作（WatermelonChatTheme v2）

你要把用户的审美需求落成一个**可导入、可预览、可应用、可交付**的 WatermelonChatTheme v2 主题包 ZIP。本技能自带模板、完整 token 基底与校验/打包脚本，可离线制作。

> **本包是 WorkBuddy 版**：按 WorkBuddy 技能包规范制作（`SKILL.md` 在 ZIP 根层；≤3 MB；无外链；8 个 frontmatter 必填字段）。为控制体积，**未内置字体与官方完整演示包**：内置两份无字体模板（`assets/templates/sunset-light/`、`mint-light/`）与图片生成器；字体默认可选、不打包。若需要带站酷字体的完整离线素材，使用通用 Agent Skill 版。

## 产出定义

"美化包 / 主题包" = WatermelonChatTheme v2 ZIP（`format: watermelonchat-theme`, `schemaVersion: 2`），**不是**旧版 v1 JSON 主题包、不是插件、不是 APK。

交付至少包含：

1. `<slug>-<version>.zip`（最终主题包）
2. `previews/<slug>-preview.png`（与 ZIP 内 `preview.png` 同一张）
3. 简短交付说明：主题 id / 名称 / 作者 / 版本 / 大小 / **实际计算**的 SHA-256、已运行哪些校验、哪些需用户真机确认。

## 路径约定

- `<SKILL_DIR>` = **本 `SKILL.md` 所在目录**（技能根目录）。不同运行环境的工作目录不同，不要假设 cwd 在技能目录内；调用脚本与读资源用 `<SKILL_DIR>` 的绝对路径（若环境已给出技能目录，直接使用）。
- **Windows PowerShell 不支持 `\` 续行**：下文多行命令请写在一行，或把行尾 `\` 换成反引号；图片路径用引号包住。
- 工作/产物写到用户可访问的目录：图片生成默认写到当前目录下 `watermelonchat-theme-output/`，也可 `--out` 指定；修改模板时先**复制**模板目录到工作区，不要改技能自带模板。
- 脚本：`check_theme.py` / `rehash_resources.py` / `pack_theme.py` 只用 Python 3.9+ 标准库；`build_theme_from_image.py` 还需要 Pillow（`python -m pip install pillow`）。
- 内置资源：
  - `assets/base/sunset.json`、`assets/base/mint.json`：官方演示包完整 token（图片生成器读取；也用作配色参考）
  - `assets/templates/sunset-light/`：无字体完整模板（深屿；全 token + 预览/背景/插图）
  - `assets/templates/mint-light/`：无字体轻量模板（馨馨）
  - 字体**不内置**；可用 `--fonts-dir` 打包用户自备的 OFL 字体（如站酷小薇 + 站酷快乐体），许可原文须随发布目录放在 ZIP 外。
- 参考文档：`references/quick-reference.md`（**优先读**：硬规则、token 速查、命令、验收、报错）；`references/workbuddy-guide.md`（WorkBuddy 版完整教程/标准/限制/模板/验收）。

## 不可违反的硬规则

1. **身份**：`manifest.id` 匹配 `^[a-z0-9][a-z0-9._-]{1,63}$`；不得是 `watermelonchat.default`；**新 id 不得包含 `orangechat`**；不要用 `com.watermelonchat.demo.*`（官方演示专属）。模板 id 是占位（`com.watermelonchat.template.*`），**交付前必须改**。建议 `com.<命名空间>.theme.<slug>`，发布后不改。
2. **作者**：`manifest.author` 必填且需为 1..80 字符的实际作者署名（官方演示使用 **深屿** / **馨馨**，社区作者填写自己的署名）；不要留空，不要写 `OrangeChat`、`OrangeChat Demo` 占位名。用户未指定时先确认署名。
3. **格式**：`format = "watermelonchat-theme"`，`schemaVersion = 2`（整数）；新包绝不能写 `orangechat-theme`。
4. **结构/白名单**：ZIP 根目录直接放 `manifest.json`、`theme.json`；根目录可再有 `preview.(png|jpg|jpeg|webp|gif)`；素材仅可放 `fonts/*.ttf|otf`、`backgrounds/*`、`illustrations/*`、`assets/*`（`assets/` 可一层子目录）内的 png/jpg/jpeg/webp/gif。不得把 README、许可文本、源代码、`.DS_Store`、`__MACOSX` 放进 ZIP；纯声明式、无代码、无加密、无符号链接、无路径穿越。
5. **ZIP 路径**：用 `/`；每段只能 ASCII `[A-Za-z0-9][A-Za-z0-9._-]{0,80}`（无空格/中文/反斜杠/括号）；条目名总长 ≤240。
6. **大小**：主题 ZIP ≤40 MB；解压总量 ≤80 MB；条目 ≤200；两个 JSON 各 ≤512 KB；单字体 ≤12 MB；单图 ≤8 MB。
7. **预览**：交付包必须有根目录 `preview.png`（推荐 720×960、≤8 MB）；`manifest.preview` 指向它，`manifest.resources` 声明 `role: "preview"`。
8. **资源与哈希**：`theme.json` 引用的每个素材必须真实存在、在白名单内、在 `manifest.resources` 有 `path/type/role/bytes/sha256`，且 `bytes`/`sha256` 与实际文件**完全一致**；不引用未声明素材；不留未声明多余文件。
9. **元数据**：`name` 1..80 非空；`version` 1..40（建议三段 semver）；`description` 必填 ≤500；`license` 必填 ≤300；`theme.json.id` 若写必须 = `manifest.id`；两个 JSON 必须 UTF-8 无 BOM、严格 JSON（无注释/尾逗号/重复键）。
10. **颜色**：`#RRGGBB` 或 `#AARRGGBB`（**alpha 在前**，如 `#33000000`）。缺省/非法字段回退内置默认（不是从你写的 primary 推导）；**换整套配色时 `colors` 36 个角色要浅/深各写全（含 `surfaceTint`）**；其余分组建议浅/深都写。
11. **版权**：只用用户提供/有权使用的图片、字体、插图；字体必须可再分发（OFL 等），其许可原文随发布目录 `licenses/`（不放进主题 ZIP）。不得含隐私或冒充官方。
12. **如实报告**：不得编造哈希、大小、运行结果或真机测试。能运行脚本就报告实际输出；没有真机就不能声称"真机已通过"，要写"脚本自检通过，真机待验收"并给出步骤。不要用 Mock/海报冒充实测。
13. **WorkBuddy 市场纪律（仅发布到 WorkBuddy 开放平台时）**：包内所有文本文件**不要出现外部网址/协议头**；本技能已按此清理，你给用户写的最终包也不要添加外链（用文字说明即可）。SKILL.md 本身在包根层、8 个 frontmatter 字段、examples 各 ≤3 条，这些由本技能保证；交付给用户的是**主题 ZIP**，不要交技能包。

## 开始前：收集需求（能一次问清就别反复）

已知足够信息直接做，并把假设说清楚：

| 变量 | 默认/建议 |
| --- | --- |
| 主题名 `name` | 用户给；可中文；1..80 |
| id | 用户给则校验；否则建议 `com.<shenyu/xinxin>.theme.<slug>` 或让用户定；模板 id 必须换 |
| 作者 | 实际作者署名（1..80 字符，必须由用户明确指定，禁用 OrangeChat 占位名） |
| 版本 | `1.0.0`；同 id 更新递增 |
| 路线 | 有背景图且主要换背景/轻改 → 路线 A；要全套配色/气泡/字体/插图 → 路线 B |
| 图片 | 浅色 + 可选深色；只用用户提供的图；建议竖图 9:16（如 1080×1920）、≤8MB、jpg/png/webp/gif |
| 基底 | `sunset`（暖橘）或 `mint`（薄荷）；没偏好时按图片气质选并说明 |
| 字体 | WorkBuddy 版默认**不打包字体**；用户要站酷字体则让其提供 OFL 字体目录 → `--fonts-dir`；否则用 App 默认字体 |
| 输出目录 | 用户指定，或当前目录 `watermelonchat-theme-output/` |

用户只发图片但没给路径时：请其上传/提供路径；不要假装读到了图片。

## 路线 A：有背景图，快速生成（首选）

适合：换聊天背景为主、接受 `sunset`/`mint` 两套内置配色之一；**默认无自定义字体**。

```bash
python "<SKILL_DIR>/scripts/build_theme_from_image.py" \
  --light "D:/path/day.jpg" --dark "D:/path/night.jpg" \
  --name "海盐汽水" --id com.shenyu.theme.seasalt --author "深屿" \
  --version 1.0.0 --base mint --tagline "海盐汽水 · 清爽的夏日气泡" \
  --scale crop --alignment bottom --out "D:/path/out"

# 可选：打包用户自备的 OFL 字体（目录里需有 ZCOOLXiaoWei-Regular.ttf 与 ZCOOLKuaiLe-Regular.ttf）
python "<SKILL_DIR>/scripts/build_theme_from_image.py" ... --fonts-dir "D:/path/fonts"
```

- 选项：`--light`（必填）、`--dark`（不传则深浅复用浅图 + `#33000000` 遮罩）、`--name`、`--id`、`--author`（必填，1..80 字符非空署名，禁用 OrangeChat 占位名）、`--version`、`--tagline`、`--base sunset|mint`、`--fonts-dir`（可选）、`--no-fonts`、`--preview-font`（预览海报中文字体）、`--scale crop|fit|fill|inside|none`、`--alignment center|top|bottom|start|end|top_start|top_end|bottom_start|bottom_end`、`--out`。
- 脚本会：规范化图片（EXIF 旋转、长边 ≤1920、≤8MB）→ 生成 720×960 `preview.png`（自动找系统中文字体；找不到可 `--preview-font`）→ 写完整 36 色与全 token 的 `theme.json` + `manifest.json`（含 `surfaceTint`）→ 输出 `<out>/<slug>-<version>.zip` 与 `previews/<slug>-preview.png`。
- 默认不打包字体；若传 `--fonts-dir` 才写入 `fonts/` 与 `typography`，并附带 OFL 许可说明（你/用户仍需把许可原文放发布目录 `licenses/`）。
- 立即自检：

```bash
python "<SKILL_DIR>/scripts/check_theme.py" "<out>/<slug>-<version>.zip"
```

必须 `基础自检通过` 且无 WARN；失败按提示修（多半是参数/id/环境）。

## 路线 B：完整定制 / 改现有包

适合：整套配色、气泡、思考链、代码、引用、字体、插图、圆角都要自己定；或修改已有主题。

1. **复制模板到工作区**（**不要直接改 `assets/templates/` 里的原件**）：
   - 完整：`<workspace>/my-theme/` ← 复制 `<SKILL_DIR>/assets/templates/sunset-light/` 的全部内容（直接放根：`manifest.json`/`theme.json`/`preview.png`/`backgrounds/`/`illustrations/`）。
   - 轻量：`mint-light/`（薄荷、无插图以外差异按需）。
   - 模板无自定义字体；如需字体，把 OFL `.ttf` 放 `fonts/`（name 用 `ZCOOL...` 或自定义），在 `theme.json.typography` + `manifest.resources` 补声明（role `font.main`/`font.secondary`），并放入发布目录 `licenses/`。
2. **先读** `references/quick-reference.md`；需要完整规则/边界/验收时读 `references/workbuddy-guide.md`。**不要猜字段名**。
3. 改 `manifest.json`：`id`（必须替换模板占位 id，如 `com.shenyu.theme.mytheme`）、`name`、`version`、`author`（实际作者署名）、`description`、`license`；`theme.json` 的 `id`/`name` 同步。配色/气泡/背景等见速查表；`colors` 浅/深各写全 36 角色（含 `surfaceTint`）；对比度保持可读；深色单独设计，不要只靠默认回退。
4. 替换/新增素材：
   - 替换同名文件（最省事）：覆盖 `backgrounds/…`、`illustrations/…`、`preview.png` → 之后**必须重算哈希**。
   - 改路径/新增：放白名单目录 → 改 `theme.json` 引用 → 在 `manifest.resources` 加/改条目（`path/type/role`；preview 的 role 必须 `preview`）→ 删旧文件/旧条目。新素材漏声明 → warning + 回退，不合格。
   - 素材建议：背景 9:16、≤8MB；preview 720×960、≤8MB；插图 `emptyState`、`loading` 已接原生；`emptyChat`/`emptySearch` 仅预览/协议保留，**不要作为真机卖点**。
5. **重算 → 打包 → 自检**：

```bash
python "<SKILL_DIR>/scripts/rehash_resources.py" "<workspace>/my-theme"
python "<SKILL_DIR>/scripts/pack_theme.py" "<workspace>/my-theme"
python "<SKILL_DIR>/scripts/check_theme.py" "<workspace>/mytheme-<version>.zip"
```

   - `rehash_resources.py` 只更新**已声明** resources 的 `bytes`/`sha256`；新增素材要**先**在 `manifest.resources` 加条目。
   - `pack_theme.py` 输出到工作目录上一级 `<slug>-<version>.zip`，只收录白名单包内文件，自动忽略 README/licenses 等文档；若发现白名单外但不像文档的文件会报错 → 移走它。
   - `check_theme.py` 是基础结构/资源/身份自检，不逐个校验颜色/数值 token；**不要只凭它通过就宣称完成**——还要看 `references/workbuddy-guide.md` 的真机验收；无真机权限就明确列待用户验收项。

## 检查/修改别人给的包

- **检查 ZIP**：直接运行 `check_theme.py`；报告 FAIL / WARN / 通过项与最小修复建议；未经同意不要覆盖原 ZIP，复制一份到工作区再改。
- **更新已发布主题**：保持**同一 id**，递增 `version`，重新 `rehash → pack → check`；同版本号不要悄悄换内容。改 id = 新主题，需告知用户重新导入。
- **改名/二创别人的包**：先确认许可/授权；新主题用新 id，不要复用 `com.watermelonchat.demo.*`；保留原许可/素材来源说明。

## 质量门与交付话术

**结束前必须做到：**

- [ ] `check_theme.py` 退出码 0，无 FAIL、无 WARN。
- [ ] 报告 ZIP 的**真实**路径、字节数、SHA-256（来自实际输出，不能编）。
- [ ] 报告主题 id/名称/作者/版本、基底、是否含字体/插图。
- [ ] 明确区分：**已执行**（脚本自检、是否看过预览图）vs **未执行/需用户完成**（真机导入 0 warning、预览/应用/明暗/重启验收）。
- [ ] 提醒导入路径：设置 → 显示设置 → 主题外观 → 自定义主题管理 →「WatermelonChat 主题包（新版 ZIP）」→ 导入 ZIP 主题包；或主题管理插件 → 导入 ZIP 主题。导入后先看 warning，再预览/应用。

**交付话术模板（按实际填写）：**

> 已生成你的 WatermelonChat 美化包：
> - 主题：`海盐汽水` · `com.shenyu.theme.seasalt` · 作者 深屿 · v1.0.0（mint 基底，无自定义字体）
> - 文件：`<绝对路径>/seasalt-1.0.0.zip`（N 字节；SHA-256 `…`）；预览 `<绝对路径>/previews/seasalt-preview.png`
> - 已执行：`check_theme.py` 通过（0 FAIL / 0 WARN）；生成预览已查看/未查看（如实写）
> - 未执行：真机验收（导入 0 warning → 浅/深预览 → 应用 → 切暗色 → 重启 → 重新应用/恢复默认）。若导入有 warning，把原文发我，按提示修。
> - 不含演示插图/加载 GIF（路线 A 的自定义图片包；路线 B 以你模板里实际保留的素材为准）；如需加字体/插图或换整套配色，可继续改 `theme.json`/素材。

## 已知边界（不要答应用户做不到的事）

- 这是**主题包**，不能改布局、新增页面/功能、改 App 逻辑；不要假装做成插件。
- `appearance` 不锁定系统明暗；Android 15+ 状态栏/导航栏颜色被系统忽略。
- 有效的助手独立背景图 / 用户显式背景色、显式气泡或思考链颜色、用户自定义字体等优先于主题；应用主题会重置 16 项外观覆盖，但助手背景图/头像/抽屉等保留。
- 仅协议/预览保留、原生未全接：`extended.menuBackground/dialogBackground/divider/timestampText/textPrimary`、`reasoning.collapsedBackground/expandedBackground`、`toolCall` 除 `error` 外、`illustrations.emptyChat/emptySearch`；`special` 只覆盖部分互动卡；`inputBorder` 仅 GLASS/TRANSLUCENT 生效；`code` 头部语言/操作图标仍 Material 色。
- 滚动长图不绘制背景图；GLASS 实时模糊取样不含主题背景图/overlay；启动可能 1~2 帧旧主题；GIF 极少数解码为空；通知栏/系统弹窗/插件 WebView 页面不在覆盖范围。
- 不确定的事（原生是否已接某 token、当前环境能否运行 Python、用户设备效果）——如实说，并指向指南验证步骤，别编造。

## 没有代码执行/文件工具时（降级模式）

1. 仍按本技能产出**完整可粘贴的** `manifest.json`、`theme.json`（可基于 `assets/base` 或模板），但**不要编造** `bytes`/`sha256`/ZIP 大小/测试结果。
2. 告诉用户：把文件按 `references/quick-reference.md` 的结构保存，在本机运行 `rehash_resources.py` → `pack_theme.py` → `check_theme.py`，再真机验收。
3. 无任何脚本环境时：说明"只能在能执行 Python 的环境/电脑上完成哈希与打包"，提供逐步命令；或让用户上传到有代码环境的前端完成。
4. 没有图片文件访问权限时，不要假装处理了图片：请用户提供路径/上传，或先只产出配色/模板 JSON 草稿。
